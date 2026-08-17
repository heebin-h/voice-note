package com.voicenote.data.db

import androidx.room.TypeConverter
import com.voicenote.data.model.TodoItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** JSON 기반 컨버터 (스펙 §4.2). 콤마 직렬화 버그 해결. */
class Converters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter fun fromStringList(v: List<String>): String = json.encodeToString(v)
    @TypeConverter fun toStringList(v: String): List<String> =
        if (v.isBlank()) emptyList() else json.decodeFromString(v)

    @TypeConverter fun fromTodoList(v: List<TodoItem>): String = json.encodeToString(v)
    @TypeConverter fun toTodoList(v: String): List<TodoItem> =
        if (v.isBlank()) emptyList() else json.decodeFromString(v)
}
