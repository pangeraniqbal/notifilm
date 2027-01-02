package com.notifilm.app.domain.logic

import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseBucket
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.FranchiseSummary
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.domain.model.ReleasePrecision
import com.notifilm.app.domain.model.TrackedFranchise
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Pure, deterministic evaluator that classifies each TrackedFranchise into READY, WAITING,
 * or COMPLETED and produces concise, human-friendly Indonesian labels matching the Design Guideline.
 */
object ReleaseStatusEvaluator {

    fun isEntryReadyForUser(
        entry: FranchiseEntry,
        preferenceMode: NotificationPreferenceMode,
    ): Boolean {
        if (entry.watched || entry.skipped) return false
        return when (entry.releaseState) {
            EntryReleaseState.RELEASED_COMPLETE -> true
            EntryReleaseState.AIRING -> when (preferenceMode) {
                NotificationPreferenceMode.WHEN_SEASON_COMPLETE -> false
                NotificationPreferenceMode.WHEN_FIRST_EPISODE_AIRS,
                NotificationPreferenceMode.EVERY_NEW_EPISODE,
                -> {
                    val aired = entry.airedEpisodes ?: 1
                    aired > entry.watchedEpisodes
                }
            }
            EntryReleaseState.UPCOMING_DATED,
            EntryReleaseState.ANNOUNCED_TBA,
            EntryReleaseState.NO_NEWS,
            -> false
        }
    }

    fun evaluate(
        franchise: TrackedFranchise,
        preferenceMode: NotificationPreferenceMode = NotificationPreferenceMode.WHEN_SEASON_COMPLETE,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): FranchiseSummary {
        val ordered = franchise.entries.sortedBy { it.orderIndex }
        val activeEntries = ordered.filterNot { it.skipped }

        val nextReady = activeEntries.firstOrNull { isEntryReadyForUser(it, preferenceMode) }
        val nextUpcoming = activeEntries.firstOrNull { entry ->
            !entry.watched && when (entry.releaseState) {
                EntryReleaseState.UPCOMING_DATED,
                EntryReleaseState.ANNOUNCED_TBA,
                -> true
                EntryReleaseState.AIRING -> !isEntryReadyForUser(entry, preferenceMode) ||
                    entry.nextEpisodeAiringEpochSec != null
                EntryReleaseState.RELEASED_COMPLETE,
                EntryReleaseState.NO_NEWS,
                -> false
            }
        }

        val hasWatchedAnything = activeEntries.any { it.watched || it.watchedEpisodes > 0 }

        val bucket = when {
            nextReady != null -> FranchiseBucket.READY
            nextUpcoming != null -> FranchiseBucket.WAITING
            else -> FranchiseBucket.COMPLETED
        }

        val readyHeadline = when {
            franchise.progressUncertain && nextReady != null -> "Tentukan terakhir nonton"
            nextReady != null -> buildReadyHeadline(entry = nextReady, hasWatchedAnything = hasWatchedAnything)
            else -> null
        }

        val upcomingSubtitle = nextUpcoming?.let { entry ->
            buildUpcomingSubtitle(entry = entry, today = today)
        }

        val countdownBadge = nextUpcoming?.let { entry ->
            IndonesianDateFormatter.formatCountdownBadge(
                date = entry.releaseDate,
                nextEpisodeEpochSec = if (entry.releaseState == EntryReleaseState.AIRING) {
                    entry.nextEpisodeAiringEpochSec
                } else {
                    null
                },
                today = today,
                zoneId = zoneId,
            )
        }

        val libraryStatusText = when {
            franchise.progressUncertain -> "Tentukan terakhir nonton"
            bucket == FranchiseBucket.READY -> "Siap ditonton"
            bucket == FranchiseBucket.WAITING -> {
                val suffix = when {
                    !countdownBadge.isNullOrBlank() -> countdownBadge
                    nextUpcoming?.releaseDate?.precision == ReleasePrecision.MONTH_YEAR -> {
                        nextUpcoming.releaseDate.month?.let { IndonesianDateFormatter.fullMonthName(it) }
                    }
                    nextUpcoming?.releaseState == EntryReleaseState.ANNOUNCED_TBA -> "Diumumkan"
                    else -> null
                }
                if (suffix != null) "Menunggu · $suffix" else "Menunggu"
            }
            else -> "Tamat"
        }

        return FranchiseSummary(
            bucket = bucket,
            nextActionableEntry = nextReady,
            nextUpcomingEntry = nextUpcoming,
            readyHeadline = readyHeadline,
            upcomingSubtitle = upcomingSubtitle,
            countdownBadge = countdownBadge,
            libraryStatusText = libraryStatusText,
        )
    }

