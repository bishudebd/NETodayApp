package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.NetodayApp
import com.example.R
import com.example.data.preferences.UserPreferencesStore
import com.example.domain.model.NotificationTopic
import kotlinx.coroutines.flow.first

/**
 * Delivers NEToday's daily morning notification at the user's preferred local time (default 8:00 AM),
 * strictly enforcing:
 * - User preference enabled check (never notifies when disabled)
 * - Android 13+ runtime notification permission check
 * - Once-per-day local date deduplication (never sends duplicates on the same day)
 * - Automatic rescheduling for the next calendar day
 */
class DailyMorningNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = UserPreferencesStore(applicationContext)
        val settings = prefs.settingsFlow.first()

        if (!settings.morningNotificationEnabled) {
            MorningNotificationScheduler.scheduleOrCancel(
                context = applicationContext,
                enabled = false,
                hour = settings.morningNotificationHour,
                minute = settings.morningNotificationMinute,
                lastSentDateKey = null
            )
            return Result.success()
        }

        val nowMillis = System.currentTimeMillis()
        val todayKey = MorningScheduleCalculator.formatLocalDateKey(nowMillis)
        val lastSentDate = prefs.getLastMorningSentDate()
        val hasPermission = NotificationHelper.hasNotificationPermission(applicationContext)

        var effectiveLastSentDate = lastSentDate
        if (MorningScheduleCalculator.shouldSendMorningNotificationNow(
                morningEnabled = settings.morningNotificationEnabled,
                hasPermission = hasPermission,
                lastSentDateKey = lastSentDate,
                todayDateKey = todayKey
            )
        ) {
            // Persist today's date BEFORE posting so retries or timezone races can never duplicate
            prefs.markMorningSentForDate(todayKey)
            effectiveLastSentDate = todayKey

            NotificationHelper.showMorningBriefingNotification(applicationContext)

            // Record in local notification history so users can review past morning briefings too
            val app = applicationContext as? NetodayApp
            if (app != null) {
                runCatching {
                    app.container.notificationHistoryRepository.recordNotification(
                        messageId = "morning_$todayKey",
                        title = applicationContext.getString(R.string.morning_notification_title),
                        body = applicationContext.getString(R.string.morning_notification_message),
                        topicKey = NotificationTopic.GENERAL_TOPIC_KEY,
                        articleId = null,
                        articleUrl = null,
                        categoryKey = null,
                        imageUrl = null,
                        receivedAtMillis = nowMillis,
                        markAsRead = false
                    )
                }.onFailure { err ->
                    Log.w(TAG, "Unable to record morning notification history: ${err.message}")
                }
            }
        } else {
            Log.d(
                TAG,
                "Skipped morning notification (permission=$hasPermission, lastSent=$lastSentDate, today=$todayKey)"
            )
        }

        // Chain tomorrow's morning notification at the user's preferred local time
        MorningNotificationScheduler.scheduleOrCancel(
            context = applicationContext,
            enabled = true,
            hour = settings.morningNotificationHour,
            minute = settings.morningNotificationMinute,
            lastSentDateKey = effectiveLastSentDate,
            nowMillis = System.currentTimeMillis()
        )

        return Result.success()
    }

    private companion object {
        const val TAG = "NetodayMorningWorker"
    }
}
