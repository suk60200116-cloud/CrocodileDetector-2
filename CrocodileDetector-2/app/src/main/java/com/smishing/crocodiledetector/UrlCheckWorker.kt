package com.smishing.crocodiledetector

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import android.content.pm.ServiceInfo

class UrlCheckWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_URL = "url"
        const val CHANNEL_PROGRESS = "smishing_progress"
        const val CHANNEL_RESULT   = "smishing_result"
        const val NOTIF_PROGRESS_ID = 3001
    }

    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL) ?: return Result.failure()

        // Android 14 필수 - 포그라운드 등록
        setForeground(createForegroundInfo())

        return try {
            // 1. 서버 워밍업 (Render 콜드스타트 대응)
            warmUpServer()

            // 2. 실제 URL 검사 (최대 80초)
            val response = withTimeout(80_000L) {
                withContext(Dispatchers.IO) {
                    SmishingApiClient.service.analyzeUrl(UrlCheckRequest(url))
                }
            }

            // 3. 결과 알림
            showResultNotification(response)
            Result.success()

        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            showErrorNotification("서버 응답 시간이 초과됐어요. 잠시 후 다시 시도해주세요.")
            Result.retry()
        } catch (e: Exception) {
            showErrorNotification("검사 중 오류가 발생했어요: ${e.message}")
            Result.failure()
        }
    }

    // ── 서버 워밍업 ────────────────────────────────────────────
    private suspend fun warmUpServer() {
        try {
            withContext(Dispatchers.IO) {
                SmishingApiClient.service.health()
            }
        } catch (e: Exception) {
            // 워밍업 실패해도 계속 진행
        }
    }

    // ── 진행 중 포그라운드 알림 ────────────────────────────────
    private fun createForegroundInfo(): ForegroundInfo {
        createChannels()
        val notification = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setContentTitle("🔍 링크 검사 중...")
            .setContentText("최대 1분 소요될 수 있어요")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setOngoing(true)
            .setProgress(0, 0, true)  // 무한 프로그레스바
            .build()
        return ForegroundInfo(NOTIF_PROGRESS_ID, notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    // ── 결과 알림 ──────────────────────────────────────────────
    private fun showResultNotification(response: UrlCheckResponse) {
        val (icon, title) = when (response.verdict) {
            "DANGER"  -> Pair(android.R.drawable.ic_dialog_alert, "🚨 위험한 링크예요")
            "CAUTION" -> Pair(android.R.drawable.ic_dialog_info,  "⚠️ 주의가 필요한 링크예요")
            else      -> Pair(android.R.drawable.ic_dialog_info,  "✅ 안전한 링크예요")
        }

        // 본문 구성
        val body = buildString {
            append(response.verdict_reason)
            if (response.is_redirected && response.final_url != null) {
                append("\n→ 최종 주소: ${response.final_url}")
            }
            if (response.domain_age_days != null) {
                append("\n도메인 나이: ${response.domain_age_days}일")
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setContentTitle(title)
            .setContentText(response.verdict_reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSmallIcon(icon)
            .setAutoCancel(true)
            .build()

        val nm = context.getSystemService(NotificationManager::class.java)
        nm.cancel(NOTIF_PROGRESS_ID)  // 진행 중 알림 제거
        nm.notify(response.domain.hashCode(), notification)
    }

    // ── 에러 알림 ──────────────────────────────────────────────
    private fun showErrorNotification(message: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setContentTitle("링크 검사 실패")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setAutoCancel(true)
            .build()

        val nm = context.getSystemService(NotificationManager::class.java)
        nm.cancel(NOTIF_PROGRESS_ID)
        nm.notify(System.currentTimeMillis().toInt(), notification)
    }

    // ── 알림 채널 생성 ─────────────────────────────────────────
    private fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)

        // 검사 중 채널 (소리 없음)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_PROGRESS,
                "스미싱 검사 진행",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "URL 검사 진행 중 표시" }
        )

        // 결과 채널 (소리 있음)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RESULT,
                "스미싱 검사 결과",
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "URL 검사 결과 알림" }
        )
    }
}