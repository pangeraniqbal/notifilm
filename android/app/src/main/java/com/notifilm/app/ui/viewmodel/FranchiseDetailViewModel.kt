package com.notifilm.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FranchiseDetailUiState(
    val isLoading: Boolean = true,
    val isSyncing: Boolean = false,
    val isDeleted: Boolean = false,
    val franchise: TrackedFranchise? = null,
)

class FranchiseDetailViewModel(
    private val franchiseId: String,
    private val repository: NotifilmRepository,
) : ViewModel() {

    private val isSyncingFlow = MutableStateFlow(false)
    private val isDeletedFlow = MutableStateFlow(false)

    val uiState: StateFlow<FranchiseDetailUiState> = combine(
        repository.observeFranchise(franchiseId),
        isSyncingFlow,
        isDeletedFlow,
    ) { franchise, syncing, deleted ->
        FranchiseDetailUiState(
            isLoading = false,
            isSyncing = syncing,
            isDeleted = deleted,
            franchise = franchise,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FranchiseDetailUiState(),
    )

    fun refreshNow() {
        if (isSyncingFlow.value) return
        viewModelScope.launch {
            isSyncingFlow.value = true
            try {
                repository.syncSingleFranchise(franchiseId)
            } finally {
                isSyncingFlow.value = false
            }
        }
    }

    fun toggleEntryWatched(entryId: String, currentlyWatched: Boolean) {
        viewModelScope.launch {
            repository.setEntryWatched(franchiseId, entryId, !currentlyWatched)
        }
    }

    fun incrementEpisode(entryId: String, currentWatchedEpisodes: Int) {
        viewModelScope.launch {
            repository.updateEntryWatchedEpisodes(franchiseId, entryId, currentWatchedEpisodes + 1)
        }
    }

    fun setNotifyOnRelease(enabled: Boolean) {
        viewModelScope.launch {
            repository.setNotifyOnRelease(franchiseId, enabled)
        }
    }

    fun updateQuickProgress(lastWatchedOrderIndex: Int?, progressUncertain: Boolean) {
        val current = uiState.value.franchise ?: return
        viewModelScope.launch {
            repository.saveFranchiseWithProgress(
                preview = current,
                lastWatchedOrderIndex = lastWatchedOrderIndex,
                progressUncertain = progressUncertain,
                notifyOnRelease = current.notifyOnRelease,
            )
        }
    }

    fun deleteFranchise() {
        viewModelScope.launch {
            repository.deleteFranchise(franchiseId)
            isDeletedFlow.value = true
        }
    }
}
