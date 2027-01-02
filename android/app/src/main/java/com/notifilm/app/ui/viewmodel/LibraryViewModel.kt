package com.notifilm.app.ui.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.R
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.logic.ReleaseStatusEvaluator
import com.notifilm.app.domain.logic.SmartQueryEngine
import com.notifilm.app.domain.model.FranchiseBucket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class LibraryFilter(@StringRes val labelRes: Int) {
    ALL(R.string.filter_all),
    READY(R.string.filter_ready),
    WAITING(R.string.filter_waiting),
    COMPLETED(R.string.filter_completed),
}

enum class LibrarySortMode(val label: String) {
    RECENT("Terbaru"),
    SOONEST_RELEASE("Terdekat"),
    ALPHABETICAL("A–Z"),
}

data class LibraryUiState(
    val selectedFilter: LibraryFilter = LibraryFilter.ALL,
    val sortMode: LibrarySortMode = LibrarySortMode.RECENT,
    val searchQuery: String = "",
    val totalCount: Int = 0,
    val readyCount: Int = 0,
    val waitingCount: Int = 0,
    val completedCount: Int = 0,
    val items: List<EvaluatedFranchise> = emptyList(),
)

class LibraryViewModel(
    repository: NotifilmRepository,
) : ViewModel() {

    private val filterFlow = MutableStateFlow(LibraryFilter.ALL)
    private val sortModeFlow = MutableStateFlow(LibrarySortMode.RECENT)
    private val searchQueryFlow = MutableStateFlow("")

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.observeTrackedFranchises(),
        repository.preferencesFlow,
        filterFlow,
        sortModeFlow,
        searchQueryFlow,
    ) { franchises, prefs, filter, sortMode, query ->
        val evaluated = franchises.map { f ->
            EvaluatedFranchise(
                franchise = f,
                summary = ReleaseStatusEvaluator.evaluate(f, prefs.notificationMode),
            )
        }

        val readyCount = evaluated.count { it.summary.bucket == FranchiseBucket.READY }
        val waitingCount = evaluated.count { it.summary.bucket == FranchiseBucket.WAITING }
        val completedCount = evaluated.count { it.summary.bucket == FranchiseBucket.COMPLETED }

        val filteredByBucket = when (filter) {
            LibraryFilter.ALL -> evaluated
            LibraryFilter.READY -> evaluated.filter { it.summary.bucket == FranchiseBucket.READY }
            LibraryFilter.WAITING -> evaluated.filter { it.summary.bucket == FranchiseBucket.WAITING }
            LibraryFilter.COMPLETED -> evaluated.filter { it.summary.bucket == FranchiseBucket.COMPLETED }
        }

        val cleanQuery = query.trim()
        val filteredByQuery = if (cleanQuery.isEmpty()) {
            filteredByBucket
        } else {
            filteredByBucket.filter { item ->
                SmartQueryEngine.matchesLocally(cleanQuery, item.franchise.title)
            }
        }

        val sorted = when (sortMode) {
            LibrarySortMode.RECENT -> filteredByQuery.sortedWith(
                compareBy<EvaluatedFranchise>(
                    { bucketPriority(it.summary.bucket) },
                    { -it.franchise.addedAtEpochMs },
                ),
            )
            LibrarySortMode.SOONEST_RELEASE -> filteredByQuery.sortedWith(
                compareBy<EvaluatedFranchise>(
                    { bucketPriority(it.summary.bucket) },
                    { item ->
                        item.summary.nextUpcomingEntry?.let(ReleaseStatusEvaluator::upcomingSortKey)
                            ?: Long.MAX_VALUE
                    },
                ),
            )
            LibrarySortMode.ALPHABETICAL -> filteredByQuery.sortedBy { it.franchise.title.lowercase() }
        }

        LibraryUiState(
            selectedFilter = filter,
            sortMode = sortMode,
            searchQuery = query,
            totalCount = franchises.size,
            readyCount = readyCount,
            waitingCount = waitingCount,
            completedCount = completedCount,
            items = sorted,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(),
    )

    fun selectFilter(filter: LibraryFilter) {
        filterFlow.value = filter
    }

    fun cycleSortMode() {
        val entries = LibrarySortMode.entries
        val nextIdx = (entries.indexOf(sortModeFlow.value) + 1) % entries.size
        sortModeFlow.value = entries[nextIdx]
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    private fun bucketPriority(bucket: FranchiseBucket): Int = when (bucket) {
        FranchiseBucket.READY -> 0
        FranchiseBucket.WAITING -> 1
        FranchiseBucket.COMPLETED -> 2
    }
}
