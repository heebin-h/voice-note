# VoiceNote — 프로젝트 안내 (Cowork 진입점)

이 폴더는 **VoiceNote**(음성 저널 + TODO 리마인더 Android 앱)의 가이드/스킬 문서 모음이다.
아래 문서들은 **이미 작성·검증된 설계 자산**이므로, 작업 시 새로 추측하지 말고 이 문서들을 먼저 읽고 따른다.

## 읽는 순서 / 역할

> **처음 합류한다면** 1→2→3 순서로만 읽어도 전체 그림이 잡힌다. 4~7은 작업 중 참조용.

1. **VoiceNote_Status.md** — 현재 상태 스냅샷. 마일스톤 진행도·다음 작업·알려진 한계 한 장 요약.
2. **VoiceNote_Architecture.md** — 왜 이렇게 만들었는가. 레이어 구조·기술 선택 이유·트레이드오프.
3. **VoiceNote_Dev_Guide.md** — 진행 중 옆에 두는 코드베이스 지도. "이걸 고치려면 어느 파일", 확정된 결정 로그, 코딩 규칙.
4. **VoiceNote_Codebase_Map.md** — 전체 파일 맵. 역할·현재 상태(✅/DRAFT) 한눈에.
5. **VoiceNote_Key_Flows.md** — 8개 시나리오 end-to-end 흐름(파일·클래스·메서드 단위).
6. **VoiceNote_Tech_Spec.md** — 요구사항·DB 설계·로드맵(M0~M5). 판단 기준 원본.
7. **VoiceNote_Implementation_Guide.md** — 버전별 Android API 동작·코드 패턴·정책 함정. 웹 리서치로 검증됨.
8. **VoiceNote_Flow_Inspection.md** — 실행 검증에서 찾은 버그 수정 내역 + 실기기 확인 목록.
9. **VoiceNote_Getting_Started.md** — 환경 셋업 → 첫 빌드 순서. 각 단계에 완료 기준(✓) 포함.
10. **README.md** — 스캐폴드 구조 설명과 입구.

## 작업할 때 규칙 (요약 — 상세는 Dev_Guide 결정 로그)

- 이미 **확정된 결정은 다시 뒤집지 말 것**: 앱명 VoiceNote / 스코프=음성저널+TODO리마인더 / Coroutines+Flow / Room+JSON 직렬화 / Hilt / KSP / STT=SpeechRecognizer(재시작 루프) / DataStore.
- 인터페이스로 분리된 구현(STT·요약·분류·키워드·날짜·리마인더)을 바꿀 땐 `di/BindingModule`의 `@Binds`만 수정.
- 새 로직은 가능하면 단위 테스트나 `tools/flow-check/` 하니스로 한국어 입력 동작을 먼저 확인.
- 프레임워크 의존 동작(STT 실인식, 포그라운드 서비스, 알람 발화)은 **실기기에서만 확정** → Flow_Inspection 6장 점검.

## 코드 스캐폴드 위치

코드 골격(`app/`, `gradle/`, `tools/flow-check/` 등)이 이 폴더에 함께 있다면 그대로 사용한다.
문서만 옮겨온 경우, 코드 스캐폴드(`VoiceNote_scaffold.zip`)를 같은 위치에 풀어 합치면 된다.

> 이 파일(진입점)은 Cowork가 프로젝트 폴더를 열 때 가장 먼저 참고하도록 둔 것이다.
