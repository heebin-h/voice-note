package com.voicenote.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.repository.MemoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** 홈 화면 VM: 전체 메모 리스트를 구독해 UI 상태로 투영 (스펙 §8.1). */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: MemoRepository,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = repo.observeAll()
        .map { memos -> HomeUiState(memos = memos, isLoading = false) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(isLoading = true),
        )
}
