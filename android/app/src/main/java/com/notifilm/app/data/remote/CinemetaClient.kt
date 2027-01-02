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

data class CinemetaDetail(
    val imdbId: String,
    val title: String,
    val mediaType: MediaType,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseDate: ReleaseDateInfo,
    val genres: List<String>,
    val memoryHint: String?,
    val seriesEntries: List<FranchiseEntry>,
)

/**
 * Free, keyless IMDb-backed catalog & metadata source via Stremio's public Cinemeta service.
 * Ensures Movie & Series search, poster discovery, and metadata work even without a TMDB key.
 */
class CinemetaClient(
    private val http: ResilientHttpClient,
) {
    suspend fun search(query: String, mediaType: MediaType, limit: Int = 10): List<MediaCandidate> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val typeSlug = when (mediaType) {
            MediaType.MOVIE -> "movie"
            MediaType.SERIES -> "series"
            MediaType.ANIME -> return emptyList()
        }
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        val url = "$BASE_URL/catalog/$typeSlug/top/search=$encoded.json"
        val root = http.getJson(DataSourceId.CINEMETA, url, fastMode = true).asObjectOrNull() ?: return emptyList()

        return root.arr("metas").take(limit).mapIndexedNotNull { idx, el ->
            parsePreview(el.asObjectOrNull(), mediaType, rankBonus = (limit - idx) * 20.0)
        }
    }

    suspend fun discover(
        mediaType: MediaType,
        genreIndonesian: String? = null,
        year: Int? = null,
        limit: Int = 18,
    ): List<MediaCandidate> {
        val typeSlug = when (mediaType) {
            MediaType.MOVIE -> "movie"
            MediaType.SERIES -> "series"
            MediaType.ANIME -> return emptyList()
        }
        val mappedGenre = ClueGenreMapper.map(genreIndonesian).cinemetaGenre
        val url = if (mappedGenre != null) {
            val encodedGenre = URLEncoder.encode(mappedGenre, "UTF-8").replace("+", "%20")
            "$BASE_URL/catalog/$typeSlug/top/genre=$encodedGenre.json"
        } else {
            "$BASE_URL/catalog/$typeSlug/top.json"
        }

        val root = http.getJson(DataSourceId.CINEMETA, url, fastMode = true).asObjectOrNull() ?: return emptyList()
        val all = root.arr("metas").mapIndexedNotNull { idx, el ->
            parsePreview(el.asObjectOrNull(), mediaType, rankBonus = (200 - idx).coerceAtLeast(1).toDouble())
        }
        val filtered = if (year != null) {
            all.filter { it.releaseYear == year }.ifEmpty {
                all.filter { y -> y.releaseYear != null && kotlin.math.abs(y.releaseYear - year) <= 1 }
            }
        } else {
            all
        }
        return filtered.take(limit)
    }

    suspend fun getMeta(
        imdbId: String,
        mediaType: MediaType,
        franchiseId: String = "imdb:$imdbId",
        nowEpochSec: Long = Instant.now().epochSecond,
    ): CinemetaDetail? {
        if (imdbId.isBlank()) return null
        val typeSlug = if (mediaType == MediaType.MOVIE) "movie" else "series"
        val url = "$BASE_URL/meta/$typeSlug/$imdbId.json"
        val root = http.getJson(DataSourceId.CINEMETA, url).asObjectOrNull() ?: return null
        val meta = root.obj("meta") ?: return null

        val name = meta.str("name") ?: return null
        val poster = meta.str("poster")
        val backdrop = meta.str("background")
        val releasedInfo = ReleaseDateInfo.parseIsoDate(meta.str("released"))
            .let { parsed ->
                if (parsed.year != null) parsed else parseYearFromReleaseInfo(meta.str("releaseInfo"))
            }
        val genres = meta.stringList("genres")
        val memoryHint = TextSanitizer.toShortMemoryHint(meta.str("description"))

        val seriesEntries = if (mediaType == MediaType.SERIES) {
            buildSeriesEntriesFromVideos(
                meta = meta,
                franchiseId = franchiseId,
                showTitle = name,
                posterUrl = poster,
                imdbId = imdbId,
                nowEpochSec = nowEpochSec,
            )
        } else {
            emptyList()
        }

        return CinemetaDetail(
            imdbId = imdbId,
            title = name,
            mediaType = mediaType,
            posterUrl = poster,
            backdropUrl = backdrop,
            releaseDate = releasedInfo,
            genres = genres,
            memoryHint = memoryHint,
            seriesEntries = seriesEntries,
        )
    }

    private fun parsePreview(
        obj: JsonObject?,
        mediaType: MediaType,
        rankBonus: Double,
    ): MediaCandidate? {
        if (obj == null) return null
        val imdbId = obj.str("imdb_id") ?: obj.str("id") ?: return null
        if (!imdbId.startsWith("tt")) return null
        val name = obj.str("name") ?: return null
        val yearInfo = parseYearFromReleaseInfo(obj.str("releaseInfo") ?: obj.str("year"))
        val kindLabel = if (mediaType == MediaType.MOVIE) "Film" else "Serial"
        val yearPart = yearInfo.year?.let { " · $it" }.orEmpty()

        return MediaCandidate(
            canonicalId = "imdb:$imdbId",
            title = name,
            mediaType = mediaType,
            posterUrl = obj.str("poster"),
            backdropUrl = obj.str("background"),
            releaseYear = yearInfo.year,
            genres = obj.stringList("genres"),
            subtitleHint = "$kindLabel$yearPart",
            memoryHint = TextSanitizer.toShortMemoryHint(obj.str("description")),
            sources = setOf(DataSourceId.CINEMETA),
            externalIds = ExternalIds(imdbId = imdbId),
            popularityScore = rankBonus,
        )
    }

    private fun buildSeriesEntriesFromVideos(
        meta: JsonObject,
        franchiseId: String,
        showTitle: String,
        posterUrl: String?,
        imdbId: String,
        nowEpochSec: Long,
    ): List<FranchiseEntry> {
        val videos = meta.arr("videos").mapNotNull { it.asObjectOrNull() }
        val bySeason = videos
            .filter { (it.intVal("season") ?: 0) > 0 }
            .groupBy { it.intVal("season") ?: 0 }
            .toSortedMap()

        val today = Instant.ofEpochSecond(nowEpochSec).atZone(ZoneOffset.UTC).toLocalDate()

        return bySeason.entries.mapIndexed { idx, (seasonNum, seasonVideos) ->
            val sortedEps = seasonVideos.sortedBy { it.intVal("episode") ?: it.intVal("number") ?: 0 }
            var airedCount = 0
            var nextEpNum: Int? = null
            var nextEpEpoch: Long? = null
            var firstReleaseDate = ReleaseDateInfo.UNKNOWN

            sortedEps.forEach { vid ->
                val epNum = vid.intVal("episode") ?: vid.intVal("number") ?: 0
                val releasedRaw = vid.str("released")
                val dateInfo = ReleaseDateInfo.parseIsoDate(releasedRaw)
                if (firstReleaseDate.year == null && dateInfo.year != null) {
                    firstReleaseDate = dateInfo
                }
                val epoch = releasedRaw?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() }
                if (epoch != null) {
                    if (epoch <= nowEpochSec) {
                        airedCount++
                    } else if (nextEpEpoch == null || epoch < nextEpEpoch) {
                        nextEpEpoch = epoch
                        nextEpNum = epNum
                    }
                } else if (dateInfo.year != null && dateInfo.year < today.year) {
                    airedCount++
                }
            }

            val totalEps = sortedEps.size.takeIf { it > 0 }
            val releaseState = when {
                airedCount == 0 && nextEpEpoch != null -> EntryReleaseState.UPCOMING_DATED
                airedCount > 0 && nextEpEpoch != null -> EntryReleaseState.AIRING
                airedCount > 0 -> EntryReleaseState.RELEASED_COMPLETE
                firstReleaseDate.year != null && firstReleaseDate.year > today.year -> EntryReleaseState.UPCOMING_DATED
                firstReleaseDate.year != null -> EntryReleaseState.RELEASED_COMPLETE
                else -> EntryReleaseState.ANNOUNCED_TBA
            }

            FranchiseEntry(
                id = "$franchiseId:s$seasonNum",
                franchiseId = franchiseId,
                orderIndex = idx,
                title = "$showTitle Season $seasonNum",
                shortLabel = "Season $seasonNum",
                kind = EntryKind.SEASON,
                posterUrl = posterUrl,
                releaseState = releaseState,
                releaseDate = firstReleaseDate,
                totalEpisodes = totalEps,
                airedEpisodes = airedCount.takeIf { it > 0 },
                nextEpisodeNumber = nextEpNum,
                nextEpisodeAiringEpochSec = nextEpEpoch,
                sources = listOf(DataSourceId.CINEMETA),
                externalIds = ExternalIds(imdbId = imdbId),
            )
        }
    }

    private fun parseYearFromReleaseInfo(raw: String?): ReleaseDateInfo {
        if (raw.isNullOrBlank()) return ReleaseDateInfo.UNKNOWN
        val yearMatch = YEAR_REGEX.find(raw)?.value?.toIntOrNull()
        return ReleaseDateInfo.fromYmd(year = yearMatch, month = null, day = null)
    }

    companion object {
        private const val BASE_URL = "https://v3-cinemeta.strem.io"
        private val YEAR_REGEX = Regex("(19|20)\\d{2}")
    }
}
