# VoiceNote — 아키텍처 설계 문서

> **대상**: 코드베이스를 처음 보는 개발자 또는 핸드오프 수신자.
> 이 문서는 "왜 이렇게 만들었는가"에 집중한다. "무엇이 구현됐는가"는 `VoiceNote_Status.md`, "어디에 있는가"는 `VoiceNote_Codebase_Map.md` 참조.

---

## 1. 전체 레이어 구조

```
┌────────────────────────────────────────────────┐
│  UI Layer (Compose Screens + ViewModels)       │
│  HomeScreen / RecorderScreen / DetailScreen /  │
│  SettingsScreen                                │
│  ── 상태: StateFlow<XxxUiState>               │
│  ── 이벤트: SharedFlow<XxxEvent>               │
└───────────────────┬────────────────────────────┘
                    │ (Repository Interface만)
┌───────────────────▼────────────────────────────┐
│  Domain Layer                                  │
│  SttEngine / ReminderScheduler                 │
│  TextProcessor / MemoFormatter                 │
│  ── 모두 인터페이스. 구현 교체 = BindingModule │
└───────────────────┬────────────────────────────┘
                    │
┌───────────────────▼────────────────────────────┐
│  Data Layer                                    │
│  MemoRepositoryImpl (오케스트레이터)            │
│  ├─ MemoDao (Room, suspend + Flow)             │
│  ├─ DataStoreSettingsRepository                │
│  └─ Hilt Singleton 스코프                      │
└────────────────────────────────────────────────┘
```

**핵심 규칙 하나**: UI는 ViewModel만, ViewModel은 Repository/SttEngine만, Repository가 DB·후처리·리마인더를 오케스트레이션한다. UI/ViewModel은 `MemoEntity`를 직접 만지지 않는다 — 도메인 모델 `Memo`만 쓴다.

---

## 2. 패키지 구조

```
com.voicenote
├── data/
│   ├── db/           Room: Entity, DAO, Database, Converters
│   ├── model/        도메인 모델(Memo, TodoItem) + Entity
│   ├── repository/   MemoRepository 인터페이스 + Impl
│   └── datastore/    SettingsRepository (DataStore Preferences)
├── domain/
│   ├── reminder/     ReminderScheduler, AlarmReminderScheduler,
│   │                 ReminderReceiver, ReminderActionReceiver, BootReceiver
│   ├── stt/          SttEngine 인터페이스 + AndroidSpeechRecognizerEngine
│   └── textproc/     TextProcessor, MemoFormatter 인터페이스 + Rule 구현체
├── di/               Hilt DI 모듈
│   ├── BindingModule     인터페이스↔구현 바인딩
│   ├── DatabaseModule    Room DB + DAO 제공
│   └── SettingsModule    SettingsRepository 바인딩
├── service/          RecordingForegroundService
├── ui/
│   ├── detail/       DetailScreen + ViewModel + State + TodoDueDialog
│   ├── home/         HomeScreen + ViewModel + State
│   ├── navigation/   VoiceNoteNavHost + Routes
│   ├── recorder/     RecorderScreen + ViewModel + State
│   ├── settings/     SettingsScreen + ViewModel
│   ├── theme/        Color, Theme, Type (Compose 테마)
│   └── util/         TimeFormat (상대 시간 포맷터)
├── widget/           RecordWidget (Glance AppWidget + Receiver)
├── MainActivity      딥링크 진입점 + NavHost 컨테이너
└── VoiceNoteApp      Application: 알림 채널 초기화
```

---

## 3. 주요 기술 선택과 이유

### 3.1 Coroutines + Flow (LiveData 미사용)

**결정**: `Flow<T>` / `StateFlow<T>` / `SharedFlow<T>` 전용 사용. `LiveData` 없음.

**이유**:
- Room은 `Flow` 반환이 기본. LiveData 래퍼를 추가하면 보일러플레이트만 늘어난다.
- `combine()`, `debounce()`, `stateIn()` 등 Flow 연산자가 VM 내부 상태 합성에 직접 쓰인다 (HomeViewModel의 검색+필터+정렬 combine이 전형적 사례).
- `SharedFlow`로 1회성 이벤트(스낵바, 팝백 신호)를 UI에 흘리는 패턴이 LiveData `Event<T>` 래퍼보다 명확하다.

**StateFlow vs SharedFlow 분리 기준**:
- `StateFlow` — 화면 상태 전체(`XxxUiState`). 구독 시 최신 값을 즉시 받아야 함.
- `SharedFlow(replay=0)` — 1회성 이벤트(`XxxEvent`). 구독 전 발생한 이벤트는 받지 않아야 함(화면 재진입 시 스낵바 중복 방지).

