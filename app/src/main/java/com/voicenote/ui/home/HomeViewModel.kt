package com.voicenote.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.model.Memo
import com.voicenote.data.repository.MemoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 홈 화면 VM. 메모 리스트 + 검색/카테고리 필터/정렬 + 삭제/Undo + 핀 토글.
 *
 * - 검색 입력은 150ms debounce(타이핑 중 과도한 필터링 회피).
 * - Undo 스낵바는 1회성 [HomeEvent.Deleted] 이벤트로 SharedFlow에 흘림.
 *   상태(StateFlow)로 갖고 있지 않아 화면 재진입 시 중복 표시 회피.
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: MemoRepository,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val categoryFilter = MutableStateFlow<String?>(null)
    private val sortDesc = MutableStateFlow(true)

    private val _events = MutableSharedFlow<HomeEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    val state: StateFlow<HomeUiState> = combine(
        repo.observeAll(),
        queryFlow.debounce(150L),
        categoryFilter,
        sortDesc,
    ) { memos, q, cat, desc ->
        val filtered = memos
            .filter { cat == null || it.category == cat }
            .filter { qmatch(it, q) }
            .let { list ->
                val (pinned, rest) = list.partition { it.pinned }
                val sorter = compareBy<Memo> { it.createdAt }
                if (desc) pinned.sortedWith(sorter.reversed()) + rest.sortedWith(sorter.reversed())
                else pinned.sortedWith(sorter) + rest.sortedWith(sorter)
            }
        HomeUiState(
            memos = filtered,
            filterCategory = cat,
            query = q,
            sortDesc = desc,
            availableCategories = memos.mapNotNull { it.category }.distinct().sorted(),
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(isLoading = true),
    )

    fun setQuery(q: String) { queryFlow.value = q }
    fun setCategoryFilter(cat: String?) { categoryFilter.value = cat }
    fun toggleSort() { sortDesc.value = !sortDesc.value }

    /** 스와이프 삭제 — DB에서 지우고 Undo 가능하도록 이벤트로 메모를 흘려보냄. */
    fun delete(memo: Memo) = viewModelScope.launch {
        val outcome = runCatching { repo.deleteMemoById(memo.id) }
        if (outcome.isSuccess) _events.tryEmit(HomeEvent.Deleted(memo))
        else _events.tryEmit(HomeEvent.DeleteFailed(outcome.exceptionOrNull()?.message))
    }

    /** 스낵바 Undo — 인자로 받은 메모를 새 id로 다시 삽입(미래 리마인더만 재예약). */
    fun undoDelete(memo: Memo) = viewModelScope.launch {
        repo.restoreMemo(memo)
    }

    fun togglePin(memo: Memo) = viewModelScope.launch {
        repo.setPinned(memo.id, !memo.pinned)
    }

    private fun qmatch(m: Memo, q: String): Boolean {
        if (q.isBlank()) return true
        val needle = q.trim()
        return m.originalText.contains(needle, ignoreCase = true) ||
                m.summary?.contains(needle, ignoreCase = true) == true ||
                m.keywords.any { it.contains(needle, ignoreCase = true) } ||
                m.category?.contains(needle, ignoreCase = true) == true
    }
}
