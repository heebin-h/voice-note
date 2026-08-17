# VoiceNote — 코드베이스 파일 맵

> **기준**: feat/v0.6-bundle 브랜치, 2026-08-17
> 각 파일의 역할, 현재 상태, 수정 시 영향 범위를 기록한다.
> 아키텍처 설계 이유는 `VoiceNote_Architecture.md` 참조.

---

## 1. 빠른 탐색 — "이걸 바꾸려면 어느 파일?"

| 원하는 변경 | 파일 |
|---|---|
| STT 엔진 교체(Whisper 등) | `domain/stt/AndroidSpeechRecognizerEngine.kt` 대체 구현 → `di/BindingModule.kt` `@Binds` 수정 |
| 요약/TODO/카테고리/키워드 규칙 | `domain/textproc/RuleTextProcessor.kt` |
| 한국어 포맷(구두점/줄바꿈) | `domain/textproc/KoreanMemoFormatter.kt` |
| 저장·후처리·리마인더 오케스트레이션 | `data/repository/MemoRepositoryImpl.kt` |
| 설정값 추가 | `data/datastore/SettingsRepository.kt` (Settings data class + Keys + update 람다) |
| DB 스키마 변경 | `data/model/MemoEntity.kt` + `data/db/VoiceNoteDatabase.kt` (version++) + `di/DatabaseModule.kt` (Migration) |
| 알림 레이아웃/내용 | `domain/reminder/ReminderReceiver.kt` |
| 알림 액션 추가(스누즈 등) | `domain/reminder/ReminderActionReceiver.kt` + `ReminderReceiver.kt` + `MemoRepository` |
| 녹음 화면 UI | `ui/recorder/RecorderScreen.kt` |
| 녹음 로직/서비스 연결 | `ui/recorder/RecorderViewModel.kt` |
| 홈 검색/필터/정렬 | `ui/home/HomeViewModel.kt` |
| 홈 UI | `ui/home/HomeScreen.kt` |
| 상세 화면 편집/핀/삭제 | `ui/detail/DetailViewModel.kt` + `DetailScreen.kt` |
| TODO 마감 다이얼로그 | `ui/detail/TodoDueDialog.kt` |
| 홈 위젯 | `widget/RecordWidget.kt` |
| 앱 딥링크/배선 | `MainActivity.kt` + `AndroidManifest.xml` |
| 알림 채널 | `VoiceNoteApp.kt` |
| 브랜드 컬러 | `ui/theme/Color.kt` |
| 타이포그래피 | `ui/theme/Type.kt` |
| 화면 간 라우팅 | `ui/navigation/Routes.kt` + `VoiceNoteNavHost.kt` |

---

## 2. 파일별 상세

### Application 진입점

#### `VoiceNoteApp.kt`
- `@HiltAndroidApp` Application 클래스.
- `onCreate`: 알림 채널 2개 생성 — `CHANNEL_REMINDERS`("리마인더", IMPORTANCE_HIGH), `CHANNEL_RECORDING`("녹음", IMPORTANCE_LOW).
- 상수 `CHANNEL_REMINDERS`, `CHANNEL_RECORDING`은 서비스·리시버에서 참조.

#### `MainActivity.kt`
- 유일한 Activity. `@AndroidEntryPoint`.
- 두 개의 딥링크 흐름 관리:
  - `deeplinkFlow: MutableStateFlow<Long?>` — `voicenote://memo/{id}` → Detail 화면
  - `openRecorderFlow: MutableStateFlow<Boolean>` — `voicenote://recorder` → Recorder 화면
- `onCreate`: `savedInstanceState == null` 가드로 콜드스타트에만 딥링크 처리(회전 시 재이동 방지).
- `onNewIntent`: 앱 이미 실행 중일 때(위젯 탭, 알림 탭) 딥링크 갱신.

---

### data/ — 데이터 레이어

#### `data/model/Memo.kt`
- UI·VM이 사용하는 도메인 모델. `MemoEntity`와 1:1 대응.
- `MemoEntity.toDomain()` / `Memo.toEntity()` 변환 함수 포함.
- `MemoEntity`를 VM이 직접 만지지 않도록 하는 경계.

#### `data/model/MemoEntity.kt`
- Room `@Entity`. `tableName = "memos"`, `version 2`.
- `keywords_json`: `List<String>` → JSON 컬럼 (Converters 경유).
- `todos_json`: `List<TodoItem>` → JSON 컬럼.
- `pinned: Boolean` — v2 마이그레이션에서 추가. 기존 행은 `DEFAULT 0`.

