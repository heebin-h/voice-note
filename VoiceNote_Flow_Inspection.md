# VoiceNote — 동작 흐름 검사 보고서 (Flow Inspection v1.0)

> M1 핵심 경로(녹음 → STT → 후처리 → 저장 → 표시)의 **초안 코드를 작성하면서 실행 흐름을 검사**한 기록.
> 순수 로직(텍스트 처리·날짜 파싱·직렬화)은 JVM 하니스로 **실제 실행**해 검증했고, Android 프레임워크에
> 의존하는 부분(STT 콜백, 포그라운드 서비스, 알람)은 코드 추적으로 함정을 점검했다.

## 0. 검사 방법과 한계

- 이 환경에는 Android SDK/에뮬레이터가 없고 코틀린 컴파일러도 받을 수 없었다(릴리스 호스트 차단).
- 그래서 **텍스트 처리 파이프라인의 코틀린 로직을 Java로 1:1 이식**해 JDK 21로 실행했다. 코틀린 정규식·문자열은 `java.util.regex` 기반이라 분리/매칭 동작이 동일하다. 하니스: `check/FlowCheck.java`, `check/FlowCheck2.java`.
- **실측 불가(실기기 QA 필요)**: SpeechRecognizer 실제 인식 품질, 세션 재시작 타이밍, 포그라운드 서비스 시작 제약, AlarmManager 실제 발화. 아래 6장에 목록화.

## 1. M1 엔드투엔드 흐름 (의도한 동작)

```
RecorderScreen ─tap─▶ 권한확인 ─▶ RecorderViewModel.start()
   └▶ SttEngine.start(locale, offline)
        └▶ beginSession() → Listening
             ├─ onPartialResults → SttState.Partial(누적+부분) → UI 실시간 표시
             └─ onResults(무음 종료) → 버퍼에 append → keepListening? → restartSoon() ↺
   user tap stop ─▶ SttEngine.stop() (keepListening=false) ─▶ 마지막 onResults ─▶ finishDone()
        └▶ SttState.Done(text, confidence)
RecorderViewModel.collect(Done) ─▶ onTranscribed ─▶ repo.addFromStt(text, conf)
   └▶ [Default] settings.snapshot() → textProcessor.process → MemoEntity → dao.insert(suspend)
        └▶ autoSchedule? dueAt 있는 TODO → reminder.schedule
HomeViewModel.observeAll(Flow) ─▶ 새 메모 카드 표시 (needsReview면 배지)
```

## 2. 발견·수정한 버그 (증거 포함)

### 🔴 B1. STT 출력엔 구두점이 없어 문장 분리가 붕괴 → TODO/날짜 동시 오류 (치명)
- **현상**: 초기 분리기는 `. ! ? \n` 뒤에서만 분리. 그러나 SpeechRecognizer 결과는 구두점이 거의 없다. 무구두점 입력이 통째로 한 절이 되어, 트리거가 하나라도 있으면 **발화 전체가 TODO 1개**가 된다.
- **증거**(FlowCheck, s2 무구두점):
  - `s2 todos v1 -> [내일 오전에 회의 준비 해야 하고 마트에서 장보기 할 것]`  ← 두 할 일이 한 덩어리
- **연쇄 버그(B2)**: 한 메모에 "오늘"과 "내일"이 함께 있으면 날짜 파서가 앞의 단어를 집어 **엉뚱한 날짜**가 된다.
  - `s1(내일) -> day+0 ...`  ← '내일 우유 구매'인데 '오늘'로 파싱됨
- **수정**:
  1. 분리기를 "구두점/줄바꿈 + **다음절 연결어**(그리고/그다음/그러고…)"로 확장하되, 단일음절(고/서/며)은 제외.
  2. 날짜는 **트리거 직전 구간**에서 **트리거에 가장 가까운(뒤쪽) 날짜어**를 채택.
