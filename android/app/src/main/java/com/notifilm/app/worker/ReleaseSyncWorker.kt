package com.notifilm.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.notifilm.app.NotifilmApplication
import com.notifilm.app.domain.logic.NotificationPlanner
import kotlinx.coroutines.flow.first

/**
 * Periodic background WorkManager task that refreshes tracked franchises from multi-source APIs,
 * checks local H-1 & Hari-H calendar dates, and dispatches deduplicated Android notifications.
 */
class ReleaseSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NotifilmApplication ?: return Result.failure()
        val container = app.container
        val repository = container.repository

        return try {
            val prefs = container.preferencesRepository.current()
            val syncChanges = repository.syncAllFranchises(force = true)
            val allTracked = repository.observeTrackedFranchises().first()

            val fromSync = NotificationPlanner.planFromSyncChanges(syncChanges, prefs)
            val fromCalendar = NotificationPlanner.planCalendarReminders(allTracked, prefs)

            val combined = (fromSync + fromCalendar).distinctBy { it.eventKey }
            for (item in combined) {
                if (!repository.shouldDispatchNotification(item.eventKey)) continue
                val shown = NotifilmNotificationHelper.showNotification(applicationContext, item)
                if (shown) {
                    repository.markNotificationDispatched(item.eventKey, item.franchiseId)
                }
            }

            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}
