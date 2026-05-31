# VoiceNote — 구현 가이드 (Implementation Guide v1.0)

> 이 문서는 `VoiceNote_Tech_Spec.md`(무엇을 만들지)의 **"어떻게 만들지"** 동반 문서다.
> 2026-05 기준 Android 공식 문서/사례를 조사해 **버전 민감한 API의 현행 동작과 함정**을 반영했다.
> 스캐폴드의 `TODO()` 자리를 채울 때 이 문서를 참조한다. 각 절은 스펙의 해당 섹션과 연결된다.

## 0. 이 문서가 해결하는 "함정" 요약

조사 결과, VoiceNote의 3대 기능이 모두 최근 Android 버전(12~15)에서 **정책·API가 크게 바뀐 영역**에 걸쳐 있다. 순진하게 구현하면 다음에서 깨진다:

1. **연속 받아쓰기** — `SpeechRecognizer`는 공식적으로 연속 인식용이 **아니다**. 무음에서 끊기므로 재시작 루프가 필수.
2. **백그라운드 녹음** — Android 14+에서 마이크 포그라운드 서비스는 **앱이 포그라운드일 때만** 시작 가능. 부팅 리시버·백그라운드에서 시작하면 예외.
3. **리마인더 정확 알람** — `SCHEDULE_EXACT_ALARM`은 Android 13+에서 **기본 거부**. `USE_EXACT_ALARM`은 알람/캘린더 앱 전용(Play 정책). 저널 앱은 폴백 설계 필요.

아래에서 각각의 안전한 구현 패턴을 제시한다.

---

## 1. STT 구현 (스펙 §5)

### 1.1 SpeechRecognizer의 본질적 제약
- 공식 문서상 이 API는 원격 서버로 오디오를 스트리밍할 수 있으며 **연속 인식용으로 설계되지 않았다**(배터리·대역폭 과소비). 즉 "말하는 동안 계속 받아쓰기"는 API가 직접 보장하지 않는다.
- 리스너 콜백은 **메인 스레드**에서만 호출하고, 명령을 보내기 **전에** `setRecognitionListener()`를 먼저 등록해야 한다(안 그러면 콜백이 안 온다).
- 사용이 끝나면 **반드시 `destroy()`** 를 호출한다(미호출 시 리크).
- 인식 서비스 연결에 기기·제조사에 따라 지연이 있다(보통 150~250ms, 구형 기기는 최대 ~950ms). UI에 "준비 중" 상태를 둬야 한다.
- 제조사 구현이 다를 수 있다(예: 삼성은 자체 엔진). 따라서 **기기마다 동작/정확도가 다를 수 있음**을 전제로 한다.

### 1.2 연속 받아쓰기 = 재시작 루프
VoiceNote는 한 문단을 길게 말하는 시나리오라 무음에서 세션이 종료된다. 해결책:
- `onResults()` 또는 `onEndOfSpeech()` 후, 사용자가 "종료"를 누르지 않았다면 **새 인식 세션을 즉시 재시작**한다.
- 누적 텍스트는 엔진이 아니라 **우리 쪽 버퍼**에 이어 붙인다(세션마다 결과가 초기화되므로).
- 재시작 폭주 방지: `ERROR_NO_MATCH`/`ERROR_SPEECH_TIMEOUT`이 연속으로 나면 짧은 backoff(예: 300~500ms) 후 재시작, N회 연속 실패 시 사용자에게 안내.

