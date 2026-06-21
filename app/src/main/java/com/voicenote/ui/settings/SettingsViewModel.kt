package com.voicenote.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voicenote.data.datastore.Settings
import com.voicenote.data.datastore.SettingsRepository
import com.voicenote.domain.stt.SttEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 설정 화면 VM.
 *
 * SettingsRepository를 단일 소스로 구독. 변경은 settings.update { ... } 람다로 직접 반영.
 * STT 모델 다운로드 트리거는 sideEffect — 결과는 시스템 알림으로만 표시됨(현재).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val stt: SttEngine,
) : ViewModel() {

    val state: StateFlow<Settings> = settings.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = Settings(),
    )

    fun toggleOffline() = viewModelScope.launch {
        settings.update { it.copy(preferOffline = !it.preferOffline) }
    }

    fun toggleAutoReminders() = viewModelScope.launch {
        settings.update { it.copy(autoScheduleReminders = !it.autoScheduleReminders) }
    }

    fun toggleExactReminders() = viewModelScope.launch {
        settings.update { it.copy(exactRemindersEnabled = !it.exactRemindersEnabled) }
    }

    fun setLowConfidence(v: Float) = viewModelScope.launch {
        settings.update { it.copy(lowConfidenceThreshold = v.coerceIn(0f, 1f)) }
    }

    fun setReviewMinLength(v: Int) = viewModelScope.launch {
        settings.update { it.copy(reviewMinLength = v.coerceIn(0, 100)) }
    }

    fun setLocale(locale: String) = viewModelScope.launch {
        settings.update { it.copy(sttLocale = locale) }
    }

    /** API 33+ 한국어 인식 모델 다운로드 트리거. 미지원 단말은 no-op. */
    fun downloadKoreanModel() {
        stt.triggerLanguageModelDownload("ko-KR")
    }
}
