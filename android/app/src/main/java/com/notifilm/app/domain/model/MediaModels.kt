package com.notifilm.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaType {
    ANIME,
    MOVIE,
    SERIES,
}

@Serializable
enum class EntryKind {
    SEASON,
    MOVIE,
    SPECIAL,
    OVA,
    PART,
}

@Serializable
enum class ReleasePrecision {
    EXACT_DATE,
    MONTH_YEAR,
    YEAR_ONLY,
    UNKNOWN,
}

@Serializable
enum class EntryReleaseState {
    RELEASED_COMPLETE,
    AIRING,
    UPCOMING_DATED,
    ANNOUNCED_TBA,
    NO_NEWS,
}

@Serializable
enum class FranchiseBucket {
    READY,
    WAITING,
    COMPLETED,
}

@Serializable
enum class NotificationPreferenceMode {
    WHEN_SEASON_COMPLETE,
    WHEN_FIRST_EPISODE_AIRS,
    EVERY_NEW_EPISODE,
}

@Serializable
enum class DataSourceId(val displayName: String) {
    ANILIST("AniList"),
    JIKAN_MAL("MyAnimeList"),
    KITSU("Kitsu"),
    TVMAZE("TVMaze"),
    CINEMETA("Cinemeta"),
    IMDB_SUGGEST("IMDb"),
    WIKIDATA("Wikidata"),
    TMDB("TMDB"),
}

@Serializable
data class ExternalIds(
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: String? = null,
    val tmdbId: Int? = null,
    val tmdbCollectionId: Int? = null,
    val imdbId: String? = null,
    val tvMazeId: Int? = null,
    val wikidataId: String? = null,
) {
    fun mergeWith(other: ExternalIds): ExternalIds = ExternalIds(
        anilistId = anilistId ?: other.anilistId,
        malId = malId ?: other.malId,
        kitsuId = kitsuId ?: other.kitsuId,
        tmdbId = tmdbId ?: other.tmdbId,
        tmdbCollectionId = tmdbCollectionId ?: other.tmdbCollectionId,
        imdbId = imdbId ?: other.imdbId,
        tvMazeId = tvMazeId ?: other.tvMazeId,
        wikidataId = wikidataId ?: other.wikidataId,
    )

    fun sharesIdentifierWith(other: ExternalIds): Boolean {
        if (anilistId != null && anilistId == other.anilistId) return true
        if (malId != null && malId == other.malId) return true
        if (!kitsuId.isNullOrBlank() && kitsuId == other.kitsuId) return true
        if (tmdbId != null && tmdbId == other.tmdbId) return true
        if (!imdbId.isNullOrBlank() && imdbId.equals(other.imdbId, ignoreCase = true)) return true
        if (tvMazeId != null && tvMazeId == other.tvMazeId) return true
        if (!wikidataId.isNullOrBlank() && wikidataId == other.wikidataId) return true
        return false
    }
}

@Serializable
data class ReleaseDateInfo(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
    val precision: ReleasePrecision = ReleasePrecision.UNKNOWN,
) {
    companion object {
        val UNKNOWN = ReleaseDateInfo(precision = ReleasePrecision.UNKNOWN)

        fun fromYmd(year: Int?, month: Int?, day: Int?): ReleaseDateInfo {
            val validYear = year?.takeIf { it in 1900..2150 } ?: return UNKNOWN
            val validMonth = month?.takeIf { it in 1..12 }
            val validDay = if (validMonth != null) day?.takeIf { it in 1..31 } else null
            val precision = when {
                validMonth != null && validDay != null -> ReleasePrecision.EXACT_DATE
                validMonth != null -> ReleasePrecision.MONTH_YEAR
                else -> ReleasePrecision.YEAR_ONLY
            }
            return ReleaseDateInfo(
                year = validYear,
                month = validMonth,
                day = validDay,
                precision = precision,
            )
        }

        fun parseIsoDate(raw: String?): ReleaseDateInfo {
            if (raw.isNullOrBlank()) return UNKNOWN
            val trimmed = raw.trim()
            val datePart = trimmed.substringBefore('T').substringBefore(' ')
            val parts = datePart.split('-')
            val year = parts.getOrNull(0)?.toIntOrNull()
            val month = parts.getOrNull(1)?.toIntOrNull()
            val day = parts.getOrNull(2)?.toIntOrNull()
            return fromYmd(year, month, day)
        }
    }

    fun precisionRank(): Int = when (precision) {
        ReleasePrecision.EXACT_DATE -> 3
        ReleasePrecision.MONTH_YEAR -> 2
        ReleasePrecision.YEAR_ONLY -> 1
        ReleasePrecision.UNKNOWN -> 0
    }
}

