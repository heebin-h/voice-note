# VoiceNote — 기술 스펙 문서 (보완판 v1.0)

> 원본 "Voice Journal" 스펙을 기반으로 보완. 미완성/오류 부분 수정, 누락 섹션 추가, 스택 현대화 반영.
> 변경 핵심: ① 앱명 Voice Journal → **VoiceNote**, ② TODO → **리마인더 알림** 기능 추가, ③ LiveData → **Coroutines/Flow**, ④ 콤마 직렬화 → **JSON 직렬화**, ⑤ TODO 정규식 버그 수정, ⑥ DAO/DI/권한/Gradle/테스트 보완.
>
> 스코프 확정: **음성 저널 + TODO 리마인더 알림**. 시스템 알림 읽어주기(TTS) 등 다른 알림 기능은 범위 외.

---

## 1. 개요

VoiceNote는 사용자의 음성을 실시간 텍스트로 변환하여 메모로 저장하고, **요약 · TODO 추출 · 카테고리 분류 · 키워드 인덱싱**을 자동 수행하는 음성 메모/저널 앱이다. 추출된 TODO는 선택적으로 **리마인더 알림**으로 예약되어, 단순 기록을 넘어 실행으로 이어지게 한다.

핵심 가치
- **흐름 끊김 없는 기록**: 말하면 바로 텍스트화, 후처리는 백그라운드에서 자동.
- **나중에 쓰기 좋은 정리**: 요약/카테고리/키워드로 검색·회고 용이.
- **기록 → 행동**: 마감이 있는 TODO를 리마인더 알림으로 연결.
- **오프라인 우선**: 네트워크 없이 동작(클라우드는 선택적 확장).

설계 원칙
- 데이터 구조 유연: 옵셔널 필드 + 리스트 필드로 최소 정보만 있어도 저장 가능.
- 오입력 내성: STT 오인식을 전제로 후처리·사용자 편집을 1급 기능으로.
- 점진적 고도화: 규칙 기반 MVP → ML 교체 가능한 인터페이스.

---

## 2. 핵심 기술 결정 (보완 — 원본 대비 변경점)

| 영역 | 원본 | 보완안 | 이유 |
|---|---|---|---|
| 비동기/상태 | LiveData + 동기 insert | **Coroutines + Flow/StateFlow + suspend DAO** | 메인스레드 DB 쓰기 방지, 최신 권장 패턴, 테스트 용이 |
| 리스트 직렬화 | `joinToString(",")` | **JSON(kotlinx.serialization)** | 원문에 콤마 포함 시 데이터 손상 방지 |
| DI | 없음 | **Hilt** | 의존성 관리, 테스트 대체 용이 |
| STT 진입점 | `ACTION_RECOGNIZE_SPEECH`(다이얼로그) | **`SpeechRecognizer` + `RecognitionListener`** | 인앱 연속 인식, 부분 결과(partial) 표시 |
| TODO 추출 | 단일 greedy 정규식 | **문장 분리 후 문장 단위 매칭** | greedy `.*`로 인한 오매칭 제거 |
| 한국어 키워드 | TF-IDF(무처리) | MVP: 규칙+불용어 / 확장: **형태소 분석기** | 한국어는 공백 분리만으로 부정확 |

타깃/스택 요약
- 언어: Kotlin, UI: Jetpack Compose, 아키텍처: MVVM + Repository (Clean-ish)
- 최소 SDK: API 26(8.0) 권장 — 알림 채널/Foreground 안정성. 타깃: 최신(35).
- DB: Room, 로컬 우선. 동기화는 선택적(WorkManager + 클라우드).

---

## 3. 아키텍처

```
[UI - Jetpack Compose]
        │  collectAsStateWithLifecycle
        ▼
[ViewModel - StateFlow(UiState)]
        │  suspend / Flow
        ▼
[Repository]  ── 단일 진실 공급원(SSOT)
        │
        ├─▶ [Room DB]                 (영속 데이터)
        ├─▶ [DataStore]               (설정/사용자 선호)  ※ SharedPreferences 대체
        ├─▶ [SttEngine]               (인터페이스)
        ├─▶ [TextProcessor]           (요약/TODO/분류/키워드)
        └─▶ [ReminderScheduler]       (AlarmManager/WorkManager)
```