### 3.2 Room + JSON Converters (별도 테이블 미사용)

**결정**: `keywords: List<String>`, `todos: List<TodoItem>`을 `kotlinx.serialization` JSON으로 단일 컬럼 저장.

**이유**:
- TODO 수가 메모당 수 개 수준이라 조인 쿼리 이점이 없다.
- MVP에서 스키마 변경 비용을 최소화하기 위해 JSON 컬럼을 선택.
- 콤마 join 방식은 텍스트 내 콤마로 파싱이 깨진다 — 실제로 발견된 버그로 JSON으로 교체했다.
- `ignoreUnknownKeys = true`를 설정해 필드 추가 시 구버전 JSON도 파싱 가능.

**마이그레이션 전략**: `VoiceNoteDatabase.version`을 올리고 `Migration` 객체를 `DatabaseModule`에 추가한다. v1→v2에서 `pinned` 컬럼을 `ALTER TABLE`로 추가한 사례가 있다.

### 3.3 DataStore (SharedPreferences 미사용)

**결정**: `DataStore<Preferences>`로 설정 저장.

**이유**:
- `SharedPreferences`는 메인 스레드 블록킹, 타입 안전성 없음.
- DataStore는 `Flow` 기반 비동기 읽기 + `edit { }` 원자적 쓰기.
- `nextReminderId()`는 `edit { }` 내부에서 read-modify-write를 원자적으로 수행해 프로세스 재시작 후에도 ID 단조 증가를 보장한다. AtomicInteger는 프로세스 재시작 시 리셋되어 기존 알람 ID와 충돌한다 — 이 버그를 DataStore로 해결했다.

### 3.4 SpeechRecognizer 재시작 루프

**결정**: `SpeechRecognizer`를 `onResults`/`onError` 후 자동 재시작하는 루프 방식. 연속 인식 API(`startListening` + EXTRA_PARTIAL_RESULTS)만 사용.

**이유**:
- Android `SpeechRecognizer`는 한 번의 발화 세션만 처리하고 종료된다. 연속 녹음을 구현하려면 재시작이 필수.
- `RecognitionService.EXTRA_PREFER_OFFLINE`으로 온디바이스 인식기를 우선 시도, 실패 시 네트워크 폴백.
- `createOnDeviceSpeechRecognizer`는 API 31(S)+에서만 사용 가능. 외부 자료에 "API 33"으로 잘못 기재된 경우가 있으나 실제로는 31이다 — 직접 검증됨.

**Pause/Resume 구현**: Android SpeechRecognizer에는 pause API가 없다. 대신 `stopListening()`으로 인식을 멈추고(`paused=true`), `resume()` 시 새 세션을 시작하되 이전 `partialText`를 유지한다. `resume()` 시 `lastTextTimeMs`를 현재 시각으로 재설정해 일시정지 시간이 침묵 갭으로 처리되는 것을 방지한다.

### 3.5 AlarmManager 티어 전략

**결정**: 기본은 `setWindow()`(부정확 알람, 권한 불필요), 옵트인 시 `setExactAndAllowWhileIdle()`(정확 알람).

**이유**:
- `USE_EXACT_ALARM` 권한은 시계/알람 앱 전용이라 일반 앱은 Play Store에서 거부될 수 있다.
- `SCHEDULE_EXACT_ALARM`은 사용자가 설정에서 직접 허용하는 옵트인 방식이라 안전하다.
- Android 12+ 기기에서 `setWindow()`의 윈도우는 최소 10분이다 — 사용자에게 설명하고 옵트인을 제공한다.
- `canScheduleExactAlarms()` 체크 없이 `setExactAndAllowWhileIdle()`를 호출하면 `SecurityException`. 항상 체크 후 fallback.

### 3.6 Glance AppWidget (RemoteViews 미사용)

**결정**: `androidx.glance:glance-appwidget 1.1.0` 사용.

**이유**:
- RemoteViews는 뷰 타입이 제한적이고 데이터 바인딩이 번거롭다.
- Glance는 Compose 문법 그대로 위젯 UI를 작성할 수 있어 앱 UI 코드와 일관성이 있다.
- 위젯 탭 → 딥링크(`voicenote://recorder`) → MainActivity → NavHost 이동으로 연결. 위젯이 NavController를 직접 건드리지 않아 UI 레이어가 분리된다.

### 3.7 Hilt DI

**결정**: Hilt + KSP.

