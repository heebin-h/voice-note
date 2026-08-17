package com.voicenote.domain.textproc

import javax.inject.Inject

/**
 * 한국어 STT 출력을 메모 형식으로 변환하는 규칙 기반 포맷터 [DRAFT].
 *
 * 변환 단계:
 *  1) 안전 경계로 절(clause) 분리 — 접속사 + 명확한 종결어미("...요 ", "...니다 ", "...구나 " 등) 직후
 *  2) 각 절을 의문/감탄/평서로 분류
 *  3) 적절한 종결부호(?, !, .) 부착(이미 있으면 보존)
 *  4) 절 단위 줄바꿈으로 결합
 *
 * 보수 원칙(false positive 회피):
 *  - 단음절 종결어미("다", "요" 단독)는 단어 내부 매칭 위험이 있어 *공백이 뒤따르는 다음절 종결*에서만 분리
 *  - 의문문 종결어미는 명확한 것만 인정(까/까요/ㄹ까/을까/니/냐/나요/는가/ㅂ니까/습니까)
 *  - WH 의문사(누가/뭐/언제/어디/어떻게/어떤/어느/왜/얼마/몇)가 있고 평서형으로 끝날 때 의문으로 본다
 */
class KoreanMemoFormatter @Inject constructor() : MemoFormatter {

    override fun format(rawText: String): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ""

        val clauses = splitIntoSentences(trimmed)
        return clauses.joinToString(separator = "\n") { c -> withClosingPunctuation(c) }
    }

    // ─── 문장 경계 분리 ────────────────────────────────────────────────

    /**
     * 우선순위:
     *   1) 이미 존재하는 종결부호(.!?\n) 직후
     *   2) 다음절 평서/감탄 종결어미("...에요/예요/어요/아요/해요/세요/네요/구나/니다/습니다/죠/지요") + 공백
     *   3) 다음절 의문 종결어미("...까요/까/을까/ㄹ까/나요/는가") + 공백
     *   4) 접속사 시작("그리고/그래서/그러나/그런데/그러면/그러니까/그다음/그러고/하지만") 앞 공백
     */
    private fun splitIntoSentences(text: String): List<String> {
        // 일반 텍스트에 등장할 일 없는 SOH()를 문장 경계 마커로 사용.
        var t = text
        // 1) 이미 종결부호가 있으면 그 뒤에 마커
        t = t.replace(Regex("([.!?])(\\s+)"), "$1$BOUNDARY")
        // 2) 평서/감탄 다음절 종결어미 + 공백
        //    "야지"는 다짐/약한 의지 어미("해야지/가야지"). 단음절 "지"는 위험해서 제외하고 "야지"만 추가.
        t = t.replace(
            Regex("(에요|예요|어요|아요|해요|세요|네요|이에요|구나|군요|니다|습니다|죠|지요|야지)(\\s+)"),
            "$1$BOUNDARY",
        )
        // 3) 의문 다음절 종결어미 + 공백
        t = t.replace(
            Regex("(까요|을까요|ㄹ까요|을까|ㄹ까|나요|는가요|는가|ㅂ니까|습니까)(\\s+)"),
            "$1$BOUNDARY",
        )
        // 4) 접속사 앞에 경계 — 접속사 자체는 유지
        t = t.replace(
            Regex("\\s+(?=(그리고나서|그리고는|그리고|그래서|그러나|그런데|그러면|그러니까|그다음|그 다음|그러고|하지만)\\s)"),
            BOUNDARY,
        )

        return t.split(BOUNDARY)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    // ─── 문장 분류 및 종결부호 ──────────────────────────────────────────

    private enum class Kind { Question, Exclamation, Declarative }

    private fun withClosingPunctuation(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return s
        // 이미 종결부호로 끝나면 그대로 둠
        val last = s.last()
        if (last == '.' || last == '?' || last == '!') return s
        val ending = when (classify(s)) {
            Kind.Question -> '?'
            Kind.Exclamation -> '!'
            Kind.Declarative -> '.'
        }
        return s + ending
    }

    private fun classify(clause: String): Kind {
        val c = clause.trim()
        if (isExclamation(c)) return Kind.Exclamation
        if (isQuestion(c)) return Kind.Question
        return Kind.Declarative
    }

    private fun isQuestion(c: String): Boolean {
        // 강한 의문 종결어미: 끝에서만 인정
        if (STRONG_Q_END.any { c.endsWith(it) }) return true
        // WH 의문사 + 평서형 종결어미: 문맥상 의문
        val hasWh = WH_WORDS.any { wh -> c.contains(wh) }
        if (!hasWh) return false
        val endsNeutral = NEUTRAL_END.any { c.endsWith(it) }
        return endsNeutral
    }

    private fun isExclamation(c: String): Boolean {
        if (EXCL_END.any { c.endsWith(it) }) return true
        // 감탄사로 시작 (단독 또는 공백 뒤 본문)
        if (EXCL_START.any { e -> c == e || c.startsWith("$e ") || c.startsWith("$e,") }) return true
        return false
    }

    companion object {
        // 문장 경계 마커 — 일반 한국어/영어 텍스트에 등장할 일 없는 SOH(U+0001) 제어문자.
        // 비가시 문자가 소스에 박히면 인코딩/리포맷으로 유실 위험 → 반드시 이스케이프로 표기.
        private const val BOUNDARY = "\u0001"

        // 의문 — 다양한 종결어미. 순서는 무관(any 매칭).
        private val STRONG_Q_END = listOf(
            "ㅂ니까", "습니까",
            "까요", "을까요", "ㄹ까요",
            "을까", "ㄹ까", "까",
            "나요", "는가요", "는가",
            "냐", "니",
        )
        // WH 의문사가 있을 때 평서로 끝나도 의문으로 보는 종결어미들
        private val NEUTRAL_END = listOf(
            "요", "어요", "아요", "에요", "예요", "이에요", "해요", "세요", "죠", "지", "지요",
        )
        // WH 의문사
        private val WH_WORDS = listOf(
            "누가", "누구", "무엇", "뭐가", "뭐를", "뭘", "뭐",
            "언제", "어디서", "어디로", "어디에", "어디",
            "어떻게", "어떤", "어느",
            "왜", "얼마나", "얼마", "몇",
        )
        // 감탄 종결
        private val EXCL_END = listOf("구나", "군요", "다니")
        // 감탄사 시작
        private val EXCL_START = listOf(
            "와", "우와", "와아", "헐", "어머", "이런", "대박", "오마이", "야호", "오", "아이고", "아이쿠",
        )
    }
}
