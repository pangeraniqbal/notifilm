package com.notifilm.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notifilm.app.data.repository.NotifilmRepository
import com.notifilm.app.domain.logic.IndonesianDateFormatter
import com.notifilm.app.domain.logic.ReleaseStatusEvaluator
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseBucket
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

enum class ScheduleTab {
    MY_COLLECTION,
    POPULAR_UPCOMING,
}

data class ScheduleDatedItem(
    val franchiseId: String,
    val title: String,
    val posterUrl: String?,
    val subtitle: String,
    val sortKey: Long,
)

data class ScheduleMonthGroup(
    val header: String,
    val items: List<ScheduleDatedItem>,
)

data class ScheduleUndatedItem(
    val franchiseId: String,
    val title: String,
    val posterUrl: String?,
    val subtitle: String,
)

data class ScheduleUiState(
    val activeTab: ScheduleTab = ScheduleTab.MY_COLLECTION,
    val monthGroups: List<ScheduleMonthGroup> = emptyList(),
    val undatedItems: List<ScheduleUndatedItem> = emptyList(),
    val popularUpcoming: List<MediaCandidate> = emptyList(),
    val trackedIds: Set<String> = emptySet(),
    val isRefreshingCollection: Boolean = false,
    val isLoadingPopular: Boolean = false,
    val previewCandidate: MediaCandidate? = null,
    val previewFranchise: TrackedFranchise? = null,
    val isLoadingPreview: Boolean = false,
)

