package com.voicenote.ui.recorder

import android.speech.SpeechRecognizer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.repository.MemoRepository
import com.voicenote.domain.stt.AndroidSpeechRecognizerEngine
import com.voicenote.domain.stt.SttEngine
import com.voicenote.domain.stt.SttState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 녹음 화면 VM [DRAFT]. stt.state를 구독해 UI 상태로 투영하고, 종료 시 저장. */
@HiltViewModel
class RecorderViewModel @Inject constructor(
    private val stt: SttEngine,
    private val repo: MemoRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RecorderUiState())
    val state: StateFlow<RecorderUiState> = _state.asStateFlow()

    private var saving = false

    init {
        viewModelScope.launch {
            stt.state.collect { s ->
                _state.update {
                    it.copy(
                        sttState = s,
                        error = (s as? SttState.Error)?.let { e -> errorLabel(e.code) },
                    )
                }
                when (s) {
                    is SttState.Partial -> _state.update { it.copy(partialText = s.text) }
                    is SttState.Done -> onTranscribed(s.text, s.confidence)
                    else -> Unit
                }
            }
        }
    }

    fun start() = viewModelScope.launch {
        val cfg = settings.snapshot()
        _state.update { it.copy(finalText = "", partialText = "", error = null) }
        stt.start(locale = cfg.sttLocale, preferOffline = cfg.preferOffline)
    }

    fun stop() = stt.stop()   // 이후 SttState.Done이 흘러와 onTranscribed에서 저장

    private fun onTranscribed(text: String, confidence: Float?) {
        if (saving || text.isBlank()) return     // 중복 저장/빈 결과 방지(흐름검사)
        saving = true
        _state.update { it.copy(finalText = text) }
        viewModelScope.launch {
            runCatching { repo.addFromStt(text, confidence) }
            saving = false
        }
    }

    override fun onCleared() { stt.release() }    // 리크 방지

    /**
     * SpeechRecognizer 에러 코드를 사용자에게 보일 한국어 문구로 변환.
     * 12/13(언어팩 미설치)은 엔진이 네트워크 인식기로 자동 폴백하므로 보통 여기까지 안 옴.
     * 끝까지 살아남았다면 네트워크 인식기도 실패한 케이스 → 명확히 안내.
     */
    private fun errorLabel(code: Int): String = when (code) {
        AndroidSpeechRecognizerEngine.ERROR_UNAVAILABLE -> "이 기기에서 음성 인식을 사용할 수 없습니다"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "네트워크 응답이 지연됩니다"
        SpeechRecognizer.ERROR_NETWORK -> "네트워크 연결을 확인하세요"
        SpeechRecognizer.ERROR_AUDIO -> "마이크 입력 오류"
        SpeechRecognizer.ERROR_SERVER -> "STT 서버 오류"
        SpeechRecognizer.ERROR_CLIENT -> "STT 클라이언트 오류 — 잠시 후 다시 시도하세요"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "음성이 감지되지 않습니다"
        SpeechRecognizer.ERROR_NO_MATCH -> "인식 결과가 없습니다"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "인식기가 사용 중입니다"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요합니다"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "지원되지 않는 언어"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "한국어 인식 모델을 사용할 수 없습니다 (설정 → 언어 → 음성 입력에서 한국어 모델 다운로드)"
        else -> "STT 오류 ($code)"
    }
}
