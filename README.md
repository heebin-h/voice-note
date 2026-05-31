# VoiceNote — 프로젝트 스캐폴드

음성 저널 + TODO 리마인더 Android 앱. 기술 스펙은 `VoiceNote_Tech_Spec.md` 참조.

## 무엇이 들어 있나
컴파일 가능한 완성 코드가 아니라 **아키텍처 골격(스켈레톤)** 입니다. 클래스/인터페이스 구조, DI 배선, 빌드 설정이 잡혀 있고, 실제 로직 자리는 `TODO()` / `// TODO`로 표시돼 있습니다. 각 파일 주석의 `(스펙 §N)` 표기는 스펙 문서의 해당 절을 가리킵니다.

## Android Studio에서 열기
1. Android Studio 최신 안정판(Koala 이상) 설치.
2. 이 폴더를 `Open` (Import 아님).
3. `gradle/libs.versions.toml`의 버전을 **현재 최신 안정 BOM/AGP**로 맞춥니다(값은 합리적 기본값일 뿐, 부트스트랩 시점 기준으로 갱신 권장).
4. Gradle Sync → 누락 SDK 설치.
5. `TODO()` 채우기 시작. 권장 순서는 스펙 §15 로드맵(M0→M5).

> Gradle Wrapper(`gradlew`, `gradle/wrapper/`)는 포함하지 않았습니다. Android Studio가 프로젝트 열 때 생성하거나, `gradle wrapper` 실행으로 추가하세요.

## 구조 (스펙 §3.2)
```
app/src/main/java/com/voicenote/
├─ di/                DI 배선 (DatabaseModule, BindingModule)
├─ data/
│  ├─ db/             Room: VoiceNoteDatabase, MemoDao, Converters(JSON)
│  ├─ model/          MemoEntity, Memo(도메인), TodoItem + 매퍼
│  ├─ datastore/      Settings(DataStore)
│  └─ repository/     MemoRepository(+Impl) — SSOT, 후처리/리마인더 오케스트레이션
├─ domain/
│  ├─ stt/            SttEngine + AndroidSpeechRecognizerEngine
│  ├─ textproc/       Summarizer/TodoExtractor/Categorizer/KeywordExtractor/DateTimeParser + Rule 구현
│  └─ reminder/       ReminderScheduler + Alarm 구현 + Reminder/Boot Receiver
├─ ui/                theme / navigation / home / recorder / detail (Screen+ViewModel+UiState)
├─ service/           RecordingForegroundService (백그라운드 녹음)
└─ widget/            Glance 위젯 (M4)
```

## 구현 시작점 (의존성 순서)
1. `Converters`, `MemoEntity`, `MemoDao`, `VoiceNoteDatabase` — 저장 동작 확인(인메모리 Room 테스트).
2. `AndroidSpeechRecognizerEngine.start/stop` — STT 부분 결과 수신.
3. `RecorderViewModel` → `MemoRepositoryImpl.addFromStt` — 녹음→저장 1차 플로우.
4. `RuleTodoExtractor`(이미 1차 구현됨) 외 나머지 처리기 `TODO()` 채우기.
5. `KoreanDateTimeParser` → `AlarmReminderScheduler` — 리마인더(M3).

## 교체 포인트
구현 교체는 `di/BindingModule.kt`의 `@Binds`만 수정하면 됩니다.
- STT: `AndroidSpeechRecognizerEngine` → Whisper 엔진
- 분류/키워드: `Rule*` → ML 구현

## 초안(DRAFT) 코드와 흐름 검사
M1 핵심 경로 일부는 `TODO()`가 아니라 **검증된 초안 코드**로 채워져 있습니다(파일 상단 `[DRAFT]` 표기).
- 텍스트 처리/STT/저장 경로의 동작 흐름 검사 결과: `VoiceNote_Flow_Inspection.md`
- 검사에 쓴 실행 하니스: `tools/flow-check/`
- 검증 케이스는 `app/src/test/java/com/voicenote/TextProcessingTest.kt`에 고정됨

DRAFT 코드는 Android 환경에서 빌드/실측되지 않았습니다. `VoiceNote_Flow_Inspection.md` 6장의
"실기기 확인 항목"을 반드시 점검하세요.
