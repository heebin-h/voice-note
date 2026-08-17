package com.voicenote.ui.recorder

import com.voicenote.domain.stt.SttState

/** 스펙 §17-D. */
data class RecorderUiState(
    val sttState: SttState = SttState.Idle,
    val partialText: String = "",
    val finalText: String = "",
    val error: String? = null,
    val rms: Float = 0f,
    val elapsedSec: Long = 0L,
    /** STT Done 이후 저장 전 미리보기/편집 모드. */
    val previewing: Boolean = false,
    /** 미리보기 화면에서 사용자가 자유롭게 편집할 수 있는 텍스트. */
    val editableText: String = "",
    /** 저장 완료(미리보기에서 Save 누름) → UI에서 popBackStack 신호. */
    val saved: Boolean = false,
    /** repo.addFromStt 진행 중 → 미리보기에서 인디케이터/버튼 비활성화. */
    val isSaving: Boolean = false,
)

/** Recorder 화면 1회성 이벤트. */
sealed interface RecorderEvent {
    data class SaveFailed(val message: String?) : RecorderEvent
}
