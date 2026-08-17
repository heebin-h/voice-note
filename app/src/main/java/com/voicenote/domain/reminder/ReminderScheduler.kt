package com.voicenote.domain.reminder

import com.voicenote.data.model.TodoItem

/** 스펙 §7. dueAt 기준 알림 예약/취소.
 *  schedule는 부여한 reminderId를 반환 → 호출측(Repository)이 TodoItem에 저장해야
 *  이후 cancel이 가능하다(생명주기 버그 방지, 흐름검사에서 발견). */
interface ReminderScheduler {
    /** @return 이 알림의 reminderId(이후 cancel에 사용). dueAt이 없으면 호출하지 말 것. */
    fun schedule(todo: TodoItem, memoId: Long): Int
    fun cancel(reminderId: Int)
}
