package com.voicenote.domain.textproc

import com.voicenote.data.model.TodoItem

/** 처리기 인터페이스 (스펙 §3.1, §6). Rule 기반 → ML 교체 가능. */
interface Summarizer { fun summarize(text: String): String? }
interface TodoExtractor { fun extract(text: String): List<TodoItem> }
interface Categorizer { fun categorize(text: String): String? }
interface KeywordExtractor { fun extract(text: String): List<String> }
interface DateTimeParser { fun parse(sentence: String): Long? }   // 스펙 §6.5

/** 후처리 결과 묶음. */
data class ProcessResult(
    val summary: String?,
    val todos: List<TodoItem>,
    val category: String?,
    val keywords: List<String>,
)

/** Facade: 한 번에 전 처리 수행 (스펙 §8 ViewModel/Repository에서 호출). */
interface TextProcessor { fun process(text: String): ProcessResult }

/**
 * STT 원시 출력(구두점 없음)을 사람이 읽기 좋은 메모 형식으로 변환.
 * - 의문/감탄/평서 분류해 종결부호(?, !, .) 자동 삽입
 * - 한국어 종결어미 경계에서 문장 단위 줄바꿈
 * - 선행 접속사("그리고", "그래서" 등)는 보존하되 문장 단위로 분리
 *
 * 흐름 검사 결과 STT는 거의 구두점을 출력하지 않으므로, 저장 직전 이 단계를 거치면
 * UI에서 별도 처리 없이 자연스러운 메모처럼 보인다.
 */
interface MemoFormatter { fun format(rawText: String): String }
