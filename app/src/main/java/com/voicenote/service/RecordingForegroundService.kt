package com.voicenote.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint

/** 백그라운드 녹음 (스펙 §12). foregroundServiceType=microphone + 지속 알림. */
@AndroidEntryPoint
class RecordingForegroundService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // ponytail: 미구현. startForeground() 없이 START_STICKY 반환하면 Android 8+ crash.
        // 구현 전까지 즉시 종료 — startForegroundService()로 호출돼도 안전.
        stopSelf()
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