#### `data/model/TodoItem.kt`
- `@Serializable`. `text`, `done`, `dueAt: Long?`, `reminderId: Int?`.
- `reminderId`는 `AlarmReminderScheduler.schedule()`이 반환한 값 → `cancel(reminderId)`에 재사용.
- `done=true` 처리 시 반드시 `reminderId` 제거해야 고아 알람이 남지 않는다.

#### `data/db/MemoDao.kt`
- 쓰기: `suspend insert/update/delete/deleteById/setPinned`.
- 읽기: `Flow<List<MemoEntity>>` — `observeAll`, `observeByCategory`, `search`.
- `observeAll`: `ORDER BY pinned DESC, createdAt DESC` — DB 레벨 정렬. VM에서 필터/재정렬 가능.
- `search`: `originalText LIKE` + `keywords_json LIKE` (JSON 컬럼 전문 검색 우회).

#### `data/db/Converters.kt`
- `List<String>` ↔ JSON, `List<TodoItem>` ↔ JSON.
- `ignoreUnknownKeys = true` — 필드 추가 시 구 데이터도 파싱 가능.
- 빈 문자열 입력 → `emptyList()` 반환 (null-safe).

#### `data/db/VoiceNoteDatabase.kt`
- `@Database(version = 2, exportSchema = true)`.
- 스키마 JSON은 `app/schemas/` 경로에 KSP가 자동 생성.

#### `data/datastore/SettingsRepository.kt`
- `Settings` data class: `sttLocale`, `preferOffline`, `autoScheduleReminders`, `lowConfidenceThreshold`, `reviewMinLength`, `exactRemindersEnabled`.
- `snapshot()`: 비동기 1회 읽기. `addFromStt`·`schedule`같이 suspend 경로에서 사용.
- `update { }`: 람다로 Settings 변환 → 원자 저장.
- `nextReminderId()`: `edit { }` 내부 read-modify-write로 원자적 ID 증가. 재시작 후에도 이어진다.

#### `data/repository/MemoRepository.kt`
- 인터페이스. VM이 이것만 참조.
- `addFromStt`, `updateMemo`, `toggleTodoDone`, `updateTodoDueAt`, `completeTodoByReminderId`, `snoozeTodoByReminderId`, `restoreMemo`, `setPinned`, `deleteMemoById`.

#### `data/repository/MemoRepositoryImpl.kt`
- `addFromStt`: `Dispatchers.Default`에서 포맷 → 텍스트 처리 → insert → (autoRemind 시) 리마인더 예약.
- `updateMemo`: dueAt 변경 감지(`dueAtsChanged`) 시에만 리마인더 재예약 — 본문만 바뀔 때는 기존 알람 유지.
- `toggleTodoDone`: `done=true` 시 reminderId cancel + null. `done=false` 시 reminderId는 복원 안 함(의도적).
- `restoreMemo`: Undo용. `id=0`으로 새 id 발급. 미래 dueAt에 한해 알람 재예약.
- `deleteMemoById`: DB에서 조회 후 todos의 reminderId 전부 cancel → 삭제.

---

### domain/ — 도메인 레이어

#### `domain/stt/SttEngine.kt`
- 인터페이스. `state: Flow<SttState>`, `rms: Flow<Float>`.
- `start(locale, preferOffline)`, `pause()`, `resume()`, `stop()`, `cancel()`, `release()`.
- `triggerLanguageModelDownload()` — default no-op. API 33+ 구현체에서 동작.

#### `domain/stt/SttState.kt`
- `Idle` / `Listening` / `Partial(text)` / `Paused(text)` / `Done(text, confidence)` / `Error(code, recoverable)`.

#### `domain/stt/AndroidSpeechRecognizerEngine.kt`
- `SpeechRecognizer` 래퍼. 메인 스레드 제약(`Handler(Looper.getMainLooper())`로 메인에서 생성).
- 재시작 루프: `onResults`/`onError` 후 `keepListening=true`면 자동 재시작.
- 침묵 감지: 마지막 텍스트 수신 후 5초 경과 시 `stop()` 자동 호출.
- `pause()`: `stopListening()` → `paused=true`. 텍스트 보존.
- `resume()`: `lastTextTimeMs = now` 재설정 후 새 세션 시작.
- `stop()`: paused 상태이면 `finishDone(null)` 직행 (recognizer가 없으므로 `stopListening()` 건너뜀).

