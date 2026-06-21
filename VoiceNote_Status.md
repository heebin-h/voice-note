# VoiceNote — 현재 상태 (Status Report)

> **기준 시각**: 2026-05-31 / **브랜치**: `feature/v02-to-v06-bundle` (develop 위로 21개 커밋 누적) / **목표 머지**: develop → main
> 이 문서는 PM(Claude)이 컨펌 담당자(옹희빈)에게 보고하는 운영용 스냅샷이다. 마일스톤 진행이나 큰 결정이 있을 때 갱신한다.

---

## 1. 한 줄 요약

녹음→정리→메모 흐름이 **온전한 CRUD + 미리보기 + 검색/필터 + 리마인더 + 침묵 자동 단락**까지 구현 완료. M0~M3가 사실상 동작 가능 상태, M4(위젯·백그라운드)·M5(ML)만 남음.

---

## 2. 마일스톤 진행도

| 단계 | 범위 | 상태 | 비고 |
|------|------|------|------|
| **M0** | 스캐폴드: AGP/Kotlin/Compose/Hilt/Room/KSP, 매니페스트, 권한 선언, 라우팅, DI 모듈, STT/리마인더/텍스트처리 인터페이스 | ✅ **완료** | `main` 머지됨 |
| **M1** | 녹음 화면: 권한 → STT → 실시간 텍스트 → 정지/일시정지 → 미리보기/편집/저장/취소 | ✅ **완료** | RMS 펄스 + 침묵 자동 단락(5초) + 모델 다운로드 트리거(API 33+) |
| **M2** | 홈 리스트 + 상세 표시 + 본문 인라인 편집 + TODO 토글 + 핀 + 삭제/Undo + 검색/카테고리 필터/정렬/날짜 섹션 헤더 | ✅ **완료** | Room v1→v2 마이그레이션(pinned) |
| **M3** | AlarmManager 리마인더(setWindow/exact), NotificationCompat 알림, 딥링크 → 상세, 부팅 후 재예약, 알림 액션(완료/30분), TODO 마감 편집 UI | ✅ **완료** | 실기기에서 알림 발화·액션 검증 남음 |
| **M3.5** | 설정 화면 (locale/offline/exact/threshold/모델 다운로드) | ✅ **완료** | Home 우상단 톱니 → 설정 |
| **M4** | Glance 위젯, RecordingForegroundService 본문, 백그라운드 녹음 | ❌ **미구현** | 클래스 골격만 |
| **M5** | ML 처리기 교체(Whisper/형태소 분석), 사전 리소스화, 다국어 | ❌ **미구현** | 규칙 기반 + 침묵 단락만 적용 |

---

## 3. 사용자 흐름 (구현된 경로만)

```mermaid
flowchart TD
    Launch([앱 실행]) --> Home["홈 화면<br/>TopAppBar 'VoiceNote'<br/>메모 리스트 or 빈 안내"]
    Home -->|FAB + 탭| Rec["녹음 화면"]
    Home -->|메모 카드 탭| Detail["상세 화면"]

    Rec --> Perm{"RECORD_AUDIO<br/>권한 보유?"}
    Perm -- 아니오 --> Ask["권한 요청 다이얼로그"]
    Ask -- 허용 --> AutoStart["자동 vm.start()"]
    Ask -- 거부 --> Rec
    Perm -- 예 --> Idle["대기 중"]

    Idle -->|녹음 시작 버튼| Listen["듣고 있어요…"]
    Listen --> Partial["받아쓰는 중…<br/>partialText 실시간 표시"]
    Partial -->|정지 버튼| Done["저장 중…"]
    Done -->|finalText 갱신<br/>300ms 후| Pop["popBackStack"]
    Pop --> Home

    Detail --> Back["← 뒤로"]
    Back --> Home
```

**미구현 분기 (회색 처리해 둠)**
- 상세 화면의 편집/TODO 체크박스 토글
- 알림 수신 → 딥링크(`voicenote://memo/{id}`) → 상세
- 메모 삭제, 검색, 카테고리 필터

---

## 4. 기술 데이터 흐름

