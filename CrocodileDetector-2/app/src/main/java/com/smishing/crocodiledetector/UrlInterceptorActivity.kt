package com.smishing.crocodiledetector

import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.Window
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class UrlInterceptorActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "CrocodileDetector"

        private val EMAIL_PACKAGES = setOf(
            "com.google.android.gm",
            "com.samsung.android.email.provider",
            "com.nhn.android.mail",
            "com.kakao.talk",
            "com.microsoft.office.outlook",
            "com.daum.android.mail"
        )

        private val SMS_PACKAGES = setOf(
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.google.android.apps.messaging"
        )

        private val SUSPICIOUS_TLDS = setOf(
            "cc", "xyz", "top", "tk", "ml", "ga", "cf", "gq", "pw",
            "click", "link", "online", "site", "shop", "store", "web",
            "biz", "info", "live", "icu", "vip", "fun", "uno", "rest",
            "cfd", "sbs", "cyou", "hair", "bond", "monster"
        )

        private val SHORTENER_DOMAINS = setOf(
            "bit.ly", "goo.gl", "tinyurl.com", "t.co",
            "c11.kr", "url.kr", "me2.do", "han.gl",
            "ow.ly", "is.gd", "buff.ly", "adf.ly",
            "tiny.cc", "cutt.ly", "rb.gy"
        )

        const val PREFS_NAME = "crocodile_settings"
        const val KEY_DEFAULT_BROWSER = "default_browser_package"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val url = intent.dataString
        if (url == null) {
            finish()
            return
        }

        Log.i(TAG, "UrlInterceptorActivity - URL 수신: $url")

        val referrer = getReferrer()?.host ?: ""
        val isFromEmail = EMAIL_PACKAGES.any {
            referrer.contains(it) || it.contains(referrer)
        }
        val isFromSms = SMS_PACKAGES.any {
            referrer.contains(it) || it.contains(referrer)
        }
        val isSuspicious = isSuspiciousUrl(url)

        Log.i(TAG, "출발지: $referrer, 이메일: $isFromEmail, SMS: $isFromSms, 의심: $isSuspicious")

        when {
            isFromEmail || isFromSms || isSuspicious -> {
                Log.i(TAG, "사전 확인 다이얼로그 표시")
                showConfirmDialog(url, isFromEmail, isFromSms)
            }
            else -> {
                Log.i(TAG, "하이패스: 기존 브라우저로 전달")
                passToDefaultBrowser(url)
            }
        }
    }

    // ── 의심 URL 판별 (SmishingNotificationService 로직 통합) ──
    private fun isSuspiciousUrl(url: String): Boolean {
        val lower = url.lowercase()

        val domain = try {
            Uri.parse(url).host?.lowercase() ?: ""
        } catch (e: Exception) { return false }

        if (domain.isEmpty()) return false

        // IP 직접 접근
        if (domain.matches(Regex("""^\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}$"""))) return true

        // 단축 URL 도메인
        if (SHORTENER_DOMAINS.any { domain == it || domain.endsWith(".$it") }) return true

        // 의심 TLD
        val tld = domain.substringAfterLast(".")
        if (tld in SUSPICIOUS_TLDS) return true

        // 숫자+문자 혼합 도메인 (dslp1375.cc 패턴)
        val domainBody = domain.substringBeforeLast(".")
        if (domainBody.matches(Regex(".*[0-9]+.*[a-zA-Z]+.*|.*[a-zA-Z]+.*[0-9]+.*"))) return true

        return false
    }

    // ── 사전 확인 커스텀 다이얼로그 ────────────────────────────
    private fun showConfirmDialog(url: String, isFromEmail: Boolean, isFromSms: Boolean) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(false)

        val view = LayoutInflater.from(this)
            .inflate(R.layout.dialog_url_check_confirm, null)

        val message = when {
            isFromEmail -> "이메일에서 열린 링크입니다.\n안전한지 검사하시겠습니까?"
            isFromSms   -> "문자에서 열린 링크입니다.\n안전한지 검사하시겠습니까?"
            else        -> "의심스러운 도메인이 감지됐어요.\n안전한지 검사하시겠습니까?"
        }

        view.findViewById<TextView>(R.id.tvMessage).text = message
        view.findViewById<TextView>(R.id.tvUrl).text = url

        view.findViewById<TextView>(R.id.btnConfirm).setOnClickListener {
            dialog.dismiss()
            showLoadingUi()
            startPreciseCheck(url)
        }

        view.findViewById<TextView>(R.id.btnSkip).setOnClickListener {
            dialog.dismiss()
            passToDefaultBrowser(url)
        }

        view.findViewById<TextView>(R.id.btnClose).setOnClickListener {
            dialog.dismiss()
            finish()
        }

        dialog.setContentView(view)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.88).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setDimAmount(0.5f)
        }
        dialog.show()
    }

    // ── 로딩 UI ─────────────────────────────────────────────────
    private fun showLoadingUi() {
        val loadingDialog = Dialog(this)
        loadingDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        loadingDialog.setCancelable(false)

        val view = LayoutInflater.from(this)
            .inflate(R.layout.view_url_loading, null)

        loadingDialog.setContentView(view)
        loadingDialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.82).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setDimAmount(0.5f)
        }
        loadingDialog.show()
        window.decorView.setTag(R.id.btnConfirm, loadingDialog)
    }

    // ── 정밀 검사 ──────────────────────────────────────────────
    private fun startPreciseCheck(url: String) {
        lifecycleScope.launch {
            try {
                val response = withTimeout(80_000L) {
                    withContext(Dispatchers.IO) {
                        try { SmishingApiClient.service.health() } catch (e: Exception) { }
                        SmishingApiClient.service.analyzeUrl(UrlCheckRequest(url))
                    }
                }

                dismissLoadingDialog()
                Log.i(TAG, "검사 결과: ${response.verdict} - ${response.verdict_reason}")

                when (response.verdict) {
                    "SAFE" -> {
                        Log.i(TAG, "SAFE → 브라우저 자동 이동")
                        passToDefaultBrowser(url)
                    }
                    "DANGER", "CAUTION" -> showDangerDialog(url, response.verdict, response.verdict_reason)
                    else -> passToDefaultBrowser(url)
                }

            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                dismissLoadingDialog()
                Log.w(TAG, "타임아웃 → 브라우저 폴백")
                Toast.makeText(this@UrlInterceptorActivity, "서버 응답 지연으로 링크를 엽니다", Toast.LENGTH_SHORT).show()
                passToDefaultBrowser(url)

            } catch (e: Exception) {
                dismissLoadingDialog()
                Log.e(TAG, "오류 → 브라우저 폴백: ${e.message}")
                Toast.makeText(this@UrlInterceptorActivity, "서버 응답 지연으로 링크를 엽니다", Toast.LENGTH_SHORT).show()
                passToDefaultBrowser(url)
            }
        }
    }

    // ── 로딩 다이얼로그 닫기 ───────────────────────────────────
    private fun dismissLoadingDialog() {
        val loadingDialog = window.decorView.getTag(R.id.btnConfirm) as? Dialog
        loadingDialog?.dismiss()
    }

    // ── 위험/주의 다이얼로그 ────────────────────────────────────
    private fun showDangerDialog(url: String, verdict: String, reason: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(false)

        val view = LayoutInflater.from(this)
            .inflate(R.layout.dialog_url_check_confirm, null)

        val (title, message) = when (verdict) {
            "DANGER" -> Pair(
                "위험한 링크입니다",
                "$reason\n\n이 링크를 열면 개인정보가 유출될 수 있어요."
            )
            else -> Pair(
                "주의가 필요한 링크입니다",
                "$reason\n\n신중하게 판단해 주세요."
            )
        }

        view.findViewById<ImageView>(R.id.tvScanIcon).setImageResource(R.drawable.ic_email_shield)
        view.findViewById<TextView>(R.id.tvTitle).text = title
        view.findViewById<TextView>(R.id.tvMessage).text = message
        view.findViewById<TextView>(R.id.tvUrl).text = url

        view.findViewById<TextView>(R.id.btnConfirm).apply {
            text = "무시하고 열기"
            setOnClickListener { dialog.dismiss(); passToDefaultBrowser(url) }
        }

        view.findViewById<TextView>(R.id.btnSkip).apply {
            text = "닫기 (차단)"
            setOnClickListener { dialog.dismiss(); finish() }
        }

        view.findViewById<TextView>(R.id.btnClose).setOnClickListener {
            dialog.dismiss(); finish()
        }

        dialog.setContentView(view)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.88).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setDimAmount(0.5f)
        }
        dialog.show()
    }

    // ── 하이패스: 기존 브라우저로 전달 ─────────────────────────
    private fun passToDefaultBrowser(url: String) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val savedBrowser = prefs.getString(KEY_DEFAULT_BROWSER, null)
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))

        if (savedBrowser != null && savedBrowser != packageName) {
            browserIntent.setPackage(savedBrowser)
            try { startActivity(browserIntent); finish(); return }
            catch (e: Exception) { Log.w(TAG, "저장된 브라우저 실행 실패: $e") }
        }

        browserIntent.setPackage(null)
        val resolveInfos = packageManager.queryIntentActivities(
            browserIntent, PackageManager.MATCH_ALL
        )

        val otherBrowser = resolveInfos
            .map { it.activityInfo.packageName }
            .filter { it != packageName }
            .firstOrNull {
                it.contains("chrome") ||
                        it.contains("sbrowser") ||
                        it.contains("browser")
            }
            ?: resolveInfos
                .map { it.activityInfo.packageName }
                .firstOrNull { it != packageName }

        if (otherBrowser != null) {
            Log.i(TAG, "브라우저 발견: $otherBrowser")
            prefs.edit().putString(KEY_DEFAULT_BROWSER, otherBrowser).apply()
            browserIntent.setPackage(otherBrowser)
            try { startActivity(browserIntent) }
            catch (e: Exception) { Log.e(TAG, "브라우저 실행 실패: $e") }
        } else {
            Log.e(TAG, "사용 가능한 브라우저 없음")
            Toast.makeText(this, "브라우저를 찾을 수 없어요", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}