```kotlin
// AndroidSpeechRecognizerEngine.kt — 핵심 골격 (스펙 §5.1)
class AndroidSpeechRecognizerEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : SttEngine {

    private var recognizer: SpeechRecognizer? = null
    private val _state = MutableStateFlow<SttState>(SttState.Idle)
    override val state = _state.asStateFlow()

    private var keepListening = false
    private val transcript = StringBuilder()      // 세션 간 누적 버퍼

    override fun start(locale: String, preferOffline: Boolean) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = SttState.Error(code = -1, recoverable = false); return
        }
        keepListening = true
        transcript.clear()
        startSession(locale, preferOffline)
    }

    private fun startSession(locale: String, preferOffline: Boolean) {
        // 리스너는 명령 전에 등록 (필수)
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(listener)
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)            // "ko-KR"
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        _state.value = SttState.Listening
        recognizer?.startListening(intent)
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResults(b: Bundle) {
            val partial = b.stringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            _state.value = SttState.Partial(transcript.toString() + partial)
        }
        override fun onResults(b: Bundle) {
            val text = b.stringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            val conf = b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()
            if (text.isNotBlank()) transcript.append(text).append(' ')
            if (keepListening) startSession(/* 동일 locale/offline */)   // 재시작 루프
            else { recognizer?.destroy(); _state.value = SttState.Done(transcript.toString().trim(), conf) }
        }
        override fun onError(code: Int) {
            // ERROR_NO_MATCH / ERROR_SPEECH_TIMEOUT → 무음일 뿐, 재시작
            val recoverable = code == SpeechRecognizer.ERROR_NO_MATCH ||
                              code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (keepListening && recoverable) startSession(/* backoff 후 */)
            else { recognizer?.destroy(); _state.value = SttState.Error(code, recoverable) }
        }
        // 나머지 콜백(onReadyForSpeech/onBeginningOfSpeech/onRmsChanged 등)은 상태/레벨미터에 활용
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rms: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
    }

    override fun stop() { keepListening = false; recognizer?.stopListening() }
    override fun release() { keepListening = false; recognizer?.destroy(); recognizer = null }
}
// private fun Bundle.stringArrayList(key: String) = getStringArrayList(key)
```

> 주의: 위 `startSession` 재호출은 단순화한 형태다. 실제로는 이전 recognizer를 `destroy()`하고 새로 만들거나, 하나를 재사용하며 `startListening`만 다시 호출한다. backoff와 실패 카운터는 코루틴/핸들러로 관리.

### 1.3 오프라인 / 온디바이스 옵션
- `EXTRA_PREFER_OFFLINE = true`는 API 23+에서 쓸 수 있으나 **기기에 언어팩이 설치돼 있어야** 효과가 있고, 인식기 구현에 따라 무시될 수 있다.
- API 31+에는 `createOnDeviceSpeechRecognizer(context)`가 있어 **온디바이스 인식을 강제**한다(호환 로컬 엔진 없으면 실패). 프라이버시·오프라인 요구가 강하면 이 팩토리를 우선 시도하고, 실패 시 일반 `createSpeechRecognizer`로 폴백하는 전략을 권장.
- 더 강한 정확도/완전 오프라인이 필요하면 확장 단계에서 Whisper(whisper.cpp/TFLite) 또는 ML Kit GenAI(Gemini Nano, 2026 기준 알파) 같은 대안 엔진으로 교체. `SttEngine` 인터페이스 덕분에 구현체만 갈아끼우면 된다(스펙 §3.1).

### 1.4 오입력 처리 연결 (스펙 §5.3)
- `onResults`의 `CONFIDENCE_SCORES` 첫 값을 `sttConfidence`로 저장. 설정값(`lowConfidenceThreshold`, 기본 0.6) 미만이거나 텍스트 길이가 `reviewMinLength` 미만이면 `needsReview=true`.
- 저장은 막지 않는다(유연성 원칙). UI에서 검토 배지만 띄운다.

---

## 2. 런타임 권한 (Compose) (스펙 §9)

### 2.1 필요한 런타임 권한과 시점
- `RECORD_AUDIO`: 녹음 화면 진입/녹음 시작 직전. **while-in-use** 권한임에 유의(아래 §3와 연결).
- `POST_NOTIFICATIONS`(API 33+): 첫 리마인더 예약 전 또는 온보딩에서.

### 2.2 구현 방식 선택
두 가지가 있다.
- **플랫폼 API**: `rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission())` — 추가 의존성 없음. 콜백으로 grant 여부 수신.
- **Accompanist Permissions**(`rememberPermissionState`): 권한 상태 확인이 약간 더 편하지만, "처음 요청"과 "다시 묻지 않음"을 직접 구분하지 못하는 한계가 있다. 이를 구분하려면 `shouldShowRationale` 값의 true→false 전이를 직접 추적해야 한다.

> 권장: 의존성을 늘리지 않으려면 플랫폼 API로 충분하다. 영구 거부(다시 묻지 않음) UX가 중요하면 Accompanist + rationale 추적.

```kotlin
// RecorderScreen.kt — 권한 요청 골격 (스펙 §8.2)
@Composable
fun RecorderScreen(nav: NavController, vm: RecorderViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMic = granted
        if (granted) vm.start()
        // 거부: rationale 표시 / 영구거부: 설정 화면 유도
    }

    // 녹음 버튼 onClick:
    // if (hasMic) vm.start() else launcher.launch(Manifest.permission.RECORD_AUDIO)
}
```

