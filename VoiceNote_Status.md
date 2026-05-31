# VoiceNote — 현재 상태 (Status Report)

> **기준 시각**: 2026-05-31 / **브랜치**: `develop` / **마지막 커밋**: `58ff1cf` (M0)
> 이 문서는 PM(Claude)이 컨펌 담당자(옹희빈)에게 보고하는 운영용 스냅샷이다. 마일스톤 진행이나 큰 결정이 있을 때 갱신한다.

---

## 1. 한 줄 요약

빌드/설치 OK. 앱 실행 시 흰 화면이 아닌 정상 UI(홈/녹음/상세) 표시. **메모 작성 흐름의 골격(녹음 → STT → 저장 → 리스트)이 화면 단위로 동작**. STT 실인식·알림·위젯은 실기기/추가 구현 단계.

---

## 2. 마일스톤 진행도

| 단계 | 범위 | 상태 | 비고 |
|------|------|------|------|
| **M0** | 스캐폴드: AGP/Kotlin/Compose/Hilt/Room/KSP, 매니페스트, 권한 선언, 라우팅, DI 모듈, STT/리마인더/텍스트처리 인터페이스 | ✅ **완료** | `main` 머지됨 |
| **M1** | 녹음 화면: 권한 → STT → 실시간 텍스트 → 정지 → 자동 저장 → 홈 복귀 | 🟡 **화면 골격 OK** | 실기기에서 STT 실인식 검증 남음 |
| **M2** | 홈 리스트 카드, 상세 화면 표시, 메모 편집(원문/TODO 토글/마감 조정) | 🟠 **표시까지 OK** | 편집·TODO 체크박스·삭제 미구현 |
| **M3** | AlarmManager 기반 리마인더(예약/취소/부팅 후 재예약), 알림 채널 + 딥링크 | ❌ **미구현** | 채널 생성·매니페스트만, 실제 스케줄/Receiver 본문 비어 있음 |
| **M4** | Glance 위젯, RecordingForegroundService 본문, 백그라운드 녹음 | ❌ **미구현** | 클래스 골격만 |
| **M5** | ML 처리기 교체(Whisper/형태소 분석), 사전 리소스화, 다국어 | ❌ **미구현** | 규칙 기반으로 동작 중 |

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
