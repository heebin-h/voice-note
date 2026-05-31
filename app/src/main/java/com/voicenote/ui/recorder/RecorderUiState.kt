package com.voicenote.ui.recorder

import com.voicenote.domain.stt.SttState

/** 스펙 §17-D. */
data class RecorderUiState(
    val sttState: SttState = SttState.Idle,
    val partialText: String = "",
    val finalText: String = "",
    val error: String? = null,
)
