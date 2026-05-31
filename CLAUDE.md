# VoiceNote — 프로젝트 안내 (Cowork 진입점)

이 폴더는 **VoiceNote**(음성 저널 + TODO 리마인더 Android 앱)의 가이드/스킬 문서 모음이다.
아래 문서들은 **이미 작성·검증된 설계 자산**이므로, 작업 시 새로 추측하지 말고 이 문서들을 먼저 읽고 따른다.

## 읽는 순서 / 역할

1. **VoiceNote_Tech_Spec.md** — 무엇을 만드는가. 요구사항·아키텍처·DB 설계·로드맵(M0~M5). 모든 판단의 기준.
2. **VoiceNote_Implementation_Guide.md** — 어떻게 만드는가. 버전별 Android API 동작·코드 패턴·정책 함정(STT/포그라운드 서비스/정확 알람/권한). 웹 리서치로 검증됨.
3. **VoiceNote_Flow_Inspection.md** — 검증·함정. 핵심 로직을 실제 실행해 찾은 버그와 수정 내역, 그리고 "실기기에서만 확인 가능한 항목" 목록. 부록(v1.1)에 재검증 결과 포함.
4. **VoiceNote_Getting_Started.md** — 노트북에서 순서대로 할 일. 도구 설치 → 프로젝트 열기 → 첫 빌드 → 테스트 → 구현 순서. 각 단계에 완료 기준(✓) 포함.
5. **VoiceNote_Dev_Guide.md** — 진행 중 옆에 두는 코드베이스 지도. "이걸 고치려면 어느 파일", 확정된 결정 로그, 코딩 규칙, Definition of Done.
6. **README.md** — 스캐폴드 구조 설명과 입구.

## 작업할 때 규칙 (요약 — 상세는 Dev_Guide 결정 로그)

- 이미 **확정된 결정은 다시 뒤집지 말 것**: 앱명 VoiceNote / 스코프=음성저널+TODO리마인더 / Coroutines+Flow / Room+JSON 직렬화 / Hilt / KSP / STT=SpeechRecognizer(재시작 루프) / DataStore.
- 인터페이스로 분리된 구현(STT·요약·분류·키워드·날짜·리마인더)을 바꿀 땐 `di/BindingModule`의 `@Binds`만 수정.
- 새 로직은 가능하면 단위 테스트나 `tools/flow-check/` 하니스로 한국어 입력 동작을 먼저 확인.
- 프레임워크 의존 동작(STT 실인식, 포그라운드 서비스, 알람 발화)은 **실기기에서만 확정** → Flow_Inspection 6장 점검.

## 코드 스캐폴드 위치

코드 골격(`app/`, `gradle/`, `tools/flow-check/` 등)이 이 폴더에 함께 있다면 그대로 사용한다.
문서만 옮겨온 경우, 코드 스캐폴드(`VoiceNote_scaffold.zip`)를 같은 위치에 풀어 합치면 된다.

> 이 파일(진입점)은 Cowork가 프로젝트 폴더를 열 때 가장 먼저 참고하도록 둔 것이다.
