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

    fun refreshNow(onFinished: (Int) -> Unit = {}) {
        if (isSyncingFlow.value) return
        viewModelScope.launch {
            isSyncingFlow.value = true
            var changesCount = 0
            try {
                changesCount = repository.syncSingleFranchise(franchiseId).size
            } finally {
                isSyncingFlow.value = false
                onFinished(changesCount)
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

    fun decrementEpisode(entryId: String, currentWatchedEpisodes: Int) {
        if (currentWatchedEpisodes <= 0) return
        viewModelScope.launch {
            repository.updateEntryWatchedEpisodes(franchiseId, entryId, currentWatchedEpisodes - 1)
        }
    }

    fun resetEpisodes(entryId: String) {
        viewModelScope.launch {
            repository.updateEntryWatchedEpisodes(franchiseId, entryId, 0)
        }
    }

    fun toggleEntrySkipped(entryId: String, currentlySkipped: Boolean) {
        viewModelScope.launch {
            repository.setEntrySkipped(entryId, !currentlySkipped)
        }
    }

    fun markWatchedUpTo(orderIndex: Int) {
        val current = uiState.value.franchise ?: return
        viewModelScope.launch {
            repository.saveFranchiseWithProgress(
                preview = current,
                lastWatchedOrderIndex = orderIndex,
                progressUncertain = false,
                notifyOnRelease = current.notifyOnRelease,
            )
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
