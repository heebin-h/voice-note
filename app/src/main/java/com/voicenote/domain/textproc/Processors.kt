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