### 3.1 모듈 경계 (인터페이스 우선)
교체 가능성이 높은 부분은 인터페이스로 분리한다.

```kotlin
interface SttEngine {                     // SpeechRecognizer → Whisper 교체 대비
    val state: Flow<SttState>
    fun start(locale: String = "ko-KR")
    fun stop()
}

interface Summarizer { fun summarize(text: String): String? }
interface TodoExtractor { fun extract(text: String): List<TodoItem> }
interface Categorizer { fun categorize(text: String): String? }   // Rule → ML 교체
interface KeywordExtractor { fun extract(text: String): List<String> }
```

### 3.2 패키지 구조

```
com.voicenote
├─ di                      // Hilt 모듈
├─ data
│  ├─ db                   // RoomDatabase, DAO, Converters
│  ├─ model                // Entity, 도메인 모델
│  ├─ datastore            // 설정
│  └─ repository           // MemoRepository(impl)
├─ domain
│  ├─ stt                  // SttEngine 인터페이스/구현
│  ├─ textproc             // Summarizer/TodoExtractor/Categorizer/KeywordExtractor
│  └─ reminder             // ReminderScheduler
├─ ui
│  ├─ home
│  ├─ recorder
│  ├─ detail
│  └─ components           // 공용 Composable
├─ service                 // RecordingForegroundService
├─ widget                  // 홈 위젯(Glance)
└─ util                    // datetime, text, 상수
```

---

## 4. DB 설계 (Room)

### 4.1 엔티티 — Memo

```kotlin
@Entity(tableName = "memos")
data class MemoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,                 // epoch millis
    val updatedAt: Long,                 // 편집 추적
    val originalText: String,            // STT 원문(편집 가능)
    val summaryText: String? = null,
    val category: String? = null,
    @ColumnInfo(name = "keywords_json") val keywords: List<String> = emptyList(),
    @ColumnInfo(name = "todos_json")    val todos: List<TodoItem> = emptyList(),
    val sttConfidence: Float? = null,    // 오입력 판단용(낮으면 검토 플래그)
    val needsReview: Boolean = false,    // 오인식 의심 → UI 강조
    val source: String = "stt"           // stt | manual
)

@Serializable
data class TodoItem(
    val text: String,
    val done: Boolean = false,
    val dueAt: Long? = null,             // 리마인더 예약 시각
    val reminderId: Int? = null          // 알림 식별자(취소/갱신용)
)
```

> 참고: 리스트는 JSON 컬럼으로 저장(아래 4.2). TODO를 강하게 쿼리/정렬해야 하면 별도 `todos` 테이블(1\:N)로 정규화하는 옵션을 4.4에 명시.

### 4.2 TypeConverter (JSON 기반 — 콤마 버그 해결)

```kotlin
class Converters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter fun fromStringList(v: List<String>): String = json.encodeToString(v)
    @TypeConverter fun toStringList(v: String): List<String> =
        if (v.isBlank()) emptyList() else json.decodeFromString(v)

    @TypeConverter fun fromTodoList(v: List<TodoItem>): String = json.encodeToString(v)
    @TypeConverter fun toTodoList(v: String): List<TodoItem> =
        if (v.isBlank()) emptyList() else json.decodeFromString(v)
}
```

### 4.3 DAO (원본 누락 — 추가)

```kotlin
@Dao
interface MemoDao {
    @Insert suspend fun insert(memo: MemoEntity): Long
    @Update suspend fun update(memo: MemoEntity)
    @Delete suspend fun delete(memo: MemoEntity)

    @Query("SELECT * FROM memos ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoEntity>>

    @Query("SELECT * FROM memos WHERE id = :id")
    fun observeById(id: Long): Flow<MemoEntity?>

    @Query("SELECT * FROM memos WHERE category = :category ORDER BY createdAt DESC")
    fun observeByCategory(category: String): Flow<List<MemoEntity>>

    // 키워드/원문 검색 (FTS 미사용 단순판; 대량 시 FTS4 권장)
    @Query("SELECT * FROM memos WHERE originalText LIKE '%' || :q || '%' OR keywords_json LIKE '%' || :q || '%' ORDER BY createdAt DESC")
    fun search(q: String): Flow<List<MemoEntity>>
}
```

