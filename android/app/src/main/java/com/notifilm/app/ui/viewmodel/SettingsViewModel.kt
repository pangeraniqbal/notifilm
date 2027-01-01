package com.notifilm.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.BuildConfig
import com.notifilm.app.data.local.UserPreferencesRepository
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.domain.model.UserPreferences
import com.notifilm.app.worker.SyncScheduler
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val preferencesRepository: UserPreferencesRepository,
    private val repository: NotifilmRepository,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UserPreferences(),
    )

    val hasBuiltInTmdbKey: Boolean = BuildConfig.TMDB_API_KEY.isNotBlank()

    fun setNotificationMode(mode: NotificationPreferenceMode) {
        viewModelScope.launch {
            preferencesRepository.setNotificationMode(mode)
        }
    }

    fun setNotifyOnSequelAnnounced(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setNotifyOnSequelAnnounced(enabled)
        }
    }

    fun setNotifyDayBefore(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setNotifyDayBefore(enabled)
        }
    }

    fun setSyncIntervalHours(context: Context, hours: Int) {
        viewModelScope.launch {
            preferencesRepository.setSyncIntervalHours(hours)
            SyncScheduler.schedulePeriodicSync(
                context = context,
                intervalHours = hours,
                replaceExisting = true,
            )
        }
    }

    fun saveCustomTmdbApiKey(key: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            preferencesRepository.setCustomTmdbApiKey(key)
            onSaved()
        }
    }

    fun exportBackup(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val json = repository.exportBackupJson()
            onReady(json)
        }
    }

    fun importBackup(rawJson: String, onComplete: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val result = repository.importBackupJson(rawJson)
            onComplete(result)
        }
    }
}
