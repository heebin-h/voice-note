package com.voicenote.domain.reminder

import android.app.AlarmManager
import android.content.Context
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.model.TodoItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 리마인더 스케줄러 [골격 → M3 구현].
 * 티어 전략(구현가이드 §4.2, 검증됨):
 *   기본 = 부정확 알람 setWindow(권한 불필요, Android 12+ 최소 10분 윈도우)
 *   옵트인 = 정확 알람 setExactAndAllowWhileIdle (canScheduleExactAlarms() 확인 후)
 * schedule는 reminderId를 생성/반환하고, 호출측이 이를 TodoItem.reminderId에 저장한다.
 */
@Singleton
class AlarmReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) : ReminderScheduler {

    private val am get() = context.getSystemService(AlarmManager::class.java)

    override fun schedule(todo: TodoItem, memoId: Long): Int {
        val due = todo.dueAt ?: return INVALID_ID
        // 기존 reminderId가 있으면 재사용(중복 예약 방지), 없으면 신규 발급
        val reminderId = todo.reminderId ?: nextId()
        // val pi = buildPendingIntent(reminderId, memoId)   // ReminderReceiver + deeplink (M3)
        // TODO(M3): canScheduleExactAlarms() 분기 → setExactAndAllowWhileIdle / setWindow(…, 10분)
        // - exact 옵트인 & (SDK<31 || am.canScheduleExactAlarms()) → setExactAndAllowWhileIdle(RTC_WAKEUP, due, pi)
        // - else → setWindow(RTC_WAKEUP, due, 10*60_000L, pi)
        return reminderId
    }

    override fun cancel(reminderId: Int) {
        if (reminderId == INVALID_ID) return
        // TODO(M3): am.cancel(buildPendingIntent(reminderId, …))
    }

    private fun nextId(): Int = counter.incrementAndGet()

    companion object {
        const val INVALID_ID = -1
        // 프로세스 내 단조 증가. 영속 유니크 ID가 필요하면 DataStore에 마지막 값 저장(M3).
        private val counter = AtomicInteger(1000)
    }
}
