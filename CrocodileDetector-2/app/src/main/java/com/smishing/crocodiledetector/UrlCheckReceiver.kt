package com.smishing.crocodiledetector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.NotificationManager
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf

class UrlCheckReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_CHECK_URL   = "com.smishing.crocodiledetector.ACTION_CHECK_URL"
        const val ACTION_DISMISS_URL = "com.smishing.crocodiledetector.ACTION_DISMISS_URL"
        const val KEY_URL            = "url"
        const val KEY_NOTIF_ID       = "notif_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val url     = intent.getStringExtra(KEY_URL)     ?: return
        val notifId = intent.getIntExtra(KEY_NOTIF_ID, 0)

        // 의심 알림 제거
        context.getSystemService(NotificationManager::class.java)
            .cancel(notifId)

        when (intent.action) {
            ACTION_CHECK_URL -> {
                // WorkManager에 URL 검사 위임
                val request = OneTimeWorkRequestBuilder<UrlCheckWorker>()
                    .setInputData(workDataOf(UrlCheckWorker.KEY_URL to url))
                    .build()
                WorkManager.getInstance(context).enqueue(request)
            }
            ACTION_DISMISS_URL -> {
                // 무시 → 알림만 제거하고 끝 (위에서 이미 처리)
            }
        }
    }
}