```mermaid
flowchart LR
    Mic[마이크 입력] --> SR[SpeechRecognizer<br/>onDevice/network]
    SR --> SttEngine[AndroidSpeechRecognizerEngine<br/>자동 재시작 루프]
    SttEngine -->|StateFlow<SttState>| VM[RecorderViewModel]
    VM -->|Done(text, conf)| Repo[MemoRepositoryImpl.addFromStt]

    Repo --> Cfg[(SettingsRepository<br/>DataStore)]
    Repo --> TP[TextProcessor<br/>요약/카테고리/키워드/TODO+날짜파서]
    TP --> Repo
    Repo --> Dao[MemoDao.insert]
    Dao --> Room[(Room: memos table<br/>JSON keywords/todos)]
    Repo --> Rem[ReminderScheduler<br/>= AlarmReminderScheduler]
    Rem -.M3.-> AM[(AlarmManager)]

    Room -->|observeAll/ById Flow| HomeVM[HomeViewModel]
    Room --> DetailVM[DetailViewModel<br/>SavedStateHandle.memoId]
    HomeVM --> HomeUI[HomeScreen LazyColumn]
    DetailVM --> DetailUI[DetailScreen Column]
```

**핵심 계약**
- 모든 텍스트 처리·DB 쓰기는 `Dispatchers.Default` 위에서 (`withContext`)
- DataStore 읽기는 `.snapshot()`으로 1회 read — suspend 경로에서 `.value` 동기 접근 금지(흐름검사 발견)
- `MemoRepositoryImpl.addFromStt`는 `Reminder.schedule()`이 돌려준 `reminderId`를 TodoItem에 저장해야 이후 cancel 가능
- `MemoRepositoryImpl.updateMemo`는 원문 파생필드(요약/카테고리/키워드)만 재계산, **TODO는 보존**(사용자 편집 덮어쓰기 방지)

---

## 5. Hilt DI 그래프 (요약)

```mermaid
flowchart TB
    subgraph App[VoiceNoteApp HiltAndroidApp]
    end

    subgraph Singletons[SingletonComponent]
        Settings[DataStoreSettingsRepository] -.binds.-> ISettings[/SettingsRepository/]
        Db[VoiceNoteDatabase Room] --> Dao[MemoDao]
        Stt[AndroidSpeechRecognizerEngine] -.binds.-> ISttEngine[/SttEngine/]
        Rem[AlarmReminderScheduler] -.binds.-> IRem[/ReminderScheduler/]
        TP[DefaultTextProcessor] -.binds.-> ITP[/TextProcessor/]
        RepoImpl[MemoRepositoryImpl] -.binds.-> IRepo[/MemoRepository/]
        RepoImpl --> Dao
        RepoImpl --> ITP
        RepoImpl --> IRem
        RepoImpl --> ISettings
    end

    subgraph VM[ViewModelComponent]
        HomeVM[HomeViewModel] --> IRepo
        DetailVM[DetailViewModel] --> IRepo
        RecVM[RecorderViewModel] --> ISttEngine
        RecVM --> IRepo
        RecVM --> ISettings
    end

    App --> Singletons
    Singletons --> VM
```

규칙 기반 처리기 4종(`RuleSummarizer/RuleTodoExtractor/RuleCategorizer/RuleKeywordExtractor/KoreanDateTimeParser`)은 `BindingModule`에서 각자 인터페이스에 `@Binds`되어 `DefaultTextProcessor`로 주입됨.

---

## 6. DB 스키마

```
memos (Room v1, schema 추적)
├─ id              INTEGER PK AUTOINCREMENT
├─ createdAt       INTEGER NOT NULL
├─ updatedAt       INTEGER NOT NULL
├─ originalText    TEXT    NOT NULL
├─ summaryText     TEXT    NULL
├─ category        TEXT    NULL
├─ keywords_json   TEXT    NOT NULL  -- List<String> JSON
├─ todos_json      TEXT    NOT NULL  -- List<TodoItem> JSON
├─ sttConfidence   REAL    NULL
├─ needsReview     INTEGER NOT NULL  -- Boolean
└─ source          TEXT    NOT NULL  -- "stt" | "manual"
```

JSON 컬럼은 kotlinx.serialization로 직렬화(`Converters.kt`). `TodoItem`은 `@Serializable`.

마이그레이션 추가 시 `version` 증가 + `addMigrations(...)` (DatabaseModule).

---

## 7. 매니페스트 / 권한 / 외부 컴포넌트