    private fun buildReadyHeadline(
        entry: FranchiseEntry,
        hasWatchedAnything: Boolean,
    ): String {
        return when (entry.releaseState) {
            EntryReleaseState.RELEASED_COMPLETE -> when (entry.kind) {
                EntryKind.MOVIE -> {
                    if (hasWatchedAnything) "Film lanjutan sudah rilis" else "Film siap ditonton"
                }
                EntryKind.SEASON, EntryKind.PART -> "${entry.shortLabel} sudah lengkap"
                EntryKind.OVA, EntryKind.SPECIAL -> "${entry.shortLabel} sudah rilis"
            }
            EntryReleaseState.AIRING -> {
                val aired = entry.airedEpisodes
                val total = entry.totalEpisodes
                when {
                    aired != null && total != null && total > 0 ->
                        "${entry.shortLabel} · Ep $aired/$total siap"
                    aired != null && aired > 0 ->
                        "${entry.shortLabel} · Ep $aired siap"
                    else -> "${entry.shortLabel} sedang tayang"
                }
            }
            else -> "${entry.shortLabel} siap ditonton"
        }
    }

    private fun buildUpcomingSubtitle(
        entry: FranchiseEntry,
        today: LocalDate,
    ): String {
        if (entry.releaseState == EntryReleaseState.AIRING) {
            val aired = entry.airedEpisodes
            val total = entry.totalEpisodes
            return when {
                aired != null && total != null && total > 0 ->
                    "${entry.shortLabel} · Tayang Ep $aired/$total"
                else -> "${entry.shortLabel} · Sedang tayang"
            }
        }
        if (entry.releaseState == EntryReleaseState.ANNOUNCED_TBA) {
            return "${entry.shortLabel} · Lanjutan diumumkan"
        }
        val dateText = IndonesianDateFormatter.formatCompactDate(entry.releaseDate, today = today)
        return if (dateText != null) {
            "${entry.shortLabel} · $dateText"
        } else {
            "${entry.shortLabel} · Tanggal menyusul"
        }
    }

    /**
     * Sorts upcoming items chronologically using unified UTC epoch seconds
     * (earliest concrete date/episode first, imprecise dates after exact dates in same month/year, TBA last).
     */
    fun upcomingSortKey(entry: FranchiseEntry): Long {
        if (entry.releaseState == EntryReleaseState.AIRING &&
            entry.nextEpisodeAiringEpochSec != null &&
            entry.nextEpisodeAiringEpochSec > 0L
        ) {
            return entry.nextEpisodeAiringEpochSec
        }
        val year = entry.releaseDate.year ?: return Long.MAX_VALUE
        val date = when (entry.releaseDate.precision) {
            ReleasePrecision.EXACT_DATE -> IndonesianDateFormatter.toSafeLocalDate(entry.releaseDate)
            ReleasePrecision.MONTH_YEAR -> {
                val month = entry.releaseDate.month ?: 12
                runCatching { LocalDate.of(year, month, 1).plusMonths(1).minusDays(1) }.getOrNull()
            }
            ReleasePrecision.YEAR_ONLY -> runCatching { LocalDate.of(year, 12, 31) }.getOrNull()
            ReleasePrecision.UNKNOWN -> null
        } ?: return Long.MAX_VALUE
        return date.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
    }
}
