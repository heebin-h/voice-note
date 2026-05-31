# 흐름 검사 하니스

텍스트 처리 파이프라인의 코틀린 로직을 Java로 1:1 이식해 실행 검증한 도구.
(Android/코틀린 컴파일러 없이도 순수 로직의 동작 흐름을 확인하기 위함)

실행 (JDK 11+):
```
LANG=C.UTF-8 java -Dstdout.encoding=UTF-8 FlowCheck.java     # 초기 로직(버그 재현)
LANG=C.UTF-8 java -Dstdout.encoding=UTF-8 FlowCheck2.java    # 수정안 검증
```
결과 해석은 ../../VoiceNote_Flow_Inspection.md 참조.
