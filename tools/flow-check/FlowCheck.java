import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/**
 * VoiceNote 텍스트 처리 파이프라인의 Kotlin 로직을 Java로 1:1 이식해 실제 실행 검증.
 * Kotlin 정규식/문자열은 java.util.regex 기반이라 동작이 동일.
 * 목적: STT→후처리 동작 흐름과 엣지케이스(특히 구두점 없는 입력)에서 버그를 찾는다.
 */
public class FlowCheck {

    static final List<String> TRIGGERS = Arrays.asList(
        "해야", "해야지", "할 것", "할것", "예약", "구매", "준비", "잊지", "기억");

    // ── 스캐폴드 RuleTodoExtractor 와 동일: 구두점/줄바꿈 뒤에서 분리(lookbehind) ──
    static List<String> splitSentences_v1(String text) {
        return Arrays.stream(text.split("(?<=[.!?\\n])"))
                .map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    static List<String> extractTodos_v1(String text) {
        return splitSentences_v1(text).stream()
                .filter(s -> TRIGGERS.stream().anyMatch(s::contains))
                .collect(Collectors.toList());
    }

    // ── 개선안 v2: 구두점이 없을 때(STT 현실) 한국어 연결어미/공백 기반 보조 분리 ──
    // 종결: 다./요./죠./construction 없이도 "~고", "~서", "~며", "그리고", "그다음" 등에서 끊기 시도
    static List<String> splitSentences_v2(String text) {
        // 1차: 구두점 뒤 분리
        String[] byPunct = text.split("(?<=[.!?\\n])");
        List<String> out = new ArrayList<>();
        // 2차: 구두점이 없어 한 덩어리면, 연결 표현 뒤에서 추가 분리
        Pattern connectors = Pattern.compile("(?<=(고|서|며|는데|그리고|그다음|그 다음|그리고는))\\s+");
        for (String chunk : byPunct) {
            for (String piece : connectors.split(chunk)) {
                String t = piece.trim();
                if (!t.isEmpty()) out.add(t);
            }
        }
        return out;
    }

    static List<String> extractTodos_v2(String text) {
        return splitSentences_v2(text).stream()
                .filter(s -> TRIGGERS.stream().anyMatch(s::contains))
                .collect(Collectors.toList());
    }

    // ── RuleCategorizer 와 동일 ──
    static final Map<String, List<String>> DICT = new LinkedHashMap<>();
    static {
        DICT.put("운동", Arrays.asList("운동", "산책", "러닝", "헬스"));
        DICT.put("업무", Arrays.asList("회의", "프로젝트", "업무", "보고"));
        DICT.put("쇼핑", Arrays.asList("구매", "장보기", "마트"));
        DICT.put("감정", Arrays.asList("피곤", "스트레스", "행복", "우울"));
    }
    static String categorize(String text) {
        String best = null; long bestCount = 0;
        for (Map.Entry<String, List<String>> e : DICT.entrySet()) {
            long c = e.getValue().stream().filter(text::contains).count();
            if (c > bestCount) { bestCount = c; best = e.getKey(); }
        }
        return bestCount > 0 ? best : null;
    }

    // ── KeywordExtractor MVP: 불용어 제거 + 빈도 상위 N (간이) ──
    static final Set<String> STOP = new HashSet<>(Arrays.asList(
        "그리고","그","수","것","들","등","후","에","를","을","이","가","은","는","와","과","도","로","오늘","내일"));
    static List<String> extractKeywords(String text, int topN) {
        // 공백 분리 + 끝의 흔한 조사 제거(휴리스틱)
        Map<String, Integer> freq = new LinkedHashMap<>();
        for (String raw : text.split("\\s+")) {
            String w = raw.replaceAll("[.,!?]", "")
                          .replaceAll("(을|를|이|가|은|는|에서|에게|에|으로|로|와|과|도|의)$", "");
            if (w.length() < 2 || STOP.contains(w)) continue;
            freq.merge(w, 1, Integer::sum);
        }
        return freq.entrySet().stream()
                .sorted((a,b) -> b.getValue() - a.getValue())
                .limit(topN).map(Map.Entry::getKey).collect(Collectors.toList());
    }

    // ── KoreanDateTimeParser (간이): 상대 표현 → 오프셋(일/시) 추출만 검증 ──
    static String parseDateTime(String s) {
        Long dayOffset = null; Integer hour = null; boolean pm = s.contains("오후") || s.contains("저녁");
        if (s.contains("오늘")) dayOffset = 0L;
        else if (s.contains("내일")) dayOffset = 1L;
        else if (s.contains("모레")) dayOffset = 2L;
        Matcher m = Pattern.compile("(\\d{1,2})\\s*시").matcher(s);
        if (m.find()) {
            hour = Integer.parseInt(m.group(1));
            if (pm && hour < 12) hour += 12;
        }
        if (s.contains("반") && hour != null) { /* 30분 */ }
        if (dayOffset == null && hour == null) return null;
        return "day+" + (dayOffset==null?"?":dayOffset) + " hour=" + (hour==null?"?":hour)
               + (s.contains("반") ? ":30" : ":00");
    }

    // ── needsReview 판정 (Repository) ──
    static boolean needsReview(String text, Float confidence, float threshold, int minLen) {
        float c = confidence == null ? 1f : confidence;
        return c < threshold || text.trim().length() < minLen;
    }

    static void section(String t){ System.out.println("\n===== " + t + " ====="); }
    static void show(String label, Object v){ System.out.println("  " + label + " -> " + v); }

    public static void main(String[] args) {
        // 현실적 입력 모음: 일부는 구두점 있음, 다수는 STT처럼 구두점 없음
        String s1 = "오늘 운동 후 카페에서 프로젝트 작업하고 내일 우유 구매 해야지.";   // 구두점 있음
        String s2 = "내일 오전에 회의 준비 해야 하고 마트에서 장보기 할 것";          // 구두점 없음(STT)
        String s3 = "산책하면서 생각 정리했다. 스트레스 많이 풀렸다.";                // 감정/운동, TODO 없음
        String s4 = "프로젝트 보고서 작성, 발표자료 준비 잊지 말 것";                 // 콤마 포함(원본 join 버그 재현 지점)
        String s5 = "회의 오후 3시 반 예약 해야";                                  // 시간 파싱
        String s6 = "";                                                          // 빈 입력
        String s7 = "음";                                                        // 잡음/초단문

        section("1) 문장 분리 v1(구두점 기반) — STT 무구두점 입력에서의 문제 확인");
        show("s1 v1", splitSentences_v1(s1));
        show("s2 v1(무구두점)", splitSentences_v1(s2));   // ← 한 덩어리로 남는지 관찰
        show("s4 v1(콤마)", splitSentences_v1(s4));

        section("2) TODO 추출 v1 vs v2");
        show("s1 todos v1", extractTodos_v1(s1));
        show("s2 todos v1", extractTodos_v1(s2));         // 무구두점 → 통째로?
        show("s2 todos v2", extractTodos_v2(s2));         // 보조 분리 적용
        show("s4 todos v1", extractTodos_v1(s4));
        show("s4 todos v2", extractTodos_v2(s4));
        show("s3 todos v1(없어야)", extractTodos_v1(s3));

        section("3) 카테고리 분류");
        show("s1", categorize(s1));
        show("s2", categorize(s2));
        show("s3", categorize(s3));
        show("s4", categorize(s4));

        section("4) 키워드 추출(top3)");
        show("s1", extractKeywords(s1, 3));
        show("s3", extractKeywords(s3, 3));

        section("5) 날짜/시간 파싱");
        show("s1(내일)", parseDateTime(s1));
        show("s2(내일 오전)", parseDateTime(s2));
        show("s5(오후 3시 반)", parseDateTime(s5));
        show("s3(시간없음)", parseDateTime(s3));

        section("6) needsReview (threshold=0.6, minLen=4)");
        show("s1 conf=0.9", needsReview(s1, 0.9f, 0.6f, 4));
        show("s7 conf=0.9 (초단문)", needsReview(s7, 0.9f, 0.6f, 4));
        show("s1 conf=null (오프라인)", needsReview(s1, null, 0.6f, 4));
        show("s1 conf=0.4 (저신뢰)", needsReview(s1, 0.4f, 0.6f, 4));
        show("s6 빈문자열", needsReview(s6, 0.9f, 0.6f, 4));

        section("7) JSON 직렬화 vs joinToString(\",\") — 콤마 손상 검증");
        List<String> kw = Arrays.asList("프로젝트, 보고", "발표자료");   // 항목 내부에 콤마 포함
        String joined = String.join(",", kw);                         // 원본 방식
        String[] back = joined.split(",");                            // 복원 시도
        show("원본 항목수", kw.size());
        show("join후 split 항목수", back.length);                      // 3 이면 손상
        show("손상 여부", back.length != kw.size() ? "손상됨(원본방식 버그 재현)" : "정상");
        // JSON 방식은 항목 내부 콤마를 따옴표로 보존 → 항목수 유지(개념 시연)
        String jsonish = "[" + kw.stream().map(x -> "\"" + x.replace("\"","\\\"") + "\"")
                                  .collect(Collectors.joining(",")) + "]";
        show("JSON 표현", jsonish);
    }
}
