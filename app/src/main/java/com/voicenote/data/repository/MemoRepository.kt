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

    /** 편집 저장: 본문(originalText) 변경 시 파생필드(요약/카테고리/키워드) 재계산. */
    suspend fun updateMemo(memo: Memo)

    suspend fun deleteMemo(memo: Memo)
    suspend fun deleteMemoById(id: Long)

    /** TODO 체크 상태 단건 토글. 리마인더 갱신은 dueAt 변경이 없으므로 생략. */
    suspend fun toggleTodoDone(memoId: Long, todoIndex: Int)

    /** TODO의 마감 시각 변경/제거. 이전 알림 취소 + (dueAt!=null && 자동예약 ON) 시 신규 예약. */
    suspend fun updateTodoDueAt(memoId: Long, todoIndex: Int, dueAt: Long?)

    /** 알림 액션 "완료": 해당 TODO를 done=true로 표시 + reminderId 제거. */
    suspend fun completeTodoByReminderId(memoId: Long, reminderId: Int)

    /** 알림 액션 "미루기": dueAt를 now+durationMs로 갱신 + 신규 reminderId 발급. */
    suspend fun snoozeTodoByReminderId(memoId: Long, reminderId: Int, durationMs: Long)

    /** 핀(상단 고정) 토글. */
    suspend fun setPinned(memoId: Long, pinned: Boolean)

    /** Undo용: 도메인 모델을 그대로 다시 삽입(새 id 부여). 리마인더는 미래 dueAt에 한해 재예약. */
    suspend fun restoreMemo(memo: Memo): Long
}
