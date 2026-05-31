package com.voicenote.domain.stt

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/*
 * MVP STT [DRAFT] — SpeechRecognizer 기반 연속 받아쓰기.
 * SpeechRecognizer는 공식적으로 "연속 인식용이 아님"(무음에서 세션 종료)이므로
 * 세션을 자동 재시작하고 결과를 자체 버퍼에 누적한다(VoiceNote_Implementation_Guide §1.2).
 *
 * 동작 흐름 검사로 수정한 함정(상세: VoiceNote_Flow_Inspection.md):
 *  - 모든 호출은 메인 스레드에서. (SpeechRecognizer 계약)
 *  - 콜백 등록은 명령 전에. destroy() 누락 금지.
 *  - onResults/onError에서 즉시 재시작하면 ERROR_RECOGNIZER_BUSY 위험 → 메인 핸들러로 소폭 지연.
 *  - 재시작 시 locale/preferOffline 파라미터 유실 방지(필드로 보존).
 *  - 무음(ERROR_NO_MATCH/SPEECH_TIMEOUT)은 정상으로 간주해 재시작, 그 외 오류는 종료.
 *  - 연속 실패 카운터로 폭주 차단.
 */
@Singleton
class AndroidSpeechRecognizerEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : SttEngine {

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<SttState>(SttState.Idle)
    override val state = _state.asStateFlow()

    private val transcript = StringBuilder()
    private var keepListening = false
    private var consecutiveErrors = 0

    // 재시작에 필요한 파라미터 보존(유실 버그 방지)
    private var curLocale = "ko-KR"
    private var curOffline = true

    override fun start(locale: String, preferOffline: Boolean) = onMain {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = SttState.Error(code = ERROR_UNAVAILABLE, recoverable = false)
            return@onMain
        }
        curLocale = locale; curOffline = preferOffline
        keepListening = true; consecutiveErrors = 0
        transcript.clear()
        ensureRecognizer()
        beginSession()
    }

    override fun stop() = onMain {
        keepListening = false
        recognizer?.stopListening()   // 마지막 onResults를 받은 뒤 Done 방출(아래 콜백)
    }

    override fun release() = onMain {
        keepListening = false
        recognizer?.destroy()         // 리크 방지(필수)
        recognizer = null
        _state.value = SttState.Idle
    }

    private fun ensureRecognizer() {
        if (recognizer == null) {
            recognizer = createRecognizer().apply { setRecognitionListener(listener) }
        }
    }

    // API 31+에서는 온디바이스 인식 우선 시도, 실패 시 일반 인식기로 폴백(가이드 §1.3)
    private fun createRecognizer(): SpeechRecognizer =
        if (curOffline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
                .getOrElse { SpeechRecognizer.createSpeechRecognizer(context) }
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }

    private fun beginSession() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, curLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (curOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        _state.value = SttState.Listening
        recognizer?.startListening(intent)
    }

    private fun restartSoon() {
        if (!keepListening) return
        // 너무 빠른 재시작은 RECOGNIZER_BUSY 유발 → 소폭 지연 후 재시작(메인 스레드).
        // 폴백 경로에서 recognizer를 null로 만든 뒤 호출될 수 있으므로 ensureRecognizer 선행.
        main.postDelayed({
            if (keepListening) {
                ensureRecognizer()
                beginSession()
            }
        }, RESTART_DELAY_MS)
    }

    private fun finishDone(confidence: Float?) {
        recognizer?.destroy(); recognizer = null
        _state.value = SttState.Done(transcript.toString().trim(), confidence)
    }

    private val listener = object : android.speech.RecognitionListener {
        override fun onPartialResults(b: Bundle) {
            val partial = b.firstResult().orEmpty()
            _state.value = SttState.Partial((transcript.toString() + partial).trim())
        }
        override fun onResults(b: Bundle) {
            val text = b.firstResult().orEmpty()
            val conf = b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
            if (text.isNotBlank()) { transcript.append(text).append(' '); consecutiveErrors = 0 }
            if (keepListening) restartSoon() else finishDone(conf)
        }
        override fun onError(code: Int) {
            val silence = code == SpeechRecognizer.ERROR_NO_MATCH ||
                          code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            // 폴백: on-device 인식기에 해당 언어팩이 없을 때(12/13) 네트워크 인식기로 자동 전환.
            // 에뮬레이터/언어팩 미설치 단말에서 흔히 발생. (API 31+ 상수, compileSdk 35에서 안전 참조)
            val languageUnavailable =
                code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (keepListening && curOffline && languageUnavailable) {
                curOffline = false                                  // 이 세션 동안 네트워크 사용
                recognizer?.destroy(); recognizer = null            // 새 인식기 생성 트리거
                restartSoon()
                return
            }
            when {
                keepListening && silence && consecutiveErrors < MAX_CONSECUTIVE_ERRORS -> {
                    consecutiveErrors++; restartSoon()
                }
                else -> {
                    val recoverable = silence
                    recognizer?.destroy(); recognizer = null
                    _state.value =
                        if (transcript.isNotBlank()) SttState.Done(transcript.toString().trim(), null)
                        else SttState.Error(code, recoverable)
                }
            }
        }
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rms: Float) {}   // 레벨미터에 사용 가능
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
    }

    private fun Bundle.firstResult(): String? =
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else main.post { block() }
    }

    companion object {
        const val ERROR_UNAVAILABLE = -1
        const val RESTART_DELAY_MS = 250L
        const val MAX_CONSECUTIVE_ERRORS = 5
    }
}
