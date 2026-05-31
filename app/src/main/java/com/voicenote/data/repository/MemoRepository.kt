package com.voicenote.data.repository

import com.voicenote.data.model.Memo
import kotlinx.coroutines.flow.Flow

/** 단일 진실 공급원(SSOT). 스펙 §3, §7. */
interface MemoRepository {
    fun observeAll(): Flow<List<Memo>>
    fun observeById(id: Long): Flow<Memo?>
    fun observeByCategory(category: String): Flow<List<Memo>>
    fun search(query: String): Flow<List<Memo>>

    /** STT 원문 저장 → 후처리(요약/TODO/카테고리/키워드) → 리마인더 예약까지 오케스트레이션. */
    suspend fun addFromStt(originalText: String, confidence: Float?): Long
    suspend fun updateMemo(memo: Memo)     // 편집 후 재처리 트리거
    suspend fun deleteMemo(memo: Memo)
}
