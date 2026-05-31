package com.voicenote.ui.detail

import com.voicenote.data.model.Memo

/** 스펙 §17-D. */
data class DetailUiState(
    val memo: Memo? = null,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
)
