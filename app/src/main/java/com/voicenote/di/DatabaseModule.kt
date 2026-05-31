package com.voicenote.di

import android.content.Context
import androidx.room.Room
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
    @Provides @Singleton
    fun provideDb(@ApplicationContext ctx: Context): VoiceNoteDatabase =
        Room.databaseBuilder(ctx, VoiceNoteDatabase::class.java, "voicenote.db")
            // .addMigrations(...)  // 스펙 §4.4
            .build()

    @Provides fun provideMemoDao(db: VoiceNoteDatabase): MemoDao = db.memoDao()
}
