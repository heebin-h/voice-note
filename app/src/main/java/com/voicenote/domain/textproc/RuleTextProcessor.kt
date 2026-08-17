package com.voicenote.domain.textproc

import com.voicenote.data.model.TodoItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

/*
 * 규칙 기반 텍스트 처리 [DRAFT].
 * 핵심 로직은 JVM 하니스(FlowCheck/FlowCheck2)로 한국어 입력에 대해 실행 검증함.
 * 검증 결과는 VoiceNote_Flow_Inspection.md 참조. STT 출력은 구두점이 거의 없다는
 * 전제로 설계함(=문장 분리는 "안전한 다음절 연결어 + 구두점"만 사용).
 */

/** 안전 문장/절 분리: 구두점·줄바꿈 + 다음절 연결어("그리고" 등)에서만 분리.
 *  단일음절(고/서/며)은 단어 내부("보고서")를 오분리하므로 제외. (검증: FlowCheck2) */
internal object KoreanText {
    private val SAFE_SPLIT = Regex(
        "(?<=[.!?\\n])|(?<=\\s)(?=(그리고나서|그리고는|그리고|그다음|그 다음|그러고)\\s)"
    )
    private val LEAD_CONNECTOR = Regex("^(그리고나서|그리고는|그리고|그다음|그 다음|그러고)\\s*")

    fun splitClauses(text: String): List<String> =
        SAFE_SPLIT.split(text)
            .map { it.trim().replace(LEAD_CONNECTOR, "") }
            .filter { it.isNotEmpty() }
}

class RuleSummarizer @Inject constructor() : Summarizer {
    override fun summarize(text: String): String? {
        val clauses = KoreanText.splitClauses(text)
        return when {
            clauses.size <= 2 -> null                    // 1~2절: 원문이 곧 요약 → 별도 요약 없음
            else -> {
                // 핵심 절 = 가장 긴 절(정보량 휴리스틱). 형태소 기반 점수화는 M5로 이연.
                clauses.maxByOrNull { it.length }?.takeIf { it.length in 1..120 }
            }
        }
    }
}

class RuleTodoExtractor @Inject constructor(
    private val dateTimeParser: DateTimeParser,
) : TodoExtractor {
    private val triggers = listOf("해야지", "해야", "할 것", "할것", "예약", "구매", "준비", "잊지", "기억")

    override fun extract(text: String): List<TodoItem> =
        KoreanText.splitClauses(text)
            .filter { clause -> triggers.any { clause.contains(it) } }
            .map { clause -> TodoItem(text = clause, dueAt = dateTimeParser.parse(clause)) }
    // 한계(검증됨): 무구두점 단일 발화에 액션이 여러 개면 한 TODO로 묶임 → 상세 화면에서 편집/분리.
}

class RuleCategorizer @Inject constructor() : Categorizer {
    // 사전은 추후 리소스로 분리(무중단 업데이트). 동점은 사전 우선순위로 결정(문서화된 한계).
    private val dict = linkedMapOf(
        "운동" to listOf("운동", "산책", "러닝", "헬스"),
        "업무" to listOf("회의", "프로젝트", "업무", "보고"),
        "쇼핑" to listOf("구매", "장보기", "마트"),
        "감정" to listOf("피곤", "스트레스", "행복", "우울"),
    )
    override fun categorize(text: String): String? {
        val scored = dict.mapValues { (_, kws) -> kws.count { text.contains(it) } }
        val max = scored.maxByOrNull { it.value } ?: return null
        return if (max.value > 0) max.key else null
    }
}

class RuleKeywordExtractor @Inject constructor() : KeywordExtractor {
    private val stop = setOf("그리고","그","수","것","들","등","후","오늘","내일","많이","정말","조금")
    private val josa = Regex("(을|를|이|가|은|는|에서|에게|에|으로|로|와|과|도|의)$")
    override fun extract(text: String): List<String> {
        val freq = LinkedHashMap<String, Int>()
        for (raw in text.split(Regex("\\s+"))) {
            val w = raw.replace(Regex("[.,!?]"), "").replace(josa, "")
            if (w.length < 2 || w in stop) continue
            freq[w] = (freq[w] ?: 0) + 1
        }
        return freq.entries.sortedByDescending { it.value }.take(5).map { it.key }
    }
    // 한계(검증됨): 형태소 분석이 없어 "산책하면서/정리했다" 등 표면형이 남음 → M5 형태소기 도입.
}

/** 상대 날짜/시간 파서 [DRAFT]. 트리거 직전 구간에서 가장 가까운 날짜어 채택(검증: FlowCheck2). */
class KoreanDateTimeParser @Inject constructor() : DateTimeParser {
    private val triggers = listOf("해야지", "해야", "할 것", "할것", "예약", "구매", "준비", "잊지", "기억")
    private val zone = ZoneId.systemDefault()

    override fun parse(sentence: String): Long? {
        // 트리거 앞 구간으로 범위 한정(여러 날짜어 혼재 시 오인식 방지)
        val tIdx = triggers.mapNotNull { sentence.indexOf(it).takeIf { i -> i >= 0 } }.minOrNull()
            ?: sentence.length
        val scope = sentence.substring(0, tIdx)

        val dayOffset = listOf("오늘" to 0L, "내일" to 1L, "모레" to 2L)
            .mapNotNull { (k, v) -> scope.lastIndexOf(k).takeIf { it >= 0 }?.let { it to v } }
            .maxByOrNull { it.first }?.second                 // 가장 뒤(트리거에 가까운) 날짜어

        val pm = scope.contains("오후") || scope.contains("저녁")
        val am = scope.contains("오전") || scope.contains("아침")
        val explicit = Regex("(\\d{1,2})\\s*시").find(scope)?.groupValues?.get(1)?.toIntOrNull()
        var hour = when {
            explicit != null -> if (pm && explicit < 12) explicit + 12 else explicit
            am -> 9
            pm -> 18
            else -> null
        }
        val minute = if (scope.contains("반")) 30 else 0
        if (dayOffset == null && hour == null) return null

        val date = LocalDate.now(zone).plusDays(dayOffset ?: 0)
        val time = LocalTime.of((hour ?: 9).coerceIn(0, 23), minute)
        var dt = LocalDateTime.of(date, time)
        // 날짜어 없이 시각만 있고 이미 지난 시각이면 내일로(직관적 동작)
        if (dayOffset == null && dt.isBefore(LocalDateTime.now(zone))) dt = dt.plusDays(1)
        return dt.atZone(zone).toInstant().toEpochMilli()
    }
    // 한계(검증됨): 맨 "3시"는 오전/오후 모호 → 표기 그대로. 사용자 편집으로 보정.
}

class DefaultTextProcessor @Inject constructor(
    private val summarizer: Summarizer,
    private val todoExtractor: TodoExtractor,
    private val categorizer: Categorizer,
    private val keywordExtractor: KeywordExtractor,
) : TextProcessor {
    override fun process(text: String) = ProcessResult(
        summary = summarizer.summarize(text),
        todos = todoExtractor.extract(text),
        category = categorizer.categorize(text),
        keywords = keywordExtractor.extract(text),
    )
}
