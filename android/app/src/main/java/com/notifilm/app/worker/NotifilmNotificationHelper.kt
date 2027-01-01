package com.notifilm.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.notifilm.app.MainActivity
import com.notifilm.app.R
import com.notifilm.app.domain.logic.NotificationChannelKind
import com.notifilm.app.domain.logic.PlannedNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Builds and dispatches rich Android notifications matching Design Guideline #8:
 * - Poster thumbnail as software-safe LargeIcon
 * - Primary action: "Lihat" (deep-links directly to FranchiseDetail)
 * - Secondary action: "Ingatkan besok" (dismisses & snoozes 24 hours via WorkManager)
 */
object NotifilmNotificationHelper {

    const val CHANNEL_RELEASES = "notifilm_releases"
    const val CHANNEL_REMINDERS = "notifilm_reminders"
    const val CHANNEL_ANNOUNCEMENTS = "notifilm_announcements"

    private const val COLOR_LAVENDER_ACCENT = 0xFFBDB8FF.toInt()

    fun ensureChannelsCreated(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_RELEASES,
                "Rilis Baru",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Kabar saat season, episode, atau film lanjutan sudah rilis."
            },
            NotificationChannel(
                CHANNEL_REMINDERS,
                "Pengingat H-1 & Tunda",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Pengingat satu hari sebelum rilis dan pengingat tunda besok."
            },
            NotificationChannel(
                CHANNEL_ANNOUNCEMENTS,
                "Kabar Lanjutan Baru",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Pemberitahuan saat sekuel baru diumumkan atau tanggal rilis keluar."
            },
        )
        manager.createNotificationChannels(channels)
    }

    fun canPostNotifications(context: Context): Boolean {
        val managerEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!managerEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun channelIdFor(kind: NotificationChannelKind): String = when (kind) {
        NotificationChannelKind.RELEASES -> CHANNEL_RELEASES
        NotificationChannelKind.UPCOMING_REMINDERS -> CHANNEL_REMINDERS
        NotificationChannelKind.ANNOUNCEMENTS -> CHANNEL_ANNOUNCEMENTS
    }

    fun stableNotificationId(seed: String): Int = (seed.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)

    suspend fun showNotification(
        context: Context,
        notification: PlannedNotification,
    ): Boolean {
        if (!canPostNotifications(context)) return false
        ensureChannelsCreated(context)

        val channelId = channelIdFor(notification.channel)
        val notificationId = stableNotificationId(notification.eventKey)
        val posterBitmap = loadPosterBitmapSafe(context, notification.posterUrl)

        return showRawNotification(
            context = context,
            notificationId = notificationId,
            channelId = channelId,
            franchiseId = notification.franchiseId,
            title = notification.title,
            body = notification.body,
            posterUrl = notification.posterUrl,
            posterBitmap = posterBitmap,
        )
    }

    suspend fun showSnoozedNotification(
        context: Context,
        notificationId: Int,
        channelId: String,
        franchiseId: String,
        title: String,
        body: String,
        posterUrl: String?,
    ): Boolean {
        if (!canPostNotifications(context)) return false
        ensureChannelsCreated(context)
        val posterBitmap = loadPosterBitmapSafe(context, posterUrl)

        return showRawNotification(
            context = context,
            notificationId = notificationId,
            channelId = channelId,
            franchiseId = franchiseId,
            title = title,
            body = body,
            posterUrl = posterUrl,
            posterBitmap = posterBitmap,
        )
    }

    suspend fun showSampleTestNotification(context: Context): Boolean {
        val sample = PlannedNotification(
            eventKey = "sample_test_notification",
            franchiseId = "",
            title = "Notifikasi Notifilm aktif!",
            body = "Kamu akan langsung dikabari saat lanjutan film & anime rilis",
            posterUrl = null,
            channel = NotificationChannelKind.RELEASES,
        )
        return showNotification(context, sample)
    }

    private fun showRawNotification(
        context: Context,
        notificationId: Int,
        channelId: String,
        franchiseId: String,
        title: String,
        body: String,
        posterUrl: String?,
        posterBitmap: Bitmap?,
    ): Boolean {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (franchiseId.isNotBlank()) {
                data = "notifilm://franchise/$franchiseId".toUri()
                putExtra(MainActivity.EXTRA_FRANCHISE_ID, franchiseId)
            }
        }

        val viewPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_SNOOZE_TOMORROW
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(NotificationActionReceiver.EXTRA_CHANNEL_ID, channelId)
            putExtra(NotificationActionReceiver.EXTRA_FRANCHISE_ID, franchiseId)
            putExtra(NotificationActionReceiver.EXTRA_TITLE, title)
            putExtra(NotificationActionReceiver.EXTRA_BODY, body)
            putExtra(NotificationActionReceiver.EXTRA_POSTER_URL, posterUrl)
        }

        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            (notificationId xor 0x5A5A5A) and 0x7FFFFFFF,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(COLOR_LAVENDER_ACCENT)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(viewPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(
                if (channelId == CHANNEL_RELEASES) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                },
            )
            .addAction(0, context.getString(R.string.notif_action_view), viewPendingIntent)
            .addAction(0, context.getString(R.string.notif_action_snooze_tomorrow), snoozePendingIntent)

        if (posterBitmap != null) {
            builder.setLargeIcon(posterBitmap)
        }

        return try {
            if (!canPostNotifications(context)) return false
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private suspend fun loadPosterBitmapSafe(context: Context, posterUrl: String?): Bitmap? {
        if (posterUrl.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val request = ImageRequest.Builder(context)
                    .data(posterUrl)
                    .size(256, 256)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request)
                if (result is SuccessResult) {
                    result.image.toBitmap()
                } else {
                    null
                }
            }.getOrNull()
        }
    }
}
