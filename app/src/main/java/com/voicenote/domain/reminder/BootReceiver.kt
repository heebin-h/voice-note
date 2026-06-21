package com.voicenote.domain.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.voicenote.data.repository.MemoRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 재부팅 후 미래 알림 재예약 (스펙 §7). AlarmManager는 부팅 시 모든 예약 소실.
 *
 * goAsync()로 onReceive 시간 제약(~10초)을 임시 해제하고, IO 스코프에서 DB fetch +
 * reschedule을 수행한 뒤 finish()로 종료.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var repo: MemoRepository
    @Inject lateinit var scheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val now = System.currentTimeMillis()
                val memos = repo.observeAll().first()
                memos.forEach { memo ->
                    memo.todos.forEach { todo ->
                        val due = todo.dueAt ?: return@forEach
                        if (due > now) scheduler.schedule(todo, memo.id)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
