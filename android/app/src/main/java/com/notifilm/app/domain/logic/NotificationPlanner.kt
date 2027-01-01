package com.notifilm.app.domain.logic

import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.SyncChange
import com.notifilm.app.domain.model.SyncChangeType
import com.notifilm.app.domain.model.TrackedFranchise
import com.notifilm.app.domain.model.UserPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class NotificationChannelKind {
    RELEASES,
    UPCOMING_REMINDERS,
    ANNOUNCEMENTS,
}

data class PlannedNotification(
    val eventKey: String,
    val franchiseId: String,
    val title: String,
    val body: String,
    val posterUrl: String?,
    val channel: NotificationChannelKind,
)

/**
 * Pure, testable planner that turns SyncChanges and local upcoming calendars into
 * deduplicated, preference-aware PlannedNotifications matching Design Guideline #8.
 */
object NotificationPlanner {

    fun planFromSyncChanges(
        changes: List<SyncChange>,
        preferences: UserPreferences,
    ): List<PlannedNotification> {
        val planned = LinkedHashMap<String, PlannedNotification>()

        changes.forEach { change ->
            val allowed = when (change.type) {
                SyncChangeType.SEQUEL_ANNOUNCED,
                SyncChangeType.RELEASE_DATE_CONFIRMED,
                -> preferences.notifyOnSequelAnnounced

                SyncChangeType.NEW_SEASON_OR_MOVIE_RELEASED,
                SyncChangeType.SEASON_COMPLETED,
                SyncChangeType.NEW_EPISODE_AIRED,
                -> true
            }
            if (!allowed) return@forEach

            val channel = when (change.type) {
                SyncChangeType.SEQUEL_ANNOUNCED,
                SyncChangeType.RELEASE_DATE_CONFIRMED,
                -> NotificationChannelKind.ANNOUNCEMENTS
                else -> NotificationChannelKind.RELEASES
            }

            val eventKey = "sync:${change.type.name}:${change.franchiseId}:${change.entryId}"
            planned.putIfAbsent(
                eventKey,
                PlannedNotification(
                    eventKey = eventKey,
                    franchiseId = change.franchiseId,
                    title = change.message,
                    body = when (change.type) {
                        SyncChangeType.SEQUEL_ANNOUNCED -> "Lanjutan baru terdeteksi"
                        SyncChangeType.RELEASE_DATE_CONFIRMED -> "Tanggal rilis resmi keluar"
                        else -> "Kamu menunggu ini"
                    },
                    posterUrl = change.posterUrl,
                    channel = channel,
                ),
            )
        }

        return planned.values.toList()
    }

    /**
     * Evaluates local tracked entries against today's date to fire timely
     * Day-Before (H-1) and Release-Day (Hari-H) reminders without waiting for upstream text changes.
     */
    fun planCalendarReminders(
        franchises: List<TrackedFranchise>,
        preferences: UserPreferences,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<PlannedNotification> {
        val planned = LinkedHashMap<String, PlannedNotification>()

        franchises.forEach { franchise ->
            if (!franchise.notifyOnRelease) return@forEach

            franchise.entries.forEach { entry ->
                if (entry.watched || entry.skipped) return@forEach

                val targetDate: LocalDate? = when {
                    entry.releaseState == EntryReleaseState.UPCOMING_DATED ->
                        IndonesianDateFormatter.toSafeLocalDate(entry.releaseDate)
                    entry.releaseState == EntryReleaseState.AIRING &&
                        entry.nextEpisodeAiringEpochSec != null &&
                        entry.nextEpisodeAiringEpochSec > 0L &&
                        preferences.notificationMode == com.notifilm.app.domain.model.NotificationPreferenceMode.EVERY_NEW_EPISODE ->
                        Instant.ofEpochSecond(entry.nextEpisodeAiringEpochSec)
                            .atZone(zoneId)
                            .toLocalDate()
                    else -> null
                }

                if (targetDate == null) return@forEach

                val daysUntil = ChronoUnit.DAYS.between(today, targetDate)
                val isEpisodeReminder = entry.releaseState == EntryReleaseState.AIRING &&
                    entry.nextEpisodeNumber != null
                val itemName = if (isEpisodeReminder) {
                    "${franchise.title} ${entry.shortLabel} Ep ${entry.nextEpisodeNumber}"
                } else {
                    "${franchise.title} ${entry.shortLabel}"
                }

                when (daysUntil) {
                    0L -> {
                        val key = "cal_day0:${franchise.id}:${entry.id}:$targetDate"
                        planned.putIfAbsent(
                            key,
                            PlannedNotification(
                                eventKey = key,
                                franchiseId = franchise.id,
                                title = "$itemName sudah rilis!",
                                body = "Kamu menunggu ini",
                                posterUrl = entry.posterUrl ?: franchise.posterUrl,
                                channel = NotificationChannelKind.RELEASES,
                            ),
                        )
                    }
                    1L -> if (preferences.notifyDayBefore) {
                        val key = "cal_day1:${franchise.id}:${entry.id}:$targetDate"
                        planned.putIfAbsent(
                            key,
                            PlannedNotification(
                                eventKey = key,
                                franchiseId = franchise.id,
                                title = "Besok rilis: $itemName",
                                body = "Siap ditonton besok",
                                posterUrl = entry.posterUrl ?: franchise.posterUrl,
                                channel = NotificationChannelKind.UPCOMING_REMINDERS,
                            ),
                        )
                    }
                }
            }
        }

        return planned.values.toList()
    }
}
