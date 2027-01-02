package com.notifilm.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.logic.SmartQueryEngine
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
    val instantPredictions: List<String> = emptyList(),
    val correctedSuggestion: String? = null,
    val recentSearches: List<String> = emptyList(),
    val searchResults: List<MediaCandidate> = emptyList(),
    val isSearching: Boolean = false,
    val isEnriching: Boolean = false,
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
        repository.preferencesFlow,
    ) { state, tracked, prefs ->
        val predictions = if (state.query.isNotBlank()) {
            SmartQueryEngine.instantPredictions(
                rawQuery = state.query,
                recentSearches = prefs.recentSearches,
                limit = 6,
            )
        } else {
            emptyList()
        }
        state.copy(
            trackedIds = tracked,
            recentSearches = prefs.recentSearches,
            instantPredictions = predictions,
        )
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
        triggerStreamingSearch(immediate = false)
    }

    fun applySuggestion(suggestion: String) {
        internalState.update {
            it.copy(
                query = suggestion,
                showCluePosters = false,
            )
        }
        viewModelScope.launch { repository.recordSearchQuery(suggestion) }
        triggerStreamingSearch(immediate = true)
    }

    fun submitQueryImmediate() {
        val clean = internalState.value.query.trim()
        if (clean.length >= 2) {
            viewModelScope.launch { repository.recordSearchQuery(clean) }
            triggerStreamingSearch(immediate = true)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { repository.clearSearchHistory() }
    }

    fun selectSearchFilter(mediaType: MediaType?) {
        if (internalState.value.searchFilter == mediaType) return
        internalState.update { it.copy(searchFilter = mediaType) }
        if (internalState.value.query.trim().isNotEmpty()) {
            triggerStreamingSearch(immediate = true)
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
        val currentQuery = internalState.value.query.trim()
        if (currentQuery.length >= 2) {
            viewModelScope.launch { repository.recordSearchQuery(candidate.title) }
        }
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

    fun retryPreview() {
        internalState.value.previewCandidate?.let { openCandidatePreview(it) }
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

    private fun triggerStreamingSearch(immediate: Boolean) {
        searchJob?.cancel()
        val query = internalState.value.query.trim()
        if (query.isEmpty()) {
            internalState.update {
                it.copy(
                    searchResults = emptyList(),
                    correctedSuggestion = null,
                    isSearching = false,
                    isEnriching = false,
                    hasSearched = false,
                )
            }
            return
        }

        // For 1-character input, instant local predictions already show in 0ms without network spam
        if (query.length < 2 && !immediate) {
            internalState.update {
                it.copy(
                    searchResults = emptyList(),
                    correctedSuggestion = null,
                    isSearching = false,
                    isEnriching = false,
                    hasSearched = false,
                )
            }
            return
        }

        val filter = internalState.value.searchFilter
        searchJob = viewModelScope.launch {
            internalState.update {
                it.copy(
                    isSearching = it.searchResults.isEmpty(),
                    isEnriching = true,
                )
            }
            if (!immediate) {
                delay(180L)
            }
            repository.searchCatalogStream(query, filter).collect { update ->
                internalState.update { current ->
                    current.copy(
                        searchResults = update.results,
                        correctedSuggestion = update.correctedSuggestion,
                        isSearching = update.isStillEnriching && update.results.isEmpty(),
                        isEnriching = update.isStillEnriching,
                        hasSearched = !update.isStillEnriching || update.results.isNotEmpty(),
                    )
                }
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
