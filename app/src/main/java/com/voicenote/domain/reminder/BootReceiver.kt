package com.voicenote.domain.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 재부팅 후 미래 알림 재예약 (스펙 §7). AlarmManager는 부팅 시 소실됨. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // TODO: DB의 미래 dueAt TODO 조회 → ReminderScheduler.schedule 재등록
        }
    }
}