- **검증 후**(FlowCheck2):
  - `s1 (내일 우유 구매 → 내일) -> day+1 ...`  ✅ 날짜 정정
  - `s8(그리고) -> [회의 자료 정리하고, 내일 3시에 김부장 보고 준비 해야]` → TODO는 트리거 있는 절만 채택 ✅

### 🔴 B?. 단어 내부 음절에서 오분리 ("보고**서**")
- **현상**: 연결어 보조 분리를 단일음절까지 허용하면 "보고서"의 '서', "사고/광고"의 '고' 등 **단어 속 음절**에서 잘못 끊긴다.
- **증거**(FlowCheck v2): `s4 v2 -> [작성, 발표자료 ...]` (보고서가 깨짐)
- **수정**: 다음절 연결어만 허용.
- **검증 후**(FlowCheck2): `s4(보고서) -> [프로젝트 보고서 작성 발표자료 준비 잊지 말 것]` (1개, 안 깨짐) ✅

### 🟠 B3. 원본 콤마 직렬화는 항목 내부 콤마로 데이터 손상
- **증거**(FlowCheck §7): 항목 2개를 `join(",")` 후 `split(",")` → **3개**로 복원(손상).
- **수정**: 스캐폴드 `Converters`가 JSON 직렬화 사용. JSON 표현 `["프로젝트, 보고","발표자료"]`로 콤마 보존 ✅ (개념 시연).

### 🟠 B4. `settings.value()`는 존재하지 않음 — DataStore는 비동기
- **현상**: 초안 의사코드의 `addFromStt`가 동기 `settings.value()`를 호출했는데, DataStore는 `Flow`라 동기 접근 불가 → 컴파일/런타임 불가.
- **수정**: `SettingsRepository.snapshot()`(suspend, `data.first()`) 추가, `addFromStt`/`RecorderViewModel`에서 이를 호출.

### 🟠 B5. STT 재시작 루프의 프레임워크 함정들
코드 추적으로 점검·수정(실기기 검증은 6장):
- 재시작 시 `locale/preferOffline` 유실 → **필드로 보존**.
- 세션마다 `SpeechRecognizer`를 새로 만들고 이전 것을 안 버림 → **리크/BUSY**. `release()`·`finishDone()`에서 `destroy()`, 재시작은 동일 인스턴스 `startListening`.
- `onResults/onError`에서 **즉시** 재시작하면 `ERROR_RECOGNIZER_BUSY` 위험 → 메인 핸들러로 **250ms 지연**.
- 무음 오류(`NO_MATCH`/`SPEECH_TIMEOUT`)는 정상으로 보고 재시작, **연속 5회** 초과 시 종료(폭주 차단).
- 모든 호출 **메인 스레드**(SpeechRecognizer 계약) → `onMain{}` 래퍼.
- `stop()` 후 마지막 `onResults` → `Done`, 누적 버퍼가 비어있지 않으면 오류 시에도 `Done`으로 살림.

### 🟡 B6. 중복 저장 / 빈 결과 저장
- **현상**: `Done`이 여러 번 흐르거나 빈 텍스트일 때 메모가 중복/빈 채로 저장될 수 있음.
- **수정**: `RecorderViewModel.onTranscribed`에 `saving` 가드 + `text.isBlank()` 차단.

## 3. 정상 동작 확인된 부분

- **needsReview 판정**(threshold=0.6, minLen=4): 초단문 `true`, 빈문자열 `true`, 저신뢰(0.4) `true`, 일반(0.9) `false`. ✅
- **시간 파싱**: "오후 3시 반" → 15:30, "내일 오전"(시각 없음) → 09:00 기본. ✅
- **카테고리**: 키워드 다수 득표 분류 정상(`s2`는 마트+장보기=쇼핑 2표로 회의=업무 1표를 누름). ✅

## 4. 남은 한계 (정직한 문서화 — 은폐된 버그 아님)

