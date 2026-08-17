package com.voicenote.di

import com.voicenote.data.repository.MemoRepository
import com.voicenote.data.repository.MemoRepositoryImpl
import com.voicenote.domain.reminder.AlarmReminderScheduler
import com.voicenote.domain.reminder.ReminderScheduler
import com.voicenote.domain.stt.AndroidSpeechRecognizerEngine
import com.voicenote.domain.stt.SttEngine
import com.voicenote.domain.textproc.*
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 인터페이스 ↔ 구현 바인딩. 구현 교체(Whisper/ML) 시 이 파일만 수정. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BindingModule {
    @Binds @Singleton abstract fun bindRepo(impl: MemoRepositoryImpl): MemoRepository
    @Binds @Singleton abstract fun bindStt(impl: AndroidSpeechRecognizerEngine): SttEngine
    @Binds @Singleton abstract fun bindReminder(impl: AlarmReminderScheduler): ReminderScheduler
    @Binds abstract fun bindSummarizer(impl: RuleSummarizer): Summarizer
    @Binds abstract fun bindTodo(impl: RuleTodoExtractor): TodoExtractor
    @Binds abstract fun bindCategorizer(impl: RuleCategorizer): Categorizer
    @Binds abstract fun bindKeyword(impl: RuleKeywordExtractor): KeywordExtractor
    @Binds abstract fun bindDateTime(impl: KoreanDateTimeParser): DateTimeParser
    @Binds abstract fun bindTextProcessor(impl: DefaultTextProcessor): TextProcessor
    @Binds abstract fun bindMemoFormatter(impl: KoreanMemoFormatter): MemoFormatter
}
