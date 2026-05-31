package com.voicenote.data.repository

import com.voicenote.data.db.MemoDao
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.model.*
import com.voicenote.domain.reminder.ReminderScheduler
import com.voicenote.domain.textproc.TextProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** SSOT [DRAFT]. 저장→후처리→리마인더 오케스트레이션 (스펙 §3, §7). */
class MemoRepositoryImpl @Inject constructor(
    private val dao: MemoDao,
    private val textProcessor: TextProcessor,
    private val reminder: ReminderScheduler,
    private val settings: SettingsRepository,
) : MemoRepository {

    override fun observeAll(): Flow<List<Memo>> = dao.observeAll().map { it.map(MemoEntity::toDomain) }
    override fun observeById(id: Long): Flow<Memo?> = dao.observeById(id).map { it?.toDomain() }
    override fun observeByCategory(category: String) =
        dao.observeByCategory(category).map { it.map(MemoEntity::toDomain) }
    override fun search(query: String) = dao.search(query).map { it.map(MemoEntity::toDomain) }

    override suspend fun addFromStt(originalText: String, confidence: Float?): Long =
        withContext(Dispatchers.Default) {
            val cfg = settings.snapshot()                       // 비동기 DataStore → 스냅샷 read
            val r = textProcessor.process(originalText)
            val now = System.currentTimeMillis()
            val needsReview = (confidence ?: 1f) < cfg.lowConfidenceThreshold ||
                              originalText.trim().length < cfg.reviewMinLength
            val entity = MemoEntity(
                createdAt = now, updatedAt = now, originalText = originalText,
                summaryText = r.summary, category = r.category,
                keywords = r.keywords, todos = r.todos,
                sttConfidence = confidence, needsReview = needsReview, source = "stt",
            )
            val id = dao.insert(entity)                          // suspend, autoGenerate id 반환

            if (cfg.autoScheduleReminders) {
                // schedule가 돌려준 reminderId를 todos에 저장해야 이후 cancel 가능(생명주기 버그 수정)
                val scheduled = r.todos.map { t ->
                    if (t.dueAt != null) t.copy(reminderId = reminder.schedule(t, id)) else t
                }
                if (scheduled != r.todos) dao.update(entity.copy(id = id, todos = scheduled))
            }
            id
        }

    /** 편집 저장: originalText에서 파생필드(요약/카테고리/키워드)는 갱신하되,
     *  TODO는 사용자가 상세화면에서 편집했을 수 있으므로 [재추출하지 않고 보존]한다.
     *  (흐름검사: 재추출 시 사용자 편집 덮어쓰기 버그) */
    override suspend fun updateMemo(memo: Memo) = withContext(Dispatchers.Default) {
        memo.todos.forEach { it.reminderId?.let(reminder::cancel) }   // 이전 알림 취소
        val r = textProcessor.process(memo.originalText)             // 파생필드만 재계산
        val cfg = settings.snapshot()
        val rescheduled = if (cfg.autoScheduleReminders) {
            memo.todos.map { t ->
                if (t.dueAt != null) t.copy(reminderId = reminder.schedule(t, memo.id))
                else t.copy(reminderId = null)
            }
        } else memo.todos
        val updated = memo.copy(
            updatedAt = System.currentTimeMillis(),
            summary = r.summary, category = r.category, keywords = r.keywords,
            todos = rescheduled,
        )
        dao.update(updated.toEntity(source = "manual"))
    }

    override suspend fun deleteMemo(memo: Memo) = withContext(Dispatchers.Default) {
        memo.todos.forEach { it.reminderId?.let(reminder::cancel) }
        dao.delete(memo.toEntity())
    }
}
