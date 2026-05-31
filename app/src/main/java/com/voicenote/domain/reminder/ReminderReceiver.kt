package com.voicenote.domain.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 알림 발생 시점: "reminders" 채널로 알림 표시 + 완료/미루기 액션 (스펙 §7).
 *
 * M3 구현 전까지는 안전 no-op. (이전 버전의 TODO()는 런타임 NotImplementedError를
 * 던져 알람이 트리거되는 즉시 앱이 강제 종료됨 → 흐름검사 회귀 케이스로 발견)
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // TODO(M3): NotificationManager.notify(...) — 탭 시 상세 딥링크
        //   intent extras: reminderId(Int), memoId(Long)
        //   채널 "reminders"는 VoiceNoteApp.onCreate에서 생성.
    }
}
