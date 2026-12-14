package com.example.notifications

import android.content.Context
import android.util.Log
import com.example.NetodayApp
import com.example.R
import com.example.data.preferences.UserPreferencesStore
import com.example.domain.model.NotificationTopic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Single atomic delivery engine shared by both AlarmManager ([MorningScheduleReceiver])
 * and the WorkManager safety-net ([DailyMorningNotificationWorker]).
 *
 * Guarantees:
 * - Never sends when the user disabled Daily Morning Notifications
 * - Never sends without OS notification permission
 * - Never sends early (before the user's preferred local time)
 * - Never sends duplicates on the same local calendar day (Mutex + persisted date key)
 * - Always chains tomorrow's scheduled alarm + WorkManager backup immediately afterward
 */
object MorningNotificationDeliverer {
    private const val TAG = "NetodayMorningDeliver"
    private val deliveryMutex = Mutex()

    suspend fun deliverIfEligible(context: Context): Boolean = deliveryMutex.withLock {
        val appContext = context.applicationContext
        val prefs = UserPreferencesStore(appContext)
        val settings = prefs.settingsFlow.first()

        if (!settings.morningNotificationEnabled) {
            MorningNotificationScheduler.scheduleOrCancel(
                context = appContext,
                enabled = false,
                hour = settings.morningNotificationHour,
                minute = settings.morningNotificationMinute,
                lastSentDateKey = null
            )
            return@withLock false
        }

        val nowMillis = System.currentTimeMillis()
        val todayKey = MorningScheduleCalculator.formatLocalDateKey(nowMillis)
        val lastSentDate = prefs.getLastMorningSentDate()
        val hasPermission = NotificationHelper.hasNotificationPermission(appContext)
        val reachedTargetTime = MorningScheduleCalculator.isWithinOrPastScheduledTimeToday(
            nowMillis = nowMillis,
            targetHour = settings.morningNotificationHour,
            targetMinute = settings.morningNotificationMinute
        )

        var delivered = false
        var effectiveLastSentDate = lastSentDate

        if (reachedTargetTime &&
            MorningScheduleCalculator.shouldSendMorningNotificationNow(
                morningEnabled = settings.morningNotificationEnabled,
                hasPermission = hasPermission,
                lastSentDateKey = lastSentDate,
                todayDateKey = todayKey
            )
        ) {
            // Persist today's date BEFORE posting so retries, WorkManager backup, or clock races never duplicate
            prefs.markMorningSentForDate(todayKey)
            effectiveLastSentDate = todayKey

            NotificationHelper.showMorningBriefingNotification(appContext)
            delivered = true

            val app = appContext as? NetodayApp
            if (app != null) {
                runCatching {
                    app.container.notificationHistoryRepository.recordNotification(
                        messageId = "morning_$todayKey",
                        title = appContext.getString(R.string.morning_notification_title),
                        body = appContext.getString(R.string.morning_notification_message),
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
                "Skipped morning delivery (reachedTarget=$reachedTargetTime, permission=$hasPermission, " +
                    "lastSent=$lastSentDate, today=$todayKey)"
            )
        }

        // Always re-arm the next eligible morning schedule (tomorrow if sent today, or today's target if early)
        MorningNotificationScheduler.scheduleOrCancel(
            context = appContext,
            enabled = true,
            hour = settings.morningNotificationHour,
            minute = settings.morningNotificationMinute,
            lastSentDateKey = effectiveLastSentDate,
            nowMillis = System.currentTimeMillis()
        )

        delivered
    }
}
