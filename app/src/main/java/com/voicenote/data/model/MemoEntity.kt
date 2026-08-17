package com.voicenote.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Room 영속 모델 (스펙 §4.1). 리스트는 JSON 컬럼으로 저장(§4.2). */
@Entity(tableName = "memos")
data class MemoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val originalText: String,
    val summaryText: String? = null,
    val category: String? = null,
    @ColumnInfo(name = "keywords_json") val keywords: List<String> = emptyList(),
    @ColumnInfo(name = "todos_json") val todos: List<TodoItem> = emptyList(),
    val sttConfidence: Float? = null,
    val needsReview: Boolean = false,
    val source: String = "stt",     // stt | manual
    val pinned: Boolean = false,    // v2: 핀(상단 고정)
)
