package com.smishing.crocodiledetector

import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton

class SettingsOnboardingFragment : Fragment() {

    private val browserRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateNextButton()
        updateDotStates()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_ob_settings, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 오버레이
        view.findViewById<View>(R.id.btnOverlay).setOnClickListener {
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${requireContext().packageName}")
            ))
        }

        // 접근성
        view.findViewById<View>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // 배터리 최적화
        view.findViewById<View>(R.id.btnBattery).setOnClickListener {
            startActivity(Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${requireContext().packageName}")
            ))
        }

        // 기본 브라우저 설정
        view.findViewById<View>(R.id.btnBrowser).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = requireContext().getSystemService(RoleManager::class.java)
                if (!roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                    val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                    browserRoleLauncher.launch(intent)
                }
            } else {
                requireContext().getSharedPreferences("crocodile_settings", 0)
                    .edit().putBoolean("browser_setting_visited", true).apply()
                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
        }

        updateNextButton()
    }

    override fun onResume() {
        super.onResume()
        updateNextButton()
        updateDotStates()
    }

    // ── 권한 확인 ──────────────────────────────────────────────
    private fun isOverlayGranted(): Boolean =
        Settings.canDrawOverlays(requireContext())

    private fun isAccessibilityGranted(): Boolean {
        val enabledServices = Settings.Secure.getString(
            requireContext().contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.contains(requireContext().packageName, ignoreCase = true)
    }

    private fun isBrowserGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = requireContext().getSystemService(RoleManager::class.java)
            roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
        } else {
            requireContext().getSharedPreferences("crocodile_settings", 0)
                .getBoolean("browser_setting_visited", false)
        }
    }

    // ── 다음 버튼 활성/비활성 ──────────────────────────────────
    private fun updateNextButton() {
        val allGranted = isOverlayGranted() && isAccessibilityGranted()
        activity?.findViewById<MaterialButton>(R.id.btnNext)?.apply {
            isEnabled = allGranted
            alpha = if (allGranted) 1f else 0.4f
        }
    }

    // ── 타임라인 dot 상태 업데이트 ────────────────────────────
    private fun updateDotStates() {
        val view = view ?: return

        updateItemState(
            view,
            dotId     = R.id.dotOverlay,
            labelId   = R.id.labelOverlay,
            btnId     = R.id.btnOverlay,
            isGranted = isOverlayGranted()
        )
        updateItemState(
            view,
            dotId     = R.id.dotAccessibility,
            labelId   = R.id.labelAccessibility,
            btnId     = R.id.btnAccessibility,
            isGranted = isAccessibilityGranted()
        )
        updateItemState(
            view,
            dotId     = R.id.dotBrowser,
            labelId   = R.id.labelBrowser,
            btnId     = R.id.btnBrowser,
            isGranted = isBrowserGranted()
        )
    }

    private fun updateItemState(
        view: View,
        dotId: Int,
        labelId: Int,
        btnId: Int,
        isGranted: Boolean
    ) {
        val dot   = view.findViewById<View>(dotId)
        val label = view.findViewById<TextView>(labelId)
        val btn   = view.findViewById<TextView>(btnId)

        if (isGranted) {
            dot.background  = resources.getDrawable(R.drawable.bg_tl_dot_active, null)
            label.alpha     = 1f
            btn.text        = "완료 ✓"
            btn.setTextColor(resources.getColor(android.R.color.white, null))
            btn.background  = resources.getDrawable(R.drawable.bg_pill_done, null)
            btn.isClickable = false
        } else {
            dot.background  = resources.getDrawable(R.drawable.bg_tl_dot_dim, null)
            label.alpha     = 1f
            btn.text        = "설정하기"
            btn.setTextColor(resources.getColor(android.R.color.white, null))
            btn.background  = resources.getDrawable(R.drawable.bg_pill_outline, null)
            btn.isClickable = true
        }
    }
}