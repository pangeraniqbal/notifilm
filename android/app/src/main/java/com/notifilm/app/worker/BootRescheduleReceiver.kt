package com.notifilm.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.notifilm.app.NotifilmApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Ensures Notifilm periodic background release checks remain scheduled after device reboot
 * or app update.
 */
class BootRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as? NotifilmApplication
                val intervalHours = app?.container?.preferencesRepository?.current()?.syncIntervalHours ?: 6
                SyncScheduler.schedulePeriodicSync(
                    context = appContext,
                    intervalHours = intervalHours,
                    replaceExisting = false,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
