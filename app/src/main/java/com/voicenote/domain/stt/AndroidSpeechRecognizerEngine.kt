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
 * MVP STT — SpeechRecognizer 기반 연속 받아쓰기.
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
 *  - 언어팩 미설치(12/13)는 네트워크 인식기로 자동 폴백.
 *  - L2: pause()는 transcript 유지한 채 듣기만 멈춤. resume()으로 이어서.
 *  - L2: cancel()은 transcript를 버리고 Idle로 — 저장 안 함.
 */
@Singleton
class AndroidSpeechRecognizerEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : SttEngine {

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<SttState>(SttState.Idle)
    override val state = _state.asStateFlow()

    private val _rms = MutableStateFlow(0f)
    override val rms = _rms.asStateFlow()

    private val transcript = StringBuilder()
    private var keepListening = false
    private var paused = false
    private var consecutiveErrors = 0

    private var curLocale = "ko-KR"
    private var curOffline = true

    /** 마지막으로 transcript에 텍스트가 추가된 시각. 침묵 단락 감지에 사용. */
    private var lastTextTimeMs = 0L

    override fun start(locale: String, preferOffline: Boolean) = onMain {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = SttState.Error(code = ERROR_UNAVAILABLE, recoverable = false)
            return@onMain
        }
        curLocale = locale; curOffline = preferOffline
        keepListening = true; paused = false; consecutiveErrors = 0
        transcript.clear()
        lastTextTimeMs = 0L
        ensureRecognizer()
        beginSession()
    }

    /** 듣기만 멈춤. transcript는 유지. resume()으로 이어서 듣기. */
    override fun pause() = onMain {
        if (!keepListening) return@onMain
        paused = true
        keepListening = false           // 진행 중 세션이 onResults/onError 시 자동 재시작 못 하도록
        recognizer?.stopListening()
        _state.value = SttState.Paused(transcript.toString().trim())
        _rms.value = 0f
    }

    override fun resume() = onMain {
        if (!paused) return@onMain
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return@onMain
        paused = false
        keepListening = true
        consecutiveErrors = 0
        // 침묵 단락 기준을 resume 시점부터 다시 잰다. 안 그러면 일시정지에 머문 시간이
        // 그대로 침묵 갭으로 잡혀 resume 후 첫 인식 결과에 불필요한 단락이 끼어든다.
        lastTextTimeMs = System.currentTimeMillis()
        ensureRecognizer()
        beginSession()
    }

    override fun stop() = onMain {
        // 진행 중 세션이 있을 때만 stopListening의 마지막 onResults에서 finishDone가 불린다.
        // pause()로 이미 세션이 끝난 상태(또는 정지)에서는 콜백이 오지 않으므로 직접 Done 발행.
        // (그렇지 않으면 "녹음→일시정지→정지" 시 미리보기로 못 넘어가고 입력이 묶임)
        val hadActiveSession = keepListening && !paused
        keepListening = false
        paused = false
        _rms.value = 0f
        if (hadActiveSession) recognizer?.stopListening()   // 마지막 onResults를 받은 뒤 Done 방출
        else finishDone(null)                               // paused/이미정지 → 누적 transcript로 즉시 Done
    }

    /** 누적 결과를 버리고 Idle로. 저장 경로(onTranscribed)는 절대 trigger 안 됨. */
    override fun cancel() = onMain {
        keepListening = false
        paused = false
        transcript.clear()
        recognizer?.destroy()
        recognizer = null
        _state.value = SttState.Idle
        _rms.value = 0f
    }

    override fun release() = onMain {
        keepListening = false
        paused = false
        recognizer?.destroy()
        recognizer = null
        _state.value = SttState.Idle
        _rms.value = 0f
    }

    private fun ensureRecognizer() {
        if (recognizer == null) {
            recognizer = createRecognizer().apply { setRecognitionListener(listener) }
        }
    }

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
            if (text.isNotBlank()) {
                val now = System.currentTimeMillis()
                // 침묵 단락(L5): 마지막 텍스트 이후 SILENCE_PARAGRAPH_MS 초과 → 두 줄 띄움.
                // 첫 텍스트(lastTextTimeMs == 0)는 비교하지 않음.
                if (lastTextTimeMs > 0L &&
                    (now - lastTextTimeMs) > SILENCE_PARAGRAPH_MS &&
                    transcript.isNotEmpty()
                ) {
                    val tail = transcript.lastOrNull()
                    if (tail != '\n') transcript.append("\n\n")
                }
                transcript.append(text).append(' ')
                lastTextTimeMs = now
                consecutiveErrors = 0
            }
            when {
                paused -> _state.value = SttState.Paused(transcript.toString().trim())
                keepListening -> restartSoon()
                else -> finishDone(conf)
            }
        }
        override fun onError(code: Int) {
            val silence = code == SpeechRecognizer.ERROR_NO_MATCH ||
                          code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            val languageUnavailable =
                code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (keepListening && curOffline && languageUnavailable) {
                curOffline = false
                recognizer?.destroy(); recognizer = null
                restartSoon()
                return
            }
            when {
                paused -> _state.value = SttState.Paused(transcript.toString().trim())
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
        override fun onRmsChanged(rms: Float) { if (!paused) _rms.value = rms }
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

    /**
     * 시스템 on-device 한국어 인식 모델을 다운로드 트리거 (API 33+).
     * 사용자가 STT 13 오류(LANGUAGE_UNAVAILABLE)를 봤을 때 호출.
     * 미지원 단말은 no-op.
     */
    override fun triggerLanguageModelDownload(locale: String) = onMain {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@onMain
        runCatching {
            val sr = recognizer ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also {
                recognizer = it
                it.setRecognitionListener(listener)
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            }
            sr.triggerModelDownload(intent)
        }
    }

    companion object {
        const val ERROR_UNAVAILABLE = -1
        const val RESTART_DELAY_MS = 250L
        const val MAX_CONSECUTIVE_ERRORS = 5
        /** 마지막 인식 결과 이후 이 시간만큼 침묵이 이어지면 단락을 분리한다. */
        const val SILENCE_PARAGRAPH_MS = 5_000L
    }
}
