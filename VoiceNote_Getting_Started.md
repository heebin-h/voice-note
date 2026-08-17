# VoiceNote — 노트북 작업 체크리스트 (Getting Started)

> 노트북이 준비되면 **위에서부터 순서대로** 따라가면 된다. 각 단계는 "끝났다고 볼 수 있는 기준(✓ 확인)"을 포함한다.
> 막히면 같은 폴더의 `VoiceNote_Implementation_Guide.md`(어떻게)와 `VoiceNote_Flow_Inspection.md`(검증·함정)를 참조.

---

## STEP 0. 도구 설치 (한 번만)

- [ ] **Android Studio** 최신 안정판 설치 (JDK가 함께 번들됨 — 별도 JDK 설치 불필요)
- [ ] Android Studio 실행 → **SDK Manager**에서 설치:
  - [ ] Android SDK Platform **35**(컴파일/타깃) + **26**(최소 지원) 정도
  - [ ] Android SDK Build-Tools, Platform-Tools
  - [ ] (에뮬레이터 쓸 경우) 시스템 이미지 1개 + Android Emulator
- [ ] 실기기로 테스트할 거면: 폰에서 **개발자 옵션 → USB 디버깅** 켜기

> 참고: 이 앱은 STT(음성 인식)·마이크·알림을 쓴다. **에뮬레이터는 마이크/STT 동작이 제한적**이므로, 가능하면 **실제 안드로이드 폰**으로 테스트하는 걸 강력 권장(흐름 검사 6장의 실기기 확인 항목들 때문).

---

## STEP 1. 프로젝트 열기

- [ ] `VoiceNote_scaffold.zip` 압축 해제
- [ ] Android Studio → **Open** (New가 아니라 Open) → `VoiceNote` 폴더 선택
- [ ] ✓ 확인: 프로젝트 트리에 `app/`, `gradle/libs.versions.toml`가 보임

---

## STEP 2. 버전 고정 & Gradle Wrapper

스캐폴드의 버전은 **합리적 기본값**이라, 여는 시점의 최신 안정판으로 맞춘다.

- [ ] `gradle/libs.versions.toml` 열기 → AGP / Kotlin / KSP / Compose BOM / Hilt 버전을 **현재 최신 안정판**으로 점검·수정
  - AGP와 Android Studio 버전은 호환표가 있으니, Studio가 권장하는 AGP로 맞추는 게 안전
  - KSP 버전은 **Kotlin 버전과 짝**이 맞아야 함 (`<kotlin>-<ksp>` 형식)
- [ ] **Gradle Wrapper 생성** (zip에 미포함):
  - Studio가 열 때 자동 제안하면 수락, 또는 터미널에서 `gradle wrapper` 실행
  - [ ] ✓ 확인: `gradlew`, `gradle/wrapper/gradle-wrapper.properties` 생성됨

---

## STEP 3. 첫 빌드 (Gradle Sync)

- [ ] **Sync Project with Gradle Files** 실행
- [ ] 누락 SDK/플러그인 설치 제안이 뜨면 수락
- [ ] ✓ 확인: Sync 성공, 빨간 에러 없음
- [ ] (에러 시 흔한 원인) Kotlin↔KSP 버전 불일치 / AGP↔Studio 불일치 / minSdk·compileSdk 미설치

---

## STEP 4. 단위 테스트부터 통과 (실기기 불필요)

가장 먼저 **순수 로직**이 돌아가는지 확인한다. 이미 검증 케이스가 들어 있다.

- [ ] `app/src/test/java/com/voicenote/TextProcessingTest.kt` 실행
- [ ] ✓ 확인: 6개 테스트 통과 (특히 `보고서` 회귀, 트리거-근접 날짜)
- [ ] (선택) `tools/flow-check/`의 Java 하니스도 돌려보면 한국어 입력 동작을 눈으로 확인 가능
  - `LANG=C.UTF-8 java -Dstdout.encoding=UTF-8 FlowCheck2.java`

> 여기까지가 "환경이 살아있다"의 최소 증거. 실기기 없이도 도달 가능.

---

## STEP 5. 빈 앱 실행 (UI 골격)