영구 거부 판별: 현재 `shouldShowRequestPermissionRationale`가 false이고 직전엔 true였으며 아직 미허가라면 → 설정 화면으로 유도(`Settings.ACTION_APPLICATION_DETAILS_SETTINGS`). 최신 Android는 너무 여러 번 거부하면 시스템이 다이얼로그 표시를 막으므로, 무한 재요청 대신 설정 유도로 전환한다.

---

## 3. 백그라운드 녹음 (Foreground Service) (스펙 §12)

### 3.1 Android 14+ 핵심 규칙
- Android 10부터 `android:foregroundServiceType`가 있었고, **Android 14(API 34)부터는 선언이 필수**다. 미선언 상태로 `startForeground()`를 호출하면 `MissingForegroundServiceTypeException`이 던져진다.
- 타입별 권한도 필요: 마이크는 `FOREGROUND_SERVICE_MICROPHONE`(설치 시 자동 부여되는 normal 권한) + 기존 `FOREGROUND_SERVICE`.
- `startForeground` 시 마이크 타입이면 시스템이 `RECORD_AUDIO` 보유를 검증하고, 없으면 `SecurityException`.

### 3.2 가장 중요한 함정: "백그라운드에서 마이크 FGS 시작 불가"
- `RECORD_AUDIO`는 **while-in-use** 권한이라, 앱이 백그라운드인 상태에서는 마이크 포그라운드 서비스를 **시작할 수 없다**. 또한 **`BOOT_COMPLETED` 리시버에서도 마이크 FGS를 시작할 수 없다**.
- **VoiceNote 설계 영향**: "화면 꺼져도 녹음(운동/산책)"은 **반드시 앱이 포그라운드(녹음 화면)에 있을 때 서비스를 시작**하고, 그 다음 화면이 꺼지거나 백그라운드로 가는 흐름이어야 한다. 위젯·알림에서 "백그라운드 상태에서 곧바로 녹음 시작"은 막힌다 → 앱을 먼저 전면으로 띄운 뒤 시작하도록 유도.

```kotlin
// 시작 흐름 (RecorderScreen/ViewModel에서, 앱이 포그라운드일 때)
// 1) RECORD_AUDIO 보유 확인 → 2) ContextCompat.startForegroundService(intent)
//    → 3) 서비스 onStartCommand에서 startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MICROPHONE)
```

```kotlin
// RecordingForegroundService.kt (스펙 §12)
@AndroidEntryPoint
class RecordingForegroundService : Service() {
    @Inject lateinit var stt: SttEngine
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildOngoingNotification()   // "recording" 채널
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        stt.start(/* locale, preferOffline */)           // §1.2 재시작 루프와 연계
        return START_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
```

> 배터리/정책: 마이크·미디어재생 등 일부 타입은 지속 알림만 유지하면 비교적 길게 돌 수 있으나, 사용자 가시성(지속 알림)과 명확한 종료 수단을 반드시 제공한다. Play Console의 FGS 사용 선언도 필요.

---

## 4. 리마인더 / 정확 알람 (스펙 §7)

### 4.1 정책 지형 (가장 까다로움)
- `SCHEDULE_EXACT_ALARM`은 Android 12에서 도입됐고, **Android 13 이상 타깃 신규 설치 앱에는 기본 부여되지 않는다(기본 거부)**. 권한이 없는데 `setExact()`/`setExactAndAllowWhileIdle()`를 호출하면 `SecurityException`.
- 권한이 **취소되면 앱이 중지되고 모든 미래 정확 알람이 취소**된다. 권한 변화 시 시스템이 `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` 브로드캐스트를 보내므로, 이를 수신해 재예약하는 리시버를 둔다.
- `USE_EXACT_ALARM`은 **사용자 승인 없이** 쓸 수 있지만, **알람시계·캘린더 같은 핵심 기능이 정확 알람인 앱**으로 용도가 제한된다(Play 정책). VoiceNote는 "음성 저널"이 핵심이고 리마인더는 부가 기능이므로 `USE_EXACT_ALARM` 사용은 **정책 위반 리스크**가 있다.

### 4.2 VoiceNote 권장: 단계적(티어) 전략
리마인더가 "분 단위 정확"일 필요는 보통 없다. 다음 우선순위로 구현한다.

