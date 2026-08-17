package com.voicenote.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.repository.MemoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 상세 화면 VM. 본문 편집/저장, TODO 토글, 핀, 삭제까지 담당.
 *
 * - DB 상태(repo.observeById)와 편집 상태(_editing/_editDraft)를 combine
 * - 편집 시작 시 현재 본문을 _editDraft에 복사 → TextField가 자유롭게 수정
 * - 저장 시 repo.updateMemo → 포맷터 + 파생필드 재계산 + DB 반영
 * - 저장/삭제 실패는 1회성 이벤트(SharedFlow)로 UI에 전달 → 스낵바
 */
@HiltViewModel
class DetailViewModel @Inject constructor(
    private val repo: MemoRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val memoId: Long = savedStateHandle.get<Long>("memoId") ?: -1L

    private val _editing = MutableStateFlow(false)
    private val _editDraft = MutableStateFlow<String?>(null)
    private val _saving = MutableStateFlow(false)
    private val _deleted = MutableStateFlow(false)

    private val _events = MutableSharedFlow<DetailEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<DetailEvent> = _events.asSharedFlow()

    val state: StateFlow<DetailUiState> = combine(
        repo.observeById(memoId),
        _editing,
        _editDraft,
        _saving,
        _deleted,
    ) { memo, editing, draft, saving, deleted ->
        DetailUiState(
            memo = memo,
            isEditing = editing,
            editDraft = draft ?: memo?.originalText.orEmpty(),
            isSaving = saving,
            deleted = deleted,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DetailUiState(),
    )

    fun startEditing() {
        val current = state.value.memo?.originalText.orEmpty()
        _editDraft.value = current
        _editing.value = true
    }

    fun cancelEditing() {
        _editing.value = false
        _editDraft.value = null
    }

    fun updateDraft(text: String) {
        _editDraft.value = text
    }

    fun saveEdit() = viewModelScope.launch {
        val memo = state.value.memo ?: return@launch
        val draft = _editDraft.value ?: return@launch
        if (draft == memo.originalText) {
            _editing.value = false; _editDraft.value = null
            return@launch
        }
        _saving.value = true
        val outcome = runCatching { repo.updateMemo(memo.copy(originalText = draft)) }
        _saving.value = false
        if (outcome.isSuccess) {
            _editing.value = false
            _editDraft.value = null
        } else {
            _events.tryEmit(DetailEvent.SaveFailed(outcome.exceptionOrNull()?.message))
            // 실패 시 편집 모드 유지 — 사용자가 본문을 잃지 않도록.
        }
    }

    fun toggleTodo(index: Int) = viewModelScope.launch {
        runCatching { repo.toggleTodoDone(memoId, index) }
            .onFailure { _events.tryEmit(DetailEvent.SaveFailed(it.message)) }
    }

    fun updateTodoDueAt(index: Int, dueAt: Long?) = viewModelScope.launch {
        runCatching { repo.updateTodoDueAt(memoId, index, dueAt) }
            .onFailure { _events.tryEmit(DetailEvent.SaveFailed(it.message)) }
    }

    fun togglePin() = viewModelScope.launch {
        val memo = state.value.memo ?: return@launch
        runCatching { repo.setPinned(memo.id, !memo.pinned) }
            .onFailure { _events.tryEmit(DetailEvent.SaveFailed(it.message)) }
    }

    fun deleteMemo() = viewModelScope.launch {
        val outcome = runCatching { repo.deleteMemoById(memoId) }
        if (outcome.isSuccess) _deleted.value = true
        else _events.tryEmit(DetailEvent.SaveFailed(outcome.exceptionOrNull()?.message))
    }
}

/** Detail 화면 1회성 이벤트. 저장/삭제/토글 실패만 다룬다. */
sealed interface DetailEvent {
    data class SaveFailed(val message: String?) : DetailEvent
}
