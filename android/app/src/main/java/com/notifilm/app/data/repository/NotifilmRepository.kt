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
import com.notifilm.app.data.remote.JikanClient
import com.notifilm.app.data.remote.KitsuClient
import com.notifilm.app.data.remote.TmdbClient
import com.notifilm.app.data.remote.TvMazeClient
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.SyncChange
import com.notifilm.app.domain.model.TrackedFranchise
import com.notifilm.app.domain.model.UserPreferences
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.supervisorScope

/**
 * Single offline-first source of truth for UI ViewModels and WorkManager background workers.
 */
class NotifilmRepository(
    private val trackedFranchiseDao: TrackedFranchiseDao,
    private val notificationEventDao: NotificationEventDao,
    private val preferencesRepository: UserPreferencesRepository,
    private val aniListClient: AniListClient,
    private val jikanClient: JikanClient,
    private val kitsuClient: KitsuClient,
    private val tvMazeClient: TvMazeClient,
    private val cinemetaClient: CinemetaClient,
    private val tmdbClient: TmdbClient,
    private val graphBuilder: FranchiseGraphBuilder,
) {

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
     * Multi-source parallel search across up to 6 APIs with automatic deduplication & ranking.
     */
    suspend fun searchCatalog(
        query: String,
        mediaTypeFilter: MediaType? = null,
    ): List<MediaCandidate> = supervisorScope {
        val clean = query.trim()
        if (clean.length < 2) return@supervisorScope emptyList()

        val jobs = buildList {
            if (mediaTypeFilter == null || mediaTypeFilter == MediaType.ANIME) {
                add(async { aniListClient.searchAnime(clean) })
                add(async { jikanClient.searchAnime(clean) })
                add(async { kitsuClient.searchAnime(clean) })
            }
            if (mediaTypeFilter == null || mediaTypeFilter == MediaType.SERIES) {
                add(async { tvMazeClient.searchShows(clean) })
                add(async { cinemetaClient.search(clean, MediaType.SERIES) })
            }
            if (mediaTypeFilter == null || mediaTypeFilter == MediaType.MOVIE) {
                add(async { cinemetaClient.search(clean, MediaType.MOVIE) })
            }
            if (mediaTypeFilter != MediaType.ANIME && tmdbClient.isConfigured()) {
                add(
                    async {
                        val all = tmdbClient.searchMulti(clean)
                        if (mediaTypeFilter == null) all else all.filter { it.mediaType == mediaTypeFilter }
                    },
                )
            }
        }

        val results = jobs.awaitAll()
        MultiSourceReconciler.mergeCandidates(results)
    }

    /**
     * Visual discovery for "Pernah nonton yang mana?" (Screen 1) & "Lupa judulnya?" (Screen 6).
     */
    suspend fun discoverByClues(
        mediaType: MediaType,
        genreIndonesian: String? = null,
        year: Int? = null,
        page: Int = 1,
    ): List<MediaCandidate> = supervisorScope {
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

    /**
     * Popular upcoming releases across Anime & Series for the optional Schedule discovery toggle.
     */
    suspend fun discoverUpcomingHighlights(): List<MediaCandidate> = supervisorScope {
        val lists = listOf(
            async { aniListClient.getUpcomingPopularAnime() },
            async { jikanClient.getUpcomingAnime() },
            async { tvMazeClient.getUpcomingWebSchedule() },
        ).awaitAll()
        MultiSourceReconciler.mergeCandidates(lists)
    }

    /**
     * Fetches full chronological watch-order timeline for the Quick Progress picker ("Sampai mana?").
     */
    suspend fun buildFranchisePreview(candidate: MediaCandidate): TrackedFranchise {
        return graphBuilder.buildFromCandidate(candidate)
    }

    /**
     * Persists a TrackedFranchise with the user's chosen progress:
     * - lastWatchedOrderIndex == null -> "Belum mulai (Ingin ditonton)"
     * - lastWatchedOrderIndex >= 0 -> marks all released entries up to that index as watched
     * - progressUncertain == true -> user tapped "Saya lupa" and chose to decide later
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

    /**
     * Refreshes a single franchise against all active sources and returns newly detected release events.
     */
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
     * Syncs all tracked franchises (skips if synced recently unless force == true).
     */
    suspend fun syncAllFranchises(force: Boolean = false): List<SyncChange> {
        val prefs = preferencesRepository.current()
        val now = System.currentTimeMillis()
        if (!force && now - prefs.lastGlobalSyncEpochMs < STALE_SYNC_WINDOW_MS) {
            return emptyList()
        }

        val allTracked = trackedFranchiseDao.getAllWithEntries().map(LocalEntityMappers::toDomain)
        val allChanges = mutableListOf<SyncChange>()
        var syncedCount = 0

        for (franchise in allTracked) {
            val updated = runCatching { graphBuilder.refreshTracked(franchise, now) }.getOrNull()
                ?: continue
            if (updated.lastSyncedEpochMs == now) {
                syncedCount++
            }
            val (franchiseEntity, entryEntities) = LocalEntityMappers.toEntity(updated)
            trackedFranchiseDao.replaceFranchiseAndEntries(franchiseEntity, entryEntities)
            allChanges += MultiSourceReconciler.detectSyncChanges(
                previous = franchise,
                updated = updated,
                preferenceMode = prefs.notificationMode,
            )
        }

        if (allTracked.isEmpty() || syncedCount > 0) {
            preferencesRepository.setLastGlobalSyncEpochMs(now)
        }
        notificationEventDao.pruneOlderThan(now - NOTIFICATION_HISTORY_RETENTION_MS)
        return allChanges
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