| 항목 | 한계 | 영향 | 대응 |
|---|---|---|---|
| 단일 발화 다중 액션 | 무구두점 한 발화에 할 일이 여러 개면 TODO 1개로 묶임 | TODO 세분화 약함 | 상세 화면에서 사용자 편집/분리. 근본 해결은 형태소 분석(M5) |
| 맨 "3시" | 오전/오후 모호 | 알람 시각 오류 가능 | 표기 그대로 두고 사용자 편집. 컨텍스트(오전/오후/저녁) 있으면 보정 |
| 카테고리 동점 | 사전 순서로 임의 결정(예: 산책+스트레스 → 운동) | 분류 부정확 | 다중 카테고리 표기 또는 트리거 근접도 가중(후속) |
| 키워드 | 형태소 미분석으로 "정리했다/산책하면서" 표면형 잔존 | 검색 품질 저하 | M5 형태소 분석기 + TF-IDF |
| needsReview(offline) | confidence=null이면 고신뢰로 간주 → 검토 플래그 안 뜸 | 오프라인 오인식 누락 | 정책 선택지: 오프라인 결과는 길이 기준만 적용(현행) vs 항상 검토 |

## 5. 흐름 검사로 변경된 초안 파일

- `domain/textproc/RuleTextProcessor.kt` — 안전 분리(`KoreanText.splitClauses`), 트리거-근접 날짜 파서, 요약/키워드 구현.
- `domain/stt/AndroidSpeechRecognizerEngine.kt` — 재시작 루프/스레드/리크/BUSY/파라미터 보존 수정.
- `data/datastore/SettingsRepository.kt` — DataStore 구현 + `snapshot()` 추가.
- `data/repository/MemoRepositoryImpl.kt` — `addFromStt`/`updateMemo`/`deleteMemo` 흐름(스냅샷 read, 리마인더 연계).
- `ui/recorder/RecorderViewModel.kt` — STT 상태 수집→저장, 중복/빈 결과 가드, `onCleared` 해제.
- `di/SettingsModule.kt` — Settings 바인딩.
- `app/src/test/java/com/voicenote/TextProcessingTest.kt` — 검증 케이스 고정(보고서 회귀 등).

## 6. 실기기에서 반드시 확인해야 할 것 (여기선 검증 불가)

1. SpeechRecognizer 세션 재시작 시 `ERROR_RECOGNIZER_BUSY` 빈도와 적정 지연(250ms 가정값) 튜닝.
2. 재시작 사이 **단어 누락/중복** 여부(무음 경계에서). 누적 버퍼 전략 점검.
3. `createOnDeviceSpeechRecognizer` 가용성·언어팩(ko) 유무에 따른 폴백 동작.
4. 마이크 포그라운드 서비스: **앱 포그라운드 상태에서만** 시작되는지(백그라운드/부팅 시작 금지) 실검증.
5. 정확 알람: `canScheduleExactAlarms()` 분기와 부정확 폴백(`setWindow` 최소 10분)의 실제 발화 시점.
6. 제조사별 STT 구현 차이(삼성 등)와 `CONFIDENCE_SCORES` 제공 여부.

> 요약: 텍스트 처리 파이프라인은 실행 검증으로 **2개의 치명 버그(B1+연쇄 B2, 단어 오분리)** 를 잡아 수정했고, STT/저장 경로는 코드 추적으로 6종 함정을 정리했다. 프레임워크 의존 동작은 실기기 QA 항목으로 남긴다.

---

# 부록. 전체 재검사 & 웹 재검증 (v1.1)

전체 코드와 문서를 다시 훑고, 버전 민감한 기술 주장을 최신 자료로 재검증했다.

## A. 외부 기술 주장 재검증 (2026-05 기준)

