package com.notifilm.app

import com.notifilm.app.data.aggregator.MultiSourceReconciler
import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.NotificationPreferenceMode
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.ReleasePrecision
import com.notifilm.app.domain.model.SyncChangeType
import com.notifilm.app.domain.model.TrackedFranchise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MultiSourceReconcilerUnitTest {

    @Test
    fun mergeCandidates_deduplicatesAcrossAniListMalAndKitsu() {
        val fromAniList = listOf(
            MediaCandidate(
                canonicalId = "anilist:101922",
                title = "Demon Slayer: Kimetsu no Yaiba",
                alternativeTitles = listOf("Kimetsu no Yaiba"),
                mediaType = MediaType.ANIME,
                posterUrl = "https://img.example/ds.jpg",
                releaseYear = 2019,
                sources = setOf(DataSourceId.ANILIST),
                externalIds = ExternalIds(anilistId = 101922, malId = 38000),
                popularityScore = 500_000.0,
            ),
        )
        val fromMal = listOf(
            MediaCandidate(
                canonicalId = "mal:38000",
                title = "Kimetsu no Yaiba",
                mediaType = MediaType.ANIME,
                releaseYear = 2019,
                sources = setOf(DataSourceId.JIKAN_MAL),
                externalIds = ExternalIds(malId = 38000),
                popularityScore = 3_000_000.0,
            ),
        )
        val fromKitsu = listOf(
            MediaCandidate(
                canonicalId = "kitsu:41370",
                title = "Kimetsu no Yaiba",
                mediaType = MediaType.ANIME,
                releaseYear = 2019,
                sources = setOf(DataSourceId.KITSU),
                externalIds = ExternalIds(kitsuId = "41370", malId = 38000),
                popularityScore = 1_000.0,
            ),
        )

        val merged = MultiSourceReconciler.mergeCandidates(listOf(fromAniList, fromMal, fromKitsu))
        assertEquals(1, merged.size)
        val item = merged.first()
        assertEquals("anilist:101922", item.canonicalId)
        assertEquals(
            setOf(DataSourceId.ANILIST, DataSourceId.JIKAN_MAL, DataSourceId.KITSU),
            item.sources,
        )
        assertEquals(38000, item.externalIds.malId)
        assertEquals("41370", item.externalIds.kitsuId)
    }

    @Test
    fun reconcileReleaseDateAndState_prefersExactDateAndProtectsFutureDates() {
        val monthOnly = ReleaseDateInfo.fromYmd(2027, 1, null)
        val exact = ReleaseDateInfo.fromYmd(2027, 1, 9)

        val bestDate = MultiSourceReconciler.reconcileReleaseDate(monthOnly, exact)
        assertEquals(ReleasePrecision.EXACT_DATE, bestDate.precision)
        assertEquals(9, bestDate.day)

        // Even if one noisy source claims RELEASED_COMPLETE for a future date, guard keeps it UPCOMING_DATED
        val state = MultiSourceReconciler.reconcileReleaseState(
            a = EntryReleaseState.RELEASED_COMPLETE,
            b = EntryReleaseState.UPCOMING_DATED,
            reconciledDate = bestDate,
            today = LocalDate.of(2027, 1, 1),
        )
        assertEquals(EntryReleaseState.UPCOMING_DATED, state)
    }

    @Test
    fun preserveUserProgress_retainsWatchedFlagsAndAddsNewSequelsCleanly() {
        val oldEntries = listOf(
            FranchiseEntry(
                id = "f:s1",
                franchiseId = "f",
                orderIndex = 0,
                title = "Kota Neon S1",
                shortLabel = "Season 1",
                kind = EntryKind.SEASON,
                releaseState = EntryReleaseState.RELEASED_COMPLETE,
                watched = true,
                watchedEpisodes = 12,
            ),
            FranchiseEntry(
                id = "f:s2",
                franchiseId = "f",
                orderIndex = 1,
                title = "Kota Neon S2",
                shortLabel = "Season 2",
                kind = EntryKind.SEASON,
                releaseState = EntryReleaseState.AIRING,
                watched = false,
                watchedEpisodes = 4,
            ),
        )

        val refreshedEntries = listOf(
            FranchiseEntry(
                id = "f:s1",
                franchiseId = "f",
                orderIndex = 0,
                title = "Kota Neon S1",
                shortLabel = "Season 1",
                kind = EntryKind.SEASON,
                releaseState = EntryReleaseState.RELEASED_COMPLETE,
            ),
            FranchiseEntry(
                id = "f:s2",
                franchiseId = "f",
                orderIndex = 1,
                title = "Kota Neon S2",
                shortLabel = "Season 2",
                kind = EntryKind.SEASON,
                releaseState = EntryReleaseState.RELEASED_COMPLETE,
            ),
            FranchiseEntry(
                id = "f:s3",
                franchiseId = "f",
                orderIndex = 2,
                title = "Kota Neon S3",
                shortLabel = "Season 3",
                kind = EntryKind.SEASON,
                releaseState = EntryReleaseState.ANNOUNCED_TBA,
            ),
        )

        val preserved = MultiSourceReconciler.preserveUserProgress(oldEntries, refreshedEntries)
        assertEquals(3, preserved.size)
        assertTrue(preserved[0].watched)
        assertEquals(12, preserved[0].watchedEpisodes)
        assertEquals(false, preserved[1].watched)
        assertEquals(4, preserved[1].watchedEpisodes)
        assertEquals(false, preserved[2].watched)
    }

    @Test
    fun detectSyncChanges_emitsSeasonCompletedAndSequelAnnounced() {
        val old = TrackedFranchise(
            id = "f",
            title = "Kota Neon",
            mediaType = MediaType.ANIME,
            notifyOnRelease = true,
            entries = listOf(
                FranchiseEntry(
                    id = "f:s2",
                    franchiseId = "f",
                    orderIndex = 0,
                    title = "Kota Neon S2",
                    shortLabel = "Season 2",
                    kind = EntryKind.SEASON,
                    releaseState = EntryReleaseState.AIRING,
                    watched = false,
                ),
            ),
        )
        val updated = old.copy(
            entries = listOf(
                old.entries.first().copy(releaseState = EntryReleaseState.RELEASED_COMPLETE),
                FranchiseEntry(
                    id = "f:s3",
                    franchiseId = "f",
                    orderIndex = 1,
                    title = "Kota Neon S3",
                    shortLabel = "Season 3",
                    kind = EntryKind.SEASON,
                    releaseState = EntryReleaseState.ANNOUNCED_TBA,
                    watched = false,
                ),
            ),
        )

        val changes = MultiSourceReconciler.detectSyncChanges(
            previous = old,
            updated = updated,
            preferenceMode = NotificationPreferenceMode.WHEN_SEASON_COMPLETE,
        )
        assertEquals(2, changes.size)
        assertEquals(SyncChangeType.SEASON_COMPLETED, changes[0].type)
        assertEquals(SyncChangeType.SEQUEL_ANNOUNCED, changes[1].type)

        // Muted franchise must emit zero notifications
        val mutedChanges = MultiSourceReconciler.detectSyncChanges(
            previous = old.copy(notifyOnRelease = false),
            updated = updated.copy(notifyOnRelease = false),
            preferenceMode = NotificationPreferenceMode.WHEN_SEASON_COMPLETE,
        )
        assertTrue(mutedChanges.isEmpty())
    }
}
