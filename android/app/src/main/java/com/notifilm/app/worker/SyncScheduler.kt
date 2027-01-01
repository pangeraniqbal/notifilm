package com.notifilm.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Manages battery-friendly WorkManager periodic sync and 24-hour snooze reminders.
 */
object SyncScheduler {

    private const val PERIODIC_SYNC_WORK_NAME = "notifilm_periodic_release_sync"
    private const val SNOOZE_DELAY_HOURS = 24L

    fun schedulePeriodicSync(
        context: Context,
        intervalHours: Int,
        replaceExisting: Boolean,
    ) {
        val safeHours = intervalHours.coerceIn(1, 24).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<ReleaseSyncWorker>(
            repeatInterval = safeHours,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30L,
                TimeUnit.MINUTES,
            )
            .build()

        val policy = if (replaceExisting) {
            ExistingPeriodicWorkPolicy.UPDATE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(PERIODIC_SYNC_WORK_NAME, policy, request)
    }

    fun scheduleSnoozeTomorrow(
        context: Context,
        notificationId: Int,
        channelId: String,
        franchiseId: String,
        title: String,
        body: String,
        posterUrl: String?,
    ) {
        val data = Data.Builder()
            .putInt(SnoozeReminderWorker.KEY_NOTIFICATION_ID, notificationId)
            .putString(SnoozeReminderWorker.KEY_CHANNEL_ID, channelId)
            .putString(SnoozeReminderWorker.KEY_FRANCHISE_ID, franchiseId)
            .putString(SnoozeReminderWorker.KEY_TITLE, title)
            .putString(SnoozeReminderWorker.KEY_BODY, body)
            .apply {
                if (!posterUrl.isNullOrBlank()) {
                    putString(SnoozeReminderWorker.KEY_POSTER_URL, posterUrl)
                }
            }
            .build()

        val request = OneTimeWorkRequestBuilder<SnoozeReminderWorker>()
            .setInitialDelay(SNOOZE_DELAY_HOURS, TimeUnit.HOURS)
            .setInputData(data)
            .build()

        val uniqueName = "notifilm_snooze_${franchiseId.ifBlank { "general" }}_$notificationId"
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, request)
    }
}
