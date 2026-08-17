import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/** 수정안 검증: (v3) 안전한 다음절 연결어 분리 + 트리거 직전 날짜 우선 파싱. */
public class FlowCheck2 {
    static final List<String> TRIGGERS = Arrays.asList(
        "해야지","해야","할 것","할것","예약","구매","준비","잊지","기억");

    // v3: 구두점/줄바꿈 + "다음절" 연결표현만 분리(단어 속 음절 오분리 방지)
    // 단일음절(고/서/며)은 제외. 안전한 다음절: 그리고, 그다음, 그 다음, 그리고는, 그리고나서, 그러고
    static final Pattern SAFE_SPLIT = Pattern.compile(
        "(?<=[.!?\\n])|(?<=\\s)(?=(그리고|그다음|그 다음|그리고는|그리고나서|그러고)\\s)");

    static List<String> splitSentences_v3(String text) {
        List<String> out = new ArrayList<>();
        for (String p : SAFE_SPLIT.split(text)) {
            String t = p.trim().replaceAll("^(그리고나서|그리고는|그리고|그다음|그 다음|그러고)\\s*", "");
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    // TODO: 안전 분리된 절에서 트리거 포함 절만. (절 분리가 실패해 한 덩어리여도 최소 동작)
    static List<String> extractTodos_v3(String text) {
        return splitSentences_v3(text).stream()
            .filter(s -> TRIGGERS.stream().anyMatch(s::contains))
            .collect(Collectors.toList());
    }

    // 날짜: 트리거가 있으면 "절의 시작 ~ 트리거 위치" 구간에서만 날짜어 탐색.
    // 여러 날짜어가 있으면 트리거에 가장 가까운(가장 뒤의) 것을 채택.
    static String parseDateNearTrigger(String clause) {
        int tIdx = clause.length();
        for (String tg : TRIGGERS) { int i = clause.indexOf(tg); if (i >= 0) tIdx = Math.min(tIdx, i); }
        String scope = clause.substring(0, tIdx);   // 트리거 앞부분만
        Long dayOffset = null;
        // 가장 뒤(트리거에 가까운) 날짜어 우선
        int posToday = scope.lastIndexOf("오늘");
        int posTomo  = scope.lastIndexOf("내일");
        int posMorae = scope.lastIndexOf("모레");
        int best = -1;
        if (posToday > best) { best = posToday; dayOffset = 0L; }
        if (posTomo  > best) { best = posTomo;  dayOffset = 1L; }
        if (posMorae > best) { best = posMorae; dayOffset = 2L; }
        boolean pm = scope.contains("오후") || scope.contains("저녁");
        boolean am = scope.contains("오전") || scope.contains("아침");
        Integer hour = null;
        Matcher m = Pattern.compile("(\\d{1,2})\\s*시").matcher(scope);
        if (m.find()) { hour = Integer.parseInt(m.group(1)); if (pm && hour < 12) hour += 12; }
        else if (am) hour = 9; else if (pm) hour = 18;   // 시각 없으면 오전/오후 기본
        boolean half = scope.contains("반");
        if (dayOffset == null && hour == null) return null;
        return "day+" + (dayOffset==null?"?":dayOffset) + " hour=" + (hour==null?"?":hour) + (half?":30":":00");
    }

    static void section(String t){ System.out.println("\n===== " + t + " ====="); }
    static void show(String l, Object v){ System.out.println("  " + l + " -> " + v); }

    public static void main(String[] a) {
        String s1 = "오늘 운동 후 카페에서 프로젝트 작업하고 내일 우유 구매 해야지.";
        String s2 = "내일 오전에 회의 준비 해야 하고 마트에서 장보기 할 것";
        String s4 = "프로젝트 보고서 작성 발표자료 준비 잊지 말 것";          // 보고'서' 오분리 확인
        String s8 = "회의 자료 정리하고 그리고 내일 3시에 김부장 보고 준비 해야";
        String s5 = "회의 오후 3시 반 예약 해야";

        section("문장 분리 v3 (안전 다음절 연결어만)");
        show("s1", splitSentences_v3(s1));
        show("s2(무구두점)", splitSentences_v3(s2));
        show("s4(보고서)", splitSentences_v3(s4));         // '서'에서 잘못 안 쪼개져야
        show("s8(그리고)", splitSentences_v3(s8));         // 다음절 연결어에서 분리

        section("TODO 추출 v3");
        show("s1", extractTodos_v3(s1));
        show("s2", extractTodos_v3(s2));
        show("s4", extractTodos_v3(s4));
        show("s8", extractTodos_v3(s8));

        section("날짜: 트리거 직전 구간 + 가장 가까운 날짜어");
        show("s1 (내일 우유 구매 → 내일)", parseDateNearTrigger(s1));   // 오늘 아닌 내일이어야
        show("s2 (내일 오전 → day+1 9시)", parseDateNearTrigger(s2));
        show("s5 (오후 3시 반)", parseDateNearTrigger(s5));
        show("s8 (내일 3시)", parseDateNearTrigger("내일 3시에 김부장 보고 준비 해야"));
    }
}
