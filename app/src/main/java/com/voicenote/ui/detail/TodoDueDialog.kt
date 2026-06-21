package com.voicenote.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.TimeZone

/**
 * TODO 마감 편집 다이얼로그.
 *
 * 2단계: DatePicker → TimePicker. 확정 시 onConfirm(epochMs).
 * [initialDueAt] 없으면 "내일 09:00"을 기본값으로.
 * [onClear]가 non-null이면 Time 단계에서 "제거" 버튼 노출 — 기존 dueAt이 있을 때만 호출자가 넘김.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoDueDialog(
    initialDueAt: Long?,
    onConfirm: (Long) -> Unit,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val defaultMs = initialDueAt ?: defaultTomorrow9am()
    val utcInitialDate = remember(defaultMs) { toUtcStartOfDay(defaultMs) }
    val initialCal = remember(defaultMs) {
        Calendar.getInstance().apply { timeInMillis = defaultMs }
    }

    var pickedDateMs by remember { mutableStateOf<Long?>(null) }
    var step by remember { mutableStateOf(Step.Date) }

    when (step) {
        Step.Date -> {
            val state = rememberDatePickerState(initialSelectedDateMillis = utcInitialDate)
            DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(onClick = {
                        pickedDateMs = state.selectedDateMillis ?: utcInitialDate
                        step = Step.Time
                    }) { Text("다음") }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("취소") }
                },
            ) {
                DatePicker(
                    state = state,
                    title = {
                        Text(
                            "마감 날짜",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                        )
                    },
                )
            }
        }
        Step.Time -> {
            val timeState = rememberTimePickerState(
                initialHour = initialCal.get(Calendar.HOUR_OF_DAY),
                initialMinute = initialCal.get(Calendar.MINUTE),
                is24Hour = true,
            )
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("마감 시각") },
                text = { TimePicker(state = timeState) },
                confirmButton = {
                    TextButton(onClick = {
                        val datePart = pickedDateMs ?: utcInitialDate
                        onConfirm(combineDateAndTime(datePart, timeState.hour, timeState.minute))
                    }) { Text("확인") }
                },
                dismissButton = {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onClear != null) {
                            TextButton(
                                onClick = { onClear(); onDismiss() },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) { Text("제거") }
                        }
                        TextButton(onClick = onDismiss) { Text("취소") }
                    }
                },
            )
        }
    }
}

private enum class Step { Date, Time }

private fun defaultTomorrow9am(): Long {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, 1)
    cal.set(Calendar.HOUR_OF_DAY, 9)
    cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

/** Material3 DatePicker는 UTC 자정 기준 millis. 로컬 millis → UTC 자정 millis. */
private fun toUtcStartOfDay(localMs: Long): Long {
    val cal = Calendar.getInstance().apply { timeInMillis = localMs }
    val y = cal.get(Calendar.YEAR); val m = cal.get(Calendar.MONTH); val d = cal.get(Calendar.DAY_OF_MONTH)
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    utc.clear(); utc.set(y, m, d)
    return utc.timeInMillis
}

private fun combineDateAndTime(utcDateMs: Long, hour: Int, minute: Int): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcDateMs }
    val y = utcCal.get(Calendar.YEAR); val m = utcCal.get(Calendar.MONTH); val d = utcCal.get(Calendar.DAY_OF_MONTH)
    val localCal = Calendar.getInstance()
    localCal.set(y, m, d, hour, minute)
    localCal.set(Calendar.SECOND, 0); localCal.set(Calendar.MILLISECOND, 0)
    return localCal.timeInMillis
}