1. **기본: 부정확 알람(권한 불필요)** — `AlarmManager.setWindow()` 사용. 단, Android 12+에선 최소 윈도우가 **10분**임에 유의. 대다수 "내일 오전에 우유 사기" 류 리마인더에 충분.
2. **선택: 정확 알람(사용자 옵트인)** — 설정에서 "정확한 시각 알림" 토글을 켜면, `canScheduleExactAlarms()`를 확인하고 미허가 시 `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM`로 유도한 뒤 `setExactAndAllowWhileIdle()` 사용.
3. **대안: WorkManager** — 분 단위 정밀도가 불필요하면 시간 제약이 있는 작업으로 알림을 띄우는 것도 가능(배터리 친화적).

```kotlin
// AlarmReminderScheduler.kt (스펙 §7)
class AlarmReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) : ReminderScheduler {

    private val am get() = context.getSystemService(AlarmManager::class.java)

    override fun schedule(todo: TodoItem, memoId: Long) {
        val due = todo.dueAt ?: return
        val pi = buildPendingIntent(todo, memoId)        // ReminderReceiver + deeplink
        val wantExact = settingsExactEnabled()           // 사용자 옵트인 여부
        if (wantExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
        } else {
            // 폴백: 부정확(권한 불필요). 12+ 최소 윈도우 10분 고려
            am.setWindow(AlarmManager.RTC_WAKEUP, due, 10 * 60_000L, pi)
        }
    }
    override fun cancel(reminderId: Int) { am.cancel(buildPendingIntentById(reminderId)) }
    override fun reschedule(todo: TodoItem, memoId: Long) { cancel(todo.reminderId ?: return); schedule(todo, memoId) }
}
```

### 4.3 알림 표시·딥링크·복원
- 알림 채널 2개 분리: `reminders`(리마인더), `recording`(녹음 진행). 채널은 `Application.onCreate`에서 생성.
- 알림 탭 → `voicenote://memo/{memoId}` 딥링크로 상세 진입(스펙 §17-C, Manifest에 intent-filter 선언됨).
- 액션 버튼: "완료"(TODO done=true 갱신 + 알림 제거), "1시간 미루기"(reschedule).
- **부팅 복원**: AlarmManager 예약은 재부팅 시 사라진다. `BootReceiver`(`RECEIVE_BOOT_COMPLETED`)에서 DB의 미래 `dueAt` TODO를 조회해 재예약. 단, 부팅 리시버에서 **마이크 FGS는 시작 금지**(§3.2) — 여기서는 알람 재등록만.

---

## 5. Room + Coroutines + Hilt (스펙 §4, §10)

### 5.1 KSP 사용 (KAPT 아님)
- Room·Hilt 컴파일러는 **KSP**로 구성한다(KAPT보다 빌드 빠름). 버전 카탈로그에 `ksp` 플러그인과 `room-compiler`/`hilt-compiler`를 `ksp(...)`로 추가(스캐폴드 `app/build.gradle.kts`에 반영됨).
- `room.schemaLocation`을 KSP arg로 지정해 스키마 JSON을 버전 관리(스펙 §4.4).

### 5.2 JSON TypeConverter (콤마 버그 해결)
- 리스트(`List<String>`, `List<TodoItem>`)는 `kotlinx.serialization`으로 JSON 문자열 직렬화(스캐폴드 `Converters.kt`). 원문에 콤마/줄바꿈/이모지가 있어도 안전.
- 라운드트립 단위 테스트를 둔다(빈 리스트, 콤마 포함, 이모지 등).

### 5.3 비동기 규약
- 쓰기 DAO는 `suspend`, 읽기 DAO는 `Flow`. Repository에서 `Dispatchers.IO`/`Default`로 오프로드. 텍스트 후처리(요약/키워드)는 CPU 작업이라 `Default`.
- ViewModel은 `viewModelScope`에서 호출하고, UI는 `collectAsStateWithLifecycle`로 구독(스펙 §8).

```kotlin
// MemoRepositoryImpl.addFromStt — 오케스트레이션 (스펙 §3, §7)
override suspend fun addFromStt(originalText: String, confidence: Float?): Long =
    withContext(Dispatchers.Default) {
        val r = textProcessor.process(originalText)              // 요약/TODO/카테고리/키워드
        val now = System.currentTimeMillis()
        val needsReview = (confidence ?: 1f) < settings.value().lowConfidenceThreshold ||
                          originalText.length < settings.value().reviewMinLength
        val entity = MemoEntity(
            createdAt = now, updatedAt = now, originalText = originalText,
            summaryText = r.summary, category = r.category,
            keywords = r.keywords, todos = r.todos,
            sttConfidence = confidence, needsReview = needsReview,
        )
        val id = dao.insert(entity)                              // suspend
        if (settings.value().autoScheduleReminders) {
            r.todos.filter { it.dueAt != null }.forEach { reminder.schedule(it, id) }
        }
        id
    }
```

