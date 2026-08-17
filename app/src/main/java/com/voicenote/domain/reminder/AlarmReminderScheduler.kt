package com.voicenote.domain.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.model.TodoItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AlarmManager 기반 리마인더 스케줄러 (스펙 §7 / 구현가이드 §4.2).
 *
 * 티어 전략(검증됨):
 *   기본 = 부정확 알람 setWindow(권한 불필요, Android 12+ 10분 윈도우)
 *   옵트인 = 정확 알람 setExactAndAllowWhileIdle (canScheduleExactAlarms() 확인 필수)
 *
 * 반환된 reminderId는 호출측(Repository)이 TodoItem.reminderId에 저장 →
 * 이후 cancel(reminderId)로 같은 PendingIntent를 매칭해 해제.
 *
 * 주의:
 *  - schedule()은 non-suspend(인터페이스 계약). DataStore 스냅샷은 runBlocking으로
 *    Repository의 Dispatchers.Default 호출 스코프 안에서만 블록(메인 스레드 안 막음).
 *  - PendingIntent는 reminderId를 requestCode로 — 같은 reminderId면 동일 PI로 매칭.
 *  - data URI에 reminderId를 박아 filterEquals 충돌 회피.
 */
@Singleton
class AlarmReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) : ReminderScheduler {

    private val am: AlarmManager? get() = context.getSystemService(AlarmManager::class.java)

    override fun schedule(todo: TodoItem, memoId: Long): Int {
        val due = todo.dueAt ?: return INVALID_ID
        if (due <= System.currentTimeMillis()) return INVALID_ID    // 과거는 무시
        val reminderId = todo.reminderId ?: nextId()
        val mgr = am ?: return INVALID_ID

        val cfg = runBlocking { settings.snapshot() }
        val canExact = (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) || mgr.canScheduleExactAlarms()
        val useExact = cfg.exactRemindersEnabled && canExact

        val pi = buildPendingIntent(reminderId, memoId, todo.text)
        try {
            if (useExact) {
                mgr.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
            } else {
                mgr.setWindow(AlarmManager.RTC_WAKEUP, due, WINDOW_MS, pi)
            }
        } catch (se: SecurityException) {
            mgr.setWindow(AlarmManager.RTC_WAKEUP, due, WINDOW_MS, pi)
        }
        return reminderId
    }

    override fun cancel(reminderId: Int) {
        if (reminderId == INVALID_ID) return
        val mgr = am ?: return
        val pi = buildPendingIntent(reminderId, -1L, "")
        mgr.cancel(pi)
        pi.cancel()
    }

    private fun buildPendingIntent(reminderId: Int, memoId: Long, title: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            data = "voicenote://reminder/$reminderId".toUri()
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_MEMO_ID, memoId)
            putExtra(EXTRA_TITLE, title)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    // 영속 단조 증가 ID(프로세스 재시작에도 이어짐) → 기존 reminderId와 충돌 방지.
    // schedule()이 non-suspend라 기존 snapshot()과 동일하게 runBlocking 사용(항상 비-main 호출 계약).
    private fun nextId(): Int = runBlocking { settings.nextReminderId() }

    companion object {
        const val INVALID_ID = -1
        const val WINDOW_MS = 10 * 60 * 1000L
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_MEMO_ID = "memo_id"
        const val EXTRA_TITLE = "title"
    }
}