@Serializable
data class MediaCandidate(
    val canonicalId: String,
    val title: String,
    val alternativeTitles: List<String> = emptyList(),
    val mediaType: MediaType,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseYear: Int? = null,
    val genres: List<String> = emptyList(),
    val subtitleHint: String = "",
    val memoryHint: String? = null,
    val sources: Set<DataSourceId> = emptySet(),
    val externalIds: ExternalIds = ExternalIds(),
    val popularityScore: Double = 0.0,
)

@Serializable
data class FranchiseEntry(
    val id: String,
    val franchiseId: String,
    val orderIndex: Int,
    val title: String,
    val shortLabel: String,
    val kind: EntryKind,
    val posterUrl: String? = null,
    val releaseState: EntryReleaseState,
    val releaseDate: ReleaseDateInfo = ReleaseDateInfo.UNKNOWN,
    val totalEpisodes: Int? = null,
    val airedEpisodes: Int? = null,
    val nextEpisodeNumber: Int? = null,
    val nextEpisodeAiringEpochSec: Long? = null,
    val watched: Boolean = false,
    val watchedEpisodes: Int = 0,
    val skipped: Boolean = false,
    val memoryHint: String? = null,
    val sources: List<DataSourceId> = emptyList(),
    val externalIds: ExternalIds = ExternalIds(),
)

@Serializable
data class TrackedFranchise(
    val id: String,
    val title: String,
    val mediaType: MediaType,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val notifyOnRelease: Boolean = true,
    val progressUncertain: Boolean = false,
    val sources: List<DataSourceId> = emptyList(),
    val externalIds: ExternalIds = ExternalIds(),
    val lastSyncedEpochMs: Long = 0L,
    val addedAtEpochMs: Long = 0L,
    val entries: List<FranchiseEntry> = emptyList(),
)

@Serializable
data class FranchiseSummary(
    val bucket: FranchiseBucket,
    val nextActionableEntry: FranchiseEntry?,
    val nextUpcomingEntry: FranchiseEntry?,
    val readyHeadline: String?,
    val upcomingSubtitle: String?,
    val countdownBadge: String?,
    val libraryStatusText: String,
)

@Serializable
enum class SyncChangeType {
    NEW_SEASON_OR_MOVIE_RELEASED,
    SEASON_COMPLETED,
    NEW_EPISODE_AIRED,
    SEQUEL_ANNOUNCED,
    RELEASE_DATE_CONFIRMED,
}

@Serializable
data class SyncChange(
    val franchiseId: String,
    val franchiseTitle: String,
    val entryId: String,
    val entryLabel: String,
    val posterUrl: String?,
    val type: SyncChangeType,
    val message: String,
)

@Serializable
data class UserPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val notificationMode: NotificationPreferenceMode = NotificationPreferenceMode.WHEN_SEASON_COMPLETE,
    val notifyOnSequelAnnounced: Boolean = true,
    val notifyDayBefore: Boolean = true,
    val syncIntervalHours: Int = 6,
    val customTmdbApiKey: String = "",
    val lastGlobalSyncEpochMs: Long = 0L,
    val recentSearches: List<String> = emptyList(),
)
