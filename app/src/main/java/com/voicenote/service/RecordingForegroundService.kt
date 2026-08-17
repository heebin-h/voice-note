package com.voicenote.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.voicenote.VoiceNoteApp
import dagger.hilt.android.AndroidEntryPoint

/** 마이크 사용 중 포그라운드 서비스 (스펙 §12). RecorderViewModel이 시작/종료 관리. */
@AndroidEntryPoint
class RecordingForegroundService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_START -> {
                startForeground(NOTIF_ID, buildNotification())
                START_STICKY
            }
            else -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                START_NOT_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, RecordingForegroundService::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
        )
        return NotificationCompat.Builder(this, VoiceNoteApp.CHANNEL_RECORDING)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("녹음 중")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "중지", stopPi)
            .build()
    }

    companion object {
        const val ACTION_START = "com.voicenote.action.RECORDING_START"
        const val NOTIF_ID = 1001
    }
}
