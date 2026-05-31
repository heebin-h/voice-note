package com.voicenote.ui.recorder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.data.repository.MemoRepository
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
                _state.update { it.copy(sttState = s, error = (s as? SttState.Error)?.let { e -> "STT 오류(${e.code})" }) }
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
}
