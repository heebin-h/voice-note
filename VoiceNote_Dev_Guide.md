# VoiceNote — 개발 가이드 (Developer Guide)

> 만들면서 **옆에 띄워놓고 보는** 문서. "이게 어디 있고, 어떻게 연결되고, 왜 이렇게 정했는지, 어떻게 검증하는지"를 한 장으로.
> 상세 근거는 다른 문서로 연결: 스펙(무엇) / 구현가이드(어떻게·API) / 흐름검사(검증·함정).

---

## 1. 한눈에 보는 데이터 흐름

```
[Recorder UI] ──tap──▶ [RecorderViewModel] ──start()──▶ [SttEngine]
                                                              │ Flow<SttState>
                                                              ▼
                          Partial(실시간) / Done(최종+confidence)
                                                              │
                            Done ──▶ [MemoRepository.addFromStt]
                                          │  (Dispatchers.Default)
                                          ├─ settings.snapshot()
                                          ├─ TextProcessor.process()  →  요약/TODO/카테고리/키워드
                                          ├─ MemoDao.insert()  (Room, suspend)
                                          └─ ReminderScheduler.schedule()  (dueAt 있는 TODO)
                                          ▼
[Home UI] ◀──Flow<List<Memo>>── [MemoRepository.observeAll]
[Detail UI] ◀── observeById ──▶ 편집 시 updateMemo → 재처리 + 리마인더 갱신
                                          ▼
                 알림 발생 → [ReminderReceiver] → voicenote://memo/{id} 딥링크 → Detail
```

**한 문장 규칙**: UI는 ViewModel만, ViewModel은 Repository만, Repository가 DB·STT·후처리·리마인더를 **오케스트레이션**한다. UI/ViewModel은 `MemoEntity`를 직접 만지지 않고 도메인 모델 `Memo`만 쓴다.

---

## 2. 코드베이스 지도 (어디에 뭐가 있나)

| 하고 싶은 일 | 파일 | 상태 |
|---|---|---|
| STT 동작/재시작 루프 손보기 | `domain/stt/AndroidSpeechRecognizerEngine.kt` | DRAFT |
| STT 엔진 교체(Whisper 등) | 같은 폴더에 새 구현 + `di/BindingModule` `@Binds` 변경 | — |
| 요약/TODO/카테고리/키워드/날짜 규칙 | `domain/textproc/RuleTextProcessor.kt` | DRAFT |
| 한국어 포맷(구두점/줄바꿈) | `domain/textproc/KoreanMemoFormatter.kt` | DRAFT |
| 저장·재처리·리마인더 연결 | `data/repository/MemoRepositoryImpl.kt` | ✅ |
| 설정값(로캘/오프라인/임계값/정확알람) | `data/datastore/SettingsRepository.kt` | ✅ |
| DB 스키마/쿼리 | `data/db/{MemoEntity,MemoDao,VoiceNoteDatabase,Converters}.kt` | ✅ |
| 녹음 화면 상태/저장 트리거 | `ui/recorder/RecorderViewModel.kt` | ✅ |
| 녹음 화면 UI | `ui/recorder/RecorderScreen.kt` | ✅ |
| 홈/상세 화면 | `ui/home/*`, `ui/detail/*` | ✅ |
| 설정 화면 | `ui/settings/*` | ✅ |
| 리마인더 예약/알림/부팅복원 | `domain/reminder/*` | ✅ |
| 백그라운드 녹음 서비스 | `service/RecordingForegroundService.kt` | ✅ (M4) |
| 위젯 | `widget/RecordWidget.kt` | ✅ (M4) |
| DI 배선 | `di/{DatabaseModule,BindingModule,SettingsModule}.kt` | ✅ |
| 권한/서비스/딥링크/위젯 선언 | `app/src/main/AndroidManifest.xml` | ✅ |
| 의존성/버전 | `gradle/libs.versions.toml`, `app/build.gradle.kts` | ✅ |

> `[DRAFT]` = 검증된 초안 있음(다듬기). `✅` = 구현 완료.

> 상세 파일별 역할·현재 상태: `VoiceNote_Codebase_Map.md` 참조.
> 시나리오별 흐름 추적: `VoiceNote_Key_Flows.md` 참조.
> 아키텍처 설계 이유: `VoiceNote_Architecture.md` 참조.

---

## 3. 결정 로그 (이미 확정 — 다시 고민하지 말 것)

| 결정 | 내용 | 근거 |
|---|---|---|
| 앱 이름 | **VoiceNote** | 사용자 확정 |
| 스코프 | 음성 저널 **+ TODO 리마인더 알림**. 시스템 알림 TTS 등은 범위 외 | 사용자 확정 |
| 비동기 | LiveData ❌ → **Coroutines + Flow/StateFlow**, suspend DAO | 메인스레드 DB 방지 |
| 리스트 저장 | 콤마 join ❌ → **JSON 직렬화**(kotlinx.serialization) | 콤마 손상 버그(검증됨) |
| DI | **Hilt** | 구현 교체 용이 |
| 컴파일러 | KAPT ❌ → **KSP** | 빌드 속도 |
| STT(MVP) | **SpeechRecognizer** + 재시작 루프(연속 인식 아님 보완) | 무료·온디바이스 |
| 문장 분리 | 구두점 + **다음절 연결어만**(단일음절 제외) | 단어 오분리 버그(검증됨) |
| 날짜 파싱 | **트리거 직전 구간 + 가장 가까운 날짜어** | 오늘/내일 혼동 버그(검증됨) |
| 리마인더 권한 | 기본 **부정확 알람**(권한 불필요) → 옵트인 시 정확 알람 | `USE_EXACT_ALARM` Play 정책 리스크 |
| 최소 SDK | **26** | 알림 채널/FGS 안정성 |
| 설정 저장 | SharedPreferences ❌ → **DataStore** | 비동기/Flow |

