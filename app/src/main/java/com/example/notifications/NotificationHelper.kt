package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.MainActivity
import com.example.R
import com.example.domain.model.NotificationTopic
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Locale

object NotificationHelper {
    private const val TAG = "NetodayNotifications"

    const val DEFAULT_NOTIFICATION_TITLE = "NEToday – Latest Job Update"

    const val EXTRA_ARTICLE_ID = "extra_article_id"
    const val EXTRA_ARTICLE_URL = "extra_article_url"
    const val EXTRA_CATEGORY_KEY = "extra_category_key"
    const val EXTRA_FROM_NOTIFICATION = "extra_from_notification"
    const val EXTRA_NOTIFICATION_TOPIC = "extra_notification_topic"
    const val EXTRA_NOTIFICATION_HISTORY_ID = "extra_notification_history_id"
    const val EXTRA_NOTIFICATION_TYPE = "extra_notification_type"
    const val EXTRA_NOTIFICATION_TIMESTAMP = "extra_notification_timestamp"
    const val EXTRA_EVENT_ID = "extra_event_id"
    const val EXTRA_OPEN_HOME = "extra_open_home"
    const val EXTRA_FROM_MORNING_NOTIFICATION = "extra_from_morning_notification"

    const val CHANNEL_JOBS = "netoday_job_alerts"
    const val CHANNEL_EXAMS = "netoday_exam_alerts"
    const val CHANNEL_ANNOUNCEMENTS = "netoday_announcements"
    const val CHANNEL_MORNING = "netoday_morning_briefing"

    private const val MORNING_NOTIFICATION_ID = 808001

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val jobsChannel = NotificationChannel(
                CHANNEL_JOBS,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                enableVibration(true)
                enableLights(true)
            }

            val examsChannel = NotificationChannel(
                CHANNEL_EXAMS,
                "Admit Cards, Results & Answer Keys",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Hall ticket downloads, exam schedules, answer keys & merit lists."
                enableVibration(true)
                enableLights(true)
            }

            val announcementsChannel = NotificationChannel(
                CHANNEL_ANNOUNCEMENTS,
                "Scholarships & Education Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Scholarships, Tripura & Northeast education notices and breaking updates."
                enableVibration(true)
            }

            val morningChannel = NotificationChannel(
                CHANNEL_MORNING,
                context.getString(R.string.morning_notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.morning_notification_channel_desc)
                enableVibration(true)
                enableLights(true)
            }

