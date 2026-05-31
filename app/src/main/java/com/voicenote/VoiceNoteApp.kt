package com.voicenote

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import dagger.hilt.android.HiltAndroidApp

/**
 * Hilt 진입점. 알림 채널 생성 등 앱 초기화는 onCreate에서.
 * NotificationChannel은 API 26+에서만 필요(minSdk=26이라 무조건 생성).
 */
@HiltAndroidApp
class VoiceNoteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        createReminderChannel()
    }

    private fun createReminderChannel() {
        // minSdk=26이라 Build.VERSION 분기 불필요하지만, 방어적으로 한 줄 둠.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_REMINDERS,
            "리마인더",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "할 일 마감/약속 시각에 알림"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_REMINDERS = "reminders"
    }
}
