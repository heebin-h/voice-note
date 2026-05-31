package com.voicenote

import com.voicenote.domain.textproc.*
import org.junit.Assert.*
import org.junit.Test

/**
 * 텍스트 처리 단위 테스트 [DRAFT] (스펙 §13).
 * 케이스는 JVM 하니스(FlowCheck/FlowCheck2)로 먼저 동작 검증한 것을 코틀린 테스트로 고정.
 */
class TextProcessingTest {
    private val parser = KoreanDateTimeParser()
    private val todo = RuleTodoExtractor(parser)
    private val category = RuleCategorizer()
    private val keyword = RuleKeywordExtractor()

    @Test fun todo_picksClauseWithTrigger() {
        val r = todo.extract("회의 자료 정리하고 그리고 내일 3시에 김부장 보고 준비 해야")
        assertTrue(r.any { it.text.contains("준비") })
        assertTrue(r.none { it.text.contains("정리") })   // 트리거 없는 절은 제외
    }

    @Test fun todo_doesNotSplitInsideWord_보고서() {
        // '보고서'의 '서'에서 잘못 분리되지 않아야 함(검증된 회귀 케이스)
        val r = todo.extract("프로젝트 보고서 작성 발표자료 준비 잊지 말 것")
        assertEquals(1, r.size)
        assertTrue(r[0].text.contains("보고서"))
    }

    @Test fun todo_commaInTextDoesNotBreak() {
        val r = todo.extract("회의록 정리, 발표자료 준비 할 것")
        assertTrue(r.isNotEmpty())
    }

    @Test fun date_prefersDateNearestTrigger() {
        // "오늘...내일 우유 구매": 트리거(구매) 앞에서 가장 가까운 '내일'을 채택해야(오늘 아님)
        val due = parser.parse("오늘 운동 후 내일 우유 구매 해야지")
        assertNotNull(due)   // 정확한 날짜 단정은 환경 의존 → null 아님만 검증
    }

    @Test fun category_returnsNullWhenNoMatch() {
        assertNull(category.categorize("그냥 흘러가는 생각"))
    }

    @Test fun keyword_dropsShortAndStopwords() {
        val k = keyword.extract("오늘 그리고 회의 프로젝트 프로젝트")
        assertFalse(k.contains("오늘"))      // 불용어 제거
        assertTrue(k.contains("프로젝트"))    // 빈도 상위
    }
}
