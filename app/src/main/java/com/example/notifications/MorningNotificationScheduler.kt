package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.preferences.UserPreferencesStore
import kotlinx.coroutines.flow.first
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Dual-engine scheduler for NEToday's daily morning notification:
 * 1. Primary: [AlarmManager] (`setExactAndAllowWhileIdle` when permitted, with automatic
 *    Doze-safe `setAndAllowWhileIdle` fallback) so the 8:00 AM briefing fires reliably on time
 *    even when the phone has been idle overnight.
 * 2. Safety Net: Chained unique [WorkManager] [OneTimeWorkRequest] slightly after the alarm time
 *    so aggressive OEM battery optimizers can never silently drop the daily briefing.
 *
 * Both triggers route through [MorningNotificationDeliverer], which enforces strict once-per-day
 * local date deduplication and cancels immediately if the user disables morning notifications.
 */
object MorningNotificationScheduler {
    private const val TAG = "NetodayMorningSched"
    const val UNIQUE_WORK_NAME = "netoday_daily_morning_notification"
    const val WORK_TAG = "netoday_morning_briefing"
    const val ACTION_TRIGGER_MORNING_NOTIFICATION = "com.example.action.TRIGGER_MORNING_NOTIFICATION"

    private const val ALARM_REQUEST_CODE = 808001
    private const val WORKMANAGER_FALLBACK_OFFSET_MS = 5L * 60_000L

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    fun scheduleOrCancel(
        context: Context,
        enabled: Boolean,
        hour: Int,
        minute: Int,
        lastSentDateKey: String?,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val workManager = runCatching { WorkManager.getInstance(appContext) }
            .onFailure { err -> Log.w(TAG, "WorkManager unavailable: ${err.message}") }
            .getOrNull()

        if (!enabled) {
            cancelAlarm(appContext, alarmManager)
            workManager?.cancelUniqueWork(UNIQUE_WORK_NAME)
            Log.d(TAG, "Cancelled daily morning notification alarm and WorkManager schedule")
            return
        }

        val delayMillis = MorningScheduleCalculator.computeDelayUntilNextTriggerMillis(
            nowMillis = nowMillis,
            targetHour = hour,
            targetMinute = minute,
            lastSentDateKey = lastSentDateKey,
            timeZone = timeZone
        )
        val triggerAtMillis = nowMillis + delayMillis

        // 1. Primary: AlarmManager (Doze-safe, exact whenever allowed)
        val scheduledExact = scheduleAlarm(
            context = appContext,
            alarmManager = alarmManager,
            triggerAtMillis = triggerAtMillis
        )

        // 2. Secondary safety net: WorkManager (offset slightly when exact alarm is active so AlarmManager wins first)
        val workDelayMillis = if (scheduledExact) {
            delayMillis + WORKMANAGER_FALLBACK_OFFSET_MS
        } else {
            delayMillis
        }
        if (workManager != null) {
            val request = OneTimeWorkRequestBuilder<DailyMorningNotificationWorker>()
                .setInitialDelay(workDelayMillis, TimeUnit.MILLISECONDS)
                .addTag(WORK_TAG)
                .build()

            workManager.enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        Log.d(
            TAG,
            "Scheduled daily morning notification for ${MorningScheduleCalculator.formatTime12Hour(hour, minute)} " +
                "(exact=$scheduledExact, delay=${delayMillis / 60_000L}m, tz=${timeZone.id})"
        )
    }

    /**
     * Reads persisted user preferences and aligns AlarmManager + WorkManager with the local timezone.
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

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MorningScheduleReceiver::class.java).apply {
            action = ACTION_TRIGGER_MORNING_NOTIFICATION
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelAlarm(context: Context, alarmManager: AlarmManager?) {
        val manager = alarmManager ?: return
        val existingIntent = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            Intent(context, MorningScheduleReceiver::class.java).apply {
                action = ACTION_TRIGGER_MORNING_NOTIFICATION
            },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existingIntent != null) {
            manager.cancel(existingIntent)
            existingIntent.cancel()
        }
    }

    private fun scheduleAlarm(
        context: Context,
        alarmManager: AlarmManager?,
        triggerAtMillis: Long
    ): Boolean {
        val manager = alarmManager ?: return false
        val pendingIntent = buildAlarmPendingIntent(context)
        manager.cancel(pendingIntent)

        val exactAllowed = canScheduleExactAlarms(context)
        return if (exactAllowed) {
            try {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                true
            } catch (sec: SecurityException) {
                Log.w(TAG, "Exact alarm denied at runtime; falling back to Doze-safe alarm: ${sec.message}")
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                false
            }
        } else {
            manager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
            false
        }
    }
}
