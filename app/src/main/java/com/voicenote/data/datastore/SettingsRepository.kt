package com.voicenote.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** 사용자 설정 (스펙 §17-B). DataStore Preferences 기반 [DRAFT]. */
data class Settings(
    val sttLocale: String = "ko-KR",
    val preferOffline: Boolean = true,
    val autoScheduleReminders: Boolean = true,
    val lowConfidenceThreshold: Float = 0.6f,
    val reviewMinLength: Int = 4,
    val exactRemindersEnabled: Boolean = false,   // 기본 false: 부정확 알람(권한 불필요), 옵트인 시 정확
)

interface SettingsRepository {
    val settings: Flow<Settings>
    /** 흐름 검사로 발견: addFromStt 등 suspend 경로에서 동기 .value()는 불가 → 스냅샷 read */
    suspend fun snapshot(): Settings
    suspend fun update(transform: (Settings) -> Settings)

    /**
     * 영속 단조 증가 리마인더 ID 발급. DataStore edit의 원자성으로 동시/재기동 안전.
     * 프로세스 재시작 후에도 이어지므로 기존 TodoItem.reminderId와 충돌하지 않는다.
     */
    suspend fun nextReminderId(): Int
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private object Keys {
        val locale = stringPreferencesKey("stt_locale")
        val offline = booleanPreferencesKey("prefer_offline")
        val autoRemind = booleanPreferencesKey("auto_remind")
        val lowConf = floatPreferencesKey("low_conf")
        val minLen = intPreferencesKey("min_len")
        val exact = booleanPreferencesKey("exact_reminders")
        val lastReminderId = intPreferencesKey("last_reminder_id")
    }

    private fun Preferences.toSettings() = Settings(
        sttLocale = this[Keys.locale] ?: "ko-KR",
        preferOffline = this[Keys.offline] ?: true,
        autoScheduleReminders = this[Keys.autoRemind] ?: true,
        lowConfidenceThreshold = this[Keys.lowConf] ?: 0.6f,
        reviewMinLength = this[Keys.minLen] ?: 4,
        exactRemindersEnabled = this[Keys.exact] ?: false,
    )

    override val settings: Flow<Settings> = context.dataStore.data.map { it.toSettings() }
    override suspend fun snapshot(): Settings = context.dataStore.data.first().toSettings()

    override suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[Keys.locale] = s.sttLocale
            prefs[Keys.offline] = s.preferOffline
            prefs[Keys.autoRemind] = s.autoScheduleReminders
            prefs[Keys.lowConf] = s.lowConfidenceThreshold
            prefs[Keys.minLen] = s.reviewMinLength
            prefs[Keys.exact] = s.exactRemindersEnabled
        }
    }

    override suspend fun nextReminderId(): Int {
        var result = INITIAL_REMINDER_ID
        context.dataStore.edit { prefs ->
            val next = (prefs[Keys.lastReminderId] ?: INITIAL_REMINDER_ID) + 1
            prefs[Keys.lastReminderId] = next
            result = next
        }
        return result
    }

    private companion object {
        const val INITIAL_REMINDER_ID = 1000
    }
}