### 4.4 마이그레이션 & 확장
- `@Database(version = N)` 버전 관리. 스키마 변경 시 `Migration` 객체 제공(`fallbackToDestructiveMigration`은 개발 중에만).
- `exportSchema = true` + `room.schemaLocation`로 스키마 JSON 버전관리 추적.
- **검색 고도화**: 데이터 누적 시 `@Fts4` 가상 테이블로 전문 검색 전환.
- **TODO 정규화 옵션**: 마감/완료 통계·교차 쿼리가 필요하면 `todo` 테이블 분리(`memoId` FK, `@Relation`).

---

## 5. 음성 인식 (STT)

### 5.1 MVP — `SpeechRecognizer` (인앱 연속 인식)

`ACTION_RECOGNIZE_SPEECH` 다이얼로그 대신 `SpeechRecognizer` + `RecognitionListener`로 부분 결과를 실시간 표시한다.

```kotlin
enum class SttState { Idle, Listening, Partial, Done, Error }

// RecognitionListener 핵심
override fun onPartialResults(b: Bundle) { /* RESULTS_RECOGNITION → UI 실시간 갱신 */ }
override fun onResults(b: Bundle) { /* 최종 텍스트 + confidence */ }
override fun onError(code: Int) { /* 재시도 로직(5.3) */ }
```

설정: `EXTRA_PARTIAL_RESULTS=true`, `EXTRA_LANGUAGE="ko-KR"`, `EXTRA_PREFER_OFFLINE=true`(기기 지원 시).
제약: `SpeechRecognizer`는 보통 무음 구간에서 세션이 종료됨 → **장시간 받아쓰기는 onResults/onEndOfSpeech에서 자동 재시작** 루프로 구현(섹션 12 백그라운드 녹음과 연계).

### 5.2 확장 — 온디바이스 Whisper
- whisper.cpp(JNI) 또는 TFLite Whisper로 교체. 정확도↑, 단 모델 용량/배터리/지연 트레이드오프.
- `SttEngine` 인터페이스 덕분에 구현체 교체만으로 전환.

### 5.3 오입력 / 오류 대비 전략
1. **즉시 저장 + 검토 플래그**: 1차 변환은 그대로 저장하되, `sttConfidence`가 임계값 미만이거나 텍스트가 너무 짧으면 `needsReview=true`로 표시(UI에서 강조).
2. **재시도**: `onError`에서 네트워크/타임아웃 류는 최대 2회 자동 재시도, 권한/마이크 점유 오류는 즉시 사용자 안내.
3. **필수 키워드 검증**: TODO/날짜/시간 패턴 매칭(아래 6.2/6.5)으로 후처리. 매칭 실패해도 저장은 막지 않음(유연성 원칙).
4. **항상 편집 가능**: 상세 화면에서 원문 수정 → 재처리(요약/TODO/카테고리/키워드 재계산).

---

## 6. 텍스트 처리

> 모든 처리는 **인터페이스 + 규칙 기반 구현**으로 시작하고, 동일 인터페이스로 ML 구현을 끼워 넣는다. 처리는 코루틴(Default 디스패처)에서 수행.

### 6.1 요약 (Summarizer)
- 규칙: 문장 분리 → 3문장 이상이면 핵심 문장 추출(키워드 밀도/길이 기반 스코어), 1~2문장이면 원문 유지.
- 한국어 문장 분리는 `. ! ? \n` + 종결어미 휴리스틱. (정확도 필요 시 형태소 분석기 사용.)
- 확장: 온디바이스 요약 모델 or 클라우드 LLM 요약(선택적, 오프라인 원칙과 분리).