---

## 6. 한국어 텍스트 처리 주의점 (스펙 §6)

- **공백 분리만으로는 부정확**: 한국어는 조사/어미가 붙어 "프로젝트", "프로젝트를", "프로젝트의"가 다 다른 토큰이 된다. MVP 키워드 추출은 불용어 + 조사 제거 휴리스틱으로 시작하고, 확장 단계에서 형태소 분석기(은전한닢/Bareun 등)로 명사 추출 후 TF-IDF.
- **TODO 트리거는 문장 단위 매칭**(스펙 §6.2). 원본의 greedy 정규식 버그는 스캐폴드에서 이미 수정됨(`RuleTodoExtractor`).
- **문장 분리**: `. ! ? \n` + 한국어 종결어미("다.", "요.", "죠." 등) 휴리스틱. 완벽하진 않으므로 요약/TODO는 베스트-에포트.
- **날짜/시간 파서**(스펙 §6.5): "내일/오늘/모레/이번 주 금요일/오후 3시/3시 반" 등 상대 표현을 우선 지원. 파싱 실패는 `null`(알림 미예약).

---

## 7. 구현 순서 (체크리스트) — 스펙 §15 로드맵 매핑

**M0 셋업**
- [ ] 버전 카탈로그의 AGP/Compose BOM/Kotlin/KSP/Hilt를 **부트스트랩 시점 최신 안정판**으로 맞추고 Sync
- [ ] Gradle Wrapper 생성, 빈 앱 빌드/실행 확인

**M1 핵심 기록**
- [ ] Room: `Converters`(JSON) 라운드트립 테스트 → `MemoDao` 인메모리 테스트
- [ ] `AndroidSpeechRecognizerEngine`: 단발 인식 → 재시작 루프(§1.2) → 부분 결과 UI
- [ ] `RECORD_AUDIO` 권한 흐름(§2)
- [ ] `RecorderViewModel` → `addFromStt` → 홈 리스트 표시

**M2 후처리**
- [ ] `RuleSummarizer`/`RuleKeywordExtractor`/`KoreanDateTimeParser` `TODO()` 채우기(§6)
- [ ] 편집 후 재처리, `needsReview` 배지

**M3 리마인더**
- [ ] 알림 채널 생성, `POST_NOTIFICATIONS` 권한
- [ ] 티어 전략(§4.2): 기본 부정확 → 옵트인 정확
- [ ] `ReminderReceiver`(알림+액션), 딥링크, `BootReceiver` 재예약
- [ ] 권한 상태 변경 브로드캐스트 수신 재예약

**M4 확장**
- [ ] 백그라운드 녹음 FGS(§3) — **포그라운드에서 시작** 규칙 준수
- [ ] 검색/필터(누적 시 FTS), Glance 위젯

**M5 고도화**
- [ ] 온디바이스/Whisper STT 교체(§1.3), 형태소 분석 기반 키워드, (선택)동기화

---

## 8. 출처 (조사 근거)

핵심 동작·정책은 다음에서 확인했다(2026-05 기준):
- SpeechRecognizer 연속 인식 비권장·RECORD_AUDIO·메인스레드 제약: Android 공식 `SpeechRecognizer` 레퍼런스
- 온디바이스 인식(`createOnDeviceSpeechRecognizer`, API 31+), `EXTRA_PREFER_OFFLINE`(API 23+), ML Kit GenAI(2026 알파): Picovoice "Android Speech Recognition 2026" 가이드, Microsoft Learn API 문서
- 포그라운드 서비스 타입 필수화(API 34)·`MissingForegroundServiceTypeException`·마이크 타입 권한: Android Developers "Foreground service types", 관련 가이드
- 마이크 FGS 백그라운드/부팅 시작 금지(while-in-use): Android Developers "Foreground service types" / "Restrictions on starting FGS"
- 정확 알람 기본 거부(API 33+)·`canScheduleExactAlarms`·`USE_EXACT_ALARM` 정책 제한·권한 변경 브로드캐스트·폴백 `setWindow`(최소 10분): Android Developers "Schedule exact alarms" / "Schedule alarms"
- Compose 런타임 권한(`rememberLauncherForActivityResult`/Accompanist 한계·rationale 추적): 관련 Compose 권한 가이드들

> 버전·정책은 바뀔 수 있으므로, 구현 직전 각 API의 공식 문서를 한 번 더 확인할 것.