#### `domain/textproc/Processors.kt`
- 인터페이스 선언: `Summarizer`, `TodoExtractor`, `Categorizer`, `KeywordExtractor`, `DateTimeParser`, `TextProcessor`, `MemoFormatter`.
- `ProcessResult`: 처리 결과 묶음.

#### `domain/textproc/RuleTextProcessor.kt`
- `KoreanText.splitClauses()`: 구두점 + 다음절 연결어에서만 분리. 단일음절("고/서/며") 제외 — "보고서" 오분리 방지.
- `RuleSummarizer`: 3절 이상일 때 가장 긴 절을 요약으로.
- `RuleTodoExtractor`: 트리거 키워드("해야", "예약" 등) 포함 절 추출. `KoreanDateTimeParser`로 dueAt 파싱.
- `RuleCategorizer`: 키워드 사전 매칭 (운동/업무/쇼핑/감정).
- `RuleKeywordExtractor`: 조사 제거 + 빈도순 top-5.
- `KoreanDateTimeParser`: "오늘/내일/모레" + "N시" + "오전/오후/저녁" 조합. 트리거 앞 구간만 탐색해 오인식 방지.

#### `domain/textproc/KoreanMemoFormatter.kt`
- STT 원시 출력(무구두점)을 사람이 읽기 좋은 형식으로 변환.
- 의문문("까", "나요" 등) → `?`, 감탄문 → `!`, 나머지 → `.` 자동 삽입.
- 문장 단위 줄바꿈 삽입.

#### `domain/reminder/ReminderScheduler.kt`
- 인터페이스: `schedule(todo, memoId): Int`, `cancel(reminderId)`.

#### `domain/reminder/AlarmReminderScheduler.kt`
- `schedule()`: `setWindow`(기본) 또는 `setExactAndAllowWhileIdle`(옵트인 + `canScheduleExactAlarms()` 확인).
- PendingIntent requestCode = `reminderId`. data URI에 reminderId 삽입해 `filterEquals` 충돌 방지.
- `nextId()`: `runBlocking { settings.nextReminderId() }` — 항상 `Dispatchers.Default`(Repository) 에서 호출되는 계약.
- `cancel()`: PI cancel → `AlarmManager.cancel()`.

#### `domain/reminder/ReminderReceiver.kt`
- 알람 발화 시점에 `NotificationCompat`으로 알림 표시.
- 탭 → `voicenote://memo/{memoId}` 딥링크.
- 완료/30분 미루기 액션 버튼 추가 (`ReminderActionReceiver`로 라우팅).
- API 33+: `POST_NOTIFICATIONS` 권한 없으면 조용히 종료.

#### `domain/reminder/ReminderActionReceiver.kt`
- `ACTION_COMPLETE`: `completeTodoByReminderId` → done=true + 알림 dismiss.
- `ACTION_SNOOZE`: `snoozeTodoByReminderId` 30분 → 알림 dismiss + 신규 예약.
- `goAsync()` + `SupervisorJob` + `Dispatchers.IO`로 비동기 DB 작업.

#### `domain/reminder/BootReceiver.kt`
- `ACTION_BOOT_COMPLETED` 수신 → 미래 dueAt이 있는 TODO 전부 재예약.
- `goAsync()` 사용.

---

### service/

#### `service/RecordingForegroundService.kt`
- `foregroundServiceType = microphone`.
- `ACTION_START`: `startForeground(NOTIF_ID, "녹음 중" 알림)` → `START_STICKY`.
- 그 외 intent: `stopForeground()` + `stopSelf()` → `START_NOT_STICKY`.
- `RecorderViewModel`이 `start()` 시 서비스 시작, `cancel()`/`discard()`/`save()` 성공 시 `stopService()`.

---

### widget/

#### `widget/RecordWidget.kt`
- `RecordWidget: GlanceAppWidget` — `provideGlance { WidgetContent(context) }`.
- `WidgetContent`: 브랜드 컬러(BrandTan `#A47663`) 배경 + "🎙 녹음 시작" 텍스트.
- 탭 → `Intent(ACTION_VIEW, "voicenote://recorder")` → MainActivity → `openRecorderFlow=true` → NavHost → RecorderScreen.
- `RecordWidgetReceiver: GlanceAppWidgetReceiver` — `glanceAppWidget = RecordWidget()`.

---

### ui/

