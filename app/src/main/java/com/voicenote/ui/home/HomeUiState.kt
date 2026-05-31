package com.voicenote.ui.home

import com.voicenote.data.model.Memo

/** 스펙 §17-D. */
data class HomeUiState(
    val memos: List<Memo> = emptyList(),
    val filterCategory: String? = null,
    val query: String = "",
    val isLoading: Boolean = true,
)
