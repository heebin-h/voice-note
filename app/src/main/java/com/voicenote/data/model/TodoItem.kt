package com.voicenote.data.model

import kotlinx.serialization.Serializable

/** TODO 항목. dueAt 존재 시 리마인더 예약 (스펙 §4.1, §7). */
@Serializable
data class TodoItem(
    val text: String,
    val done: Boolean = false,
    val dueAt: Long? = null,        // epoch millis, 리마인더 예약 시각
    val reminderId: Int? = null     // 알림 식별자(취소/갱신용)
)
