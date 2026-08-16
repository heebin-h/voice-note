package com.voicenote.data.repository

import com.voicenote.data.db.MemoDao
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.model.*
import com.voicenote.domain.reminder.ReminderScheduler
import com.voicenote.domain.textproc.MemoFormatter
import com.voicenote.domain.textproc.TextProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** SSOT. 저장→후처리→리마인더 오케스트레이션 (스펙 §3, §7). */
class MemoRepositoryImpl @Inject constructor(
    private val dao: MemoDao,
    private val textProcessor: TextProcessor,
    private val memoFormatter: MemoFormatter,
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
            val cfg = settings.snapshot()
            val formatted = memoFormatter.format(originalText)
            val r = textProcessor.process(formatted)
            val now = System.currentTimeMillis()
            val needsReview = (confidence ?: 1f) < cfg.lowConfidenceThreshold ||
                              formatted.trim().length < cfg.reviewMinLength
            val entity = MemoEntity(
                createdAt = now, updatedAt = now, originalText = formatted,
                summaryText = r.summary, category = r.category,
                keywords = r.keywords, todos = r.todos,
                sttConfidence = confidence, needsReview = needsReview, source = "stt",
            )
            val id = dao.insert(entity)

            if (cfg.autoScheduleReminders) {
                val scheduled = r.todos.map { t ->
                    if (t.dueAt != null) t.copy(reminderId = reminder.schedule(t, id)) else t
                }
                if (scheduled != r.todos) dao.update(entity.copy(id = id, todos = scheduled))
            }
            id
        }

    /**
     * 편집 저장: 본문(originalText) 재처리.
     * 사용자가 본문만 편집한 경우 TODO의 dueAt은 그대로 보존 → 리마인더 재예약은 *불필요*하므로
     * 본문 변경 여부와 dueAt 변경 여부를 따로 본다.
     */
    override suspend fun updateMemo(memo: Memo) = withContext(Dispatchers.Default) {
        val cfg = settings.snapshot()
        val before = dao.getById(memo.id)?.toDomain()
        val formatted = memoFormatter.format(memo.originalText)
        val r = textProcessor.process(formatted)

        // dueAt 또는 자동예약 토글이 바뀌었을 때만 reschedule.
        val dueAtsChanged = before?.todos?.map { it.dueAt } != memo.todos.map { it.dueAt }
        val updatedTodos: List<TodoItem> = if (cfg.autoScheduleReminders && dueAtsChanged) {
            memo.todos.forEach { it.reminderId?.let(reminder::cancel) }
            memo.todos.map { t ->
                if (t.dueAt != null) t.copy(reminderId = reminder.schedule(t, memo.id))
                else t.copy(reminderId = null)
            }
        } else memo.todos      // dueAt 동일 → 기존 reminderId 유지(예약 그대로)

        val updated = memo.copy(
            originalText = formatted,
            updatedAt = System.currentTimeMillis(),
            summary = r.summary, category = r.category, keywords = r.keywords,
            todos = updatedTodos,
        )
        dao.update(updated.toEntity(source = "manual"))
    }

    override suspend fun deleteMemo(memo: Memo) = withContext(Dispatchers.Default) {
        memo.todos.forEach { it.reminderId?.let(reminder::cancel) }
        dao.delete(memo.toEntity())
    }

    override suspend fun deleteMemoById(id: Long) = withContext(Dispatchers.Default) {
        val entity = dao.getById(id) ?: return@withContext
        entity.todos.forEach { it.reminderId?.let(reminder::cancel) }
        dao.deleteById(id)
    }

    override suspend fun toggleTodoDone(memoId: Long, todoIndex: Int) =
        withContext(Dispatchers.Default) {
            val entity = dao.getById(memoId) ?: return@withContext
            if (todoIndex !in entity.todos.indices) return@withContext
            val cur = entity.todos[todoIndex]
            val newDone = !cur.done
            val newTodo = if (newDone) {
                cur.reminderId?.let(reminder::cancel)
                cur.copy(done = true, reminderId = null)
            } else {
                cur.copy(done = false)
            }
            val newTodos = entity.todos.toMutableList().apply { this[todoIndex] = newTodo }
            dao.update(entity.copy(todos = newTodos, updatedAt = System.currentTimeMillis()))
        }

    override suspend fun completeTodoByReminderId(memoId: Long, reminderId: Int) =
        withContext(Dispatchers.Default) {
            val entity = dao.getById(memoId) ?: return@withContext
            val idx = entity.todos.indexOfFirst { it.reminderId == reminderId }
            if (idx < 0) return@withContext
            // 안전: 알림 취소(이미 발화됐어도 idempotent)
            reminder.cancel(reminderId)
            val newTodos = entity.todos.toMutableList().apply {
                this[idx] = this[idx].copy(done = true, reminderId = null)
            }
            dao.update(entity.copy(todos = newTodos, updatedAt = System.currentTimeMillis()))
        }

    override suspend fun snoozeTodoByReminderId(memoId: Long, reminderId: Int, durationMs: Long) =
        withContext(Dispatchers.Default) {
            val entity = dao.getById(memoId) ?: return@withContext
            val idx = entity.todos.indexOfFirst { it.reminderId == reminderId }
            if (idx < 0) return@withContext
            reminder.cancel(reminderId)
            val newDue = System.currentTimeMillis() + durationMs
            val newId = reminder.schedule(entity.todos[idx].copy(dueAt = newDue, reminderId = null), memoId)
            val newTodos = entity.todos.toMutableList().apply {
                this[idx] = this[idx].copy(dueAt = newDue, reminderId = newId)
            }
            dao.update(entity.copy(todos = newTodos, updatedAt = System.currentTimeMillis()))
        }

    override suspend fun updateTodoDueAt(memoId: Long, todoIndex: Int, dueAt: Long?) =
        withContext(Dispatchers.Default) {
            val entity = dao.getById(memoId) ?: return@withContext
            if (todoIndex !in entity.todos.indices) return@withContext
            val cur = entity.todos[todoIndex]
            // 이전 알림 취소(있을 때)
            cur.reminderId?.let(reminder::cancel)
            val cfg = settings.snapshot()
            val newReminderId =
                if (dueAt != null && dueAt > System.currentTimeMillis() && cfg.autoScheduleReminders) {
                    reminder.schedule(cur.copy(dueAt = dueAt, reminderId = null), memoId)
                } else null
            val updated = cur.copy(dueAt = dueAt, reminderId = newReminderId)
            val newTodos = entity.todos.toMutableList().apply { this[todoIndex] = updated }
            dao.update(entity.copy(todos = newTodos, updatedAt = System.currentTimeMillis()))
        }

    override suspend fun setPinned(memoId: Long, pinned: Boolean) =
        withContext(Dispatchers.Default) {
            dao.setPinned(memoId, pinned, System.currentTimeMillis())
        }

    /**
     * Undo용 복원: 도메인 모델 그대로 재삽입. autoGenerate=true라 새 id 부여.
     * 리마인더는 *미래* dueAt에 한해 재예약(과거 시각은 무시).
     * 복원은 사용자 액션이므로 source="manual" 고정.
     */
    override suspend fun restoreMemo(memo: Memo): Long = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        val entity = memo.copy(id = 0).toEntity(source = "manual")
        val newId = dao.insert(entity)
        val cfg = settings.snapshot()
        if (cfg.autoScheduleReminders) {
            val rescheduled = memo.todos.map { t ->
                if (t.dueAt != null && t.dueAt > now)
                    t.copy(reminderId = reminder.schedule(t, newId))
                else t.copy(reminderId = null)
            }
            if (rescheduled != memo.todos) {
                val cur = dao.getById(newId) ?: return@withContext newId
                dao.update(cur.copy(todos = rescheduled))
            }
        }
        newId
    }
}
