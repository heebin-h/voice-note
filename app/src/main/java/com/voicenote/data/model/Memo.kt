package com.voicenote.data.model

/** 도메인 모델 (스펙 §17-A). UI/로직은 Entity 대신 이걸 사용. */
data class Memo(
    val id: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val originalText: String,
    val summary: String?,
    val category: String?,
    val keywords: List<String>,
    val todos: List<TodoItem>,
    val needsReview: Boolean,
    val pinned: Boolean = false,        // v2: 핀 고정
)

fun MemoEntity.toDomain(): Memo = Memo(
    id = id,
    createdAt = createdAt,
    updatedAt = updatedAt,
    originalText = originalText,
    summary = summaryText,
    category = category,
    keywords = keywords,
    todos = todos,
    needsReview = needsReview,
    pinned = pinned,
)

fun Memo.toEntity(source: String = "stt", sttConfidence: Float? = null): MemoEntity = MemoEntity(
    id = id, createdAt = createdAt, updatedAt = updatedAt, originalText = originalText,
    summaryText = summary, category = category, keywords = keywords, todos = todos,
    sttConfidence = sttConfidence, needsReview = needsReview, source = source, pinned = pinned,
)