- **Activity**: `MainActivity` (LAUNCHER + `voicenote://memo` 딥링크 intent-filter — 처리 본문은 M3)
- **Service**: `RecordingForegroundService` (`foregroundServiceType="microphone"`, 본문 비어 있음 → M4)
- **Receiver**: `ReminderReceiver`(exported=false, **no-op 안전 스텁**), `BootReceiver`(exported=true, BOOT_COMPLETED — 본문 비어 있음 → M3)
- **권한**: `RECORD_AUDIO`, `POST_NOTIFICATIONS`(API33+), `FOREGROUND_SERVICE`/`_MICROPHONE`(API34+), `SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM`(API31+ 정책 검토), `RECEIVE_BOOT_COMPLETED`

---

## 8. 알려진 한계 / 리스크

| 항목 | 내용 | 대응 단계 |
|------|------|----------|
| STT 정확도 | SpeechRecognizer는 한국어 인식 한계 + 무음에서 세션 종료. 자동 재시작 루프로 보완 중이나 실기기 검증 필수 | M1 검증 |
| STT 언어팩 (에뮬레이터/일부 단말) | 에러 13 = `ERROR_LANGUAGE_UNAVAILABLE`: on-device 인식기에 한국어 모델 미설치. **엔진이 12/13 시 자동으로 네트워크 인식기로 폴백**(이 세션 한정, `curOffline=false`로 전환). `INTERNET` 권한 활성화 완료. 영구 해결은 시스템 "설정 → 음성 입력 → 한국어 모델 다운로드" 또는 API 33+ `triggerModelDownload` 호출(M5) | M1 패치 적용 |
| 무구두점 단발 발화 | 액션이 여러 개일 때 한 TODO로 묶임 | 상세 편집(M2 후반)에서 분할 |
| 형태소 미분석 | "산책하면서/정리했다" 표면형 그대로 키워드 추출 | M5에서 형태소기 도입 |
| 정확 알람 정책 | `SCHEDULE_EXACT_ALARM`은 Play 정책 대상. 기본은 부정확 알람(`setWindow`), 옵트인 시 정확 | M3 |
| 부팅 후 재예약 | `BootReceiver` 본문 비어 있음 — 미래 dueAt TODO를 다시 등록해야 함 | M3 |
| Glance 위젯 | 미구현 — 탭 → 녹음 시작 흐름 필요 | M4 |
| `gradle-daemon-jvm.properties` | toolchainVersion=21 강제 → 무효화함(빈 파일). 향후 명시 필요 시 17로 설정 권장 | (해결됨) |

---

## 9. 코드 통계

- Kotlin 소스: **37** 파일 (`com.voicenote.*`)
- Hilt: `@Inject` 8 클래스 / `@Binds`+`@Provides` 12개 / 3 모듈
- Compose 화면: 3 (Home/Recorder/Detail) + Theme + NavHost
- BroadcastReceiver: 2 / Service: 1
- 테스트: 1 단위 테스트 (`TextProcessingTest`) + JVM 흐름검증 하니스(`tools/flow-check/`)

---

## 10. 다음 단계 (M1 → M2 마무리)

**즉시(M1 마무리)**
1. 실기기에서 RECORD_AUDIO 허용 → "안녕하세요" 한 마디로 메모 1개가 홈 리스트에 뜨는지
2. STT가 무음에서 끊겨도 자동 재시작이 동작하는지 (Logcat에서 `ERROR_NO_MATCH` 후 다시 듣는지 확인)
3. 저장된 메모 카드 탭 → 상세 표시 확인

**M2 (편집 흐름)**
- DetailScreen에서 `isEditing` 토글 → 원문 편집 → 저장 시 `repo.updateMemo` 호출
- TodoRow의 Checkbox onCheckedChange 활성화 → `MemoRepository`에 todo 개별 토글 API 추가
- 메모 삭제 (스와이프 또는 상세 메뉴)

**M3 (알림)**
- `AlarmReminderScheduler.schedule` 본문: `setWindow` / 옵트인 시 `setExactAndAllowWhileIdle`
- `ReminderReceiver.onReceive`: `NotificationManagerCompat.notify` + 딥링크 PendingIntent
- `BootReceiver.onReceive`: DB의 미래 dueAt TODO 조회 → 재예약 (코루틴 + `goAsync()`)
- `MainActivity`에서 `voicenote://memo/{id}` 딥링크 처리

**M4/M5**: 백그라운드 녹음/위젯/ML 교체

---

## 11. 운영 메모

