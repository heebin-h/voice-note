package com.voicenote.domain.stt

import kotlinx.coroutines.flow.Flow

/**
 * 교체 가능한 STT 추상화 (스펙 §3.1). MVP: SpeechRecognizer / 확장: Whisper.
 *
 * 라이프사이클:
 *   start() → Listening/Partial → pause() → Paused → resume() → Listening …
 *   stop()   = 듣기 종료 + 누적 결과로 Done 발행 → onTranscribed 저장 경로
 *   cancel() = 누적 결과를 버리고 Idle로 리셋 (저장 안 함)
 *   release()= 인식기 자원 해제 (VM onCleared 등)
 *
 * [state] — 인식 상태 머신.
 * [rms]   — 마이크 입력 레벨(대략 -2.0 dB ~ 10.0 dB 범위). UI 레벨미터/펄스용.
 */
interface SttEngine {
    val state: Flow<SttState>
    val rms: Flow<Float>
    fun start(locale: String = "ko-KR", preferOffline: Boolean = true)
    fun pause()
    fun resume()
    fun stop()
    fun cancel()
    fun release()

    /**
     * (선택) 시스템 on-device 인식 모델 다운로드를 요청. API 33+에서 지원.
     * 구현체가 미지원이면 no-op이어도 무방.
     */
    fun triggerLanguageModelDownload(locale: String = "ko-KR") {}
}