**이유**:
- 구현 교체(STT 엔진, 텍스트 처리기)가 `BindingModule`의 `@Binds` 한 줄 변경으로 가능하다.
- KAPT 대비 KSP는 빌드 속도가 빠르다.
- `@Singleton` 스코프: DB, Repository, SttEngine, AlarmReminderScheduler. VM은 `@HiltViewModel`이 자동으로 `ViewModelComponent` 스코프.

---

## 4. 상태 관리 패턴

### 4.1 화면 상태 단일화

각 화면은 `XxxUiState` 단일 data class + `StateFlow`로 관리한다.

```kotlin
// 안 좋은 예: 여러 StateFlow → recomposition 폭발
val isLoading = MutableStateFlow(false)
val memos = MutableStateFlow<List<Memo>>(emptyList())
val query = MutableStateFlow("")

// 좋은 예: combine → 단일 UiState
val state: StateFlow<HomeUiState> = combine(
    repo.observeAll(),
    queryFlow.debounce(150L),
    categoryFilter,
    sortDesc,
) { memos, q, cat, desc -> HomeUiState(...) }.stateIn(...)
```

### 4.2 1회성 이벤트

`SharedFlow(replay=0, extraBufferCapacity=4, onBufferOverflow=DROP_OLDEST)` 패턴.

- `replay=0`: 화면 재진입 시 과거 이벤트 재수신 방지.
- `extraBufferCapacity=4`: `tryEmit`이 버퍼에 쌓이도록 — `emit`(suspend)을 VM coroutine에서 안 써도 됨.
- UI는 `LaunchedEffect(Unit) { vm.events.collect { ... } }`로 한 곳에서만 수신.

### 4.3 딥링크 흐름

`MainActivity`는 `MutableStateFlow<Long?>` (메모 딥링크)와 `MutableStateFlow<Boolean>` (녹음 딥링크) 두 개를 관리한다. Compose가 `collectAsStateWithLifecycle()`로 구독하고, `VoiceNoteNavHost`가 `LaunchedEffect`로 네비게이션을 실행한다. `savedInstanceState == null` 가드로 회전 시 재이동을 방지한다.

---

## 5. 인터페이스 교체 전략

구현체를 바꿀 때는 `di/BindingModule.kt`의 `@Binds`만 교체한다. 기존 인터페이스와 호출 코드는 건드리지 않는다.

| 인터페이스 | 현재 구현 | 교체 시나리오 |
|---|---|---|
| `SttEngine` | `AndroidSpeechRecognizerEngine` | Whisper 온디바이스 |
| `TextProcessor` | `DefaultTextProcessor` | ML 기반 처리기 |
| `MemoFormatter` | `KoreanMemoFormatter` | 다국어 포맷터 |
| `Summarizer` | `RuleSummarizer` | BART / LLM 요약 |
| `TodoExtractor` | `RuleTodoExtractor` | NER 기반 추출 |
| `ReminderScheduler` | `AlarmReminderScheduler` | WorkManager 기반 |

---

## 6. 알려진 한계와 설계 트레이드오프

| 항목 | 현재 | 개선 시점 |
|---|---|---|
| 문장 분리 | 다음절 연결어 + 구두점만. 형태소 분석 없음 | M5 형태소 분석기 |
| TODO 추출 | 키워드 트리거 기반. 복잡한 표현 누락 | M5 NER |
| STT 재시작 갭 | 세션 간 짧은 침묵 발생 (재시작 지연) | Whisper 연속 스트리밍 |
| 위젯 테마 | Glance는 앱 MaterialTheme을 공유 못 함 — 브랜드 컬러 하드코딩 | Glance Material3 integration |
| 녹음 중 알림 | 미리보기 단계에서도 "녹음 중" 알림 유지 (save/discard 시 해제) | 상태별 알림 갱신 |

---

## 7. 의존성 그래프 (핵심 Singleton)

```
Application
 └─ VoiceNoteDatabase ──► MemoDao
 └─ DataStoreSettingsRepository
 └─ AlarmReminderScheduler (← DataStoreSettingsRepository)
 └─ MemoRepositoryImpl (← MemoDao, TextProcessor, MemoFormatter, AlarmReminderScheduler, SettingsRepository)
 └─ AndroidSpeechRecognizerEngine (@ApplicationContext)

ViewModel (ViewModelComponent)
 └─ RecorderViewModel ← SttEngine, MemoRepository, SettingsRepository, @ApplicationContext
 └─ HomeViewModel ← MemoRepository
 └─ DetailViewModel ← MemoRepository, SavedStateHandle
 └─ SettingsViewModel ← SettingsRepository, SttEngine
```
