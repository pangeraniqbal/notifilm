package com.notifilm.app

import com.notifilm.app.domain.logic.NotificationChannelKind
import com.notifilm.app.domain.logic.NotificationPlanner
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.SyncChange
import com.notifilm.app.domain.model.SyncChangeType
import com.notifilm.app.domain.model.TrackedFranchise
import com.notifilm.app.domain.model.UserPreferences
import com.notifilm.app.worker.NotifilmNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NotificationPlannerUnitTest {

    private val today = LocalDate.of(2027, 1, 8)

    @Test
    fun planFromSyncChanges_respectsAnnouncementPreferenceAndDeduplicates() {
        val changes = listOf(
            SyncChange(
                franchiseId = "f1",
                franchiseTitle = "Kota Neon",
                entryId = "f1:s2",
                entryLabel = "Season 2",
                posterUrl = null,
                type = SyncChangeType.SEASON_COMPLETED,
                message = "Kota Neon Season 2 sudah lengkap!",
            ),
            SyncChange(
                franchiseId = "f1",
                franchiseTitle = "Kota Neon",
                entryId = "f1:s2",
                entryLabel = "Season 2",
                posterUrl = null,
                type = SyncChangeType.SEASON_COMPLETED,
                message = "Kota Neon Season 2 sudah lengkap!",
            ),
            SyncChange(
                franchiseId = "f2",
                franchiseTitle = "Garis Ombak",
                entryId = "f2:s3",
                entryLabel = "Season 3",
                posterUrl = null,
                type = SyncChangeType.SEQUEL_ANNOUNCED,
                message = "Kabar baru! Garis Ombak Season 3 resmi diumumkan",
            ),
        )

        val enabled = NotificationPlanner.planFromSyncChanges(
            changes = changes,
            preferences = UserPreferences(notifyOnSequelAnnounced = true),
        )
        assertEquals(2, enabled.size)
        assertEquals(NotificationChannelKind.RELEASES, enabled[0].channel)
        assertEquals("Kamu menunggu ini", enabled[0].body)
        assertEquals(NotificationChannelKind.ANNOUNCEMENTS, enabled[1].channel)

        val mutedAnnouncements = NotificationPlanner.planFromSyncChanges(
            changes = changes,
            preferences = UserPreferences(notifyOnSequelAnnounced = false),
        )
        assertEquals(1, mutedAnnouncements.size)
        assertEquals("f1", mutedAnnouncements.first().franchiseId)
    }

    @Test
    fun planCalendarReminders_emitsDayBeforeAndReleaseDayAndSkipsMutedOrWatched() {
        val franchises = listOf(
            TrackedFranchise(
                id = "kota_neon",
                title = "Kota Neon",
                mediaType = MediaType.ANIME,
                notifyOnRelease = true,
                entries = listOf(
                    FranchiseEntry(
                        id = "kn_s2",
                        franchiseId = "kota_neon",
                        orderIndex = 0,
                        title = "Kota Neon S2",
                        shortLabel = "Season 2",
                        kind = EntryKind.SEASON,
                        releaseState = EntryReleaseState.UPCOMING_DATED,
                        releaseDate = ReleaseDateInfo.fromYmd(2027, 1, 9), // tomorrow (H-1)
                    ),
                ),
            ),
            TrackedFranchise(
                id = "langit_kedua",
                title = "Langit Kedua",
                mediaType = MediaType.MOVIE,
                notifyOnRelease = true,
                entries = listOf(
                    FranchiseEntry(
                        id = "lk_m1",
                        franchiseId = "langit_kedua",
                        orderIndex = 0,
                        title = "Langit Kedua: Fajar",
                        shortLabel = "Film: Fajar",
                        kind = EntryKind.MOVIE,
                        releaseState = EntryReleaseState.UPCOMING_DATED,
                        releaseDate = ReleaseDateInfo.fromYmd(2027, 1, 8), // today (Hari-H)
                    ),
                ),
            ),
            TrackedFranchise(
                id = "muted_show",
                title = "Muted Show",
                mediaType = MediaType.SERIES,
                notifyOnRelease = false,
                entries = listOf(
                    FranchiseEntry(
                        id = "ms_s2",
                        franchiseId = "muted_show",
                        orderIndex = 0,
                        title = "Muted S2",
                        shortLabel = "Season 2",
                        kind = EntryKind.SEASON,
                        releaseState = EntryReleaseState.UPCOMING_DATED,
                        releaseDate = ReleaseDateInfo.fromYmd(2027, 1, 8),
                    ),
                ),
            ),
        )

        val withDayBefore = NotificationPlanner.planCalendarReminders(
            franchises = franchises,
            preferences = UserPreferences(notifyDayBefore = true),
            today = today,
        )
        assertEquals(2, withDayBefore.size)
        assertTrue(withDayBefore.any { it.franchiseId == "kota_neon" && it.channel == NotificationChannelKind.UPCOMING_REMINDERS })
        assertTrue(withDayBefore.any { it.franchiseId == "langit_kedua" && it.channel == NotificationChannelKind.RELEASES })

        val withoutDayBefore = NotificationPlanner.planCalendarReminders(
            franchises = franchises,
            preferences = UserPreferences(notifyDayBefore = false),
            today = today,
        )
        assertEquals(1, withoutDayBefore.size)
        assertEquals("langit_kedua", withoutDayBefore.first().franchiseId)
    }

    @Test
    fun stableNotificationId_alwaysPositiveEvenForIntMinValueSeed() {
        val id = NotifilmNotificationHelper.stableNotificationId("polygenelubricants")
        assertTrue("Notification ID must be positive", id > 0)
    }
}