### 6.2 TODO 추출 (TodoExtractor) — 정규식 버그 수정
원본의 `"(.*(해야|할 것|예약|구매|준비).*?)"`는 greedy `.*`로 문장 전체를 통째로 빨아들이고 `.*?`가 무의미해 **오작동**한다. **문장 단위로 먼저 쪼갠 뒤** 각 문장이 트리거를 포함하는지 검사한다.

```kotlin
private val TRIGGERS = listOf("해야", "해야지", "할 것", "할것", "예약", "구매", "준비", "잊지", "기억")

fun extract(text: String): List<TodoItem> =
    text.split(Regex("(?<=[.!?\\n])")).map { it.trim() }
        .filter { s -> s.isNotEmpty() && TRIGGERS.any { s.contains(it) } }
        .map { TodoItem(text = it, dueAt = DateTimeParser.parse(it)) }   // 6.5
```

### 6.3 카테고리 분류 (Categorizer)
- 규칙: 키워드 사전 매칭 후 최다 득표 카테고리 선택. 동점/미매칭 → `null`(미분류).
  - 운동: 운동, 산책, 러닝, 헬스 / 업무: 회의, 프로젝트, 업무, 보고 / 쇼핑: 구매, 장보기, 마트 / 감정: 피곤, 스트레스, 행복, 우울 ...
- 확장: ML Kit/TFLite 텍스트 분류(Naive Bayes 등). 사용자 라벨 수정 데이터를 학습 시드로 활용 가능.

### 6.4 키워드 인덱싱 (KeywordExtractor)
- **MVP**: 불용어 제거 + 빈도 기반 상위 N. (한국어 조사/어미가 붙어 단순 공백 분리는 부정확하므로) 명사 위주 추출을 위해 최소한 조사 제거 휴리스틱 적용.
- **확장**: 형태소 분석기(은전한닢/Khaiii/Bareun 등)로 명사 추출 후 TF-IDF. 검색은 4.4의 FTS와 연계.

### 6.5 날짜/시간 파서 (신규 — 리마인더 연결)
"내일", "오늘", "모레", "3시", "오후 2시", "다음 주 월요일" 등을 파싱해 `dueAt`(epoch millis)로 변환. 실패 시 `null`(알림 미예약). 이 모듈이 6.2 TODO와 7. 리마인더를 잇는다.

---

## 7. 리마인더 / 알림 — 신규 모듈

추출/사용자 지정된 TODO에 마감(`dueAt`)이 있으면 알림을 예약한다.

```kotlin
interface ReminderScheduler {
    fun schedule(todo: TodoItem, memoId: Long)   // dueAt 기준 예약
    fun cancel(reminderId: Int)
    fun reschedule(todo: TodoItem, memoId: Long)
}
```

- 구현: 정확 시각 필요 시 `AlarmManager.setExactAndAllowWhileIdle`(Android 12+ `SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM` 권한 검토), 느슨해도 되면 `WorkManager`.
- 알림 채널: `reminders` 채널 분리, Android 13+ `POST_NOTIFICATIONS` 런타임 권한 요청.
- 탭 동작: 알림 → 해당 메모 상세로 딥링크. 액션: "완료" / "1시간 미루기".
- 부팅 후 복원: `BOOT_COMPLETED` 수신 시 미래 알림 재예약(AlarmManager는 재부팅 시 소실).

---

## 8. UI 설계 (Jetpack Compose)

상태는 화면별 `UiState`(StateFlow)로 모델링하고 `collectAsStateWithLifecycle`로 구독.

### 8.1 홈
- 최근 메모 카드 리스트(요약/카테고리 칩/시간), `needsReview` 메모는 배지 강조.
- 녹음 FAB. 상단: 카테고리 필터 칩, 검색 진입.

### 8.2 녹음
- 실시간(부분 결과) 텍스트 표시, STT 상태 인디케이터(Listening/Partial/Done/Error).
- 일시정지 / 종료, 종료 시 후처리 진행 표시.

### 8.3 상세
- 원문(편집) / 요약 / TODO 체크리스트(+ 마감·알림 토글) / 카테고리(수정) / 키워드.
- 편집 저장 시 재처리. 삭제/공유.

