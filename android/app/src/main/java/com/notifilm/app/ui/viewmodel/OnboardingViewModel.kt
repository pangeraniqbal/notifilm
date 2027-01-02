package com.notifilm.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.data.local.UserPreferencesRepository
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val activeMediaType: MediaType = MediaType.ANIME,
    val selectedYear: Int? = null,
    val selectedGenre: String? = null,
    val catalog: List<MediaCandidate> = emptyList(),
    val selectedById: Map<String, MediaCandidate> = emptyMap(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val currentPage: Int = 1,
    val hasError: Boolean = false,
    val progressQueue: List<MediaCandidate> = emptyList(),
    val currentQueueIndex: Int = 0,
    val activePreview: TrackedFranchise? = null,
    val isLoadingPreview: Boolean = false,
    val finished: Boolean = false,
) {
    val activeQueueCandidate: MediaCandidate?
        get() = progressQueue.getOrNull(currentQueueIndex)

    val stepLabel: String?
        get() = if (progressQueue.size > 1) {
            "${currentQueueIndex + 1} dari ${progressQueue.size}"
        } else {
            null
        }
}

class OnboardingViewModel(
    private val repository: NotifilmRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var previewJob: Job? = null

    init {
        loadCatalog(reset = true)
    }

    fun selectMediaType(mediaType: MediaType) {
        if (_uiState.value.activeMediaType == mediaType) return
        _uiState.update { it.copy(activeMediaType = mediaType, currentPage = 1) }
        loadCatalog(reset = true)
    }

    fun toggleYear(year: Int) {
        val next = if (_uiState.value.selectedYear == year) null else year
        _uiState.update { it.copy(selectedYear = next, currentPage = 1) }
        loadCatalog(reset = true)
    }

    fun toggleGenre(genre: String) {
        val next = if (_uiState.value.selectedGenre == genre) null else genre
        _uiState.update { it.copy(selectedGenre = next, currentPage = 1) }
        loadCatalog(reset = true)
    }

    fun retry() = loadCatalog(reset = true)

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore) return
        _uiState.update { it.copy(currentPage = state.currentPage + 1) }
        loadCatalog(reset = false)
    }

    fun toggleSelection(candidate: MediaCandidate) {
        _uiState.update { state ->
            val updated = state.selectedById.toMutableMap()
            if (updated.containsKey(candidate.canonicalId)) {
                updated.remove(candidate.canonicalId)
            } else {
                updated[candidate.canonicalId] = candidate
            }
            state.copy(selectedById = updated)
        }
    }

    fun skipOnboarding() {
        viewModelScope.launch {
            preferencesRepository.setOnboardingCompleted(true)
            _uiState.update { it.copy(finished = true) }
        }
    }

    fun startProgressFlow() {
        val queue = _uiState.value.selectedById.values.toList()
        if (queue.isEmpty()) {
            skipOnboarding()
            return
        }
        _uiState.update {
            it.copy(
                progressQueue = queue,
                currentQueueIndex = 0,
                activePreview = null,
                isLoadingPreview = true,
            )
        }
        loadPreviewForCurrentQueueItem()
    }

    fun saveCurrentAndAdvance(lastWatchedOrderIndex: Int?, progressUncertain: Boolean) {
        val state = _uiState.value
        val preview = state.activePreview
        viewModelScope.launch {
            if (preview != null) {
                repository.saveFranchiseWithProgress(
                    preview = preview,
                    lastWatchedOrderIndex = lastWatchedOrderIndex,
                    progressUncertain = progressUncertain,
                )
            }
            advanceQueueOrFinish()
        }
    }

    fun retryCurrentPreview() {
        _uiState.update { it.copy(isLoadingPreview = true, activePreview = null) }
        loadPreviewForCurrentQueueItem()
    }

    fun dismissCurrentPreview() {
        advanceQueueOrFinish()
    }

    private fun advanceQueueOrFinish() {
        val state = _uiState.value
        val nextIndex = state.currentQueueIndex + 1
        if (nextIndex < state.progressQueue.size) {
            _uiState.update {
                it.copy(
                    currentQueueIndex = nextIndex,
                    activePreview = null,
                    isLoadingPreview = true,
                )
            }
            loadPreviewForCurrentQueueItem()
        } else {
            viewModelScope.launch {
                preferencesRepository.setOnboardingCompleted(true)
                _uiState.update {
                    it.copy(
                        progressQueue = emptyList(),
                        activePreview = null,
                        isLoadingPreview = false,
                        finished = true,
                    )
                }
            }
        }
    }

    private fun loadPreviewForCurrentQueueItem() {
        val state = _uiState.value
        val candidate = state.activeQueueCandidate ?: return
        val nextCandidate = state.progressQueue.getOrNull(state.currentQueueIndex + 1)

        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val preview = runCatching { repository.buildFranchisePreview(candidate) }.getOrNull()
            _uiState.update {
                it.copy(
                    activePreview = preview,
                    isLoadingPreview = false,
                )
            }
            // Silently prefetch the next item in the queue so transitioning is 0ms instant!
            if (nextCandidate != null) {
                launch {
                    runCatching { repository.buildFranchisePreview(nextCandidate) }
                }
            }
        }
    }

    private fun loadCatalog(reset: Boolean) {
        loadJob?.cancel()
        val state = _uiState.value
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (reset) {
                    it.copy(isLoading = true, hasError = false)
                } else {
                    it.copy(isLoadingMore = true)
                }
            }

            val fetched = runCatching {
                repository.discoverByClues(
                    mediaType = state.activeMediaType,
                    genreIndonesian = state.selectedGenre,
                    year = state.selectedYear,
                    page = state.currentPage,
                )
            }.getOrElse { emptyList() }

            _uiState.update { current ->
                val merged = if (reset) {
                    fetched
                } else {
                    (current.catalog + fetched).distinctBy { it.canonicalId }
                }
                current.copy(
                    catalog = merged,
                    isLoading = false,
                    isLoadingMore = false,
                    hasError = reset && merged.isEmpty(),
                )
            }

            // Pre-warm Movie & Series discovery caches quietly after initial Anime load
            if (reset && state.activeMediaType == MediaType.ANIME && state.selectedGenre == null && state.selectedYear == null) {
                launch { runCatching { repository.discoverByClues(MediaType.MOVIE) } }
                launch { runCatching { repository.discoverByClues(MediaType.SERIES) } }
            }
        }
    }
}
