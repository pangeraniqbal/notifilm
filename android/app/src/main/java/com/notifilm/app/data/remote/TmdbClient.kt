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
import java.time.LocalDate

data class TmdbMovieFranchiseDetail(
    val title: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val tmdbCollectionId: Int?,
    val entries: List<FranchiseEntry>,
)

data class TmdbTvDetail(
    val tmdbId: Int,
    val title: String,
    val imdbId: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val entries: List<FranchiseEntry>,
)

/**
 * Optional TMDB client. Automatically activates when a v3 API key or v4 Read Access Token
 * is supplied via GitHub Secrets or Settings, and safely no-ops when unconfigured.
 */
class TmdbClient(
    private val http: ResilientHttpClient,
    private val apiKeyProvider: suspend () -> String,
) {
    suspend fun isConfigured(): Boolean = apiKeyProvider().trim().isNotEmpty()

    suspend fun searchMulti(query: String, limit: Int = 12): List<MediaCandidate> {
        val key = apiKeyProvider().trim()
        if (key.isEmpty() || query.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val root = getTmdb(key, "/search/multi?query=$encoded&include_adult=false&language=id-ID", fastMode = true)
            ?: return emptyList()

        return root.arr("results").take(limit).mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val mediaTypeStr = obj.str("media_type")
            val mediaType = when (mediaTypeStr) {
                "movie" -> MediaType.MOVIE
                "tv" -> MediaType.SERIES
                else -> return@mapNotNull null
            }
            parseSearchResult(obj, mediaType)
        }
    }

    suspend fun discover(
        mediaType: MediaType,
        genreIndonesian: String? = null,
        year: Int? = null,
        page: Int = 1,
    ): List<MediaCandidate> {
        val key = apiKeyProvider().trim()
        if (key.isEmpty() || mediaType == MediaType.ANIME) return emptyList()

        val mapped = ClueGenreMapper.map(genreIndonesian)
        val path = when (mediaType) {
            MediaType.MOVIE -> buildString {
                append("/discover/movie?sort_by=popularity.desc&include_adult=false&page=$page&language=id-ID")
                if (year != null) append("&primary_release_year=$year")
                if (mapped.tmdbMovieGenreId != null) append("&with_genres=${mapped.tmdbMovieGenreId}")
            }
            MediaType.SERIES -> buildString {
                append("/discover/tv?sort_by=popularity.desc&include_adult=false&page=$page&language=id-ID")
                if (year != null) append("&first_air_date_year=$year")
                if (mapped.tmdbTvGenreId != null) append("&with_genres=${mapped.tmdbTvGenreId}")
            }
            MediaType.ANIME -> return emptyList()
        }

        val root = getTmdb(key, path) ?: return emptyList()
        return root.arr("results").mapNotNull { parseSearchResult(it.asObjectOrNull(), mediaType) }
    }

    suspend fun findByImdbId(imdbId: String): Pair<Int, MediaType>? {
        val key = apiKeyProvider().trim()
        if (key.isEmpty() || imdbId.isBlank()) return null
        val root = getTmdb(key, "/find/$imdbId?external_source=imdb_id") ?: return null
        val movieId = root.arr("movie_results").firstOrNull()?.asObjectOrNull()?.intVal("id")
        if (movieId != null) return movieId to MediaType.MOVIE
        val tvId = root.arr("tv_results").firstOrNull()?.asObjectOrNull()?.intVal("id")
        if (tvId != null) return tvId to MediaType.SERIES
        return null
    }

    suspend fun getMovieFranchise(
        movieId: Int,
        franchiseId: String,
        today: LocalDate = LocalDate.now(),
    ): TmdbMovieFranchiseDetail? {
        val key = apiKeyProvider().trim()
        if (key.isEmpty()) return null

        val movie = getTmdb(key, "/movie/$movieId?append_to_response=release_dates,external_ids")
            ?: return null

        val title = movie.str("title") ?: movie.str("original_title") ?: return null
        val imdbId = movie.obj("external_ids")?.str("imdb_id") ?: movie.str("imdb_id")
        val poster = imageUrl(movie.str("poster_path"), "w500")
        val backdrop = imageUrl(movie.str("backdrop_path"), "w780")

        val collectionObj = movie.obj("belongs_to_collection")
        val collectionId = collectionObj?.intVal("id")
        if (collectionId != null) {
            val collection = getTmdb(key, "/collection/$collectionId")
            val parts = collection?.arr("parts").orEmpty().mapNotNull { it.asObjectOrNull() }
            if (parts.isNotEmpty()) {
                val sortedParts = parts.sortedWith(
                    compareBy(
                        { ReleaseDateInfo.parseIsoDate(it.str("release_date")).year ?: Int.MAX_VALUE },
                        { ReleaseDateInfo.parseIsoDate(it.str("release_date")).month ?: 12 },
                        { ReleaseDateInfo.parseIsoDate(it.str("release_date")).day ?: 31 },
                    ),
                )
                val entries = sortedParts.mapIndexed { idx, part ->
                    val partId = part.intVal("id") ?: idx
                    val partTitle = part.str("title") ?: "Film ${idx + 1}"
                    val date = ReleaseDateInfo.parseIsoDate(part.str("release_date"))
                    val state = classifyMovieDate(date, today)
                    FranchiseEntry(
                        id = "$franchiseId:tmdb_m_$partId",
                        franchiseId = franchiseId,
                        orderIndex = idx,
                        title = partTitle,
                        shortLabel = partTitle,
                        kind = EntryKind.MOVIE,
                        posterUrl = imageUrl(part.str("poster_path"), "w500") ?: poster,
                        releaseState = state,
                        releaseDate = date,
                        memoryHint = TextSanitizer.toShortMemoryHint(part.str("overview")),
                        sources = listOf(DataSourceId.TMDB),
                        externalIds = ExternalIds(tmdbId = partId, tmdbCollectionId = collectionId),
                    )
                }
                return TmdbMovieFranchiseDetail(
                    title = collection?.str("name")?.removeSuffix(" Collection")?.trim() ?: title,
                    posterUrl = imageUrl(collection?.str("poster_path"), "w500") ?: poster,
                    backdropUrl = imageUrl(collection?.str("backdrop_path"), "w780") ?: backdrop,
                    tmdbCollectionId = collectionId,
                    entries = entries,
                )
            }
        }

        // Single standalone movie (prefer Indonesia theatrical/digital date if available)
        val bestDate = extractPreferredRegionDate(movie)
            ?: ReleaseDateInfo.parseIsoDate(movie.str("release_date"))
        val status = movie.str("status")
        val state = when {
            status.equals("Released", ignoreCase = true) -> classifyMovieDate(bestDate, today)
            status.equals("Post Production", ignoreCase = true) ||
                status.equals("In Production", ignoreCase = true) ||
                status.equals("Planned", ignoreCase = true) -> {
                if (bestDate.year != null) EntryReleaseState.UPCOMING_DATED else EntryReleaseState.ANNOUNCED_TBA
            }
            else -> classifyMovieDate(bestDate, today)
        }

        return TmdbMovieFranchiseDetail(
            title = title,
            posterUrl = poster,
            backdropUrl = backdrop,
            tmdbCollectionId = null,
            entries = listOf(
                FranchiseEntry(
                    id = "$franchiseId:tmdb_m_$movieId",
                    franchiseId = franchiseId,
                    orderIndex = 0,
                    title = title,
                    shortLabel = title,
                    kind = EntryKind.MOVIE,
                    posterUrl = poster,
                    releaseState = state,
                    releaseDate = bestDate,
                    memoryHint = TextSanitizer.toShortMemoryHint(movie.str("overview")),
                    sources = listOf(DataSourceId.TMDB),
                    externalIds = ExternalIds(tmdbId = movieId, imdbId = imdbId),
                ),
            ),
        )
    }

    suspend fun getTvShow(
        tvId: Int,
        franchiseId: String,
        today: LocalDate = LocalDate.now(),
    ): TmdbTvDetail? {
        val key = apiKeyProvider().trim()
        if (key.isEmpty()) return null

        val tv = getTmdb(key, "/tv/$tvId?append_to_response=external_ids") ?: return null
        val name = tv.str("name") ?: tv.str("original_name") ?: return null
        val imdbId = tv.obj("external_ids")?.str("imdb_id")
        val poster = imageUrl(tv.str("poster_path"), "w500")
        val backdrop = imageUrl(tv.str("backdrop_path"), "w780")
        val status = tv.str("status")
        val nextEpObj = tv.obj("next_episode_to_air")
        val nextEpSeason = nextEpObj?.intVal("season_number")
        val nextEpNumber = nextEpObj?.intVal("episode_number")
        val nextEpDate = ReleaseDateInfo.parseIsoDate(nextEpObj?.str("air_date"))

        val seasons = tv.arr("seasons")
            .mapNotNull { it.asObjectOrNull() }
            .filter { (it.intVal("season_number") ?: 0) > 0 }
            .sortedBy { it.intVal("season_number") ?: 0 }

        val entries = seasons.mapIndexed { idx, season ->
            val seasonNum = season.intVal("season_number") ?: (idx + 1)
            val airDate = ReleaseDateInfo.parseIsoDate(season.str("air_date"))
            val epCount = season.intVal("episode_count")?.takeIf { it > 0 }
            val isNextSeason = nextEpSeason == seasonNum

            val releaseState = when {
                isNextSeason && nextEpNumber != null && nextEpNumber > 1 -> EntryReleaseState.AIRING
                isNextSeason -> EntryReleaseState.UPCOMING_DATED
                airDate.year == null -> EntryReleaseState.ANNOUNCED_TBA
                else -> classifyMovieDate(airDate, today)
            }

            FranchiseEntry(
                id = "$franchiseId:s$seasonNum",
                franchiseId = franchiseId,
                orderIndex = idx,
                title = season.str("name")?.takeIf { it.isNotBlank() } ?: "$name Season $seasonNum",
                shortLabel = "Season $seasonNum",
                kind = EntryKind.SEASON,
                posterUrl = imageUrl(season.str("poster_path"), "w500") ?: poster,
                releaseState = releaseState,
                releaseDate = if (isNextSeason && nextEpDate.year != null && airDate.year == null) nextEpDate else airDate,
                totalEpisodes = epCount,
                airedEpisodes = if (isNextSeason && nextEpNumber != null) (nextEpNumber - 1).coerceAtLeast(0) else epCount,
                nextEpisodeNumber = if (isNextSeason) nextEpNumber else null,
                memoryHint = TextSanitizer.toShortMemoryHint(season.str("overview")),
                sources = listOf(DataSourceId.TMDB),
                externalIds = ExternalIds(tmdbId = tvId, imdbId = imdbId),
            )
        }.toMutableList()

        val renewed = status.equals("Returning Series", ignoreCase = true) ||
            status.equals("In Production", ignoreCase = true) ||
            status.equals("Planned", ignoreCase = true)
        if (renewed && entries.isNotEmpty() && entries.last().releaseState == EntryReleaseState.RELEASED_COMPLETE) {
            val nextNum = entries.size + 1
            entries += FranchiseEntry(
                id = "$franchiseId:s$nextNum",
                franchiseId = franchiseId,
                orderIndex = entries.size,
                title = "$name Season $nextNum",
                shortLabel = "Season $nextNum",
                kind = EntryKind.SEASON,
                posterUrl = poster,
                releaseState = EntryReleaseState.ANNOUNCED_TBA,
                releaseDate = ReleaseDateInfo.UNKNOWN,
                sources = listOf(DataSourceId.TMDB),
                externalIds = ExternalIds(tmdbId = tvId, imdbId = imdbId),
            )
        }

        return TmdbTvDetail(
            tmdbId = tvId,
            title = name,
            imdbId = imdbId,
            posterUrl = poster,
            backdropUrl = backdrop,
            entries = entries,
        )
    }

    private suspend fun getTmdb(key: String, pathAndQuery: String, fastMode: Boolean = false): JsonObject? {
        val isBearerToken = key.length > 48 || key.contains('.')
        val url = if (isBearerToken) {
            "$BASE_URL$pathAndQuery"
        } else {
            val sep = if (pathAndQuery.contains('?')) '&' else '?'
            "$BASE_URL$pathAndQuery${sep}api_key=${URLEncoder.encode(key, "UTF-8")}"
        }
        val headers = if (isBearerToken) {
            mapOf("Authorization" to "Bearer $key", "Accept" to "application/json")
        } else {
            mapOf("Accept" to "application/json")
        }
        return http.getJson(DataSourceId.TMDB, url, headers, fastMode = fastMode).asObjectOrNull()
    }

    private fun parseSearchResult(obj: JsonObject?, mediaType: MediaType): MediaCandidate? {
        if (obj == null) return null
        val id = obj.intVal("id") ?: return null
        val title = if (mediaType == MediaType.MOVIE) {
            obj.str("title") ?: obj.str("original_title")
        } else {
            obj.str("name") ?: obj.str("original_name")
        } ?: return null

        val rawDate = if (mediaType == MediaType.MOVIE) obj.str("release_date") else obj.str("first_air_date")
        val date = ReleaseDateInfo.parseIsoDate(rawDate)
        val kindLabel = if (mediaType == MediaType.MOVIE) "Film" else "Serial"
        val yearPart = date.year?.let { " · $it" }.orEmpty()

        return MediaCandidate(
            canonicalId = "tmdb:${if (mediaType == MediaType.MOVIE) "movie" else "tv"}:$id",
            title = title,
            mediaType = mediaType,
            posterUrl = imageUrl(obj.str("poster_path"), "w500"),
            backdropUrl = imageUrl(obj.str("backdrop_path"), "w780"),
            releaseYear = date.year,
            subtitleHint = "$kindLabel$yearPart",
            memoryHint = TextSanitizer.toShortMemoryHint(obj.str("overview")),
            sources = setOf(DataSourceId.TMDB),
            externalIds = ExternalIds(tmdbId = id),
            popularityScore = (obj.doubleVal("popularity") ?: 10.0) * 100.0,
        )
    }

    private fun extractPreferredRegionDate(movieObj: JsonObject): ReleaseDateInfo? {
        val results = movieObj.obj("release_dates")?.arr("results") ?: return null
        val preferredRegions = listOf("ID", "US")
        for (region in preferredRegions) {
            val match = results.firstOrNull { it.asObjectOrNull()?.str("iso_3166_1") == region }
                ?.asObjectOrNull() ?: continue
            val dates = match.arr("release_dates").mapNotNull { it.asObjectOrNull() }
            // Prefer Theatrical (3) or Digital (4)
            val chosen = dates.firstOrNull { (it.intVal("type") ?: 0) == 3 }
                ?: dates.firstOrNull { (it.intVal("type") ?: 0) == 4 }
                ?: dates.firstOrNull()
            val parsed = ReleaseDateInfo.parseIsoDate(chosen?.str("release_date"))
            if (parsed.year != null) return parsed
        }
        return null
    }

    private fun classifyMovieDate(date: ReleaseDateInfo, today: LocalDate): EntryReleaseState {
        val year = date.year ?: return EntryReleaseState.ANNOUNCED_TBA
        val localDate = date.month?.let { m ->
            date.day?.let { d -> runCatching { LocalDate.of(year, m, d) }.getOrNull() }
        }
        return when {
            localDate != null -> if (localDate.isAfter(today)) EntryReleaseState.UPCOMING_DATED else EntryReleaseState.RELEASED_COMPLETE
            year > today.year -> EntryReleaseState.UPCOMING_DATED
            year < today.year -> EntryReleaseState.RELEASED_COMPLETE
            date.month != null && date.month > today.monthValue -> EntryReleaseState.UPCOMING_DATED
            else -> EntryReleaseState.RELEASED_COMPLETE
        }
    }

    private fun imageUrl(path: String?, size: String): String? {
        if (path.isNullOrBlank()) return null
        return "https://image.tmdb.org/t/p/$size$path"
    }

    companion object {
        private const val BASE_URL = "https://api.themoviedb.org/3"
    }
}