class ScheduleViewModel(
    private val repository: NotifilmRepository,
) : ViewModel() {

    private val activeTabFlow = MutableStateFlow(ScheduleTab.MY_COLLECTION)
    private val popularFlow = MutableStateFlow<List<MediaCandidate>>(emptyList())
    private val isRefreshingCollectionFlow = MutableStateFlow(false)
    private val isLoadingPopularFlow = MutableStateFlow(false)
    private val previewCandidateFlow = MutableStateFlow<MediaCandidate?>(null)
    private val previewFranchiseFlow = MutableStateFlow<TrackedFranchise?>(null)
    private val isLoadingPreviewFlow = MutableStateFlow(false)

    private var popularLoaded = false
    private var previewJob: Job? = null

    val uiState: StateFlow<ScheduleUiState> = combine(
        repository.observeTrackedFranchises(),
        repository.preferencesFlow,
        activeTabFlow,
        popularFlow,
        isLoadingPopularFlow,
    ) { franchises, prefs, tab, popular, loadingPop ->
        val (groups, undated) = buildScheduleSections(franchises, prefs.notificationMode)
        ScheduleUiState(
            activeTab = tab,
            monthGroups = groups,
            undatedItems = undated,
            popularUpcoming = popular,
            trackedIds = franchises.map { it.id }.toSet(),
            isLoadingPopular = loadingPop,
        )
    }.combine(
        combine(
            isRefreshingCollectionFlow,
            previewCandidateFlow,
            previewFranchiseFlow,
            isLoadingPreviewFlow,
        ) { refreshingCol, cand, prev, loadPrev ->
            ScheduleExtraState(refreshingCol, cand, prev, loadPrev)
        },
    ) { base, extra ->
        base.copy(
            isRefreshingCollection = extra.refreshingCollection,
            previewCandidate = extra.previewCandidate,
            previewFranchise = extra.previewFranchise,
            isLoadingPreview = extra.isLoadingPreview,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ScheduleUiState(),
    )

    fun refreshActiveTab(onFinished: (String) -> Unit = {}) {
        if (activeTabFlow.value == ScheduleTab.MY_COLLECTION) {
            if (isRefreshingCollectionFlow.value) return
            viewModelScope.launch {
                isRefreshingCollectionFlow.value = true
                try {
                    val changes = repository.syncAllFranchises(force = true).size
                    onFinished(if (changes > 0) "$changes jadwal diperbarui" else "Semua jadwal sudah terbaru")
                } finally {
                    isRefreshingCollectionFlow.value = false
                }
            }
        } else {
            loadPopularUpcoming(forceRefresh = true)
        }
    }

    fun retryPreview() {
        previewCandidateFlow.value?.let { openCandidatePreview(it) }
    }

    fun selectTab(tab: ScheduleTab) {
        activeTabFlow.value = tab
        if (tab == ScheduleTab.POPULAR_UPCOMING && !popularLoaded) {
            loadPopularUpcoming()
        }
    }

    fun refreshPopularUpcoming() {
        loadPopularUpcoming(forceRefresh = true)
    }

    private fun loadPopularUpcoming(forceRefresh: Boolean = false) {
        if (isLoadingPopularFlow.value) return
        viewModelScope.launch {
            isLoadingPopularFlow.value = true
            try {
                popularFlow.value = runCatching {
                    repository.discoverUpcomingHighlights(forceRefresh = forceRefresh)
                }.getOrElse { emptyList() }
                popularLoaded = popularFlow.value.isNotEmpty()
            } finally {
                isLoadingPopularFlow.value = false
            }
        }
    }

    fun openCandidatePreview(candidate: MediaCandidate) {
        previewCandidateFlow.value = candidate
        previewFranchiseFlow.value = null
        isLoadingPreviewFlow.value = true
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val built = runCatching { repository.buildFranchisePreview(candidate) }.getOrNull()
            previewFranchiseFlow.value = built
            isLoadingPreviewFlow.value = false
        }
    }

    fun saveCandidatePreview(lastWatchedOrderIndex: Int?, progressUncertain: Boolean) {
        val preview = previewFranchiseFlow.value
        dismissPreview()
        if (preview != null) {
            viewModelScope.launch {
                repository.saveFranchiseWithProgress(
                    preview = preview,
                    lastWatchedOrderIndex = lastWatchedOrderIndex,
                    progressUncertain = progressUncertain,
                )
            }
        }
    }

    fun dismissPreview() {
        previewJob?.cancel()
        previewCandidateFlow.value = null
        previewFranchiseFlow.value = null
        isLoadingPreviewFlow.value = false
    }

    private fun buildScheduleSections(
        franchises: List<TrackedFranchise>,
        mode: com.notifilm.app.domain.model.NotificationPreferenceMode,
    ): Pair<List<ScheduleMonthGroup>, List<ScheduleUndatedItem>> {
        val datedEntries = mutableListOf<Pair<String, ScheduleDatedItem>>()
        val undated = mutableListOf<ScheduleUndatedItem>()

        franchises.forEach { franchise ->
            val summary = ReleaseStatusEvaluator.evaluate(franchise, mode)
            val upcomingEntry = summary.nextUpcomingEntry

            if (upcomingEntry != null) {
                val effectiveDate = if (upcomingEntry.releaseState == EntryReleaseState.AIRING &&
                    upcomingEntry.nextEpisodeAiringEpochSec != null &&
                    upcomingEntry.nextEpisodeAiringEpochSec > 0L
                ) {
                    val ld = Instant.ofEpochSecond(upcomingEntry.nextEpisodeAiringEpochSec)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                    ReleaseDateInfo.fromYmd(ld.year, ld.monthValue, ld.dayOfMonth)
                } else {
                    upcomingEntry.releaseDate
                }

                val groupHeader = IndonesianDateFormatter.formatMonthGroupHeader(effectiveDate)
                if (groupHeader != null) {
                    val dayPrefix = IndonesianDateFormatter.formatScheduleDayPrefix(effectiveDate)
                    val labelPart = if (upcomingEntry.releaseState == EntryReleaseState.AIRING &&
                        upcomingEntry.nextEpisodeNumber != null
                    ) {
                        "${upcomingEntry.shortLabel} Ep ${upcomingEntry.nextEpisodeNumber}"
                    } else {
                        upcomingEntry.shortLabel
                    }
                    datedEntries += groupHeader to ScheduleDatedItem(
                        franchiseId = franchise.id,
                        title = franchise.title,
                        posterUrl = upcomingEntry.posterUrl ?: franchise.posterUrl,
                        subtitle = "$dayPrefix · $labelPart",
                        sortKey = ReleaseStatusEvaluator.upcomingSortKey(upcomingEntry),
                    )
                } else {
                    undated += ScheduleUndatedItem(
                        franchiseId = franchise.id,
                        title = franchise.title,
                        posterUrl = upcomingEntry.posterUrl ?: franchise.posterUrl,
                        subtitle = "Lanjutan diumumkan",
                    )
                }
            } else if (summary.bucket == FranchiseBucket.COMPLETED && franchise.notifyOnRelease) {
                undated += ScheduleUndatedItem(
                    franchiseId = franchise.id,
                    title = franchise.title,
                    posterUrl = franchise.posterUrl,
                    subtitle = "Belum ada kabar",
                )
            }
        }

        val sortedDated = datedEntries.sortedBy { it.second.sortKey }
        val groupedMap = LinkedHashMap<String, MutableList<ScheduleDatedItem>>()
        sortedDated.forEach { (header, item) ->
            groupedMap.getOrPut(header) { mutableListOf() }.add(item)
        }
        val groups = groupedMap.map { (header, items) ->
            ScheduleMonthGroup(header = header, items = items)
        }

        return groups to undated
    }
}

private data class ScheduleExtraState(
    val refreshingCollection: Boolean,
    val previewCandidate: MediaCandidate?,
    val previewFranchise: TrackedFranchise?,
    val isLoadingPreview: Boolean,
)
