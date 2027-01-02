package com.notifilm.app

import com.notifilm.app.domain.logic.IndonesianDateFormatter
import com.notifilm.app.domain.logic.ReleaseStatusEvaluator
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseBucket
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.TrackedFranchise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class DomainLogicUnitTest {

    private val today = LocalDate.of(2027, 1, 1)

    @Test
    fun dateFormatter_matchesIndonesianDesignGuidelineExamples() {
        val jan9 = ReleaseDateInfo.fromYmd(2027, 1, 9)
        val jan22 = ReleaseDateInfo.fromYmd(2027, 1, 22)
        val april2027 = ReleaseDateInfo.fromYmd(2027, 4, null)

        assertEquals("Sab, 9 Jan", IndonesianDateFormatter.formatScheduleDayPrefix(jan9))
        assertEquals("Jum, 22 Jan", IndonesianDateFormatter.formatScheduleDayPrefix(jan22))
        assertEquals("Tanggal menyusul", IndonesianDateFormatter.formatScheduleDayPrefix(april2027))

        assertEquals("Januari 2027", IndonesianDateFormatter.formatMonthGroupHeader(jan9))
        assertEquals("April 2027", IndonesianDateFormatter.formatMonthGroupHeader(april2027))

        assertEquals("8 hari", IndonesianDateFormatter.formatCountdownBadge(jan9, today = today))
        assertEquals("±3 bln", IndonesianDateFormatter.formatCountdownBadge(april2027, today = today))
        assertEquals("9 Jan", IndonesianDateFormatter.formatCompactDate(jan9, today = today))
        assertEquals("9 Jan 2027", IndonesianDateFormatter.formatCompactDate(jan9, today = today, alwaysIncludeYear = true))
    }

    @Test
    fun dateFormatter_handlesInvalidCalendarDatesWithoutCrashing() {
        val invalidFeb31 = ReleaseDateInfo.fromYmd(2027, 2, 31)
        assertNull(IndonesianDateFormatter.toSafeLocalDate(invalidFeb31))
        assertEquals("Tanggal menyusul", IndonesianDateFormatter.formatScheduleDayPrefix(invalidFeb31))
        assertNull(IndonesianDateFormatter.formatCountdownBadge(invalidFeb31, today = today))
    }

    @Test
    fun evaluator_classifiesReadySeasonCompleteAndWaitingModesCorrectly() {
        val franchise = TrackedFranchise(
            id = "anilist:1",
            title = "Langit Kedua",
            mediaType = MediaType.ANIME,
            entries = listOf(
                FranchiseEntry(
                    id = "e1",
                    franchiseId = "anilist:1",
                    orderIndex = 0,
                    title = "Langit Kedua S1",
                    shortLabel = "Season 1",
                    kind = EntryKind.SEASON,
                    releaseState = EntryReleaseState.RELEASED_COMPLETE,
                    watched = true,
                ),
                FranchiseEntry(
                    id = "e2",
                    franchiseId = "anilist:1",
                    orderIndex = 1,
                    title = "Langit Kedua S2",
                    shortLabel = "Season 2",
                    kind = EntryKind.SEASON,
                    releaseState = EntryReleaseState.AIRING,
                    totalEpisodes = 12,
                    airedEpisodes = 5,
                    watched = false,
                    watchedEpisodes = 0,
                ),
            ),
        )

        // Binge-watcher waits until Season 2 is complete
        val bingeSummary = ReleaseStatusEvaluator.evaluate(
            franchise = franchise,
            preferenceMode = NotificationPreferenceMode.WHEN_SEASON_COMPLETE,
            today = today,
        )
        assertEquals(FranchiseBucket.WAITING, bingeSummary.bucket)
        assertNull(bingeSummary.nextActionableEntry)

        // Weekly watcher sees Season 2 ready immediately
        val weeklySummary = ReleaseStatusEvaluator.evaluate(
            franchise = franchise,
            preferenceMode = NotificationPreferenceMode.WHEN_FIRST_EPISODE_AIRS,
            today = today,
        )
        assertEquals(FranchiseBucket.READY, weeklySummary.bucket)
        assertEquals("Season 2 · Ep 5/12 siap", weeklySummary.readyHeadline)
    }

    @Test
    fun evaluator_upcomingSortKeyUsesUnifiedEpochScaleForAiringAndDatedEntries() {
        val airingTomorrowEpoch = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val airingEntry = FranchiseEntry(
            id = "airing",
            franchiseId = "f1",
            orderIndex = 0,
            title = "Airing Show",
            shortLabel = "Season 2",
            kind = EntryKind.SEASON,
            releaseState = EntryReleaseState.AIRING,
            nextEpisodeAiringEpochSec = airingTomorrowEpoch,
        )
        val future2028Entry = FranchiseEntry(
            id = "future",
            franchiseId = "f2",
            orderIndex = 0,
            title = "Future Movie",
            shortLabel = "Film",
            kind = EntryKind.MOVIE,
            releaseState = EntryReleaseState.UPCOMING_DATED,
            releaseDate = ReleaseDateInfo.fromYmd(2028, 6, 15),
        )
        val tbaEntry = FranchiseEntry(
            id = "tba",
            franchiseId = "f3",
            orderIndex = 0,
            title = "TBA Show",
            shortLabel = "Season 3",
            kind = EntryKind.SEASON,
            releaseState = EntryReleaseState.ANNOUNCED_TBA,
        )

        val airingKey = ReleaseStatusEvaluator.upcomingSortKey(airingEntry)
        val futureKey = ReleaseStatusEvaluator.upcomingSortKey(future2028Entry)
        val tbaKey = ReleaseStatusEvaluator.upcomingSortKey(tbaEntry)

        assertTrue("Airing tomorrow must sort before 2028 release", airingKey < futureKey)
        assertTrue("2028 release must sort before TBA", futureKey < tbaKey)
    }

    @Test
    fun evaluator_handlesProgressUncertainAndSkippedEntriesCorrectly() {
        val franchise = TrackedFranchise(
            id = "anilist:99",
            title = "Kota Neon",
            mediaType = MediaType.ANIME,
            progressUncertain = true,
            entries = listOf(
                FranchiseEntry(
                    id = "s1",
                    franchiseId = "anilist:99",
                    orderIndex = 0,
                    title = "Kota Neon OVA",
                    shortLabel = "OVA",
                    kind = EntryKind.OVA,
                    releaseState = EntryReleaseState.RELEASED_COMPLETE,
                    skipped = true,
                ),
                FranchiseEntry(
                    id = "s2",
                    franchiseId = "anilist:99",
                    orderIndex = 1,
                    title = "Kota Neon S1",
                    shortLabel = "Season 1",
                    kind = EntryKind.SEASON,
                    releaseState = EntryReleaseState.RELEASED_COMPLETE,
                    watched = false,
                ),
            ),
        )

        val summary = ReleaseStatusEvaluator.evaluate(franchise, today = today)
        assertEquals(FranchiseBucket.READY, summary.bucket)
        assertEquals("s2", summary.nextActionableEntry?.id)
        assertEquals("Tentukan terakhir nonton", summary.readyHeadline)
        assertEquals("Tentukan terakhir nonton", summary.libraryStatusText)
    }
}
