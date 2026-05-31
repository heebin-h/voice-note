package com.voicenote.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint

/** 백그라운드 녹음 (스펙 §12). foregroundServiceType=microphone + 지속 알림. */
@AndroidEntryPoint
class RecordingForegroundService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // TODO: startForeground(notification) + SttEngine 연속 인식 루프
        return START_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
