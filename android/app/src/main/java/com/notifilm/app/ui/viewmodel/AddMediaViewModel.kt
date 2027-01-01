package com.notifilm.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddMediaUiState(
    val query: String = "",
    val searchFilter: MediaType? = null,
    val searchResults: List<MediaCandidate> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    // "Lupa judulnya?" clue finder state
    val clueMediaType: MediaType = MediaType.ANIME,
    val clueGenre: String = "Sekolah",
    val clueYear: Int? = 2023,
    val showCluePosters: Boolean = false,
    val clueResults: List<MediaCandidate> = emptyList(),
    val cluePage: Int = 1,
    val isLoadingClues: Boolean = false,
    val isLoadingMoreClues: Boolean = false,
    // Shared state
    val trackedIds: Set<String> = emptySet(),
    val previewCandidate: MediaCandidate? = null,
    val previewFranchise: TrackedFranchise? = null,
    val isLoadingPreview: Boolean = false,
)

class AddMediaViewModel(
    private val repository: NotifilmRepository,
) : ViewModel() {

    private val internalState = MutableStateFlow(AddMediaUiState())

    val uiState: StateFlow<AddMediaUiState> = combine(
        internalState,
        repository.observeTrackedIds(),
    ) { state, tracked ->
        state.copy(trackedIds = tracked)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AddMediaUiState(),
    )

    private var searchJob: Job? = null
    private var clueJob: Job? = null
    private var previewJob: Job? = null

    fun updateQuery(newQuery: String) {
        internalState.update {
            it.copy(
                query = newQuery,
                showCluePosters = if (newQuery.isNotBlank()) false else it.showCluePosters,
            )
        }
        triggerDebouncedSearch()
    }

    fun selectSearchFilter(mediaType: MediaType?) {
        if (internalState.value.searchFilter == mediaType) return
        internalState.update { it.copy(searchFilter = mediaType) }
        if (internalState.value.query.trim().length >= 2) {
            triggerDebouncedSearch(immediate = true)
        }
    }

    fun selectClueMediaType(mediaType: MediaType) {
        internalState.update { it.copy(clueMediaType = mediaType) }
    }

    fun selectClueGenre(genre: String) {
        internalState.update { it.copy(clueGenre = genre) }
    }

    fun selectClueYear(year: Int?) {
        internalState.update { it.copy(clueYear = year) }
    }

    fun showPostersFromClues() {
        internalState.update {
            it.copy(
                showCluePosters = true,
                cluePage = 1,
                clueResults = emptyList(),
                isLoadingClues = true,
            )
        }
        loadCluePosters(reset = true)
    }

    fun loadMoreCluePosters() {
        val state = internalState.value
        if (state.isLoadingClues || state.isLoadingMoreClues) return
        internalState.update { it.copy(cluePage = state.cluePage + 1) }
        loadCluePosters(reset = false)
    }

    fun backToClueForm() {
        clueJob?.cancel()
        internalState.update { it.copy(showCluePosters = false, isLoadingClues = false) }
    }

    fun openCandidatePreview(candidate: MediaCandidate) {
        internalState.update {
            it.copy(
                previewCandidate = candidate,
                previewFranchise = null,
                isLoadingPreview = true,
            )
        }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val preview = runCatching { repository.buildFranchisePreview(candidate) }.getOrNull()
            internalState.update {
                it.copy(
                    previewFranchise = preview,
                    isLoadingPreview = false,
                )
            }
        }
    }

    fun saveCandidatePreview(
        lastWatchedOrderIndex: Int?,
        progressUncertain: Boolean,
        onSaved: (String) -> Unit,
    ) {
        val preview = internalState.value.previewFranchise
        dismissPreview()
        if (preview != null) {
            viewModelScope.launch {
                repository.saveFranchiseWithProgress(
                    preview = preview,
                    lastWatchedOrderIndex = lastWatchedOrderIndex,
                    progressUncertain = progressUncertain,
                )
                onSaved(preview.title)
            }
        }
    }

    fun dismissPreview() {
        previewJob?.cancel()
        internalState.update {
            it.copy(
                previewCandidate = null,
                previewFranchise = null,
                isLoadingPreview = false,
            )
        }
    }

    private fun triggerDebouncedSearch(immediate: Boolean = false) {
        searchJob?.cancel()
        val query = internalState.value.query.trim()
        if (query.length < 2) {
            internalState.update {
                it.copy(
                    searchResults = emptyList(),
                    isSearching = false,
                    hasSearched = false,
                )
            }
            return
        }

        val filter = internalState.value.searchFilter
        searchJob = viewModelScope.launch {
            internalState.update { it.copy(isSearching = true) }
            if (!immediate) {
                delay(380L)
            }
            val results = runCatching { repository.searchCatalog(query, filter) }
                .getOrElse { emptyList() }
            internalState.update {
                it.copy(
                    searchResults = results,
                    isSearching = false,
                    hasSearched = true,
                )
            }
        }
    }

    private fun loadCluePosters(reset: Boolean) {
        clueJob?.cancel()
        val state = internalState.value
        clueJob = viewModelScope.launch {
            internalState.update {
                if (reset) it.copy(isLoadingClues = true) else it.copy(isLoadingMoreClues = true)
            }
            val fetched = runCatching {
                repository.discoverByClues(
                    mediaType = state.clueMediaType,
                    genreIndonesian = state.clueGenre,
                    year = state.clueYear,
                    page = state.cluePage,
                )
            }.getOrElse { emptyList() }

            internalState.update { current ->
                val combined = if (reset) {
                    fetched
                } else {
                    (current.clueResults + fetched).distinctBy { it.canonicalId }
                }
                current.copy(
                    clueResults = combined,
                    isLoadingClues = false,
                    isLoadingMoreClues = false,
                )
            }
        }
    }
}
