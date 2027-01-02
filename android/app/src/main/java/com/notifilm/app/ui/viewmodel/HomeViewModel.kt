package com.notifilm.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.logic.ReleaseStatusEvaluator
import com.notifilm.app.domain.model.FranchiseBucket
import com.notifilm.app.domain.model.FranchiseSummary
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EvaluatedFranchise(
    val franchise: TrackedFranchise,
    val summary: FranchiseSummary,
)

data class HomeUiState(
    val isLoading: Boolean = true,
    val isSyncing: Boolean = false,
    val totalTrackedCount: Int = 0,
    val readyItems: List<EvaluatedFranchise> = emptyList(),
    val upcomingItems: List<EvaluatedFranchise> = emptyList(),
    val completedCount: Int = 0,
    val lastSyncedEpochMs: Long = 0L,
)

class HomeViewModel(
    private val repository: NotifilmRepository,
) : ViewModel() {

    private val isSyncingFlow = MutableStateFlow(false)

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeTrackedFranchises(),
        repository.preferencesFlow,
        isSyncingFlow,
    ) { franchises, prefs, syncing ->
        val evaluated = franchises.map { franchise ->
            EvaluatedFranchise(
                franchise = franchise,
                summary = ReleaseStatusEvaluator.evaluate(
                    franchise = franchise,
                    preferenceMode = prefs.notificationMode,
                ),
            )
        }

        val ready = evaluated.filter { it.summary.bucket == FranchiseBucket.READY }
        val waiting = evaluated
            .filter { it.summary.bucket == FranchiseBucket.WAITING }
            .sortedBy { item ->
                item.summary.nextUpcomingEntry?.let(ReleaseStatusEvaluator::upcomingSortKey)
                    ?: Long.MAX_VALUE
            }
        val completedCount = evaluated.count { it.summary.bucket == FranchiseBucket.COMPLETED }

        HomeUiState(
            isLoading = false,
            isSyncing = syncing,
            totalTrackedCount = franchises.size,
            readyItems = ready,
            upcomingItems = waiting,
            completedCount = completedCount,
            lastSyncedEpochMs = prefs.lastGlobalSyncEpochMs,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    init {
        triggerForegroundSync(force = false)
    }

    fun refreshNow(onFinished: (Int) -> Unit = {}) {
        triggerForegroundSync(force = true, onFinished = onFinished)
    }

    private fun triggerForegroundSync(force: Boolean, onFinished: ((Int) -> Unit)? = null) {
        if (isSyncingFlow.value) return
        viewModelScope.launch {
            isSyncingFlow.value = true
            var changesCount = 0
            try {
                changesCount = repository.syncAllFranchises(force = force).size
            } finally {
                isSyncingFlow.value = false
                onFinished?.invoke(changesCount)
            }
        }
    }

    fun markEntryWatched(franchiseId: String, entryId: String, watched: Boolean) {
        viewModelScope.launch {
            repository.setEntryWatched(franchiseId, entryId, watched)
        }
    }
}
