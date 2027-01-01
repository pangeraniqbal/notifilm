package com.notifilm.app.data.aggregator

import com.notifilm.app.domain.logic.IndonesianDateFormatter
import com.notifilm.app.domain.logic.ReleaseStatusEvaluator
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.SyncChange
import com.notifilm.app.domain.model.SyncChangeType
import com.notifilm.app.domain.model.TrackedFranchise
import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.abs

/**
 * Pure, deterministic multi-source consensus & deduplication engine.
 */
object MultiSourceReconciler {

    private val nonAlnumRegex = Regex("[^a-z0-9 ]")
    private val multiSpaceRegex = Regex("\\s+")
    private val seasonSuffixRegex = Regex("\\b(tv|season\\s*1|part\\s*1)\\b")

    fun normalizeTitle(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return decomposed
            .replace(nonAlnumRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun normalizeTitleLoose(raw: String): String {
        return normalizeTitle(raw)
            .replace(seasonSuffixRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    /**
     * Merges and deduplicates search/discovery candidates across all 7 sources.
     * Candidates confirmed by multiple independent sources receive a confidence boost.
     */
    fun mergeCandidates(sourceResults: List<List<MediaCandidate>>): List<MediaCandidate> {
        val merged = mutableListOf<MediaCandidate>()

        sourceResults.flatten().forEach { incoming ->
            val existingIndex = merged.indexOfFirst { existing ->
                isSameCandidate(existing, incoming)
            }
            if (existingIndex == -1) {
                merged.add(incoming)
            } else {
                merged[existingIndex] = combineCandidates(merged[existingIndex], incoming)
            }
        }

        return merged.sortedByDescending { candidate ->
            val multiSourceBonus = (candidate.sources.size - 1).coerceAtLeast(0) * 5_000.0
            val posterBonus = if (!candidate.posterUrl.isNullOrBlank()) 2_500.0 else 0.0
            candidate.popularityScore + multiSourceBonus + posterBonus
        }
    }

    private fun isSameCandidate(a: MediaCandidate, b: MediaCandidate): Boolean {
        if (a.externalIds.sharesIdentifierWith(b.externalIds)) return true
        if (a.mediaType != b.mediaType) return false

        val aTitles = (listOf(a.title) + a.alternativeTitles).map(::normalizeTitleLoose).filter { it.isNotEmpty() }
        val bTitles = (listOf(b.title) + b.alternativeTitles).map(::normalizeTitleLoose).filter { it.isNotEmpty() }
        val titlesOverlap = aTitles.any { it in bTitles }
        if (!titlesOverlap) return false

        val aYear = a.releaseYear
        val bYear = b.releaseYear
        return aYear == null || bYear == null || abs(aYear - bYear) <= 1
    }

    private fun combineCandidates(primary: MediaCandidate, incoming: MediaCandidate): MediaCandidate {
        val combinedIds = primary.externalIds.mergeWith(incoming.externalIds)
        val combinedSources = primary.sources + incoming.sources
        val preferredCanonicalId = when {
            combinedIds.anilistId != null -> "anilist:${combinedIds.anilistId}"
            !combinedIds.imdbId.isNullOrBlank() -> "imdb:${combinedIds.imdbId}"
            combinedIds.tmdbId != null -> primary.canonicalId
            combinedIds.tvMazeId != null -> "tvmaze:${combinedIds.tvMazeId}"
            combinedIds.malId != null -> "mal:${combinedIds.malId}"
            else -> primary.canonicalId
        }
        return primary.copy(
            canonicalId = preferredCanonicalId,
            alternativeTitles = (primary.alternativeTitles + incoming.alternativeTitles + incoming.title)
                .filter { !it.equals(primary.title, ignoreCase = true) }
                .distinct(),
            posterUrl = primary.posterUrl ?: incoming.posterUrl,
            backdropUrl = primary.backdropUrl ?: incoming.backdropUrl,
            releaseYear = primary.releaseYear ?: incoming.releaseYear,
            genres = (primary.genres + incoming.genres).distinct(),
            subtitleHint = primary.subtitleHint.ifBlank { incoming.subtitleHint },
            memoryHint = primary.memoryHint ?: incoming.memoryHint,
            sources = combinedSources,
            externalIds = combinedIds,
            popularityScore = maxOf(primary.popularityScore, incoming.popularityScore),
        )
    }

    /**
     * Picks the most precise release date across multiple sources.
     */
    fun reconcileReleaseDate(a: ReleaseDateInfo, b: ReleaseDateInfo): ReleaseDateInfo {
        if (a.precisionRank() != b.precisionRank()) {
            return if (a.precisionRank() > b.precisionRank()) a else b
        }
        // Same precision: prefer non-null values
        return if (a.year != null) a else b
    }

    /**
     * Picks the most authoritative release state while guarding against future dates
     * being misclassified as already released.
     */
    fun reconcileReleaseState(
        a: EntryReleaseState,
        b: EntryReleaseState,
        reconciledDate: ReleaseDateInfo,
        today: LocalDate = LocalDate.now(),
    ): EntryReleaseState {
        val exactDate = IndonesianDateFormatter.toSafeLocalDate(reconciledDate)
        if (exactDate != null && exactDate.isAfter(today)) {
            return EntryReleaseState.UPCOMING_DATED
        }
        val year = reconciledDate.year
        if (year != null && year > today.year) {
            return EntryReleaseState.UPCOMING_DATED
        }

        fun rank(state: EntryReleaseState): Int = when (state) {
            EntryReleaseState.RELEASED_COMPLETE -> 5
            EntryReleaseState.AIRING -> 4
            EntryReleaseState.UPCOMING_DATED -> 3
            EntryReleaseState.ANNOUNCED_TBA -> 2
            EntryReleaseState.NO_NEWS -> 1
        }
        return if (rank(a) >= rank(b)) a else b
    }

    /**
     * Merges a secondary source's entry list into the primary list (e.g., TVMaze + Cinemeta + TMDB,
     * or AniList + MyAnimeList), enriching dates, episode counts, and newly announced entries.
     */
    fun mergeEntries(
        primary: List<FranchiseEntry>,
        secondary: List<FranchiseEntry>,
        today: LocalDate = LocalDate.now(),
    ): List<FranchiseEntry> {
        if (primary.isEmpty()) return secondary
        if (secondary.isEmpty()) return primary

        val result = primary.toMutableList()

        secondary.forEach { incoming ->
            val matchIndex = result.indexOfFirst { existing ->
                isSameEntry(existing, incoming)
            }
            if (matchIndex == -1) {
                result.add(incoming.copy(orderIndex = result.size))
            } else {
                val existing = result[matchIndex]
                val mergedDate = reconcileReleaseDate(existing.releaseDate, incoming.releaseDate)
                val mergedState = reconcileReleaseState(existing.releaseState, incoming.releaseState, mergedDate, today)
                val mergedAired = listOfNotNull(existing.airedEpisodes, incoming.airedEpisodes).maxOrNull()
                val mergedTotal = existing.totalEpisodes ?: incoming.totalEpisodes
                val mergedNextEpoch = existing.nextEpisodeAiringEpochSec ?: incoming.nextEpisodeAiringEpochSec
                val mergedNextNum = existing.nextEpisodeNumber ?: incoming.nextEpisodeNumber

                result[matchIndex] = existing.copy(
                    posterUrl = existing.posterUrl ?: incoming.posterUrl,
                    releaseDate = mergedDate,
                    releaseState = mergedState,
                    totalEpisodes = mergedTotal,
                    airedEpisodes = mergedAired,
                    nextEpisodeNumber = mergedNextNum,
                    nextEpisodeAiringEpochSec = mergedNextEpoch,
                    memoryHint = existing.memoryHint ?: incoming.memoryHint,
                    sources = (existing.sources + incoming.sources).distinct(),
                    externalIds = existing.externalIds.mergeWith(incoming.externalIds),
                )
            }
        }

        return result.mapIndexed { idx, entry -> entry.copy(orderIndex = idx) }
    }

    private fun isSameEntry(a: FranchiseEntry, b: FranchiseEntry): Boolean {
        if (a.id == b.id) return true
        if (a.externalIds.sharesIdentifierWith(b.externalIds)) {
            if (a.kind == EntryKind.MOVIE && b.kind == EntryKind.MOVIE) {
                if (!a.externalIds.imdbId.isNullOrBlank() &&
                    a.externalIds.imdbId.equals(b.externalIds.imdbId, ignoreCase = true)
                ) {
                    return true
                }
                if (a.externalIds.tmdbId != null && a.externalIds.tmdbId == b.externalIds.tmdbId) {
                    return true
                }
                return normalizeTitle(a.title) == normalizeTitle(b.title)
            }
            // For TV shows sharing the same parent show ID, also require same shortLabel/season
            val aSeason = extractSeasonNumber(a.shortLabel)
            val bSeason = extractSeasonNumber(b.shortLabel)
            if (aSeason != null && bSeason != null) return aSeason == bSeason
            if (a.externalIds.anilistId != null || a.externalIds.malId != null) return true
        }
        val aSeason = extractSeasonNumber(a.shortLabel)
        val bSeason = extractSeasonNumber(b.shortLabel)
        if (a.kind == EntryKind.SEASON && b.kind == EntryKind.SEASON && aSeason != null && bSeason != null) {
            return aSeason == bSeason
        }
        return normalizeTitle(a.title) == normalizeTitle(b.title)
    }

    private fun extractSeasonNumber(shortLabel: String): Int? {
        val match = Regex("season\\s*(\\d+)", RegexOption.IGNORE_CASE).find(shortLabel)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /**
     * Carries forward user watch progress (watched, watchedEpisodes, skipped) from old entries
     * onto freshly synced entries so realtime updates never erase user progress.
     */
    fun preserveUserProgress(
        previousEntries: List<FranchiseEntry>,
        refreshedEntries: List<FranchiseEntry>,
    ): List<FranchiseEntry> {
        if (previousEntries.isEmpty()) return refreshedEntries
        val remainingPrevious = previousEntries.toMutableList()

        return refreshedEntries.mapIndexed { idx, fresh ->
            val matchIdx = remainingPrevious.indexOfFirst { old ->
                old.id == fresh.id ||
                    (old.kind == fresh.kind && normalizeTitle(old.shortLabel) == normalizeTitle(fresh.shortLabel)) ||
                    (old.kind == fresh.kind && normalizeTitle(old.title) == normalizeTitle(fresh.title)) ||
                    (old.externalIds.anilistId != null && old.externalIds.anilistId == fresh.externalIds.anilistId) ||
                    (old.externalIds.malId != null && old.externalIds.malId == fresh.externalIds.malId)
            }
            if (matchIdx != -1) {
                val old = remainingPrevious.removeAt(matchIdx)
                fresh.copy(
                    orderIndex = idx,
                    watched = old.watched,
                    watchedEpisodes = old.watchedEpisodes,
                    skipped = old.skipped,
                )
            } else {
                fresh.copy(orderIndex = idx)
            }
        }
    }

    /**
     * Compares old vs newly synced Franchise state and emits actionable SyncChanges
     * that can trigger Android notifications in Stage 4.
     */
    fun detectSyncChanges(
        previous: TrackedFranchise,
        updated: TrackedFranchise,
        preferenceMode: NotificationPreferenceMode,
    ): List<SyncChange> {
        if (!updated.notifyOnRelease) return emptyList()
        val changes = mutableListOf<SyncChange>()

        updated.entries.forEach { fresh ->
            if (fresh.watched || fresh.skipped) return@forEach

            val old = previous.entries.firstOrNull { prev ->
                prev.id == fresh.id ||
                    (prev.kind == fresh.kind && normalizeTitle(prev.shortLabel) == normalizeTitle(fresh.shortLabel)) ||
                    (prev.externalIds.anilistId != null && prev.externalIds.anilistId == fresh.externalIds.anilistId)
            }

            if (old == null) {
                // Brand new entry appeared in the franchise!
                val changeType = when (fresh.releaseState) {
                    EntryReleaseState.RELEASED_COMPLETE -> SyncChangeType.NEW_SEASON_OR_MOVIE_RELEASED
                    EntryReleaseState.AIRING -> SyncChangeType.NEW_EPISODE_AIRED
                    EntryReleaseState.UPCOMING_DATED -> SyncChangeType.RELEASE_DATE_CONFIRMED
                    EntryReleaseState.ANNOUNCED_TBA -> SyncChangeType.SEQUEL_ANNOUNCED
                    EntryReleaseState.NO_NEWS -> null
                }
                if (changeType != null) {
                    changes += SyncChange(
                        franchiseId = updated.id,
                        franchiseTitle = updated.title,
                        entryId = fresh.id,
                        entryLabel = fresh.shortLabel,
                        posterUrl = fresh.posterUrl ?: updated.posterUrl,
                        type = changeType,
                        message = when (changeType) {
                            SyncChangeType.NEW_SEASON_OR_MOVIE_RELEASED ->
                                "${updated.title} ${fresh.shortLabel} sudah rilis!"
                            SyncChangeType.NEW_EPISODE_AIRED ->
                                "${updated.title} ${fresh.shortLabel} mulai tayang!"
                            SyncChangeType.RELEASE_DATE_CONFIRMED ->
                                "Jadwal ${updated.title} ${fresh.shortLabel} sudah keluar!"
                            SyncChangeType.SEQUEL_ANNOUNCED ->
                                "Kabar baru! ${updated.title} ${fresh.shortLabel} resmi diumumkan"
                            SyncChangeType.SEASON_COMPLETED ->
                                "${updated.title} ${fresh.shortLabel} sudah lengkap!"
                        },
                    )
                }
                return@forEach
            }

            // Existing entry transitioned states
            val becameComplete = old.releaseState != EntryReleaseState.RELEASED_COMPLETE &&
                fresh.releaseState == EntryReleaseState.RELEASED_COMPLETE
            val becameAiring = old.releaseState != EntryReleaseState.AIRING &&
                fresh.releaseState == EntryReleaseState.AIRING
            val gainedNewEpisode = fresh.releaseState == EntryReleaseState.AIRING &&
                (fresh.airedEpisodes ?: 0) > (old.airedEpisodes ?: 0)
            val confirmedDate = old.releaseDate.precisionRank() == 0 &&
                fresh.releaseDate.precisionRank() >= 2

            when {
                becameComplete -> {
                    val isMovie = fresh.kind == EntryKind.MOVIE
                    changes += SyncChange(
                        franchiseId = updated.id,
                        franchiseTitle = updated.title,
                        entryId = fresh.id,
                        entryLabel = fresh.shortLabel,
                        posterUrl = fresh.posterUrl ?: updated.posterUrl,
                        type = if (isMovie) SyncChangeType.NEW_SEASON_OR_MOVIE_RELEASED else SyncChangeType.SEASON_COMPLETED,
                        message = if (isMovie) {
                            "${updated.title} (${fresh.shortLabel}) sudah rilis!"
                        } else {
                            "${updated.title} ${fresh.shortLabel} sudah lengkap!"
                        },
                    )
                }
                becameAiring && ReleaseStatusEvaluator.isEntryReadyForUser(fresh, preferenceMode) -> {
                    changes += SyncChange(
                        franchiseId = updated.id,
                        franchiseTitle = updated.title,
                        entryId = fresh.id,
                        entryLabel = fresh.shortLabel,
                        posterUrl = fresh.posterUrl ?: updated.posterUrl,
                        type = SyncChangeType.NEW_SEASON_OR_MOVIE_RELEASED,
                        message = "${updated.title} ${fresh.shortLabel} mulai tayang!",
                    )
                }
                gainedNewEpisode && preferenceMode == NotificationPreferenceMode.EVERY_NEW_EPISODE -> {
                    changes += SyncChange(
                        franchiseId = updated.id,
                        franchiseTitle = updated.title,
                        entryId = fresh.id,
                        entryLabel = fresh.shortLabel,
                        posterUrl = fresh.posterUrl ?: updated.posterUrl,
                        type = SyncChangeType.NEW_EPISODE_AIRED,
                        message = "${updated.title} ${fresh.shortLabel} Ep ${fresh.airedEpisodes} sudah rilis!",
                    )
                }
                confirmedDate -> {
                    val dateStr = IndonesianDateFormatter.formatCompactDate(fresh.releaseDate).orEmpty()
                    changes += SyncChange(
                        franchiseId = updated.id,
                        franchiseTitle = updated.title,
                        entryId = fresh.id,
                        entryLabel = fresh.shortLabel,
                        posterUrl = fresh.posterUrl ?: updated.posterUrl,
                        type = SyncChangeType.RELEASE_DATE_CONFIRMED,
                        message = "${updated.title} ${fresh.shortLabel} rilis $dateStr",
                    )
                }
            }
        }

        return changes
    }
}
