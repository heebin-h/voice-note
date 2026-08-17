package com.voicenote

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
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
        createRecordingChannel()
    }

    private fun createRecordingChannel() {
        val channel = NotificationChannel(
            CHANNEL_RECORDING,
            "녹음",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "음성 녹음 중 상태 알림"
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun createReminderChannel() {
        // NotificationChannel은 API 26+ 필수, minSdk=26이라 무조건 생성(버전 분기 불필요).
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
        const val CHANNEL_RECORDING = "recording"
    }
}
