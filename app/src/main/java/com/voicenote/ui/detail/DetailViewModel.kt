package com.voicenote.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.repository.MemoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 상세 화면 VM: NavHost에서 전달된 memoId(Long)로 단일 메모 구독. */
@HiltViewModel
class DetailViewModel @Inject constructor(
    private val repo: MemoRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val memoId: Long = savedStateHandle.get<Long>("memoId") ?: -1L

    val state: StateFlow<DetailUiState> = repo.observeById(memoId)
        .map { DetailUiState(memo = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DetailUiState(),
        )
}
