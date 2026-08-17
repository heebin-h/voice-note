package com.voicenote.ui.recorder

import android.content.Context
import android.content.Intent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.repository.MemoRepository
import com.voicenote.domain.stt.AndroidSpeechRecognizerEngine
import com.voicenote.domain.stt.SttEngine
import com.voicenote.domain.stt.SttState
import com.voicenote.service.RecordingForegroundService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 녹음 화면 VM.
 *
 * 흐름 변경(L2 + 리뷰 fix):
 *   start → Listening/Partial → stop → SttState.Done →
 *     **자동 저장 대신** previewing=true 진입 → 사용자가 Save/Edit/Discard 선택
 *   save → isSaving=true → repo.addFromStt 성공 시 saved=true, 실패 시 SaveFailed 이벤트
 *   pause → Paused → resume / stop
 *   cancel → Idle (저장 안 함)
 */
@HiltViewModel
class RecorderViewModel @Inject constructor(
    private val stt: SttEngine,
    private val repo: MemoRepository,
    private val settings: SettingsRepository,
    @ApplicationContext private val ctx: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(RecorderUiState())
    val state: StateFlow<RecorderUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<RecorderEvent>(
        replay = 0,
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<RecorderEvent> = _events.asSharedFlow()

    private var tickJob: Job? = null
    /** 마지막 STT confidence — preview Save 시 함께 저장. */
    private var lastConfidence: Float? = null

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
                    is SttState.Paused -> _state.update { it.copy(partialText = s.text) }
                    is SttState.Done -> onTranscribed(s.text, s.confidence)
                    else -> Unit
                }
                handleTicker(s)
            }
        }
        viewModelScope.launch {
            stt.rms.collect { r -> _state.update { it.copy(rms = r) } }
        }
    }

    fun start() = viewModelScope.launch {
        val cfg = settings.snapshot()
        _state.update {
            it.copy(
                finalText = "", partialText = "", error = null,
                elapsedSec = 0L, previewing = false, editableText = "", saved = false,
                isSaving = false,
            )
        }
        startRecordingService()
        stt.start(locale = cfg.sttLocale, preferOffline = cfg.preferOffline)
    }

    fun pause() = stt.pause()
    fun resume() = stt.resume()
    fun stop() = stt.stop()

    fun cancel() {
        stt.cancel()
        stopRecordingService()
        _state.update {
            it.copy(
                finalText = "", partialText = "", error = null,
                previewing = false, editableText = "", isSaving = false,
            )
        }
    }

    fun updateEditable(text: String) {
        _state.update { it.copy(editableText = text) }
    }

    fun save() = viewModelScope.launch {
        if (state.value.isSaving) return@launch                // 중복 저장 방지
        val text = state.value.editableText.ifBlank { state.value.finalText }
        if (text.isBlank()) return@launch
        _state.update { it.copy(isSaving = true) }
        val outcome = runCatching { repo.addFromStt(text, lastConfidence) }
        if (outcome.isSuccess) {
            stopRecordingService()
            _state.update { it.copy(isSaving = false, saved = true) }
        } else {
            _state.update { it.copy(isSaving = false) }
            _events.tryEmit(RecorderEvent.SaveFailed(outcome.exceptionOrNull()?.message))
        }
    }

    fun discard() {
        stt.cancel()
        stopRecordingService()
        _state.update {
            it.copy(
                finalText = "", partialText = "", editableText = "",
                previewing = false, saved = false, isSaving = false,
            )
        }
    }

    private fun onTranscribed(text: String, confidence: Float?) {
        if (text.isBlank()) return
        lastConfidence = confidence
        _state.update {
            it.copy(
                finalText = text,
                editableText = text,
                previewing = true,
            )
        }
    }

    override fun onCleared() {
        tickJob?.cancel()
        stt.release()
        stopRecordingService()
    }

    private fun startRecordingService() {
        val intent = Intent(ctx, RecordingForegroundService::class.java).apply {
            action = RecordingForegroundService.ACTION_START
        }
        ContextCompat.startForegroundService(ctx, intent)
    }

    private fun stopRecordingService() {
        ctx.stopService(Intent(ctx, RecordingForegroundService::class.java))
    }

    private fun handleTicker(s: SttState) {
        val recording = s is SttState.Listening || s is SttState.Partial
        if (recording && tickJob == null) {
            tickJob = viewModelScope.launch {
                while (true) {
                    delay(1_000)
                    _state.update { it.copy(elapsedSec = it.elapsedSec + 1) }
                }
            }
        } else if (!recording) {
            tickJob?.cancel(); tickJob = null
        }
    }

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
