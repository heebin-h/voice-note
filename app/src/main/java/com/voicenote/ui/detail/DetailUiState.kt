package com.voicenote.ui.detail

import com.voicenote.data.model.Memo

/** 스펙 §17-D. */
data class DetailUiState(
    val memo: Memo? = null,
    val isEditing: Boolean = false,
    /** 편집 중 임시 본문 — TextField가 자유롭게 수정. */
    val editDraft: String = "",
    val isSaving: Boolean = false,
    /** 삭제 완료 → UI에서 pop 신호. */
    val deleted: Boolean = false,
)
