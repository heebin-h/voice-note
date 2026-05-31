package com.voicenote.domain.stt

import kotlinx.coroutines.flow.Flow

/** 교체 가능한 STT 추상화 (스펙 §3.1). MVP: SpeechRecognizer / 확장: Whisper. */
interface SttEngine {
    val state: Flow<SttState>
    fun start(locale: String = "ko-KR", preferOffline: Boolean = true)
    fun stop()
    fun release()
}