### 8.4 확장 UI
- 검색(키워드/원문), 날짜·카테고리 정렬·필터.
- 홈 위젯(Glance): 탭 한 번에 녹음 시작/종료.

### 8.5 접근성
- 모든 아이콘 버튼 `contentDescription`, 충분한 터치 타깃(48dp), 다이내믹 폰트 대응. 음성 앱 특성상 화면 비주시 사용 시나리오 고려(햅틱/음성 피드백).

---

## 9. 권한 & 서비스 & Manifest (원본 누락 — 추가)

| 권한 | 용도 | 비고 |
|---|---|---|
| `RECORD_AUDIO` | STT | 런타임 권한 |
| `POST_NOTIFICATIONS` | 알림 | Android 13(33)+ 런타임 |
| `FOREGROUND_SERVICE` | 백그라운드 녹음 | |
| `FOREGROUND_SERVICE_MICROPHONE` | 〃 | Android 14(34)+ 필수 타입 |
| `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` | 정확 알림 | Android 12(31)+ 정책 검토 |
| `RECEIVE_BOOT_COMPLETED` | 알림 재예약 | |
| `INTERNET` | (선택) 클라우드 STT/동기화 | MVP 미사용 가능 |

- 포그라운드 서비스 선언 시 `android:foregroundServiceType="microphone"` 명시(녹음용).
- 권한 거부/영구 거부 흐름 UX 정의(설정 유도).

---

## 10. DI / 빌드 의존성

Hilt로 Repository/DAO/엔진 주입. 핵심 의존성(버전은 최신 BOM 기준 확정):
- Room (`room-runtime`, `room-ktx`, `room-compiler` via KSP)
- Coroutines / Lifecycle (`lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`)
- Compose BOM, Navigation-Compose
- Hilt (`hilt-android`, `hilt-compiler`)
- kotlinx-serialization-json
- DataStore (`datastore-preferences`)
- WorkManager(선택), Glance(위젯, 선택)

---

## 11. 데이터 안정성 / 예외 처리

- **STT 오류**: 네트워크/타임아웃 2회 재시도 → 실패 시 안내 + 부분 텍스트 임시 저장.
- **DB 쓰기 실패**: try/catch + 로깅, 사용자에게 비파괴적 알림, 재시도. (코루틴 예외 핸들러 일원화.)
- **오인식**: `needsReview` 플래그 + 편집 + 재처리.
- **후처리 실패**: 후처리는 베스트-에포트. 실패해도 원문 저장은 보장(요약/TODO 등은 `null`/빈 리스트 허용).

---

## 12. 확장 기능 (원본 잘린 부분 보완 포함)

- **백그라운드 녹음**: Foreground Service(`microphone`) + 지속 알림. 화면 꺼져도 기록(운동/산책). STT 세션 자동 재시작 루프.
- **홈 위젯**: Glance로 녹음 토글.
- **ML 카테고리/키워드**: Rule → Naive Bayes/TFLite 교체(인터페이스 유지).
- **검색 & 필터**: 키워드/날짜/카테고리, 대량 시 FTS.
- **멀티 디바이스 동기화(선택)**: Room + WorkManager + 클라우드 백엔드. 프라이버시상 기본 비활성, 옵트인.
- **오입력 처리(원본 미완 → 보완)**: ① 최소 길이/필수 단어 체크로 빈/잡음 메모 필터, ② 저신뢰 결과 검토 플래그, ③ 사용자 편집 후 재처리, ④ 트리거 사전·불용어 사전은 외부 리소스로 분리해 무중단 업데이트 가능.

---

## 13. 테스트 전략 (신규)

- **단위**: TextProcessor(요약/TODO/카테고리/키워드/날짜파서) — 한국어 입력 케이스·엣지(콤마 포함, 이모지, 빈 문자열) 중심. Converters 직렬화 라운드트립.
- **DB**: in-memory Room으로 DAO 쿼리/마이그레이션 테스트.
- **ViewModel**: 코루틴 테스트(`runTest`) + 가짜 Repository.
- **STT**: `SttEngine` 페이크로 상태 전이 검증(실디바이스 인식은 수동 QA).
- **UI**: Compose UI 테스트(녹음 상태 표시, 편집 저장).

