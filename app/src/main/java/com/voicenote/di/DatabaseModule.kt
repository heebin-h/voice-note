package com.voicenote.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.voicenote.data.db.MemoDao
import com.voicenote.data.db.VoiceNoteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /**
     * v1 → v2: pinned 컬럼 추가 (Boolean → SQLite INTEGER, 기본 0=false).
     * 비파괴 마이그레이션 — 기존 메모는 pinned=false로 자동 채워짐 (스펙 §4.4).
     */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE memos ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        }
    }

    @Provides @Singleton
    fun provideDb(@ApplicationContext ctx: Context): VoiceNoteDatabase =
        Room.databaseBuilder(ctx, VoiceNoteDatabase::class.java, "voicenote.db")
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides fun provideMemoDao(db: VoiceNoteDatabase): MemoDao = db.memoDao()
}