- [ ] 에뮬레이터 또는 실기기 연결 → **Run 'app'**
- [ ] ✓ 확인: 앱이 켜지고 홈 화면(빈 리스트/FAB 자리)이 뜸
- [ ] (현재 UI 화면들은 골격이라 동작은 비어 있음 — 정상)

---

## STEP 6. 구현 시작 (의존성 순서대로)

> 전체 로드맵은 스펙 §15. 여기서는 **노트북에서 손댈 순서와 검증 게이트**만.
> 각 항목 끝의 (파일)은 손댈 위치. `[DRAFT]`는 이미 초안이 있으니 다듬기, 그 외는 `TODO()` 채우기.

### M1 — 핵심 기록 (가장 먼저)
- [ ] **저장 경로 확인**: in-memory Room으로 DAO 테스트 작성 → insert/observe 동작 (data/db) 
  - ✓ 게이트: 메모 1건 insert 후 `observeAll`로 회수됨
- [ ] **STT 엔진 실기기 검증** `[DRAFT]` (domain/stt/AndroidSpeechRecognizerEngine.kt)
  - ✓ 게이트: 말하면 부분 결과가 화면에 실시간 표시, 무음 후에도 끊기지 않고 누적
  - ⚠ 흐름검사 6장: 재시작 BUSY 빈도/지연(250ms) 튜닝, 단어 누락·중복 관찰
- [ ] **권한 흐름** (ui/recorder/RecorderScreen.kt): RECORD_AUDIO 요청/거부/영구거부
- [ ] **녹음→저장 연결** `[DRAFT]` (RecorderViewModel → MemoRepositoryImpl.addFromStt)
  - ✓ 게이트: 종료 시 메모가 홈 리스트에 나타남, needsReview면 배지

### M2 — 후처리 (대부분 초안 있음, 실데이터로 다듬기)
- [ ] 요약/키워드/카테고리/날짜 파서 `[DRAFT]` (domain/textproc/RuleTextProcessor.kt)
  - ✓ 게이트: 실제 음성 메모로 TODO/카테고리/요약이 그럴듯하게 나옴
  - ⚠ 한계(흐름검사 4장): 무구두점 다중 액션, 맨 "3시" 모호성 — 상세 화면 편집으로 보완
- [ ] 편집 후 재처리 (ui/detail/*)

### M3 — 리마인더 (아직 TODO(), 권한 정책 주의)
- [ ] 알림 채널 생성 (VoiceNoteApp.onCreate) + POST_NOTIFICATIONS 권한
- [ ] **티어 전략 구현** (domain/reminder/AlarmReminderScheduler.kt) — 구현가이드 §4.2
  - 기본: 부정확 알람(권한 불필요) / 옵트인: 정확 알람(canScheduleExactAlarms 확인)
- [ ] 알림 표시·액션·딥링크 (ReminderReceiver.kt) + 부팅 재예약 (BootReceiver.kt)
  - ✓ 게이트: "내일 3시" TODO가 해당 시점에 알림으로 뜨고, 탭하면 메모 상세로 이동

### M4 — 확장
- [ ] 백그라운드 녹음 FGS — ⚠ **앱이 포그라운드일 때만 시작**(구현가이드 §3.2)
- [ ] 검색/필터, Glance 위젯

### M5 — 고도화
- [ ] 온디바이스/Whisper STT 교체, 형태소 분석 키워드, (선택) 동기화

---

## STEP 7. 진행 중 계속 점검할 것

- [ ] **실기기 확인 항목**(흐름검사 6장)을 기능 붙일 때마다 하나씩 체크
- [ ] 권한 거부/영구거부 UX (마이크, 알림, 정확알람)
- [ ] 한국어 입력 다양하게 넣어보며 후처리 품질 메모 → 사전/규칙 보강

---

## 막혔을 때 어디를 보나
- "이게 무슨 앱이고 뭘 만들지" → `VoiceNote_Tech_Spec.md`
- "이 API 어떻게 쓰지 / 왜 이렇게" → `VoiceNote_Implementation_Guide.md`
- "이 로직 맞나 / 함정 뭐였지" → `VoiceNote_Flow_Inspection.md`
- "지금 뭘 해야 하지" → (이 문서) + `VoiceNote_Dev_Guide.md`

준비되면 알려줘. 노트북 환경/에러 메시지 주면 그 자리에서 같이 풀자.
