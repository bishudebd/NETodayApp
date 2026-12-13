package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.preferences.UserPreferencesStore
import kotlinx.coroutines.flow.first
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Coordinates WorkManager scheduling for NEToday's daily morning notification.
 *
 * Uses a chained unique [OneTimeWorkRequest] (`ExistingWorkPolicy.REPLACE`) so:
 * - No restricted `SCHEDULE_EXACT_ALARM` permission is needed (Google Play policy compliant).
 * - Changing preferred time, timezone, or device clock seamlessly replaces the pending schedule.
 * - Disabling morning notifications immediately cancels all pending work.
 */
object MorningNotificationScheduler {
    private const val TAG = "NetodayMorningSched"
    const val UNIQUE_WORK_NAME = "netoday_daily_morning_notification"
    const val WORK_TAG = "netoday_morning_briefing"

    fun scheduleOrCancel(
        context: Context,
        enabled: Boolean,
        hour: Int,
        minute: Int,
        lastSentDateKey: String?,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        val workManager = runCatching { WorkManager.getInstance(context.applicationContext) }
            .onFailure { err -> Log.w(TAG, "WorkManager unavailable: ${err.message}") }
            .getOrNull() ?: return

        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            Log.d(TAG, "Cancelled daily morning notification schedule")
            return
        }

        val delayMillis = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = nowMillis,
            targetHour = hour,
            targetMinute = minute,
            lastSentDateKey = lastSentDateKey,
            timeZone = timeZone
        )

        val request = OneTimeWorkRequestBuilder<DailyMorningNotificationWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.d(
            TAG,
            "Scheduled daily morning notification for ${MorningScheduleCalculator.formatTime12Hour(hour, minute)} " +
                "(delay=${delayMillis / 60_000L}m, tz=${timeZone.id})"
        )
    }

    /**
     * Reads persisted user preferences and aligns WorkManager with the current local timezone.
     * Safe to invoke on app startup, reboot, or timezone/time changes — never fires immediately.
     */
    suspend fun syncFromPreferences(context: Context) {
        val appContext = context.applicationContext
        val prefs = UserPreferencesStore(appContext)
        val settings = prefs.settingsFlow.first()
        val lastSentDate = prefs.getLastMorningSentDate()
        scheduleOrCancel(
            context = appContext,
            enabled = settings.morningNotificationEnabled,
            hour = settings.morningNotificationHour,
            minute = settings.morningNotificationMinute,
            lastSentDateKey = lastSentDate
        )
    }
}
