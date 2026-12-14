package com.example.notifications

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles both:
 * 1. The daily [AlarmManager] trigger ([MorningNotificationScheduler.ACTION_TRIGGER_MORNING_NOTIFICATION])
 *    to deliver the 8:00 AM morning briefing immediately (even from Doze mode).
 * 2. System lifecycle events (boot, timezone/clock changes, app upgrade, exact-alarm permission changes)
 *    to keep the daily alarm accurately aligned with local time.
 */
class MorningScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isTriggerAction = action == MorningNotificationScheduler.ACTION_TRIGGER_MORNING_NOTIFICATION
        val isResyncAction = action in RESYNC_ACTIONS ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)

        if (!isTriggerAction && !isResyncAction) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (isTriggerAction) {
                    Log.d(TAG, "AlarmManager triggered daily morning notification")
                    MorningNotificationDeliverer.deliverIfEligible(appContext)
                } else {
                    Log.d(TAG, "Resyncing daily morning notification after $action")
                    MorningNotificationScheduler.syncFromPreferences(appContext)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed handling morning notification action $action: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "NetodayMorningReceiver"
        val RESYNC_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }
}
