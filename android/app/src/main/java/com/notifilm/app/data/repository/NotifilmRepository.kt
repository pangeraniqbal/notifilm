package com.notifilm.app.data.repository

import com.notifilm.app.data.aggregator.FranchiseGraphBuilder
import com.notifilm.app.data.aggregator.MultiSourceReconciler
import com.notifilm.app.data.local.CollectionBackupCodec
import com.notifilm.app.data.local.LocalEntityMappers
import com.notifilm.app.data.local.UserPreferencesRepository
import com.notifilm.app.data.local.dao.NotificationEventDao
import com.notifilm.app.data.local.dao.TrackedFranchiseDao
import com.notifilm.app.data.local.entity.NotificationEventEntity
import com.notifilm.app.data.remote.AniListClient
import com.notifilm.app.data.remote.CinemetaClient
import com.notifilm.app.data.remote.ImdbSuggestClient
import com.notifilm.app.data.remote.JikanClient
import com.notifilm.app.data.remote.KitsuClient
import com.notifilm.app.data.remote.TimedMemoryCache
import com.notifilm.app.data.remote.TmdbClient
import com.notifilm.app.data.remote.TvMazeClient
import com.notifilm.app.domain.logic.SmartQueryEngine
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.SyncChange
import com.notifilm.app.domain.model.TrackedFranchise
import com.notifilm.app.domain.model.UserPreferences
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

data class SearchStreamUpdate(
    val results: List<MediaCandidate>,
    val correctedSuggestion: String?,
    val isStillEnriching: Boolean,
)

/**
 * High-speed, offline-first repository with progressive streaming search,
 * multi-layer in-memory TTL caches, and bounded parallel multi-source sync.
 */