#### `ui/navigation/Routes.kt`
- `HOME = "home"`, `RECORDER = "recorder"`, `DETAIL = "detail/{memoId}"`, `SETTINGS = "settings"`.
- `detail(memoId: Long)` 헬퍼로 경로 생성.

#### `ui/navigation/VoiceNoteNavHost.kt`
- `deeplinkMemoId: Long?` + `onDeeplinkConsumed` — 메모 딥링크 처리.
- `openRecorder: Boolean` + `onRecorderOpened` — 위젯/녹음 딥링크 처리.
- 두 파라미터 모두 `LaunchedEffect`로 NavController에 연결.

#### `ui/home/HomeViewModel.kt`
- `combine(observeAll, queryFlow.debounce(150), categoryFilter, sortDesc)` → `HomeUiState`.
- `delete()`: `runCatching` + `Deleted`/`DeleteFailed` 이벤트.
- `undoDelete()`: `restoreMemo()` 호출.
- `togglePin()`, `setQuery()`, `setCategoryFilter()`, `toggleSort()`.

#### `ui/home/HomeScreen.kt`
- `LaunchedEffect(Unit)`: `HomeEvent.Deleted` → Undo 스낵바, `HomeEvent.DeleteFailed` → 에러 스낵바.
- `SectionedMemoList`: 고정/오늘/어제/이번 주/이전 섹션 헤더 + 날짜 범위 계산.
- `SwipeableMemoCard`: `SwipeToDismissBox` — EndToStart 스와이프 → delete.

#### `ui/home/HomeUiState.kt`
- `HomeUiState`: memos, filterCategory, query, sortDesc, availableCategories, isLoading.
- `HomeEvent`: `Deleted(memo)`, `DeleteFailed(message)`.

#### `ui/recorder/RecorderViewModel.kt`
- `@ApplicationContext ctx: Context` — 서비스 시작/종료에 사용.
- `start()`: 상태 초기화 → `startRecordingService()` → `stt.start()`.
- `pause()` / `resume()` / `stop()` — SttEngine에 직접 위임.
- `cancel()` / `discard()`: `stt.cancel()` + `stopRecordingService()`.
- `save()`: 성공 시 `stopRecordingService()` + `saved=true`.
- `onCleared()`: `stt.release()` + `stopRecordingService()` (안전망).
- `handleTicker`: Listening/Partial 상태에서만 초 카운터 작동.

#### `ui/recorder/RecorderScreen.kt`
- `MicVisualizer`: RMS 기반 코어 scale + 3개 동심 펄스 링(Listening) / 호흡 링(Paused) / 정적 링(Idle).
- `RecordingBody`: 마이크 시각화 + 상태 텍스트 + 완료/취소 버튼.
- `PreviewBody`: 편집 가능 TextField + 저장/버리기 버튼.
- 미리보기(`state.previewing=true`) → Detail로 popBackStack은 `state.saved` 감시.

#### `ui/detail/DetailViewModel.kt`
- `combine(observeById, _editing, _editDraft, _saving, _deleted)` → `DetailUiState`.
- `saveEdit()`: draft == originalText 시 편집 모드만 종료(DB 쓰기 불필요).
- `toggleTodo()`, `updateTodoDueAt()`, `togglePin()`, `deleteMemo()`.
- 모든 쓰기 실패 → `DetailEvent.SaveFailed`.

#### `ui/detail/DetailScreen.kt`
- `BackHandler(enabled = state.isEditing)` → 편집 취소(메모 보존).
- `MemoBody`: 날짜 헤더, 재확인 배지, 요약 카드, 원문 카드, 분류/키워드 chips, TODO 체크리스트.
- `TodoRow`: Checkbox + 텍스트 strikethrough 애니메이션 + 마감 시각 + 날짜 편집 버튼.
- `editingDueAtIdx` 로컬 상태로 `TodoDueDialog` 표시 제어.

#### `ui/detail/TodoDueDialog.kt`
- 2단계: DatePickerDialog(날짜) → AlertDialog with TimePicker(시각).
- M3 DatePicker는 UTC 자정 millis → `toUtcStartOfDay()`로 변환.
- `combineDateAndTime()`: UTC DatePicker millis에서 Y/M/D 추출 → 로컬 Calendar에 설정.
- `onClear`: 기존 dueAt이 있을 때만 노출, 탭 시 dueAt=null 저장.

#### `ui/settings/SettingsViewModel.kt`
- `settings.settings.stateIn()` → `Settings` StateFlow.
- 각 toggle/set 함수는 `settings.update { it.copy(...) }`.
- `downloadKoreanModel()`: `stt.triggerLanguageModelDownload("ko-KR")` — API 33+에서 시스템 STT 한국어 모델 다운로드.