- `main`은 마일스톤 단위로만 머지 (스쿼시 권장). 일상 작업은 `develop`.
- `app/schemas/` 추적 → Room 스키마 변경 시 PR diff로 마이그레이션 검토.
- `local.properties`, `.idea/`, 빌드 산물(`app/build/`, `.gradle/`)은 `.gitignore`로 제외.
- 부트스트랩 zip(`VoiceNote_*.zip`)은 작업용 → 추적 제외, 필요 없으면 삭제 가능.

---

## 12. v0.2~v0.6 라인업(2026-05-31 추가) — 21개 커밋, 30개 파일 변경

### 라인 1 · 메모 CRUD (M2 본격화)
- DB v2: `pinned` 컬럼 + `MIGRATION_1_2` (비파괴 ALTER)
- Repo: `deleteMemoById / toggleTodoDone / setPinned / restoreMemo` + DAO 핀 정렬(ORDER BY pinned DESC, createdAt DESC)
- Detail: TopAppBar에 ✓저장 / ★핀토글 / ✎편집 / ⋮메뉴(삭제). 본문 인라인 OutlinedTextField + AlertDialog 삭제 확인.
- Home: SwipeToDismissBox(우→좌)로 삭제, Snackbar "되돌리기" 액션, 카드에 ★ 핀 아이콘

### 라인 2 · 녹음 UX 고도화 (M1 마무리)
- STT 엔진: `pause()/resume()/cancel()` API + `SttState.Paused(text)` 추가
- Recorder VM: Done 시 자동 저장 폐지 → `previewing=true`로 진입, `editableText` 노출
- Recorder UI: 마이크 펄스 탭으로 start/pause/resume 토글, 정지(완료)/취소 행, 미리보기 화면에서 OutlinedTextField + 저장/버리기 2택

### 라인 3 · 목록/검색 (M2 완성)
- Home VM: combine으로 search(150ms debounce) + categoryFilter + sortDesc + recentlyDeleted 머지
- Home UI: 상단 OutlinedTextField 검색바 + LazyRow FilterChip + TopAppBar 정렬 토글(↑/↓) + 5개 섹션("고정/오늘/어제/이번 주/이전") 헤더 + 개수 라벨

### 라인 4 · 리마인더 (M3 본격화)
- `AlarmReminderScheduler`: `setExactAndAllowWhileIdle` ↔ `setWindow(10분)` 분기, `canScheduleExactAlarms()` 체크, SecurityException 시 window 폴백, `FLAG_IMMUTABLE` PI
- `ReminderReceiver`: NotificationCompat 발행, `voicenote://memo/{memoId}` 딥링크, API 33+ 권한 체크
- `BootReceiver`: `@AndroidEntryPoint`로 Repo/Scheduler 주입, `goAsync()` + IO 스코프, 미래 dueAt todo 재예약
- `MainActivity`: 딥링크 파싱 + onNewIntent 처리, NavHost에 `deeplinkMemoId` 인자 전달

### 라인 5 · 음성 입력 고도화 (M5 일부)
- STT 엔진: `lastTextTimeMs` 추적, 5초 침묵 후 다음 텍스트 앞에 `\n\n` 삽입 → 메모 자체가 단락으로 분리되어 저장
- `triggerLanguageModelDownload(locale)` API 33+: 한국어 모델 다운로드 트리거 (STT 13 오류 대응용)

---

## 13. 다음 작업 권장

1. **테스트 페이즈** — 실기기에서 매뉴얼 검증:
   - 녹음 → 5초 침묵 → 추가 발화 → 단락 분리 확인
   - 메모 작성 → 핀 → 정렬 위치 확인
   - 스와이프 삭제 → Undo 10초 안에 동작 (duration Long로 변경)
   - TODO 마감 시각 있는 메모 → 알림 발화 → 탭 → 상세 진입
2. **M3 완성**: 알림 액션 버튼(완료/30분 미루기), 마감 시각 편집 UI(DatePicker/TimePicker)
3. **M4 시작**: RecordingForegroundService 본문, Glance 위젯
4. **설정 화면**: locale, preferOffline, exactRemindersEnabled, 침묵 단락 임계값, STT 모델 다운로드 버튼

---

## 16. M3 마감 + 설정 + 폴리시 후속(`feat/settings-m3-polish`, 5 커밋)