            manager.createNotificationChannels(
                listOf(jobsChannel, examsChannel, announcementsChannel, morningChannel)
            )
        }
    }

    fun resolveChannelId(topicOrCategory: String?): String {
        val key = topicOrCategory?.trim()?.lowercase(Locale.ENGLISH).orEmpty()
        return when {
            "admit" in key || "result" in key || "answer" in key || "exam" in key -> CHANNEL_EXAMS
            "scholarship" in key || "education" in key || "announcement" in key -> CHANNEL_ANNOUNCEMENTS
            else -> CHANNEL_JOBS
        }
    }

    /**
     * Produces a deterministic duplicate-protection key from WordPress event metadata or FCM message ID.
     * Ensures a device subscribed to both `netoday-all-updates` and a category topic never renders duplicates.
     */
    fun buildDeduplicationKey(
        eventId: String?,
        postId: Long?,
        notificationType: String?,
        timestamp: String?,
        messageId: String?
    ): String? {
        val cleanEventId = eventId?.trim()?.takeIf { it.isNotBlank() }?.take(120)
        if (cleanEventId != null) {
            return "evt_$cleanEventId"
        }
        if (postId != null && postId > 0L && !notificationType.isNullOrBlank()) {
            val cleanType = notificationType.trim().lowercase(Locale.ENGLISH).take(24)
            val cleanTs = timestamp?.trim()?.take(32).orEmpty()
            return if (cleanTs.isNotBlank()) {
                "post_${postId}_${cleanType}_$cleanTs".take(128)
            } else {
                "post_${postId}_$cleanType".take(128)
            }
        }
        return messageId?.trim()?.takeIf { it.isNotBlank() }?.take(128)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!runtimeGranted) return false
        return runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }
            .getOrDefault(true)
    }

    fun openSystemNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun enableFcmAutoInit() {
        runCatching {
            FirebaseMessaging.getInstance().isAutoInitEnabled = true
        }.onFailure { err ->
            Log.w(TAG, "FCM auto-init check skipped: ${err.message}")
        }
    }

    fun showArticleNotification(
        context: Context,
        title: String,
        body: String,
        articleId: Long?,
        articleUrl: String?,
        categoryKey: String? = null,
        topicKey: String? = null,
        notificationType: String? = null,
        timestamp: String? = null,
        eventId: String? = null,
        historyId: String? = null
    ) {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) {
            Log.w(TAG, "Skipping notification display: POST_NOTIFICATIONS permission not granted")
            return
        }

        val safeUrl = DeepLinkParser.sanitizeTrustedNetodayUrl(articleUrl)
        val safeTitle = title.trim().ifBlank { DEFAULT_NOTIFICATION_TITLE }.take(120)
        val safeBody = body.trim().ifBlank { "Tap to read the latest update on NEToday." }.take(300)

        // Preserve original trusted https://netoday.in/... article URL as the primary Intent data URI
        val uniqueDataUri = when {
            safeUrl != null -> safeUrl.toUri()
            articleId != null && articleId > 0L -> "https://netoday.in/?p=$articleId".toUri()
            !categoryKey.isNullOrBlank() -> "https://netoday.in/category/$categoryKey/".toUri()
            else -> "https://netoday.in/".toUri()
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = uniqueDataUri
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_NOTIFICATION, true)
            if (articleId != null && articleId > 0L) {
                putExtra(EXTRA_ARTICLE_ID, articleId)
            }
            if (safeUrl != null) {
                putExtra(EXTRA_ARTICLE_URL, safeUrl)
            }
            if (!categoryKey.isNullOrBlank()) {
                putExtra(EXTRA_CATEGORY_KEY, categoryKey)
            }
            if (!topicKey.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_TOPIC, topicKey)
            }
            if (!notificationType.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_TYPE, notificationType)
            }
            if (!timestamp.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_TIMESTAMP, timestamp)
            }
            if (!eventId.isNullOrBlank()) {
                putExtra(EXTRA_EVENT_ID, eventId)
            }
            if (!historyId.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_HISTORY_ID, historyId)
            }
        }

        val notificationId = when {
            articleId != null && articleId > 0L -> (articleId and 0x7FFFFFFFL).toInt()
            !eventId.isNullOrBlank() -> eventId.hashCode() and 0x7FFFFFFF
            safeUrl != null -> safeUrl.hashCode() and 0x7FFFFFFF
            else -> (System.currentTimeMillis() and 0x7FFFFFFFL).toInt()
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = resolveChannelId(categoryKey ?: topicKey)
        val brandColor = ContextCompat.getColor(context, R.color.netoday_notification_accent)
        val largeBrandIcon = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground_logo)
        }.getOrNull()

        val subTextLabel = buildSubText(categoryKey = categoryKey ?: topicKey, notificationType = notificationType)

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_netoday)
            .setColor(brandColor)
            .setContentTitle(safeTitle)
            .setContentText(safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (largeBrandIcon != null) {
            builder.setLargeIcon(largeBrandIcon)
        }
        if (!subTextLabel.isNullOrBlank()) {
            builder.setSubText(subTextLabel)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to show notification due to missing permission", e)
        }
    }

    /**
     * Displays the daily morning briefing notification with the NEToday icon and a PendingIntent
     * that opens the NEToday homepage directly.
     */
    fun showMorningBriefingNotification(context: Context) {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) {
            Log.w(TAG, "Skipping morning notification display: POST_NOTIFICATIONS permission not granted")
            return
        }

        val title = context.getString(R.string.morning_notification_title)
        val message = context.getString(R.string.morning_notification_message)

        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_NOTIFICATION, true)
            putExtra(EXTRA_FROM_MORNING_NOTIFICATION, true)
            putExtra(EXTRA_OPEN_HOME, true)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            MORNING_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val brandColor = ContextCompat.getColor(context, R.color.netoday_notification_accent)
        val largeBrandIcon = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground_logo)
        }.getOrNull()

        val builder = NotificationCompat.Builder(context, CHANNEL_MORNING)
            .setSmallIcon(R.drawable.ic_stat_netoday)
            .setColor(brandColor)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (largeBrandIcon != null) {
            builder.setLargeIcon(largeBrandIcon)
        }

        try {
            NotificationManagerCompat.from(context).notify(MORNING_NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to show morning notification due to missing permission", e)
        }
    }

    private fun buildSubText(categoryKey: String?, notificationType: String?): String? {
        val topicTitle = NotificationTopic.findByKey(categoryKey)
            ?.takeIf { !it.isGeneralDefault }
            ?.title
        val typeTag = when (notificationType?.trim()?.lowercase(Locale.ENGLISH)) {
            "post_update" -> "Updated"
            "test" -> "Test Alert"
            else -> null
        }
        return listOfNotNull(topicTitle, typeTag).joinToString(" • ").takeIf { it.isNotBlank() }
    }

    /**
     * Generates/retrieves the real FCM registration token using FirebaseMessaging.getInstance().token.
     * Never returns a sample, demo, hardcoded, or fallback token.
     */
    @Suppress("DEPRECATION")
    suspend fun fetchCurrentFcmToken(): String? {
        return try {
            FirebaseMessaging.getInstance().token.await()?.trim()?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to fetch FCM token: ${e.message}")
            null
        }
    }

    /**
     * Synchronizes FCM topic subscriptions for ALL devices (no sign-in required for public alerts),
     * including the canonical general public topic (`netoday-all-updates`) and selected categories.
     * Also unsubscribes legacy `netoday_all` to prevent duplicate alerts after upgrade.
     */
    suspend fun syncTopicSubscriptions(
        notificationsEnabled: Boolean,
        selectedTopicKeys: Set<String>
    ): Boolean {
        val messaging = try {
            FirebaseMessaging.getInstance()
        } catch (e: Exception) {
            Log.w(TAG, "FCM not initialized yet: ${e.message}")
            return false
        }

        val normalizedSelected = NotificationTopic.normalizeTopics(selectedTopicKeys)
        var allSucceeded = true

        try {
            messaging.unsubscribeFromTopic(NotificationTopic.LEGACY_GENERAL_TOPIC_KEY).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-fatal legacy cleanup
        }

        for (topic in NotificationTopic.entries) {
            val shouldSubscribe = notificationsEnabled && topic.topicKey in normalizedSelected
            try {
                if (shouldSubscribe) {
                    messaging.subscribeToTopic(topic.topicKey).await()
                } else {
                    messaging.unsubscribeFromTopic(topic.topicKey).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                allSucceeded = false
                Log.w(TAG, "Topic sync deferred for ${topic.topicKey}: ${e.message}")
            }
        }
        return allSucceeded
    }
}
