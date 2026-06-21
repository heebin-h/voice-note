package com.voicenote.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.voicenote.data.model.MemoEntity

/** 스펙 §4. 스키마 변경 시 version 증가 + Migration 제공(§4.4). */
@Database(entities = [MemoEntity::class], version = 2, exportSchema = true)
@TypeConverters(Converters::class)
abstract class VoiceNoteDatabase : RoomDatabase() {
    abstract fun memoDao(): MemoDao
}
