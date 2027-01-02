package com.notifilm.app.data.remote

import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

data class TvMazeShowDetail(
    val id: Int,
    val title: String,
    val imdbId: String?,
    val status: String?,
    val posterUrl: String?,
    val genres: List<String>,
    val premieredYear: Int?,
    val memoryHint: String?,
    val entries: List<FranchiseEntry>,
)

/**
 * Primary free, keyless realtime source for TV Series & Web Streaming shows via TVMaze API.
 */
class TvMazeClient(
    private val http: ResilientHttpClient,
) {
    suspend fun searchShows(query: String, limit: Int = 10): List<MediaCandidate> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = "$BASE_URL/search/shows?q=$encoded"
        val items = http.getJson(DataSourceId.TVMAZE, url, fastMode = true).asArrayOrEmpty()

        return items.take(limit).mapNotNull { el ->
            val wrapper = el.asObjectOrNull() ?: return@mapNotNull null
            val show = wrapper.obj("show") ?: return@mapNotNull null
            val id = show.intVal("id") ?: return@mapNotNull null
            val name = show.str("name") ?: return@mapNotNull null
            val imdb = show.obj("externals")?.str("imdb")
            val premiered = ReleaseDateInfo.parseIsoDate(show.str("premiered"))
            val imageObj = show.obj("image")
            val poster = imageObj?.str("original") ?: imageObj?.str("medium")
            val weight = show.doubleVal("weight") ?: 50.0
            val score = (wrapper.doubleVal("score") ?: 0.5) * 1_000.0 + weight * 10.0

            val yearPart = premiered.year?.let { " · $it" }.orEmpty()
            MediaCandidate(
                canonicalId = if (!imdb.isNullOrBlank()) "imdb:$imdb" else "tvmaze:$id",
                title = name,
                mediaType = MediaType.SERIES,
                posterUrl = poster,
                releaseYear = premiered.year,
                genres = show.stringList("genres"),
                subtitleHint = "Serial$yearPart",
                memoryHint = TextSanitizer.toShortMemoryHint(show.str("summary")),
                sources = setOf(DataSourceId.TVMAZE),
                externalIds = ExternalIds(tvMazeId = id, imdbId = imdb),
                popularityScore = score,
            )
        }
    }

    suspend fun lookupByImdb(imdbId: String): Int? {
        if (imdbId.isBlank()) return null
        val encoded = URLEncoder.encode(imdbId.trim(), "UTF-8")
        val url = "$BASE_URL/lookup/shows?imdb=$encoded"
        return http.getJson(DataSourceId.TVMAZE, url).asObjectOrNull()?.intVal("id")
    }

    suspend fun getShowWithSeasonsAndEpisodes(
        tvMazeId: Int,
        franchiseId: String,
        nowEpochSec: Long = Instant.now().epochSecond,
    ): TvMazeShowDetail? {
        val url = "$BASE_URL/shows/$tvMazeId?embed[]=seasons&embed[]=episodes"
        val show = http.getJson(DataSourceId.TVMAZE, url).asObjectOrNull() ?: return null

        val name = show.str("name") ?: return null
        val imdb = show.obj("externals")?.str("imdb")
        val status = show.str("status")
        val imageObj = show.obj("image")
        val showPoster = imageObj?.str("original") ?: imageObj?.str("medium")
        val premiered = ReleaseDateInfo.parseIsoDate(show.str("premiered"))
        val showMemoryHint = TextSanitizer.toShortMemoryHint(show.str("summary"))

        val embedded = show.obj("_embedded")
        val seasonsRaw = embedded?.arr("seasons").orEmpty().mapNotNull { it.asObjectOrNull() }
        val episodesRaw = embedded?.arr("episodes").orEmpty().mapNotNull { it.asObjectOrNull() }

        val episodesBySeason = episodesRaw.groupBy { it.intVal("season") ?: 0 }
        val today = Instant.ofEpochSecond(nowEpochSec).atZone(ZoneOffset.UTC).toLocalDate()

        val entries = mutableListOf<FranchiseEntry>()
        val validSeasons = seasonsRaw
            .filter { (it.intVal("number") ?: 0) > 0 }
            .sortedBy { it.intVal("number") ?: 0 }

        validSeasons.forEachIndexed { idx, seasonObj ->
            val seasonNum = seasonObj.intVal("number") ?: (idx + 1)
            val seasonEpisodes = episodesBySeason[seasonNum].orEmpty()
                .sortedBy { it.intVal("number") ?: 0 }

            val seasonPoster = seasonObj.obj("image")?.str("original")
                ?: seasonObj.obj("image")?.str("medium")
                ?: showPoster

            val premiereDate = ReleaseDateInfo.parseIsoDate(seasonObj.str("premiereDate"))
                .let { parsed ->
                    if (parsed.year != null) {
                        parsed
                    } else {
                        ReleaseDateInfo.parseIsoDate(seasonEpisodes.firstOrNull()?.str("airdate"))
                    }
                }

            val endDate = ReleaseDateInfo.parseIsoDate(seasonObj.str("endDate"))
            val totalEps = seasonObj.intVal("episodeOrder")
                ?.takeIf { it > 0 }
                ?: seasonEpisodes.size.takeIf { it > 0 }

            val (airedCount, nextEpNum, nextEpEpoch) = evaluateEpisodes(seasonEpisodes, nowEpochSec, today)

            val releaseState = determineSeasonState(
                premiereDate = premiereDate,
                endDate = endDate,
                airedCount = airedCount,
                totalEpisodes = totalEps,
                nextEpEpoch = nextEpEpoch,
                showStatus = status,
                isLastSeason = idx == validSeasons.lastIndex,
                today = today,
            )

            entries += FranchiseEntry(
                id = "$franchiseId:s$seasonNum",
                franchiseId = franchiseId,
                orderIndex = idx,
                title = seasonObj.str("name")?.takeIf { it.isNotBlank() } ?: "$name Season $seasonNum",
                shortLabel = "Season $seasonNum",
                kind = EntryKind.SEASON,
                posterUrl = seasonPoster,
                releaseState = releaseState,
                releaseDate = premiereDate,
                totalEpisodes = totalEps,
                airedEpisodes = airedCount.takeIf { it > 0 || releaseState == EntryReleaseState.AIRING },
                nextEpisodeNumber = nextEpNum,
                nextEpisodeAiringEpochSec = nextEpEpoch,
                memoryHint = TextSanitizer.toShortMemoryHint(seasonObj.str("summary")) ?: showMemoryHint,
                sources = listOf(DataSourceId.TVMAZE),
                externalIds = ExternalIds(tvMazeId = tvMazeId, imdbId = imdb),
            )
        }

        // If show is Running/In Development and the last listed season is already complete,
        // add a clean upcoming TBA marker so the user sees continuation status.
        val isOngoingOrRenewed = status.equals("Running", ignoreCase = true) ||
            status.equals("In Development", ignoreCase = true)
        val lastEntry = entries.lastOrNull()
        if (isOngoingOrRenewed && lastEntry != null && lastEntry.releaseState == EntryReleaseState.RELEASED_COMPLETE) {
            val nextSeasonNum = (validSeasons.lastOrNull()?.intVal("number") ?: entries.size) + 1
            entries += FranchiseEntry(
                id = "$franchiseId:s$nextSeasonNum",
                franchiseId = franchiseId,
                orderIndex = entries.size,
                title = "$name Season $nextSeasonNum",
                shortLabel = "Season $nextSeasonNum",
                kind = EntryKind.SEASON,
                posterUrl = showPoster,
                releaseState = EntryReleaseState.ANNOUNCED_TBA,
                releaseDate = ReleaseDateInfo.UNKNOWN,
                sources = listOf(DataSourceId.TVMAZE),
                externalIds = ExternalIds(tvMazeId = tvMazeId, imdbId = imdb),
            )
        }

        return TvMazeShowDetail(
            id = tvMazeId,
            title = name,
            imdbId = imdb,
            status = status,
            posterUrl = showPoster,
            genres = show.stringList("genres"),
            premieredYear = premiered.year,
            memoryHint = showMemoryHint,
            entries = entries,
        )
    }

    suspend fun getUpcomingWebSchedule(daysAhead: Int = 14): List<MediaCandidate> {
        val today = LocalDate.now()
        val url = "$BASE_URL/schedule/web?date=$today"
        val items = http.getJson(DataSourceId.TVMAZE, url, fastMode = true).asArrayOrEmpty()
        val seen = LinkedHashMap<Int, MediaCandidate>()

        items.forEach { el ->
            val epObj = el.asObjectOrNull() ?: return@forEach
            val show = epObj.obj("_embedded")?.obj("show") ?: return@forEach
            val id = show.intVal("id") ?: return@forEach
            if (seen.containsKey(id)) return@forEach
            val name = show.str("name") ?: return@forEach
            val imdb = show.obj("externals")?.str("imdb")
            val poster = show.obj("image")?.str("original") ?: show.obj("image")?.str("medium")
            val premiered = ReleaseDateInfo.parseIsoDate(show.str("premiered"))
            val weight = show.doubleVal("weight") ?: 0.0
            if (weight < 65.0) return@forEach

            seen[id] = MediaCandidate(
                canonicalId = if (!imdb.isNullOrBlank()) "imdb:$imdb" else "tvmaze:$id",
                title = name,
                mediaType = MediaType.SERIES,
                posterUrl = poster,
                releaseYear = premiered.year,
                genres = show.stringList("genres"),
                subtitleHint = "Serial · Sedang/Akan Tayang",
                memoryHint = TextSanitizer.toShortMemoryHint(show.str("summary")),
                sources = setOf(DataSourceId.TVMAZE),
                externalIds = ExternalIds(tvMazeId = id, imdbId = imdb),
                popularityScore = weight * 10.0,
            )
        }
        return seen.values.sortedByDescending { it.popularityScore }.take(daysAhead)
    }

    private fun evaluateEpisodes(
        episodes: List<JsonObject>,
        nowEpochSec: Long,
        today: LocalDate,
    ): Triple<Int, Int?, Long?> {
        var airedCount = 0
        var nextNum: Int? = null
        var nextEpoch: Long? = null

        for (ep in episodes) {
            val epNum = ep.intVal("number") ?: continue
            val airStamp = ep.str("airstamp")
            val airDateStr = ep.str("airdate")

            val epEpoch: Long? = when {
                !airStamp.isNullOrBlank() -> runCatching { Instant.parse(airStamp).epochSecond }.getOrNull()
                !airDateStr.isNullOrBlank() -> {
                    val info = ReleaseDateInfo.parseIsoDate(airDateStr)
                    val ld = info.year?.let { y ->
                        info.month?.let { m ->
                            info.day?.let { d -> runCatching { LocalDate.of(y, m, d) }.getOrNull() }
                        }
                    }
                    ld?.atStartOfDay(ZoneOffset.UTC)?.toEpochSecond()
                }
                else -> null
            }

            if (epEpoch != null) {
                if (epEpoch <= nowEpochSec) {
                    airedCount++
                } else if (nextEpoch == null || epEpoch < nextEpoch) {
                    nextEpoch = epEpoch
                    nextNum = epNum
                }
            } else {
                val airDate = ReleaseDateInfo.parseIsoDate(airDateStr)
                val year = airDate.year
                if (year != null && year < today.year) {
                    airedCount++
                }
            }
        }
        return Triple(airedCount, nextNum, nextEpoch)
    }

    private fun determineSeasonState(
        premiereDate: ReleaseDateInfo,
        endDate: ReleaseDateInfo,
        airedCount: Int,
        totalEpisodes: Int?,
        nextEpEpoch: Long?,
        showStatus: String?,
        isLastSeason: Boolean,
        today: LocalDate,
    ): EntryReleaseState {
        val premiereLocal = premiereDate.year?.let { y ->
            premiereDate.month?.let { m ->
                premiereDate.day?.let { d -> runCatching { LocalDate.of(y, m, d) }.getOrNull() }
            }
        }
        val endLocal = endDate.year?.let { y ->
            endDate.month?.let { m ->
                endDate.day?.let { d -> runCatching { LocalDate.of(y, m, d) }.getOrNull() }
            }
        }

        if (premiereLocal != null && premiereLocal.isAfter(today)) {
            return EntryReleaseState.UPCOMING_DATED
        }
        if (premiereDate.year != null && premiereDate.year > today.year) {
            return EntryReleaseState.UPCOMING_DATED
        }
        if (airedCount == 0 && nextEpEpoch != null) {
            return EntryReleaseState.UPCOMING_DATED
        }
        if (airedCount > 0 && nextEpEpoch != null) {
            return EntryReleaseState.AIRING
        }
        if (endLocal != null && !endLocal.isAfter(today)) {
            return EntryReleaseState.RELEASED_COMPLETE
        }
        if (totalEpisodes != null && airedCount >= totalEpisodes && airedCount > 0) {
            return EntryReleaseState.RELEASED_COMPLETE
        }
        if (airedCount > 0) {
            return if (isLastSeason && showStatus.equals("Running", ignoreCase = true) && endLocal == null) {
                EntryReleaseState.AIRING
            } else {
                EntryReleaseState.RELEASED_COMPLETE
            }
        }
        return if (premiereDate.year != null) {
            EntryReleaseState.UPCOMING_DATED
        } else {
            EntryReleaseState.ANNOUNCED_TBA
        }
    }

    companion object {
        private const val BASE_URL = "https://api.tvmaze.com"
    }
}
