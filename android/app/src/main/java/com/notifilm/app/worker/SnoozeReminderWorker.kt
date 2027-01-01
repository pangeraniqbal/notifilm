package com.notifilm.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Fires a snoozed notification 24 hours after the user taps "Ingatkan besok".
 * Operates completely offline using the persisted work input data.
 */
class SnoozeReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val body = inputData.getString(KEY_BODY)?.takeIf { it.isNotBlank() } ?: "Kamu menunggu ini"
        val franchiseId = inputData.getString(KEY_FRANCHISE_ID).orEmpty()
        val channelId = inputData.getString(KEY_CHANNEL_ID) ?: NotifilmNotificationHelper.CHANNEL_REMINDERS
        val posterUrl = inputData.getString(KEY_POSTER_URL)
        val notificationId = inputData.getInt(
            KEY_NOTIFICATION_ID,
            NotifilmNotificationHelper.stableNotificationId("snooze:$franchiseId:$title"),
        )

        NotifilmNotificationHelper.showSnoozedNotification(
            context = applicationContext,
            notificationId = notificationId,
            channelId = channelId,
            franchiseId = franchiseId,
            title = title,
            body = body,
            posterUrl = posterUrl,
        )

        return Result.success()
    }

    companion object {
        const val KEY_NOTIFICATION_ID = "notification_id"
        const val KEY_CHANNEL_ID = "channel_id"
        const val KEY_FRANCHISE_ID = "franchise_id"
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"
        const val KEY_POSTER_URL = "poster_url"
    }
}
