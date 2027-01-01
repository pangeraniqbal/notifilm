package com.notifilm.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * Handles interactive notification action buttons such as "Ingatkan besok" (24-hour snooze).
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SNOOZE_TOMORROW) return

        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val channelId = intent.getStringExtra(EXTRA_CHANNEL_ID) ?: NotifilmNotificationHelper.CHANNEL_REMINDERS
        val franchiseId = intent.getStringExtra(EXTRA_FRANCHISE_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: return
        val body = intent.getStringExtra(EXTRA_BODY)?.takeIf { it.isNotBlank() } ?: "Kamu menunggu ini"
        val posterUrl = intent.getStringExtra(EXTRA_POSTER_URL)

        if (notificationId != 0) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }

        SyncScheduler.scheduleSnoozeTomorrow(
            context = context,
            notificationId = if (notificationId != 0) notificationId else NotifilmNotificationHelper.stableNotificationId(title),
            channelId = channelId,
            franchiseId = franchiseId,
            title = title,
            body = body,
            posterUrl = posterUrl,
        )
    }

    companion object {
        const val ACTION_SNOOZE_TOMORROW = "com.notifilm.app.action.SNOOZE_TOMORROW"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_CHANNEL_ID = "extra_channel_id"
        const val EXTRA_FRANCHISE_ID = "extra_franchise_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_POSTER_URL = "extra_poster_url"
    }
}