| 주장 | 결과 | 근거 |
|---|---|---|
| `createOnDeviceSpeechRecognizer`는 **API 31(S)** 부터 | ✅ 확정. 코드의 `Build.VERSION_CODES.S` 가드 정확 | MS Learn API 바인딩 메타데이터 `ApiSince=31` (권위). 일부 블로그의 "API 33"은 부정확(언어 지원 질의 API와 혼동 추정) |
| SpeechRecognizer 상수(`CONFIDENCE_SCORES`, `ERROR_RECOGNIZER_BUSY`, `ERROR_SPEECH_TIMEOUT`, `RESULTS_RECOGNITION`) 실재 | ✅ 전부 존재, 코드 참조 유효 | Android 공식 레퍼런스 상수 목록 |
| SpeechRecognizer는 연속 인식용 아님 / 메인스레드 / `destroy()` 필수 | ✅ 유효 | Android 공식 레퍼런스 |
| FGS 마이크 타입 필수(API 34) + 백그라운드/부팅 시작 금지 | ✅ 유효(이전 턴 공식 확인) | Android Developers FGS 문서 |
| 정확 알람 기본 거부(API 33+), `USE_EXACT_ALARM` 정책 제한, `setWindow` 최소 10분 | ✅ 유효(이전 턴 공식 확인) | Android Developers 알람 문서 |
| DataStore `preferencesDataStore` 위임이 현행 권장(구 `createDataStore` 제거됨) | ✅ 확정. 코드 패턴 일치 | Android DataStore 릴리스 노트 + 2025~2026 자료 |

→ **외부 주장 수정 사항 없음.** 코드의 API 레벨 가드(31)도 정확함이 확인됨.

## B. 내부 코드 재검사로 새로 발견·수정한 버그

### 🔴 B7. 리마인더 ID 미영속 → cancel 불능(생명주기 버그)
- **현상**: `ReminderScheduler.schedule(todo, memoId)`가 `Unit` 반환이라, 알람에 부여된 `reminderId`가 저장되지 않음. 저장된 `TodoItem.reminderId`는 계속 `null` → 이후 편집/삭제 시 `cancel`이 아무 것도 취소 못 함 → **고아 알람/중복 알람**.
- **수정**:
  - 인터페이스를 `schedule(...): Int`(부여한 reminderId 반환)로 변경, `reschedule` 제거(cancel+schedule로 대체).
  - `MemoRepositoryImpl.addFromStt`/`updateMemo`가 반환된 reminderId를 `TodoItem`에 저장(필요 시 `dao.update` 한 번 더)하도록 오케스트레이션 수정.
  - `AlarmReminderScheduler`는 기존 reminderId 있으면 재사용(중복 예약 방지), 없으면 신규 발급.

### 🟠 B8. updateMemo가 사용자 TODO 편집을 덮어씀
- **현상**: 편집 저장 시 `originalText`로부터 TODO를 **재추출(r.todos)** 해 저장 → 사용자가 상세 화면에서 만진 TODO/마감이 사라짐.
- **수정**: `updateMemo`는 요약/카테고리/키워드(파생필드)만 재계산하고, **TODO는 전달된 `memo.todos`를 보존**해 재예약. (텍스트 대폭 수정 후 TODO 재추출이 필요하면 별도 액션으로 분리 — 후속)

## C. 기존 수정 사항 회귀 확인 (변동 없음)
- 문장 분리 v3: `보고서`의 '서'에서 오분리 안 됨, `그리고`에서만 분리 → ✅ 유지
- 날짜 파싱: "오늘…내일 우유 구매" → **내일(day+1)** 채택 → ✅ 유지
- 콤마 손상(원본 join) 재현 및 JSON 보존 → ✅ 유지

## D. 정합성 스윕 결과
- 매퍼(`toDomain`/`toEntity`)·DAO 시그니처·DI `@Binds` 일치. `reschedule` 잔존 참조 없음(지역변수 `rescheduled`만).
- 미사용 import 정리(AlarmReminderScheduler).
- 남은 의도적 미구현: 리마인더 본문(M3), UI 화면 본문, 위젯(M4) — 시그니처/계약은 정합.

## E. 여전히 실기기에서만 확정 가능(미검증)
6장 항목 유지. 추가로:
- B7 수정의 reminderId 발급 방식(프로세스 내 카운터)은 **프로세스 재시작 시 충돌 가능** → M3에서 영속 유니크 ID(DataStore 마지막값) 또는 (memoId, index) 결정적 산출로 확정 필요.
