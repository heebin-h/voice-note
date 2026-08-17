package com.voicenote.domain.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.voicenote.data.repository.MemoRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 알림 액션(완료/미루기) 수신기 (스펙 §7).
 *
 *  - ACTION_COMPLETE: 해당 TODO를 done=true로 표시 + 알림 dismiss
 *  - ACTION_SNOOZE:   dueAt을 now+30분으로 갱신 + 알림 dismiss + 신규 예약
 *
 *  Intent extras:
 *    EXTRA_REMINDER_ID(Int), EXTRA_MEMO_ID(Long)
 *
 *  goAsync() + IO 스코프로 DB 갱신 진행. finish()로 종료.
 */
@AndroidEntryPoint
class ReminderActionReceiver : BroadcastReceiver() {

    @Inject lateinit var repo: MemoRepository

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_COMPLETE && action != ACTION_SNOOZE) return

        val reminderId = intent.getIntExtra(AlarmReminderScheduler.EXTRA_REMINDER_ID, -1)
        val memoId = intent.getLongExtra(AlarmReminderScheduler.EXTRA_MEMO_ID, -1L)
        if (reminderId < 0 || memoId < 0) return

        // 알림은 즉시 dismiss (사용자 응답 끝났음)
        NotificationManagerCompat.from(context).cancel(reminderId)

        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                when (action) {
                    ACTION_COMPLETE -> repo.completeTodoByReminderId(memoId, reminderId)
                    ACTION_SNOOZE -> repo.snoozeTodoByReminderId(memoId, reminderId, SNOOZE_MS)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_COMPLETE = "com.voicenote.action.REMINDER_COMPLETE"
        const val ACTION_SNOOZE = "com.voicenote.action.REMINDER_SNOOZE"
        const val SNOOZE_MS = 30L * 60L * 1000L
    }
}