class NotifilmRepository(
    private val trackedFranchiseDao: TrackedFranchiseDao,
    private val notificationEventDao: NotificationEventDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val imdbSuggestClient: ImdbSuggestClient,
    private val aniListClient: AniListClient,
    private val jikanClient: JikanClient,
    private val kitsuClient: KitsuClient,
    private val tvMazeClient: TvMazeClient,
    private val cinemetaClient: CinemetaClient,
    private val tmdbClient: TmdbClient,
    private val graphBuilder: FranchiseGraphBuilder,
) {
    private val searchCache = TimedMemoryCache<String, List<MediaCandidate>>(maxEntries = 60, ttlMs = 10L * 60L * 1_000L)
    private val discoverCache = TimedMemoryCache<String, List<MediaCandidate>>(maxEntries = 48, ttlMs = 15L * 60L * 1_000L)
    private val previewCache = TimedMemoryCache<String, TrackedFranchise>(maxEntries = 40, ttlMs = 10L * 60L * 1_000L)
    private val upcomingCache = TimedMemoryCache<String, List<MediaCandidate>>(maxEntries = 4, ttlMs = 15L * 60L * 1_000L)

    val preferencesFlow: Flow<UserPreferences> = preferencesRepository.preferencesFlow

    fun observeTrackedFranchises(): Flow<List<TrackedFranchise>> =
        trackedFranchiseDao.observeAllWithEntries().map { list ->
            list.map(LocalEntityMappers::toDomain)
        }

    fun observeFranchise(franchiseId: String): Flow<TrackedFranchise?> =
        trackedFranchiseDao.observeByIdWithEntries(franchiseId).map { item ->
            item?.let(LocalEntityMappers::toDomain)
        }

    fun observeTrackedIds(): Flow<Set<String>> =
        trackedFranchiseDao.observeTrackedIds().map { it.toSet() }

    /**
     * Progressive streaming smart search:
     * - Returns cached results in 0ms when available
     * - Streams ultra-fast sources (IMDb Suggest ~100ms, AniList ~250ms, TVMaze ~250ms) IMMEDIATELY
     *   without waiting for slower enrichment APIs (Jikan/Cinemeta)
     * - Automatically expands abbreviations & corrects typos ("jjk", "attak on ttan", "spidrman")
     * - Applies fuzzy prefix & typo-tolerant ranking on every emission
     */
    fun searchCatalogStream(
        rawQuery: String,
        mediaTypeFilter: MediaType? = null,
    ): Flow<SearchStreamUpdate> = channelFlow {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) {
            send(SearchStreamUpdate(emptyList(), correctedSuggestion = null, isStillEnriching = false))
            return@channelFlow
        }

        val expandedQuery = SmartQueryEngine.resolveExpandedOrCorrectedQuery(clean)
        val cacheKey = "${clean.lowercase()}|${mediaTypeFilter?.name ?: "ALL"}"
        searchCache.get(cacheKey)?.let { cached ->
            send(SearchStreamUpdate(cached, correctedSuggestion = expandedQuery, isStillEnriching = false))
            return@channelFlow
        }

        val mergeMutex = Mutex()
        val accumulatedBatches = mutableListOf<List<MediaCandidate>>()
        var latestRanked: List<MediaCandidate> = emptyList()

        suspend fun emitBatch(batch: List<MediaCandidate>) {
            if (batch.isEmpty()) return
            val snapshot = mergeMutex.withLock {
                accumulatedBatches.add(batch)
                val merged = MultiSourceReconciler.mergeCandidates(accumulatedBatches)
                val filtered = if (mediaTypeFilter == null) {
                    merged
                } else {
                    merged.filter { it.mediaType == mediaTypeFilter }
                }
                latestRanked = SmartQueryEngine.rankCandidates(clean, expandedQuery, filtered)
                latestRanked
            }
            send(
                SearchStreamUpdate(
                    results = snapshot,
                    correctedSuggestion = expandedQuery,
                    isStillEnriching = true,
                ),
            )
        }

        val tmdbReady = tmdbClient.isConfigured()
        val searchTerms = listOfNotNull(clean, expandedQuery).distinct()

        supervisorScope {
            // Wave 1: Ultra-fast primary autocomplete sources (streamed independently as each finishes)
            val wave1Jobs = buildList {
                // IMDb Suggest CDN (~80-150ms) — handles typos & incomplete prefixes for Movie/Series
                if (mediaTypeFilter != MediaType.ANIME) {
                    searchTerms.forEach { term ->
                        add(
                            launch {
                                val res = imdbSuggestClient.suggest(term, mediaTypeFilter)
                                emitBatch(res)
                            },
                        )
                    }
                }
                // AniList GraphQL (~250ms) — fast Anime search
                if (mediaTypeFilter == null || mediaTypeFilter == MediaType.ANIME) {
                    searchTerms.forEach { term ->
                        add(
                            launch {
                                val res = aniListClient.searchAnime(term, perPage = 12)
                                emitBatch(res)
                            },
                        )
                    }
                }
                // TVMaze (~250ms) — native typo-tolerant Series search
                if (mediaTypeFilter == null || mediaTypeFilter == MediaType.SERIES) {
                    add(
                        launch {
                            val res = tvMazeClient.searchShows(expandedQuery ?: clean)
                            emitBatch(res)
                        },
                    )
                }
                // Optional TMDB if configured
                if (tmdbReady && mediaTypeFilter != MediaType.ANIME) {
                    add(
                        launch {
                            val res = tmdbClient.searchMulti(expandedQuery ?: clean)
                            emitBatch(res)
                        },
                    )
                }
            }

            // Wave 2: Secondary enrichment APIs with tight time budget so spinner never hangs
            val wave2Jobs = buildList {
                if (clean.length >= 3 && (mediaTypeFilter == null || mediaTypeFilter == MediaType.ANIME)) {
                    add(
                        launch {
                            val res = withTimeoutOrNull(2_800L) {
                                jikanClient.searchAnime(expandedQuery ?: clean, limit = 8)
                            }.orEmpty()
                            emitBatch(res)
                        },
                    )
                }
                if (clean.length >= 3 && mediaTypeFilter != MediaType.ANIME) {
                    if (mediaTypeFilter == null || mediaTypeFilter == MediaType.MOVIE) {
                        add(
                            launch {
                                val res = withTimeoutOrNull(2_500L) {
                                    cinemetaClient.search(expandedQuery ?: clean, MediaType.MOVIE, limit = 8)
                                }.orEmpty()
                                emitBatch(res)
                            },
                        )
                    }
                    if (mediaTypeFilter == null || mediaTypeFilter == MediaType.SERIES) {
                        add(
                            launch {
                                val res = withTimeoutOrNull(2_500L) {
                                    cinemetaClient.search(expandedQuery ?: clean, MediaType.SERIES, limit = 8)
                                }.orEmpty()
                                emitBatch(res)
                            },
                        )
                    }
                }
            }

            wave1Jobs.forEach { it.join() }
            wave2Jobs.forEach { it.join() }

            // Kitsu fallback ONLY if anime search yielded zero results
            if (latestRanked.isEmpty() && (mediaTypeFilter == null || mediaTypeFilter == MediaType.ANIME)) {
                val kitsuFallback = withTimeoutOrNull(2_500L) {
                    kitsuClient.searchAnime(expandedQuery ?: clean, limit = 8)
                }.orEmpty()
                emitBatch(kitsuFallback)
            }
        }

        if (latestRanked.isNotEmpty()) {
            searchCache.put(cacheKey, latestRanked)
        }
        send(
            SearchStreamUpdate(
                results = latestRanked,
                correctedSuggestion = expandedQuery,
                isStillEnriching = false,
            ),
        )
    }

    suspend fun recordSearchQuery(query: String) {
        preferencesRepository.addRecentSearch(query)
    }

    suspend fun clearSearchHistory() {
        preferencesRepository.clearRecentSearches()
    }

    /**
     * Visual discovery for "Pernah nonton yang mana?" & "Lupa judulnya?" with 15-min memory cache.
     */
    suspend fun discoverByClues(
        mediaType: MediaType,
        genreIndonesian: String? = null,
        year: Int? = null,
        page: Int = 1,
    ): List<MediaCandidate> {
        val cacheKey = "${mediaType.name}|${genreIndonesian.orEmpty()}|${year ?: "ALL"}|$page"
        discoverCache.get(cacheKey)?.let { return it }

        val result = supervisorScope {
            val lists = when (mediaType) {
                MediaType.ANIME -> listOf(
                    async { aniListClient.discoverAnime(genreIndonesian = genreIndonesian, year = year, page = page) },
                ).awaitAll()

                MediaType.MOVIE -> listOf(
                    async { tmdbClient.discover(MediaType.MOVIE, genreIndonesian = genreIndonesian, year = year, page = page) },
                    async { cinemetaClient.discover(MediaType.MOVIE, genreIndonesian = genreIndonesian, year = year) },
                ).awaitAll()

                MediaType.SERIES -> listOf(
                    async { tmdbClient.discover(MediaType.SERIES, genreIndonesian = genreIndonesian, year = year, page = page) },
                    async { cinemetaClient.discover(MediaType.SERIES, genreIndonesian = genreIndonesian, year = year) },
                ).awaitAll()
            }
            MultiSourceReconciler.mergeCandidates(lists)
        }

        if (result.isNotEmpty()) {
            discoverCache.put(cacheKey, result)
        }
        return result
    }

    /**
     * Popular upcoming releases across Anime & Series (cached 15 min, bounded timeouts).
     */
    suspend fun discoverUpcomingHighlights(forceRefresh: Boolean = false): List<MediaCandidate> {
        val key = "popular_upcoming"
        if (!forceRefresh) {
            upcomingCache.get(key)?.let { return it }
        }
        val merged = supervisorScope {
            val lists = listOf(
                async { withTimeoutOrNull(3_500L) { aniListClient.getUpcomingPopularAnime() }.orEmpty() },
                async { withTimeoutOrNull(3_500L) { jikanClient.getUpcomingAnime() }.orEmpty() },
                async { withTimeoutOrNull(3_500L) { tvMazeClient.getUpcomingWebSchedule() }.orEmpty() },
            ).awaitAll()
            MultiSourceReconciler.mergeCandidates(lists)
        }
        if (merged.isNotEmpty()) {
            upcomingCache.put(key, merged)
        }
        return merged
    }

    /**
     * Fetches fast chronological watch-order timeline for QuickProgressSheet (with 10-min cache).
     */
    suspend fun buildFranchisePreview(candidate: MediaCandidate): TrackedFranchise {
        previewCache.get(candidate.canonicalId)?.let { return it }
        val built = graphBuilder.buildFromCandidate(candidate, fastPreview = true)
        previewCache.put(candidate.canonicalId, built)
        return built
    }

    /**
     * Persists a TrackedFranchise with the user's chosen progress.
     */
    suspend fun saveFranchiseWithProgress(
        preview: TrackedFranchise,
        lastWatchedOrderIndex: Int?,
        progressUncertain: Boolean = false,
        notifyOnRelease: Boolean = true,
    ) {
        val now = System.currentTimeMillis()
        val existing = trackedFranchiseDao.getByIdWithEntries(preview.id)
            ?.let(LocalEntityMappers::toDomain)

        val entriesWithProgress = preview.entries.mapIndexed { idx, entry ->
            val isReleasedOrAiring = entry.releaseState == EntryReleaseState.RELEASED_COMPLETE ||
                entry.releaseState == EntryReleaseState.AIRING
            val shouldMarkWatched = !progressUncertain &&
                lastWatchedOrderIndex != null &&
                idx <= lastWatchedOrderIndex &&
                isReleasedOrAiring

            entry.copy(
                orderIndex = idx,
                watched = shouldMarkWatched,
                watchedEpisodes = if (shouldMarkWatched) {
                    entry.totalEpisodes ?: entry.airedEpisodes ?: 1
                } else {
                    0
                },
            )
        }

        val toSave = preview.copy(
            notifyOnRelease = notifyOnRelease,
            progressUncertain = progressUncertain,
            addedAtEpochMs = existing?.addedAtEpochMs ?: now,
            lastSyncedEpochMs = now,
            entries = entriesWithProgress,
        )

        val (franchiseEntity, entryEntities) = LocalEntityMappers.toEntity(toSave)
        trackedFranchiseDao.replaceFranchiseAndEntries(franchiseEntity, entryEntities)
    }

    suspend fun setEntryWatched(
        franchiseId: String,
        entryId: String,
        watched: Boolean,
    ) {
        val current = trackedFranchiseDao.getByIdWithEntries(franchiseId)
            ?.let(LocalEntityMappers::toDomain) ?: return
        val entry = current.entries.firstOrNull { it.id == entryId } ?: return
        val watchedEpisodes = if (watched) {
            entry.totalEpisodes ?: entry.airedEpisodes ?: 1
        } else {
            0
        }
        trackedFranchiseDao.updateEntryProgress(entryId, watched, watchedEpisodes)
        if (current.progressUncertain) {
            trackedFranchiseDao.updateProgressUncertain(franchiseId, false)
        }
    }

    suspend fun updateEntryWatchedEpisodes(
        franchiseId: String,
        entryId: String,
        watchedEpisodes: Int,
    ) {
        val current = trackedFranchiseDao.getByIdWithEntries(franchiseId)
            ?.let(LocalEntityMappers::toDomain) ?: return
        val entry = current.entries.firstOrNull { it.id == entryId } ?: return
        val clamped = watchedEpisodes.coerceAtLeast(0)
        val total = entry.totalEpisodes
        val isNowWatched = entry.releaseState == EntryReleaseState.RELEASED_COMPLETE &&
            total != null && total > 0 && clamped >= total
        trackedFranchiseDao.updateEntryProgress(entryId, isNowWatched, clamped)
        if (current.progressUncertain && clamped > 0) {
            trackedFranchiseDao.updateProgressUncertain(franchiseId, false)
        }
    }

    suspend fun setEntrySkipped(entryId: String, skipped: Boolean) {
        trackedFranchiseDao.updateEntrySkipped(entryId, skipped)
    }

    suspend fun setNotifyOnRelease(franchiseId: String, enabled: Boolean) {
        trackedFranchiseDao.updateNotifyOnRelease(franchiseId, enabled)
    }

    suspend fun deleteFranchise(franchiseId: String) {
        trackedFranchiseDao.deleteFranchise(franchiseId)
        notificationEventDao.deleteForFranchise(franchiseId)
    }

    suspend fun syncSingleFranchise(franchiseId: String): List<SyncChange> {
        val existing = trackedFranchiseDao.getByIdWithEntries(franchiseId)
            ?.let(LocalEntityMappers::toDomain) ?: return emptyList()
        val prefs = preferencesRepository.current()
        val updated = graphBuilder.refreshTracked(existing)
        val (franchiseEntity, entryEntities) = LocalEntityMappers.toEntity(updated)
        trackedFranchiseDao.replaceFranchiseAndEntries(franchiseEntity, entryEntities)
        return MultiSourceReconciler.detectSyncChanges(existing, updated, prefs.notificationMode)
    }

    /**
     * Syncs all tracked franchises with bounded 3x parallelism so manual & background syncs finish fast.
     */
    suspend fun syncAllFranchises(force: Boolean = false): List<SyncChange> {
        val prefs = preferencesRepository.current()
        val now = System.currentTimeMillis()
        if (!force && now - prefs.lastGlobalSyncEpochMs < STALE_SYNC_WINDOW_MS) {
            return emptyList()
        }

        val allTracked = trackedFranchiseDao.getAllWithEntries().map(LocalEntityMappers::toDomain)
        if (allTracked.isEmpty()) {
            preferencesRepository.setLastGlobalSyncEpochMs(now)
            return emptyList()
        }

        val semaphore = Semaphore(permits = 3)
        val results = supervisorScope {
            allTracked.map { franchise ->
                async {
                    semaphore.withPermit {
                        val updated = runCatching { graphBuilder.refreshTracked(franchise, now) }.getOrNull()
                            ?: return@withPermit null
                        val (franchiseEntity, entryEntities) = LocalEntityMappers.toEntity(updated)
                        trackedFranchiseDao.replaceFranchiseAndEntries(franchiseEntity, entryEntities)
                        val changes = MultiSourceReconciler.detectSyncChanges(
                            previous = franchise,
                            updated = updated,
                            preferenceMode = prefs.notificationMode,
                        )
                        (updated.lastSyncedEpochMs == now) to changes
                    }
                }
            }.awaitAll().filterNotNull()
        }

        val syncedCount = results.count { it.first }
        if (syncedCount > 0) {
            preferencesRepository.setLastGlobalSyncEpochMs(now)
        }
        notificationEventDao.pruneOlderThan(now - NOTIFICATION_HISTORY_RETENTION_MS)
        return results.flatMap { it.second }
    }

    suspend fun shouldDispatchNotification(eventKey: String): Boolean =
        !notificationEventDao.exists(eventKey)

    suspend fun markNotificationDispatched(eventKey: String, franchiseId: String) {
        notificationEventDao.insert(
            NotificationEventEntity(
                eventKey = eventKey,
                franchiseId = franchiseId,
                sentAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun exportBackupJson(): String {
        val all = trackedFranchiseDao.getAllWithEntries().map(LocalEntityMappers::toDomain)
        return CollectionBackupCodec.encode(all)
    }

    suspend fun importBackupJson(rawJson: String): Result<Int> {
        return CollectionBackupCodec.decode(rawJson).map { franchises ->
            var importedCount = 0
            franchises.forEach { franchise ->
                val (entity, entries) = LocalEntityMappers.toEntity(franchise)
                trackedFranchiseDao.replaceFranchiseAndEntries(entity, entries)
                importedCount++
            }
            importedCount
        }
    }

    companion object {
        private const val STALE_SYNC_WINDOW_MS = 15L * 60L * 1_000L // 15 minutes
        private const val NOTIFICATION_HISTORY_RETENTION_MS = 180L * 24L * 60L * 60L * 1_000L // 180 days
    }
}