---

## 4. 작업 규칙 (코딩 컨벤션)

- **인터페이스로 분리된 건 인터페이스 뒤에서만 교체**한다. STT/요약/분류/키워드/날짜/리마인더는 전부 인터페이스 → 구현 바꾸려면 `di/BindingModule`의 `@Binds`만 수정.
- **DAO**: 쓰기 `suspend`, 읽기 `Flow`. DB/네트워크는 `Dispatchers.IO`, CPU 후처리는 `Dispatchers.Default`.
- **UI 구독**: `collectAsStateWithLifecycle`. 화면 상태는 `XxxUiState`(StateFlow) 하나로.
- **SpeechRecognizer는 메인 스레드**에서만 호출(엔진 내부 `onMain{}` 유지). `destroy()` 누락 금지.
- **저장은 막지 않는다**(유연성 원칙). 후처리 실패해도 원문은 저장, 옵셔널 필드는 null/빈 리스트 허용.
- **신규 기능에 권한이 필요하면**: 매니페스트 선언 + 런타임 요청 + 거부/영구거부 UX를 한 세트로.
- **새 로직 추가 시**: 가능하면 `tools/flow-check/` 하니스나 단위 테스트로 **한국어 입력 동작을 먼저 확인**하고 코틀린에 반영.

---

## 5. 레이어별 "동작 확인" 방법

| 레이어 | 실기기 없이 | 실기기 필요 |
|---|---|---|
| 텍스트 처리 | 단위 테스트 / `tools/flow-check` | — |
| Room/DAO | in-memory Room 테스트 | — |
| ViewModel | `runTest` + 가짜 Repository | — |
| STT 엔진 | 상태 전이 로직 검토 | **실제 인식/재시작/오프라인** |
| 포그라운드 서비스 | — | **시작 제약/지속 알림** |
| 리마인더 | 스케줄 계산 단위 테스트 | **실제 발화/딥링크/부팅복원** |

> 실기기 전용 항목은 `VoiceNote_Flow_Inspection.md` 6장에 목록화돼 있다.

---

## 6. 흔히 깨지는 지점 (미리 알아두기)

1. **STT 무구두점** → 문장 분리·날짜 파싱이 흔들린다. (이미 보정했지만 실데이터로 재확인)
2. **마이크 FGS를 백그라운드/부팅에서 시작** → 예외. 반드시 앱 포그라운드에서 시작.
3. **정확 알람 권한 기본 거부**(Android 13+) → 부정확 폴백 경로가 항상 동작해야 함.
4. **Kotlin↔KSP, AGP↔Studio 버전 불일치** → Sync 실패의 단골 원인.
5. **DataStore는 동기 read 불가** → suspend `snapshot()` 사용(이미 반영).

---

## 7. "완료"의 정의 (Definition of Done) — 기능 하나 붙일 때

- [ ] 해당 레이어 동작 확인 게이트 통과(위 5장)
- [ ] 권한 필요 시 거부/영구거부 흐름까지 처리
- [ ] 실패 경로(오류/빈 입력/오프라인)에서 앱이 죽지 않음
- [ ] 흐름검사 6장 관련 실기기 항목 점검
- [ ] (로직이면) 테스트 케이스 1개 이상 추가

---

## 8. 문서 지도

- `VoiceNote_Tech_Spec.md` — 무엇을 만드는가 (요구사항·아키텍처·DB·로드맵)
- `VoiceNote_Implementation_Guide.md` — 어떻게 만드는가 (버전별 API·코드 패턴·정책)
- `VoiceNote_Flow_Inspection.md` — 검증·함정 (실행 검사 결과·실기기 확인 목록)
- `VoiceNote_Getting_Started.md` — 노트북에서 순서대로 할 일 (셋업~첫 실행~구현순서)
- `VoiceNote_Architecture.md` — **[신규]** 레이어 구조·기술 선택 이유·설계 트레이드오프
- `VoiceNote_Codebase_Map.md` — **[신규]** 전체 파일 맵·역할·현재 상태
- `VoiceNote_Key_Flows.md` — **[신규]** 시나리오별 end-to-end 흐름 (8개 시나리오)
- `VoiceNote_Status.md` — 마일스톤 진행도 스냅샷
- (이 문서) `VoiceNote_Dev_Guide.md` — 진행 중 옆에 두는 코드베이스 지도·규칙·결정

---

## 부록: 재검증(v1.1)에서 확정된 규칙
- **리마인더 ID는 반드시 영속화**: `schedule()`가 반환한 `reminderId`를 `TodoItem.reminderId`에 저장해야 이후 `cancel` 가능(안 하면 고아 알람). Repository가 저장 책임.
- **편집 저장은 TODO를 보존**: `updateMemo`는 요약/카테고리/키워드만 재계산하고 TODO는 사용자 편집본을 유지·재예약.
- **`createOnDeviceSpeechRecognizer`는 API 31(S)**: 코드 가드 `Build.VERSION_CODES.S` 정확(외부 자료 "API 33"은 부정확).
- 자세한 근거·증거: `VoiceNote_Flow_Inspection.md` 부록(v1.1).
