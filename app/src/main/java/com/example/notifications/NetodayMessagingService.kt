package com.example.notifications

import android.util.Log
import com.example.BuildConfig
import com.example.NetodayApp
import com.example.domain.model.NotificationTopic
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

class NetodayMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM registration token")
        val app = application as? NetodayApp ?: return
        serviceScope.launch {
            val prefs = app.container.preferencesStore
            val deviceId = prefs.getOrCreateDeviceId()

            // Automatically update WordPress backend & FCM topics (including netoday-all-updates) without login
            app.container.deviceRegistrationRepository.handleNewToken(
                newToken = token,
                appVersion = BuildConfig.VERSION_NAME
            )

            // Also sync refreshed device token to Firestore when user has optionally signed in
            val settings = runCatching { prefs.settingsFlow.first() }.getOrNull()
            if (Firebase.auth.currentUser != null && settings != null) {
                app.container.firestoreUserRepository.registerOrRefreshDeviceToken(
                    deviceId = deviceId,
                    fcmToken = token,
                    appVersion = BuildConfig.VERSION_NAME,
                    notificationsEnabled = settings.notificationsEnabled,
                    notificationTopics = settings.notificationTopics
                )
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val app = application as? NetodayApp

        val title = remoteMessage.notification?.title?.takeIf { it.isNotBlank() }
            ?: data["title"]?.takeIf { it.isNotBlank() }
            ?: NotificationHelper.DEFAULT_NOTIFICATION_TITLE
        val body = remoteMessage.notification?.body?.takeIf { it.isNotBlank() }
            ?: data["body"]?.takeIf { it.isNotBlank() }
            ?: "Tap to read the latest update on NEToday."

        val rawTopic = data["topic"]
            ?: remoteMessage.from?.takeIf { it.startsWith("/topics/") }?.removePrefix("/topics/")
        val categoryField = data["category"] ?: data["category_key"]
        val topicKey = rawTopic ?: categoryField
        val notificationType = data["notification_type"]?.trim()?.lowercase(Locale.ENGLISH)
        val timestampRaw = data["timestamp"]?.trim()
        val eventId = data["event_id"]?.trim()
        val imageUrl = remoteMessage.notification?.imageUrl?.toString()
            ?: data["image_url"]
            ?: data["image"]

        val parsedLink = DeepLinkParser.parseFromMap(data)
        val articleId = (parsedLink as? NetodayDeepLink.ArticleById)?.articleId
        val articleUrl = (parsedLink as? NetodayDeepLink.ArticleByUrl)?.url
            ?: DeepLinkParser.sanitizeTrustedNetodayUrl(data["article_url"] ?: data["url"] ?: data["link"])
        val categoryKey = (parsedLink as? NetodayDeepLink.CategoryByKey)?.categoryKey
            ?: categoryField?.trim()?.takeIf { it.isNotBlank() }

        val dedupKey = NotificationHelper.buildDeduplicationKey(
            eventId = eventId,
            postId = articleId,
            notificationType = notificationType,
            timestamp = timestampRaw,
            messageId = remoteMessage.messageId
        )

        val isDirectTokenMessage = remoteMessage.from?.startsWith("/topics/") != true
        val isTestMessage = notificationType == "test"

        // Execute deduplication, preference check, local Room storage, and notification posting
        // within a bounded synchronous block so Android never kills background delivery prematurely.
        var historyId: String? = dedupKey
        var shouldDisplay = true
        val resolvedArticleId: Long? = articleId

        if (app != null) {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(4_500L) {
                    // 1. Duplicate notification protection across topic overlap or FCM retries
                    if (!dedupKey.isNullOrBlank() && app.container.notificationHistoryRepository.hasNotification(dedupKey)) {
                        Log.d(TAG, "Ignoring duplicate push notification event: $dedupKey")
                        shouldDisplay = false
                        return@withTimeoutOrNull
                    }

                    // 2. Enforce local user notification preferences (test/direct pushes still respect master toggle)
                    val settings = runCatching { app.container.preferencesStore.settingsFlow.first() }.getOrNull()
                    if (settings != null) {
                        if (!settings.notificationsEnabled) {
                            Log.d(TAG, "Suppressing notification: user disabled master notifications")
                            shouldDisplay = false
                            return@withTimeoutOrNull
                        }
                        val effectiveTopics = settings.effectiveNotificationTopics()
                        val canonicalTopic = NotificationTopic.findByKey(rawTopic)
                        val categoryTopic = NotificationTopic.findByKey(categoryField)

                        val isBreakingAlert = notificationType == "breaking" ||
                            (canonicalTopic?.isGeneralDefault == true &&
                                (categoryTopic == null || categoryTopic.topicKey !in effectiveTopics))
                        if (!isDirectTokenMessage &&
                            !isTestMessage &&
                            isBreakingAlert &&
                            !settings.breakingNewsAlertsEnabled
                        ) {
                            Log.d(TAG, "Suppressing breaking/general notification: user disabled Breaking News Alerts")
                            shouldDisplay = false
                            return@withTimeoutOrNull
                        }

                        if (!isDirectTokenMessage &&
                            !isTestMessage &&
                            canonicalTopic != null &&
                            canonicalTopic.topicKey !in effectiveTopics &&
                            NotificationTopic.GENERAL_TOPIC_KEY !in effectiveTopics
                        ) {
                            Log.d(TAG, "Suppressing notification for unsubscribed topic: ${canonicalTopic.topicKey}")
                            shouldDisplay = false
                            return@withTimeoutOrNull
                        }
                    }

                    // 3. Persist incoming alert locally in Room Notification History (works without sign-in)
                    val receivedAtMillis = parseTimestampMillis(timestampRaw)
                        ?: remoteMessage.sentTime.takeIf { it > 0L }
                        ?: System.currentTimeMillis()

                    historyId = runCatching {
                        app.container.notificationHistoryRepository.recordNotification(
                            messageId = dedupKey ?: remoteMessage.messageId,
                            title = title,
                            body = body,
                            topicKey = categoryField ?: topicKey,
                            articleId = articleId,
                            articleUrl = articleUrl,
                            categoryKey = categoryKey,
                            imageUrl = imageUrl,
                            receivedAtMillis = receivedAtMillis,
                            markAsRead = false
                        )
                    }.getOrNull()
                }
            }
        }

        if (!shouldDisplay) return

        NotificationHelper.showArticleNotification(
            context = applicationContext,
            title = title,
            body = body,
            articleId = resolvedArticleId ?: articleId,
            articleUrl = articleUrl,
            categoryKey = categoryKey,
            topicKey = categoryField ?: topicKey,
            notificationType = notificationType,
            timestamp = timestampRaw,
            eventId = eventId,
            historyId = historyId
        )

        // 4. Proactive offline prefetch of the published WordPress post in the background
        if (app != null) {
            serviceScope.launch {
                if (resolvedArticleId != null && resolvedArticleId > 0L) {
                    runCatching {
                        app.container.articleRepository.getArticleDetail(
                            articleId = resolvedArticleId,
                            forceRefresh = true
                        )
                    }
                } else if (!articleUrl.isNullOrBlank()) {
                    val fetchedId = runCatching {
                        app.container.articleRepository.resolveArticleIdFromUrl(articleUrl)
                    }.getOrNull()
                    if (fetchedId != null && fetchedId > 0L && historyId != null) {
                        runCatching {
                            app.container.notificationHistoryRepository.recordNotification(
                                messageId = historyId,
                                title = title,
                                body = body,
                                topicKey = categoryField ?: topicKey,
                                articleId = fetchedId,
                                articleUrl = articleUrl,
                                categoryKey = categoryKey,
                                imageUrl = imageUrl,
                                markAsRead = false
                            )
                        }
                    }
                }
            }
        }
    }

    private fun parseTimestampMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val numeric = raw.toLongOrNull() ?: return null
        return if (numeric in 1_000_000_000L..9_999_999_999L) {
            numeric * 1000L
        } else if (numeric > 100_000_000_000L) {
            numeric
        } else {
            null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private companion object {
        const val TAG = "NetodayFCM"
    }
}