---

## 14. 비기능 요구사항

- **프라이버시**: 음성/메모는 로컬 저장. 클라우드는 옵트인. 권한 사용 목적 고지.
- **성능**: 후처리는 백그라운드 디스패처, 리스트는 Paging(데이터 누적 대비) 고려.
- **오프라인**: MVP 전 기능 오프라인 동작.
- **다국어/로캘**: STT 로캘 설정 가능. 트리거/카테고리 사전은 ko 우선, 리소스 분리로 확장.
- **접근성**: 8.5 참조.

---

## 15. 구현 로드맵

**M0 — 프로젝트 셋업**: 패키지 구조, Hilt, Room, Compose Navigation, 기본 테마.

**M1 — 핵심 기록(MVP)**
1. `SpeechRecognizer` STT(부분 결과) → 텍스트
2. Room + `MemoEntity` + DAO + JSON Converters
3. Repository + ViewModel(Flow/StateFlow)
4. 홈/녹음/상세 UI 최소 버전 + 권한 흐름(RECORD_AUDIO, POST_NOTIFICATIONS)

**M2 — 후처리**: 요약 / TODO(문장분리) / 카테고리 / 키워드 + 편집 후 재처리 + `needsReview`.

**M3 — 리마인더**: 날짜/시간 파서 → TODO 마감 → ReminderScheduler(알림 예약/딥링크/부팅 복원).

**M4 — 확장**: 백그라운드 녹음(Foreground Service), 검색/필터, 위젯.

**M5 — 고도화**: ML 카테고리/키워드(형태소 분석), FTS 검색, (선택)동기화.

---

## 16. 미해결 결정 사항 (확정 필요)

1. ~~**알림 범위**~~ → **확정**: 음성 저널 + TODO 리마인더 알림. (시스템 알림 TTS 등은 범위 외)
2. **최소 SDK**: API 26 제안(알림/FGS 안정성). 더 낮추려면 알림 채널/권한 분기 추가 필요.
3. **STT 방식**: MVP는 SpeechRecognizer 확정. Whisper 온디바이스는 정확도 요구 시 M5 이후.
4. **동기화/클라우드**: 기본 로컬-온리. 동기화 필요 여부 및 백엔드 선택.
5. **요약 품질**: 규칙 기반으로 충분한지, 온디바이스/클라우드 LLM 요약을 어디까지 둘지.

---

## 17. 부록 — 구현 세부 (스캐폴딩 정합)

### A. 도메인 모델 & 매핑
UI/도메인 로직은 `MemoEntity`(영속 모델)를 직접 쓰지 않고 도메인 모델 `Memo`를 사용한다. Repository에서 매핑.

```kotlin
data class Memo(                      // 도메인 모델
    val id: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val originalText: String,
    val summary: String?,
    val category: String?,
    val keywords: List<String>,
    val todos: List<TodoItem>,
    val needsReview: Boolean
)
fun MemoEntity.toDomain(): Memo = /* ... */
fun Memo.toEntity(): MemoEntity = /* ... */
```

### B. 설정 (DataStore)
- `sttLocale`(기본 ko-KR), `preferOffline`(Bool), `autoScheduleReminders`(Bool), `lowConfidenceThreshold`(Float), `reviewMinLength`(Int).

### C. 내비게이션 (Navigation-Compose)
```
Routes:  home  |  recorder  |  detail/{memoId}
딥링크:  voicenote://memo/{memoId}   ← 리마인더 알림 탭 시 상세로 이동
```

### D. 화면별 UiState (StateFlow)
- `HomeUiState(memos, filterCategory, query, isLoading)`
- `RecorderUiState(sttState, partialText, finalText, error)`
- `DetailUiState(memo, isEditing, isSaving)`

### E. 네이밍 규약
- Entity: `XxxEntity` / DAO: `XxxDao` / 도메인: `Xxx` / 화면: `XxxScreen` + `XxxViewModel` + `XxxUiState`.
- 인터페이스 구현체: `XxxImpl` 또는 구체 기술명(`AndroidSpeechRecognizerEngine`).
