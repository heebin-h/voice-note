package com.voicenote.domain.stt

/** 스펙 §5.1. */
sealed interface SttState {
    data object Idle : SttState
    data object Listening : SttState
    data class Partial(val text: String) : SttState
    /** 사용자 일시정지 — transcript는 보존, RMS 갱신 멈춤. resume()으로 이어서 듣기. */
    data class Paused(val text: String) : SttState
    data class Done(val text: String, val confidence: Float?) : SttState
    data class Error(val code: Int, val recoverable: Boolean) : SttState
}