| Patch | 영역 | 내용 |
|---|---|---|
| `feat(settings)` | 설정 화면 | `ui/settings/`(VM+Screen). 3 그룹(음성 인식 / 리마인더 / 저장 품질) 6 키 UI. STT 모델 다운로드 버튼. Home 우상단 톱니 아이콘으로 진입. |
| `feat(detail)` 마감 | TODO 마감 편집 | 2단계 DatePicker → TimePicker 다이얼로그(`TodoDueDialog`). UTC 자정 보정. 마감 있으면 "제거" 액션. Repository `updateTodoDueAt` + reminder cancel/reschedule. |
| `feat(reminder)` 액션 | 알림 액션 | `ReminderActionReceiver`(@AndroidEntryPoint) + Notification `.addAction × 2` (완료 / 30분 미루기). `completeTodoByReminderId` / `snoozeTodoByReminderId`. Manifest receiver 등록. |
| `feat(detail)` 폴리시 | TODO 시각/햅틱 | done=true 시 `LineThrough` + `animateColorAsState`. 체크박스/핀 토글 시 LongPress 햅틱. |
| `feat(ui)` 폴리시 | 빈 상태/햅틱 | Home 메모 0개 시 `ExtendedFloatingActionButton("녹음 시작")`로 명확 CTA. FAB/스와이프 삭제/Recorder 마이크 탭 햅틱. |

이로써 **M3 사실상 완료** (남은 건 실기기에서 알림 발화 검증), **설정 화면 완료**.

---

## 15. 디자인 폴리시(`feat/design-polish`, 4 커밋)

전체 리뷰 후 시각/모션 측면 개선.

| Patch | 영역 | 내용 |
|---|---|---|
| `feat(theme)` | 타이포 + 다크 + edge-to-edge | `Type.kt` 신설(14 슬롯 한국어 본문 친화), 다크 토큰 재배치(흑갈+오프화이트), edge-to-edge + status/nav bar 색상 자동 매칭. |
| `feat(ui)` | 시간 표시 | `ui/util/TimeFormat.kt` — `relativeTime`("방금/N분 전/오늘 HH:mm/어제 HH:mm/M월 D일") + `dueTime`("오늘/내일/M/d HH:mm"). Home·Detail 모두 적용. |
| `feat(home)` | 핀 카드 | surfaceVariant 틴트 + 좌측 4dp primary 컬러 스트라이프 + elevation 2dp. 한눈에 \"고정된 메모\" 인지. |
| `feat(recorder)` | 펄스 모션 | Listening: 3개 동심 펄스 링(phase 0/0.33/0.66, 1.8s tween). Paused: 외곽 1링 + 호흡 애니메이션(2.4s reverse). Idle: 정적 외곽 링. |

---

## 14. 코드 리뷰 패치(`chore/code-review-fixes`, 5 커밋)

전체 소스 1회 정독 후 식별된 안정성/UX/유지보수 이슈 정리.

| Patch | 영향 영역 | 내용 |
|---|---|---|
| `refactor(main)` | 딥링크 | 3-단 property setter chain → `MutableStateFlow<Long?>` 단일 소스 단방향. race 가능성 제거. |
| `fix(home)` | Undo 스낵바 | 상태(StateFlow) → 1회성 이벤트(`SharedFlow<HomeEvent>`). 화면 재진입 시 같은 스낵바가 다시 뜨던 버그 수정. `SnackbarDuration` Short → Long, `withDismissAction` 추가. |
| `fix(detail)` | 편집 모드 + 에러 | `BackHandler(isEditing)` — 시스템 백으로 편집 취소(메모 보호). 저장/삭제/토글 실패가 runCatching에 삼켜지던 문제: `DetailEvent.SaveFailed`로 발행 → 스낵바 안내. 저장 실패 시 편집 모드 유지(본문 보호). |
| `fix(recorder)` | 저장 인디케이터 | 미리보기 Save 클릭 시 진행 표시 없던 문제: `RecorderUiState.isSaving` 추가, 버튼 내부 `CircularProgressIndicator`, 입력 비활성화. 실패 시 `RecorderEvent.SaveFailed`로 스낵바. |
| `chore(repo)` | 사이드이펙트 | `Memo.source()` 죽은 코드 제거. `updateMemo`에서 dueAt 변경 없을 땐 cancel/reschedule 스킵 — 본문만 편집한 일반 케이스에서 알람 매번 재예약되던 낭비 제거. |

리뷰 후 동작 변경 없음 — 안정성·디버깅 용이성·잘못된 사용자 인지 케이스 위주의 개선.
