package com.voicenote.ui.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * UI 표시용 상대 시간 포맷터.
 *
 * 규칙:
 *  - 1분 미만: "방금"
 *  - 1시간 미만: "N분 전"
 *  - 같은 날: "오늘 HH:mm"
 *  - 어제(자정~): "어제 HH:mm"
 *  - 같은 해: "M월 D일"
 *  - 그 외: "yyyy.M.d"
 *
 * 알람/마감 등 미래 시각은 동일 헬퍼로 처리하되 "분 후/시간 후" 형식 보강 가능 — 별도 함수.
 */
// SimpleDateFormat은 thread-safe하지 않으므로 ThreadLocal로 스레드별 인스턴스 분리.
// (현재 호출은 주로 메인 스레드지만, 동시 호출 시 출력 손상/예외 방지)
private val SAME_DAY_FMT = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.KOREAN) }
private val SAME_YEAR_FMT = ThreadLocal.withInitial { SimpleDateFormat("M월 d일", Locale.KOREAN) }
private val FALLBACK_FMT = ThreadLocal.withInitial { SimpleDateFormat("yyyy.M.d", Locale.KOREAN) }
private val DUE_TIME_FMT = ThreadLocal.withInitial { SimpleDateFormat("M/d HH:mm", Locale.KOREAN) }

fun relativeTime(epochMs: Long, now: Long = System.currentTimeMillis()): String {
    val diffMs = now - epochMs
    if (diffMs in 0 until TimeUnit.MINUTES.toMillis(1)) return "방금"
    if (diffMs in 0 until TimeUnit.HOURS.toMillis(1)) {
        val mins = TimeUnit.MILLISECONDS.toMinutes(diffMs)
        return "${mins}분 전"
    }
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    val todayStart = cal.timeInMillis
    val yesterdayStart = todayStart - TimeUnit.DAYS.toMillis(1)

    return when {
        epochMs >= todayStart -> "오늘 ${SAME_DAY_FMT.get().format(Date(epochMs))}"
        epochMs >= yesterdayStart -> "어제 ${SAME_DAY_FMT.get().format(Date(epochMs))}"
        sameYear(epochMs, now) -> SAME_YEAR_FMT.get().format(Date(epochMs))
        else -> FALLBACK_FMT.get().format(Date(epochMs))
    }
}

/** TODO 마감 등 미래 시각 표시. "오늘 HH:mm" / "내일 HH:mm" / "M/d HH:mm" */
fun dueTime(epochMs: Long, now: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    val todayStart = cal.timeInMillis
    val tomorrowStart = todayStart + TimeUnit.DAYS.toMillis(1)
    val dayAfterTomorrow = tomorrowStart + TimeUnit.DAYS.toMillis(1)

    return when {
        epochMs in todayStart until tomorrowStart -> "오늘 ${SAME_DAY_FMT.get().format(Date(epochMs))}"
        epochMs in tomorrowStart until dayAfterTomorrow -> "내일 ${SAME_DAY_FMT.get().format(Date(epochMs))}"
        else -> DUE_TIME_FMT.get().format(Date(epochMs))
    }
}

private fun sameYear(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)
}