#### `ui/theme/Color.kt`
- `BrandTan = #A47663` — primary, 주요 액션/녹음.
- `BrandBlush = #EBD0CA` — primaryContainer, 칩/보조.
- `BrandPaper = #F2F2F2` — 라이트 배경.
- 다크모드: `DarkBackground = #14110F` (흑갈), `DarkOnSurface = #EDE6E1` (따뜻한 오프화이트).

#### `ui/util/TimeFormat.kt`
- `relativeTime(epochMs)`: "방금" / "N분 전" / "오늘 HH:mm" / "어제 HH:mm" / "M월 D일" / "yyyy.M.d".
- `dueTime(epochMs)`: "오늘 HH:mm" / "내일 HH:mm" / "M/d HH:mm".
- `SimpleDateFormat`은 스레드 안전하지 않으므로 `ThreadLocal.withInitial { }` 패턴.

---

### di/ — DI 모듈

#### `di/BindingModule.kt`
- 인터페이스↔구현 `@Binds` 매핑. **구현 교체 시 이 파일만 수정**.
- `@Singleton`: MemoRepository, SttEngine, ReminderScheduler.

#### `di/DatabaseModule.kt`
- `Room.databaseBuilder("voicenote.db")` + `MIGRATION_1_2(pinned 컬럼 추가)`.
- `@Singleton` DB, scope-less DAO.

#### `di/SettingsModule.kt`
- `DataStoreSettingsRepository → SettingsRepository` 바인딩.

---

### 매니페스트

#### `AndroidManifest.xml`

| 선언 | 역할 |
|---|---|
| `RECORD_AUDIO` | 마이크 |
| `POST_NOTIFICATIONS` | API 33+ 알림 |
| `FOREGROUND_SERVICE` + `_MICROPHONE` | 포그라운드 서비스 |
| `SCHEDULE_EXACT_ALARM` | 정확 알람 옵트인 |
| `RECEIVE_BOOT_COMPLETED` | 재부팅 후 알람 재예약 |
| `INTERNET` | 네트워크 STT 폴백 |
| `voicenote://memo/{id}` intent-filter | 리마인더 알림 → 메모 상세 딥링크 |
| `voicenote://recorder` intent-filter | 위젯 탭 → 녹음 화면 딥링크 |
| `RecordingForegroundService` | `foregroundServiceType=microphone` |
| `ReminderReceiver` | 알람 수신 |
| `ReminderActionReceiver` | 완료/미루기 액션 |
| `BootReceiver` | 재부팅 수신 |
| `RecordWidgetReceiver` | Glance 위젯 |

---

## 3. 상태별 파일 현황

| 파일 | 상태 | 비고 |
|---|---|---|
| `domain/stt/AndroidSpeechRecognizerEngine.kt` | DRAFT | STT 재시작 루프, pause/resume 구현됨 |
| `domain/textproc/RuleTextProcessor.kt` | DRAFT | 한국어 하니스로 검증됨 |
| `domain/textproc/KoreanMemoFormatter.kt` | DRAFT | "까" 오탐 edge case 존재 (M5에서 형태소로 해결) |
| `data/repository/MemoRepositoryImpl.kt` | ✅ | 리마인더 생명주기 포함 완전 구현 |
| `data/datastore/SettingsRepository.kt` | ✅ | nextReminderId 영속 포함 |
| `domain/reminder/*` | ✅ | AlarmManager 티어 전략, 액션, 부팅 재예약 |
| `service/RecordingForegroundService.kt` | ✅ | startForeground 구현 (M4) |
| `widget/RecordWidget.kt` | ✅ | Glance 위젯 (M4) |
| `ui/recorder/*` | ✅ | 미리보기/편집/저장/취소, 서비스 연동 |
| `ui/home/*` | ✅ | 검색/필터/정렬/섹션/스와이프/Undo |
| `ui/detail/*` | ✅ | 편집/TODO/핀/삭제/마감 다이얼로그 |
| `ui/settings/*` | ✅ | 6키 설정 + 모델 다운로드 |
| `ui/theme/*` | ✅ | BrandTan 팔레트, 다크모드 |
| `di/*` | ✅ | 완전 배선됨 |
| `AndroidManifest.xml` | ✅ | 위젯/딥링크/서비스 선언 포함 |
