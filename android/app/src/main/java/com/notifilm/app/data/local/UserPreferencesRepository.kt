package com.notifilm.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.notifilm.app.BuildConfig
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.notifilmDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "notifilm_preferences",
)

class UserPreferencesRepository(context: Context) {

    private val dataStore = context.applicationContext.notifilmDataStore

    private object Keys {
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val NOTIFICATION_MODE = stringPreferencesKey("notification_mode")
        val NOTIFY_ON_SEQUEL_ANNOUNCED = booleanPreferencesKey("notify_on_sequel_announced")
        val NOTIFY_DAY_BEFORE = booleanPreferencesKey("notify_day_before")
        val SYNC_INTERVAL_HOURS = intPreferencesKey("sync_interval_hours")
        val CUSTOM_TMDB_API_KEY = stringPreferencesKey("custom_tmdb_api_key")
        val LAST_GLOBAL_SYNC_EPOCH_MS = longPreferencesKey("last_global_sync_epoch_ms")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
    }

    val preferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            val modeName = prefs[Keys.NOTIFICATION_MODE]
            val mode = NotificationPreferenceMode.entries.firstOrNull { it.name == modeName }
                ?: NotificationPreferenceMode.WHEN_SEASON_COMPLETE
            UserPreferences(
                hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
                notificationMode = mode,
                notifyOnSequelAnnounced = prefs[Keys.NOTIFY_ON_SEQUEL_ANNOUNCED] ?: true,
                notifyDayBefore = prefs[Keys.NOTIFY_DAY_BEFORE] ?: true,
                syncIntervalHours = (prefs[Keys.SYNC_INTERVAL_HOURS] ?: 6).coerceIn(1, 24),
                customTmdbApiKey = prefs[Keys.CUSTOM_TMDB_API_KEY]?.trim().orEmpty(),
                lastGlobalSyncEpochMs = prefs[Keys.LAST_GLOBAL_SYNC_EPOCH_MS] ?: 0L,
                recentSearches = prefs[Keys.RECENT_SEARCHES]
                    ?.split('\n')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty(),
            )
        }

    suspend fun current(): UserPreferences = preferencesFlow.first()

    suspend fun effectiveTmdbApiKey(): String {
        val custom = current().customTmdbApiKey.trim()
        return if (custom.isNotEmpty()) custom else BuildConfig.TMDB_API_KEY.trim()
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setNotificationMode(mode: NotificationPreferenceMode) {
        dataStore.edit { it[Keys.NOTIFICATION_MODE] = mode.name }
    }

    suspend fun setNotifyOnSequelAnnounced(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_ON_SEQUEL_ANNOUNCED] = enabled }
    }

    suspend fun setNotifyDayBefore(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_DAY_BEFORE] = enabled }
    }

    suspend fun setSyncIntervalHours(hours: Int) {
        dataStore.edit { it[Keys.SYNC_INTERVAL_HOURS] = hours.coerceIn(1, 24) }
    }

    suspend fun setCustomTmdbApiKey(apiKey: String) {
        dataStore.edit { it[Keys.CUSTOM_TMDB_API_KEY] = apiKey.trim() }
    }

    suspend fun setLastGlobalSyncEpochMs(epochMs: Long) {
        dataStore.edit { it[Keys.LAST_GLOBAL_SYNC_EPOCH_MS] = epochMs }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
                .orEmpty()
            val updated = (listOf(clean) + current).take(8)
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("\n")
        }
    }

    suspend fun clearRecentSearches() {
        dataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }
}
