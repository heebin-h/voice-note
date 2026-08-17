package com.voicenote

import com.voicenote.domain.textproc.KoreanMemoFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KoreanMemoFormatter 회귀 테스트.
 * 케이스는 흐름검사 단계에서 실제 한국어 STT 출력을 모사한 입력에 대해 동작 확인.
 */
class KoreanMemoFormatterTest {

    private val f = KoreanMemoFormatter()

    @Test fun empty_returnsEmpty() {
        assertEquals("", f.format(""))
        assertEquals("", f.format("   "))
    }

    @Test fun singleDeclarative_addsPeriod() {
        assertEquals("저는 학생이에요.", f.format("저는 학생이에요"))
    }

    @Test fun whQuestion_addsQuestionMark() {
        // 의문 종결어미 직접 매칭(까)
        assertEquals("이거 뭐예요?", f.format("이거 뭐예요"))
        // 강한 의문 종결(니)
        assertTrue(f.format("어디로 가니").endsWith("?"))
        // 강한 의문 종결(까)
        assertTrue(f.format("이걸 어떻게 할까").endsWith("?"))
        // 강한 의문 종결(까요)
        assertTrue(f.format("내일 시간 있을까요").endsWith("?"))
        // 강한 의문 종결(나요)
        assertTrue(f.format("점심 같이 먹을 수 있나요").endsWith("?"))
    }

    @Test fun whWordPlusNeutralEnding_detectedAsQuestion() {
        // "뭐"(WH) + "해요"(평서) → 의문으로 본다
        assertTrue(f.format("지금 뭐 해요").endsWith("?"))
        // "어디"(WH) + "에요"(평서) → 의문
        assertTrue(f.format("회사가 어디에요").endsWith("?"))
    }

    @Test fun exclamation_addsExclamationMark() {
        // 감탄 종결(구나)
        assertTrue(f.format("정말 멋지구나").endsWith("!"))
        // 감탄사 시작(와) + 일반 본문
        assertTrue(f.format("와 진짜 대박이다").endsWith("!"))
    }

    @Test fun multipleSentences_splitWithNewlines() {
        // 종결어미(에요) 직후 공백에서 분리
        val out = f.format("안녕하세요 저는 학생이에요 잘 부탁드립니다")
        val lines = out.split("\n")
        assertEquals(3, lines.size)
        assertTrue(lines[0].endsWith("."))
        assertTrue(lines[1].endsWith("."))
        assertTrue(lines[2].endsWith("."))
    }

    @Test fun mixedSentences_classifyIndependently() {
        // 평서 + 의문 혼합
        val out = f.format("오늘 회의 있어요 어디서 만날까요")
        val lines = out.split("\n")
        assertEquals(2, lines.size)
        assertTrue("평서문은 마침표", lines[0].endsWith("."))
        assertTrue("의문문은 물음표", lines[1].endsWith("?"))
    }

    @Test fun connectorAtStartOfClause_preservedAndSplits() {
        // "그리고" 같은 접속사 앞에서도 분리되어야 함
        val out = f.format("회의 끝났어요 그리고 점심 먹었어요")
        val lines = out.split("\n")
        assertEquals(2, lines.size)
        assertTrue("그리고는 다음 문장 시작에 보존", lines[1].startsWith("그리고"))
    }

    @Test fun existingPunctuation_notDoubled() {
        // 이미 마침표가 있으면 추가하지 않음
        val out = f.format("이미 잘 정리된 문장입니다.")
        assertEquals("이미 잘 정리된 문장입니다.", out)
        // 이미 물음표
        val out2 = f.format("이건 뭐예요?")
        assertEquals("이건 뭐예요?", out2)
    }

    @Test fun longRunOnUtterance_splitsAtClearBoundaries() {
        // 무구두점 장문이 들어와도 다음절 종결어미마다 분리되어야
        val out = f.format(
            "오늘 회의 자료 정리해야 합니다 그리고 내일 발표 준비도 해야지 어떻게 시작하면 좋을까요"
        )
        val lines = out.split("\n")
        // 최소 3문장으로 분리 (합니다, 해야지, 좋을까요)
        assertTrue("3문장 이상으로 분리되어야: ${lines.size} = ${out}", lines.size >= 3)
        // 마지막은 의문 — 물음표
        assertTrue(lines.last().endsWith("?"))
    }

    @Test fun doesNotSplit_atRiskyMidWordPositions() {
        // "보고서"는 "다" 단독 종결로 잘려선 안 됨(현재 포맷터는 단음절 분리 안 함 — 회귀 보호)
        val out = f.format("프로젝트 보고서 작성 해야 합니다")
        assertEquals(1, out.split("\n").size)
        assertTrue(out.endsWith("."))
    }
}
