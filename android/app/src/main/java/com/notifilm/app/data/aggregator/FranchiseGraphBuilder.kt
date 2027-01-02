package com.notifilm.app.data.aggregator

import com.notifilm.app.data.remote.AniListClient
import com.notifilm.app.data.remote.AniListMediaDetail
import com.notifilm.app.data.remote.CinemetaClient
import com.notifilm.app.data.remote.JikanClient
import com.notifilm.app.data.remote.KitsuClient
import com.notifilm.app.data.remote.TmdbClient
import com.notifilm.app.data.remote.TvMazeClient
import com.notifilm.app.data.remote.WikidataClient
import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/**
 * High-speed watch-order graph builder (Season + Canon Movie + Upcoming).
 * Uses nested 2-level AniList GraphQL + single batch expansion and parallel cross-checks
 * with strict interactive preview budgets so QuickProgressSheet opens in ~0.6-1.5s.
 */
class FranchiseGraphBuilder(
    private val aniListClient: AniListClient,
    private val jikanClient: JikanClient,
    private val kitsuClient: KitsuClient,
    private val tvMazeClient: TvMazeClient,
    private val cinemetaClient: CinemetaClient,
    private val wikidataClient: WikidataClient,
    private val tmdbClient: TmdbClient,
) {

    suspend fun buildFromCandidate(
        candidate: MediaCandidate,
        nowEpochMs: Long = System.currentTimeMillis(),
        preserveFranchiseId: String? = null,
        fastPreview: Boolean = false,
    ): TrackedFranchise {
        return when (candidate.mediaType) {
            MediaType.ANIME -> buildAnimeFranchise(candidate, nowEpochMs, preserveFranchiseId, fastPreview)
            MediaType.SERIES -> buildSeriesFranchise(candidate, nowEpochMs, preserveFranchiseId, fastPreview)
            MediaType.MOVIE -> buildMovieFranchise(candidate, nowEpochMs, preserveFranchiseId, fastPreview)
        }
    }

    suspend fun refreshTracked(
        existing: TrackedFranchise,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): TrackedFranchise {
        val candidate = MediaCandidate(
            canonicalId = existing.id,
            title = existing.title,
            mediaType = existing.mediaType,
            posterUrl = existing.posterUrl,
            backdropUrl = existing.backdropUrl,
            sources = existing.sources.toSet(),
            externalIds = existing.externalIds,
        )
        val fresh = buildFromCandidate(
            candidate = candidate,
            nowEpochMs = nowEpochMs,
            preserveFranchiseId = existing.id,
            fastPreview = false,
        )
        val reconciledEntries = if (fresh.entries.isNotEmpty()) {
            MultiSourceReconciler.preserveUserProgress(existing.entries, fresh.entries)
        } else {
            existing.entries
        }
        return existing.copy(
            title = existing.title,
            posterUrl = fresh.posterUrl ?: existing.posterUrl,
            backdropUrl = fresh.backdropUrl ?: existing.backdropUrl,
            sources = (existing.sources + fresh.sources).distinct(),
            externalIds = existing.externalIds.mergeWith(fresh.externalIds),
            lastSyncedEpochMs = if (fresh.entries.isNotEmpty()) nowEpochMs else existing.lastSyncedEpochMs,
            entries = reconciledEntries,
        )
    }

    // -------------------------------------------------------------------------
    // 1. ANIME GRAPH BUILDER (1-2 requests total via nested GraphQL + batch id_in)
    // -------------------------------------------------------------------------
    private suspend fun buildAnimeFranchise(
        candidate: MediaCandidate,
        nowEpochMs: Long,
        preserveFranchiseId: String?,
        fastPreview: Boolean,
    ): TrackedFranchise = supervisorScope {
        val seedAniList = resolveAniListSeed(candidate)

        if (seedAniList != null) {
            // Collect nodes from the 2-level nested response (0 extra HTTP calls!)
            val collected = LinkedHashMap<Int, AniListMediaDetail>()
            val frontierIds = LinkedHashSet<Int>()

            fun absorb(node: AniListMediaDetail, allowFrontier: Boolean) {
                if (collected.size >= MAX_ANIME_GRAPH_NODES && !collected.containsKey(node.id)) return
                val existing = collected[node.id]
                if (existing == null || node.relations.size > existing.relations.size) {
                    collected[node.id] = node
                }
                val relevant = node.relations.filter { isRelevantAnimeRelation(it.relationType, it.media) }
                for (rel in relevant) {
                    val child = rel.media
                    if (!collected.containsKey(child.id) && collected.size < MAX_ANIME_GRAPH_NODES) {
                        collected[child.id] = child
                    }
                    if (child.relations.isNotEmpty()) {
                        absorb(child, allowFrontier = true)
                    } else if (allowFrontier && (rel.relationType.equals("PREQUEL", true) || rel.relationType.equals("SEQUEL", true))) {
                        frontierIds.add(child.id)
                    }
                }
            }

            absorb(seedAniList, allowFrontier = true)

            // Expand all remaining frontier tips in ONE SINGLE batch query + parallel Jikan check
            val batchExpandDeferred = async {
                val toFetch = frontierIds.filter { id -> collected[id]?.relations.isNullOrEmpty() }.take(8)
                if (toFetch.isNotEmpty() && collected.size < MAX_ANIME_GRAPH_NODES) {
                    withTimeoutOrNull(if (fastPreview) 1_800L else 5_000L) {
                        aniListClient.getMediaBatchWithRelations(toFetch)
                    }.orEmpty()
                } else {
                    emptyList()
                }
            }

            val prelimLatestMalId = collected.values
                .sortedWith(compareBy({ it.startDate.year ?: Int.MAX_VALUE }, { it.id }))
                .lastOrNull()?.malId ?: seedAniList.malId

            val jikanCrossCheckDeferred = async {
                if (prelimLatestMalId == null) return@async emptyList<FranchiseEntry>()
                withTimeoutOrNull(if (fastPreview) 1_600L else 5_000L) {
                    crossCheckAnimeWithJikan(
                        malId = prelimLatestMalId,
                        franchiseId = preserveFranchiseId ?: "anilist:${seedAniList.id}",
                        baseTitle = cleanAnimeRootTitle(seedAniList.title),
                        knownMalIds = collected.values.mapNotNull { it.malId }.toSet(),
                    )
                }.orEmpty()
            }

            batchExpandDeferred.await().forEach { expandedNode ->
                absorb(expandedNode, allowFrontier = false)
            }

            val orderedNodes = collected.values.sortedWith(
                compareBy<AniListMediaDetail>(
                    { it.startDate.year ?: Int.MAX_VALUE },
                    { it.startDate.month ?: 12 },
                    { it.startDate.day ?: 31 },
                    { it.id },
                ),
            )

            val rootNode = orderedNodes.firstOrNull { it.format == "TV" } ?: orderedNodes.first()
            val franchiseId = preserveFranchiseId ?: "anilist:${rootNode.id}"
            val baseTitle = cleanAnimeRootTitle(rootNode.title)

            var seasonCounter = 0
            var movieCounter = 0
            val aniListEntries = orderedNodes.mapIndexed { idx, node ->
                val kind = AniListClient.mapFormatToKind(node.format)
                val shortLabel = when (kind) {
                    EntryKind.MOVIE -> {
                        movieCounter++
                        extractShortMovieLabel(baseTitle, node.title, movieCounter)
                    }
                    EntryKind.SEASON -> {
                        seasonCounter++
                        extractShortSeasonLabel(node.title, seasonCounter)
                    }
                    EntryKind.OVA -> "OVA"
                    EntryKind.SPECIAL -> "Spesial"
                    EntryKind.PART -> "Part ${idx + 1}"
                }

                val releaseState = AniListClient.mapStatusToReleaseState(node.status, node.startDate)
                val airedEps = when {
                    releaseState == EntryReleaseState.RELEASED_COMPLETE -> node.episodes
                    node.nextEpisodeNumber != null -> (node.nextEpisodeNumber - 1).coerceAtLeast(0)
                    else -> null
                }

                FranchiseEntry(
                    id = "$franchiseId:al_${node.id}",
                    franchiseId = franchiseId,
                    orderIndex = idx,
                    title = node.title,
                    shortLabel = shortLabel,
                    kind = kind,
                    posterUrl = node.posterUrl,
                    releaseState = releaseState,
                    releaseDate = node.startDate,
                    totalEpisodes = node.episodes,
                    airedEpisodes = airedEps,
                    nextEpisodeNumber = node.nextEpisodeNumber,
                    nextEpisodeAiringEpochSec = node.nextEpisodeAiringAt,
                    memoryHint = node.memoryHint,
                    sources = listOf(DataSourceId.ANILIST),
                    externalIds = ExternalIds(anilistId = node.id, malId = node.malId),
                )
            }

            val malEntries = jikanCrossCheckDeferred.await().map { it.copy(franchiseId = franchiseId) }
            val mergedEntries = MultiSourceReconciler.mergeEntries(aniListEntries, malEntries)
            val allSources = buildSet {
                add(DataSourceId.ANILIST)
                mergedEntries.forEach { addAll(it.sources) }
            }.toList()

            return@supervisorScope TrackedFranchise(
                id = franchiseId,
                title = baseTitle,
                mediaType = MediaType.ANIME,
                posterUrl = rootNode.posterUrl ?: candidate.posterUrl,
                backdropUrl = rootNode.backdropUrl ?: orderedNodes.firstNotNullOfOrNull { it.backdropUrl } ?: candidate.backdropUrl,
                sources = allSources,
                externalIds = candidate.externalIds.mergeWith(
                    ExternalIds(anilistId = rootNode.id, malId = rootNode.malId),
                ),
                lastSyncedEpochMs = nowEpochMs,
                addedAtEpochMs = nowEpochMs,
                entries = mergedEntries,
            )
        }

        // Fallback when AniList is temporarily unreachable: try Jikan (MAL) and Kitsu
        val malId = candidate.externalIds.malId
        val jikanDetail = malId?.let { jikanClient.getAnimeFull(it) }
        if (jikanDetail != null) {
            val franchiseId = preserveFranchiseId ?: candidate.canonicalId.ifBlank { "mal:${jikanDetail.malId}" }
            val entry = FranchiseEntry(
                id = "$franchiseId:mal_${jikanDetail.malId}",
                franchiseId = franchiseId,
                orderIndex = 0,
                title = jikanDetail.title,
                shortLabel = if (jikanDetail.kind == EntryKind.MOVIE) "Film" else "Season 1",
                kind = jikanDetail.kind,
                posterUrl = jikanDetail.posterUrl,
                releaseState = jikanDetail.releaseState,
                releaseDate = jikanDetail.releaseDate,
                totalEpisodes = jikanDetail.episodes,
                airedEpisodes = if (jikanDetail.releaseState == EntryReleaseState.RELEASED_COMPLETE) jikanDetail.episodes else null,
                memoryHint = jikanDetail.memoryHint,
                sources = listOf(DataSourceId.JIKAN_MAL),
                externalIds = ExternalIds(malId = jikanDetail.malId),
            )
            return@supervisorScope TrackedFranchise(
                id = franchiseId,
                title = cleanAnimeRootTitle(jikanDetail.title),
                mediaType = MediaType.ANIME,
                posterUrl = jikanDetail.posterUrl ?: candidate.posterUrl,
                backdropUrl = candidate.backdropUrl,
                sources = listOf(DataSourceId.JIKAN_MAL),
                externalIds = candidate.externalIds.mergeWith(ExternalIds(malId = jikanDetail.malId)),
                lastSyncedEpochMs = nowEpochMs,
                addedAtEpochMs = nowEpochMs,
                entries = listOf(entry),
            )
        }

        val kitsuDetail = candidate.externalIds.kitsuId?.let { kitsuClient.getAnimeById(it) }
        if (kitsuDetail != null) {
            val franchiseId = preserveFranchiseId ?: candidate.canonicalId.ifBlank { "kitsu:${kitsuDetail.kitsuId}" }
            val entry = FranchiseEntry(
                id = "$franchiseId:kitsu_${kitsuDetail.kitsuId}",
                franchiseId = franchiseId,
                orderIndex = 0,
                title = kitsuDetail.title,
                shortLabel = if (kitsuDetail.kind == EntryKind.MOVIE) "Film" else "Season 1",
                kind = kitsuDetail.kind,
                posterUrl = kitsuDetail.posterUrl,
                releaseState = kitsuDetail.releaseState,
                releaseDate = kitsuDetail.releaseDate,
                totalEpisodes = kitsuDetail.episodes,
                memoryHint = kitsuDetail.memoryHint,
                sources = listOf(DataSourceId.KITSU),
                externalIds = ExternalIds(kitsuId = kitsuDetail.kitsuId, malId = kitsuDetail.malId),
            )
            return@supervisorScope TrackedFranchise(
                id = franchiseId,
                title = cleanAnimeRootTitle(kitsuDetail.title),
                mediaType = MediaType.ANIME,
                posterUrl = kitsuDetail.posterUrl ?: candidate.posterUrl,
                backdropUrl = candidate.backdropUrl,
                sources = listOf(DataSourceId.KITSU),
                externalIds = candidate.externalIds.mergeWith(ExternalIds(kitsuId = kitsuDetail.kitsuId, malId = kitsuDetail.malId)),
                lastSyncedEpochMs = nowEpochMs,
                addedAtEpochMs = nowEpochMs,
                entries = listOf(entry),
            )
        }

        fallbackSingleEntryFranchise(candidate, nowEpochMs, preserveFranchiseId)
    }

    private fun isRelevantAnimeRelation(relationType: String, media: AniListMediaDetail): Boolean {
        val type = relationType.uppercase()
        val fmt = media.format?.uppercase()
        if (fmt !in ALLOWED_ANIME_FORMATS) return false
        return when (type) {
            "PREQUEL", "SEQUEL" -> true
            "PARENT", "SIDE_STORY" -> fmt == "MOVIE" && media.popularity >= 15_000
            else -> false
        }
    }

    private suspend fun resolveAniListSeed(candidate: MediaCandidate): AniListMediaDetail? {
        candidate.externalIds.anilistId?.let { id ->
            aniListClient.getMediaWithRelations(id)?.let { return it }
        }
        candidate.externalIds.malId?.let { malId ->
            aniListClient.getMediaByMalId(malId)?.let { return it }
        }
        val found = aniListClient.searchAnime(candidate.title, perPage = 3).firstOrNull()
        val foundId = found?.externalIds?.anilistId ?: return null
        return aniListClient.getMediaWithRelations(foundId)
    }

    private suspend fun crossCheckAnimeWithJikan(
        malId: Int,
        franchiseId: String,
        baseTitle: String,
        knownMalIds: Set<Int>,
    ): List<FranchiseEntry> {
        val full = jikanClient.getAnimeFull(malId) ?: return emptyList()
        val results = mutableListOf<FranchiseEntry>()

        results += FranchiseEntry(
            id = "$franchiseId:mal_${full.malId}",
            franchiseId = franchiseId,
            orderIndex = 0,
            title = full.title,
            shortLabel = if (full.kind == EntryKind.MOVIE) {
                extractShortMovieLabel(baseTitle, full.title, 1)
            } else {
                extractShortSeasonLabel(full.title, 1)
            },
            kind = full.kind,
            posterUrl = full.posterUrl,
            releaseState = full.releaseState,
            releaseDate = full.releaseDate,
            totalEpisodes = full.episodes,
            memoryHint = full.memoryHint,
            sources = listOf(DataSourceId.JIKAN_MAL),
            externalIds = ExternalIds(malId = full.malId),
        )

        val missingSequels = full.animeRelations.filter { rel ->
            rel.relation.equals("Sequel", ignoreCase = true) && rel.malId !in knownMalIds
        }.take(2)

        for (seq in missingSequels) {
            val seqDetail = jikanClient.getAnimeFull(seq.malId)
            if (seqDetail != null) {
                results += FranchiseEntry(
                    id = "$franchiseId:mal_${seqDetail.malId}",
                    franchiseId = franchiseId,
                    orderIndex = results.size,
                    title = seqDetail.title,
                    shortLabel = if (seqDetail.kind == EntryKind.MOVIE) {
                        extractShortMovieLabel(baseTitle, seqDetail.title, 1)
                    } else {
                        "Lanjutan"
                    },
                    kind = seqDetail.kind,
                    posterUrl = seqDetail.posterUrl,
                    releaseState = seqDetail.releaseState,
                    releaseDate = seqDetail.releaseDate,
                    totalEpisodes = seqDetail.episodes,
                    memoryHint = seqDetail.memoryHint,
                    sources = listOf(DataSourceId.JIKAN_MAL),
                    externalIds = ExternalIds(malId = seqDetail.malId),
                )
            }
        }
        return results
    }

    // -------------------------------------------------------------------------
    // 2. SERIES GRAPH BUILDER (TVMaze + Cinemeta + optional TMDB, parallel)
    // -------------------------------------------------------------------------
    private suspend fun buildSeriesFranchise(
        candidate: MediaCandidate,
        nowEpochMs: Long,
        preserveFranchiseId: String?,
        fastPreview: Boolean,
    ): TrackedFranchise = supervisorScope {
        val franchiseId = preserveFranchiseId ?: candidate.canonicalId
        val secondaryTimeout = if (fastPreview) 2_600L else 6_000L

        val tvMazeDeferred = async {
            val id = candidate.externalIds.tvMazeId
                ?: candidate.externalIds.imdbId?.let { tvMazeClient.lookupByImdb(it) }
                ?: tvMazeClient.searchShows(candidate.title, limit = 3).firstOrNull()?.externalIds?.tvMazeId
            id?.let { tvMazeClient.getShowWithSeasonsAndEpisodes(it, franchiseId) }
        }

        val cinemetaDeferred = async {
            withTimeoutOrNull(secondaryTimeout) {
                val imdb = candidate.externalIds.imdbId
                    ?: cinemetaClient.search(candidate.title, MediaType.SERIES, limit = 3)
                        .firstOrNull()?.externalIds?.imdbId
                imdb?.let { cinemetaClient.getMeta(it, MediaType.SERIES, franchiseId) }
            }
        }

        val tmdbDeferred = async {
            if (!tmdbClient.isConfigured()) return@async null
            withTimeoutOrNull(secondaryTimeout) {
                val tmdbId = candidate.externalIds.tmdbId
                    ?: candidate.externalIds.imdbId?.let {
                        tmdbClient.findByImdbId(it)?.takeIf { p -> p.second == MediaType.SERIES }?.first
                    }
                tmdbId?.let { tmdbClient.getTvShow(it, franchiseId) }
            }
        }

        val tvMaze = tvMazeDeferred.await()
        val cinemeta = cinemetaDeferred.await()
        val tmdb = tmdbDeferred.await()

        var mergedEntries = emptyList<FranchiseEntry>()
        if (tvMaze != null) mergedEntries = MultiSourceReconciler.mergeEntries(mergedEntries, tvMaze.entries)
        if (tmdb != null) mergedEntries = MultiSourceReconciler.mergeEntries(mergedEntries, tmdb.entries)
        if (cinemeta != null) mergedEntries = MultiSourceReconciler.mergeEntries(mergedEntries, cinemeta.seriesEntries)

        val mergedIds = candidate.externalIds
            .mergeWith(ExternalIds(tvMazeId = tvMaze?.id, imdbId = tvMaze?.imdbId))
            .mergeWith(ExternalIds(imdbId = cinemeta?.imdbId))
            .mergeWith(ExternalIds(tmdbId = tmdb?.tmdbId, imdbId = tmdb?.imdbId))

        val sources = buildList {
            if (tvMaze != null) add(DataSourceId.TVMAZE)
            if (cinemeta != null) add(DataSourceId.CINEMETA)
            if (tmdb != null) add(DataSourceId.TMDB)
        }.ifEmpty { candidate.sources.toList() }

        if (mergedEntries.isEmpty()) {
            return@supervisorScope fallbackSingleEntryFranchise(candidate, nowEpochMs, preserveFranchiseId)
        }

        TrackedFranchise(
            id = franchiseId,
            title = tmdb?.title ?: tvMaze?.title ?: cinemeta?.title ?: candidate.title,
            mediaType = MediaType.SERIES,
            posterUrl = tmdb?.posterUrl ?: cinemeta?.posterUrl ?: tvMaze?.posterUrl ?: candidate.posterUrl,
            backdropUrl = tmdb?.backdropUrl ?: cinemeta?.backdropUrl ?: candidate.backdropUrl,
            sources = sources,
            externalIds = mergedIds,
            lastSyncedEpochMs = nowEpochMs,
            addedAtEpochMs = nowEpochMs,
            entries = mergedEntries,
        )
    }

    // -------------------------------------------------------------------------
    // 3. MOVIE / SAGA GRAPH BUILDER (TMDB optional + Cinemeta + bounded Wikidata)
    // -------------------------------------------------------------------------
    private suspend fun buildMovieFranchise(
        candidate: MediaCandidate,
        nowEpochMs: Long,
        preserveFranchiseId: String?,
        fastPreview: Boolean,
    ): TrackedFranchise = supervisorScope {
        val franchiseId = preserveFranchiseId ?: candidate.canonicalId
        val today = LocalDate.now()

        val resolvedImdb = candidate.externalIds.imdbId
            ?: cinemetaClient.search(candidate.title, MediaType.MOVIE, limit = 3)
                .firstOrNull()?.externalIds?.imdbId

        val tmdbDeferred = async {
            if (!tmdbClient.isConfigured()) return@async null
            val tmdbId = candidate.externalIds.tmdbId
                ?: resolvedImdb?.let { tmdbClient.findByImdbId(it)?.takeIf { p -> p.second == MediaType.MOVIE }?.first }
            tmdbId?.let { tmdbClient.getMovieFranchise(it, franchiseId, today) }
        }

        val cinemetaDeferred = async {
            resolvedImdb?.let { cinemetaClient.getMeta(it, MediaType.MOVIE, franchiseId) }
        }

        val wikidataDeferred = async {
            resolvedImdb?.let { imdb ->
                withTimeoutOrNull(if (fastPreview) 2_400L else 7_000L) {
                    wikidataClient.findFilmFranchiseByImdbId(imdb)
                }
            }.orEmpty()
        }

        val tmdb = tmdbDeferred.await()
        val cinemeta = cinemetaDeferred.await()
        val wikidataFilms = wikidataDeferred.await()

        var entries = tmdb?.entries.orEmpty()

        if (wikidataFilms.isNotEmpty()) {
            val enrichedCinemetaByImdb = withTimeoutOrNull(if (fastPreview) 1_600L else 5_000L) {
                wikidataFilms
                    .mapNotNull { it.imdbId }
                    .distinct()
                    .take(MAX_WIKIDATA_ENRICH)
                    .map { imdb ->
                        async {
                            if (imdb == resolvedImdb && cinemeta != null) {
                                imdb to cinemeta
                            } else {
                                imdb to cinemetaClient.getMeta(imdb, MediaType.MOVIE, franchiseId)
                            }
                        }
                    }
                    .awaitAll()
                    .toMap()
            }.orEmpty()

            val wikidataEntries = wikidataFilms.mapIndexed { idx, item ->
                val meta = item.imdbId?.let { enrichedCinemetaByImdb[it] }
                val date = MultiSourceReconciler.reconcileReleaseDate(
                    item.releaseDate,
                    meta?.releaseDate ?: ReleaseDateInfo.UNKNOWN,
                )
                val state = classifyReleaseDate(date, today)
                val itemSources = buildList {
                    add(DataSourceId.WIKIDATA)
                    if (meta != null) add(DataSourceId.CINEMETA)
                }
                FranchiseEntry(
                    id = "$franchiseId:wd_${item.wikidataId}",
                    franchiseId = franchiseId,
                    orderIndex = idx,
                    title = meta?.title ?: item.title,
                    shortLabel = meta?.title ?: item.title,
                    kind = EntryKind.MOVIE,
                    posterUrl = meta?.posterUrl,
                    releaseState = state,
                    releaseDate = date,
                    memoryHint = meta?.memoryHint,
                    sources = itemSources,
                    externalIds = ExternalIds(imdbId = item.imdbId, wikidataId = item.wikidataId),
                )
            }
            entries = MultiSourceReconciler.mergeEntries(entries, wikidataEntries, today)
        } else if (entries.isEmpty() && cinemeta != null) {
            entries = listOf(
                FranchiseEntry(
                    id = "$franchiseId:cm_${cinemeta.imdbId}",
                    franchiseId = franchiseId,
                    orderIndex = 0,
                    title = cinemeta.title,
                    shortLabel = cinemeta.title,
                    kind = EntryKind.MOVIE,
                    posterUrl = cinemeta.posterUrl,
                    releaseState = classifyReleaseDate(cinemeta.releaseDate, today),
                    releaseDate = cinemeta.releaseDate,
                    memoryHint = cinemeta.memoryHint,
                    sources = listOf(DataSourceId.CINEMETA),
                    externalIds = ExternalIds(imdbId = cinemeta.imdbId),
                ),
            )
        }

        if (entries.isEmpty()) {
            return@supervisorScope fallbackSingleEntryFranchise(candidate, nowEpochMs, preserveFranchiseId)
        }

        val franchiseTitle = tmdb?.title
            ?: wikidataFilms.firstNotNullOfOrNull { it.seriesName }?.takeIf { wikidataFilms.size > 1 }
            ?: cinemeta?.title
            ?: candidate.title

        val sources = buildSet {
            if (tmdb != null) add(DataSourceId.TMDB)
            if (cinemeta != null) add(DataSourceId.CINEMETA)
            if (wikidataFilms.isNotEmpty()) add(DataSourceId.WIKIDATA)
            entries.forEach { addAll(it.sources) }
        }.toList()

        val resolvedFranchiseId = preserveFranchiseId ?: when {
            tmdb?.tmdbCollectionId != null -> "tmdb:collection:${tmdb.tmdbCollectionId}"
            wikidataFilms.size > 1 && !wikidataFilms.first().imdbId.isNullOrBlank() -> "imdb:${wikidataFilms.first().imdbId}"
            else -> franchiseId
        }
        val normalizedEntries = if (resolvedFranchiseId != franchiseId) {
            entries.map { it.copy(franchiseId = resolvedFranchiseId) }
        } else {
            entries
        }

        TrackedFranchise(
            id = resolvedFranchiseId,
            title = franchiseTitle,
            mediaType = MediaType.MOVIE,
            posterUrl = tmdb?.posterUrl ?: cinemeta?.posterUrl ?: normalizedEntries.firstNotNullOfOrNull { it.posterUrl } ?: candidate.posterUrl,
            backdropUrl = tmdb?.backdropUrl ?: cinemeta?.backdropUrl ?: candidate.backdropUrl,
            sources = sources,
            externalIds = candidate.externalIds.mergeWith(
                ExternalIds(
                    imdbId = resolvedImdb,
                    tmdbCollectionId = tmdb?.tmdbCollectionId,
                ),
            ),
            lastSyncedEpochMs = nowEpochMs,
            addedAtEpochMs = nowEpochMs,
            entries = normalizedEntries,
        )
    }

    private fun fallbackSingleEntryFranchise(
        candidate: MediaCandidate,
        nowEpochMs: Long,
        preserveFranchiseId: String?,
    ): TrackedFranchise {
        val fid = preserveFranchiseId ?: candidate.canonicalId
        val date = ReleaseDateInfo.fromYmd(candidate.releaseYear, null, null)
        val kind = if (candidate.mediaType == MediaType.MOVIE) EntryKind.MOVIE else EntryKind.SEASON
        val entry = FranchiseEntry(
            id = "$fid:primary",
            franchiseId = fid,
            orderIndex = 0,
            title = candidate.title,
            shortLabel = if (kind == EntryKind.MOVIE) candidate.title else "Season 1",
            kind = kind,
            posterUrl = candidate.posterUrl,
            releaseState = classifyReleaseDate(date, LocalDate.now()),
            releaseDate = date,
            memoryHint = candidate.memoryHint,
            sources = candidate.sources.toList(),
            externalIds = candidate.externalIds,
        )
        return TrackedFranchise(
            id = fid,
            title = candidate.title,
            mediaType = candidate.mediaType,
            posterUrl = candidate.posterUrl,
            backdropUrl = candidate.backdropUrl,
            sources = candidate.sources.toList(),
            externalIds = candidate.externalIds,
            lastSyncedEpochMs = nowEpochMs,
            addedAtEpochMs = nowEpochMs,
            entries = listOf(entry),
        )
    }

    private fun classifyReleaseDate(date: ReleaseDateInfo, today: LocalDate): EntryReleaseState {
        val year = date.year ?: return EntryReleaseState.ANNOUNCED_TBA
        val local = date.month?.let { m ->
            date.day?.let { d -> runCatching { LocalDate.of(year, m, d) }.getOrNull() }
        }
        return when {
            local != null -> if (local.isAfter(today)) EntryReleaseState.UPCOMING_DATED else EntryReleaseState.RELEASED_COMPLETE
            year > today.year -> EntryReleaseState.UPCOMING_DATED
            year < today.year -> EntryReleaseState.RELEASED_COMPLETE
            date.month != null && date.month > today.monthValue -> EntryReleaseState.UPCOMING_DATED
            else -> EntryReleaseState.RELEASED_COMPLETE
        }
    }

    private fun cleanAnimeRootTitle(title: String): String {
        return title
            .replace(Regex("(?i)\\s*(:|-)?\\s*(season\\s*\\d+|2nd season|3rd season|part\\s*\\d+|the final season).*"), "")
            .trim()
            .ifBlank { title }
    }

    private fun extractShortSeasonLabel(fullTitle: String, fallbackSeasonNum: Int): String {
        val seasonMatch = Regex("(?i)season\\s*(\\d+)").find(fullTitle)
        val partMatch = Regex("(?i)(part|cour)\\s*(\\d+)").find(fullTitle)
        return when {
            seasonMatch != null && partMatch != null ->
                "Season ${seasonMatch.groupValues[1]} Part ${partMatch.groupValues[2]}"
            seasonMatch != null ->
                "Season ${seasonMatch.groupValues[1]}"
            partMatch != null ->
                "Season $fallbackSeasonNum Part ${partMatch.groupValues[2]}"
            else -> "Season $fallbackSeasonNum"
        }
    }

    private fun extractShortMovieLabel(baseTitle: String, movieTitle: String, movieIndex: Int): String {
        val stripped = movieTitle
            .removePrefix(baseTitle)
            .trimStart(' ', ':', '-', '–', '—')
            .replace(Regex("(?i)^(the movie|movie)\\s*(:|-)?\\s*"), "")
            .trim()
        return when {
            stripped.isNotEmpty() && stripped.length <= 28 -> "Film: $stripped"
            stripped.isNotEmpty() -> "Film: ${stripped.take(25).substringBeforeLast(' ', stripped.take(25))}…"
            movieIndex == 1 -> "Film"
            else -> "Film $movieIndex"
        }
    }

    companion object {
        private const val MAX_ANIME_GRAPH_NODES = 12
        private const val MAX_WIKIDATA_ENRICH = 6
        private val ALLOWED_ANIME_FORMATS = setOf("TV", "TV_SHORT", "MOVIE", "ONA", "OVA")
    }
}
