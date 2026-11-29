package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.di.AppContainer
import com.example.firebase.GoogleAuthManager
import com.example.navigation.NetodayAppRoot
import com.example.notifications.DeepLinkParser
import com.example.notifications.NetodayDeepLink
import com.example.notifications.NotificationHelper
import com.example.presentation.SessionViewModel
import com.example.ui.components.NetodaySplashOverlay
import com.example.ui.theme.NetodayTheme
import com.example.utils.UrlValidator
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingDeepLinkArticleId by mutableStateOf<Long?>(null)
    private var pendingDeepLinkCategoryKey by mutableStateOf<String?>(null)
    private var launchedFromNotification by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as NetodayApp).container
        if (savedInstanceState == null) {
            handleIncomingIntent(intent, appContainer)
        }

        setContent {
            val sessionViewModel: SessionViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        SessionViewModel(
                            bookmarkSyncRepository = appContainer.bookmarkSyncRepository,
                            notificationHistoryRepository = appContainer.notificationHistoryRepository,
                            networkReconnectMonitor = appContainer.networkReconnectMonitor
                        )
                    }
                }
            )
            val userSettings by sessionViewModel.userSettings.collectAsStateWithLifecycle()
            val hasPromptedNotificationPerm by appContainer.preferencesStore
                .hasPromptedNotificationPermissionFlow
                .collectAsStateWithLifecycle(initialValue = true)

            // Skip splash delay when opening directly from a push notification tap
            var showSplash by rememberSaveable { mutableStateOf(!launchedFromNotification) }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                lifecycleScope.launch {
                    appContainer.preferencesStore.markNotificationPermissionPrompted()
                    if (granted) {
                        sessionViewModel.refreshDevicePushRegistration()
                    }
                }
            }

            // Prompt once on Android 13+ after splash finishes so users receive public job notifications without login
            LaunchedEffect(showSplash, hasPromptedNotificationPerm, userSettings.notificationsEnabled) {
                if (!showSplash &&
                    !hasPromptedNotificationPerm &&
                    userSettings.notificationsEnabled &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !NotificationHelper.hasNotificationPermission(this@MainActivity)
                ) {
                    appContainer.preferencesStore.markNotificationPermissionPrompted()
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            LaunchedEffect(userSettings.darkMode, showSplash) {
                if (userSettings.darkMode && !showSplash) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        ),
                        navigationBarStyle = SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    )
                }
            }

            // Silent startup Google Sign-In attempt (non-blocking; public content & public alerts always work without sign-in)
            LaunchedEffect(Unit) {
                GoogleAuthManager.attemptSilentAutoSignIn(this@MainActivity)
            }

            NetodayTheme(darkTheme = userSettings.darkMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NetodayAppRoot(
                        container = appContainer,
                        sessionViewModel = sessionViewModel,
                        pendingDeepLinkArticleId = pendingDeepLinkArticleId,
                        onDeepLinkConsumed = { pendingDeepLinkArticleId = null },
                        pendingDeepLinkCategoryKey = pendingDeepLinkCategoryKey,
                        onCategoryDeepLinkConsumed = { pendingDeepLinkCategoryKey = null }
                    )

                    NetodaySplashOverlay(
                        visible = showSplash,
                        durationMillis = 2000L,
                        onFinished = { showSplash = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val appContainer = (application as NetodayApp).container
        handleIncomingIntent(intent, appContainer)
    }

    private fun handleIncomingIntent(intent: Intent?, appContainer: AppContainer) {
        if (intent == null) return
        val deepLink = DeepLinkParser.parseFromIntent(intent)

        val isFromNotification = intent.getBooleanExtra(NotificationHelper.EXTRA_FROM_NOTIFICATION, false) ||
            intent.hasExtra("google.message_id") ||
            intent.hasExtra("event_id") ||
            intent.hasExtra("notification_type")

        if (isFromNotification) {
            launchedFromNotification = true
        }

        val topic = intent.getStringExtra(NotificationHelper.EXTRA_NOTIFICATION_TOPIC)
            ?: intent.getStringExtra("category")
            ?: intent.getStringExtra("topic")
            ?: intent.getStringExtra("from")?.removePrefix("/topics/")
        val existingHistoryId = intent.getStringExtra(NotificationHelper.EXTRA_NOTIFICATION_HISTORY_ID)
        val eventId = intent.getStringExtra(NotificationHelper.EXTRA_EVENT_ID)
            ?: intent.getStringExtra("event_id")
        val notificationType = intent.getStringExtra(NotificationHelper.EXTRA_NOTIFICATION_TYPE)
            ?: intent.getStringExtra("notification_type")
        val timestampRaw = intent.getStringExtra(NotificationHelper.EXTRA_NOTIFICATION_TIMESTAMP)
            ?: intent.getStringExtra("timestamp")
        val fcmMessageId = intent.getStringExtra("google.message_id")

        // Record background system-tray notifications into local Notification History & mark tapped alerts read
        if (isFromNotification) {
            lifecycleScope.launch {
                val articleId = (deepLink as? NetodayDeepLink.ArticleById)?.articleId
                val dedupId = existingHistoryId?.takeIf { it.isNotBlank() }
                    ?: NotificationHelper.buildDeduplicationKey(
                        eventId = eventId,
                        postId = articleId,
                        notificationType = notificationType,
                        timestamp = timestampRaw,
                        messageId = fcmMessageId
                    )

                if (!existingHistoryId.isNullOrBlank()) {
                    appContainer.notificationHistoryRepository.markAsRead(existingHistoryId)
                } else {
                    val title = intent.getStringExtra("title")
                        ?: intent.getStringExtra("gcm.notification.title")
                        ?: NotificationHelper.DEFAULT_NOTIFICATION_TITLE
                    val body = intent.getStringExtra("body")
                        ?: intent.getStringExtra("gcm.notification.body")
                        ?: "Opened from NEToday push alert."
                    val articleUrl = (deepLink as? NetodayDeepLink.ArticleByUrl)?.url
                        ?: DeepLinkParser.sanitizeTrustedNetodayUrl(
                            intent.getStringExtra(NotificationHelper.EXTRA_ARTICLE_URL)
                                ?: intent.getStringExtra("article_url")
                                ?: intent.getStringExtra("url")
                                ?: intent.getStringExtra("link")
                        )
                    val categoryKey = (deepLink as? NetodayDeepLink.CategoryByKey)?.categoryKey
                        ?: intent.getStringExtra("category")
                    appContainer.notificationHistoryRepository.recordNotification(
                        messageId = dedupId,
                        title = title,
                        body = body,
                        topicKey = topic,
                        articleId = articleId,
                        articleUrl = articleUrl,
                        categoryKey = categoryKey,
                        imageUrl = intent.getStringExtra("image_url") ?: intent.getStringExtra("image"),
                        markAsRead = true
                    )
                }
            }
        }

        if (deepLink is NetodayDeepLink.None) return

        when (deepLink) {
            is NetodayDeepLink.ArticleById -> {
                pendingDeepLinkArticleId = deepLink.articleId
                if (isFromNotification) {
                    appContainer.analytics.logNotificationDeepLink(
                        targetType = "article_id",
                        targetValue = deepLink.articleId.toString(),
                        topic = topic
                    )
                }
            }

            is NetodayDeepLink.CategoryByKey -> {
                pendingDeepLinkCategoryKey = deepLink.categoryKey
                if (isFromNotification) {
                    appContainer.analytics.logNotificationDeepLink(
                        targetType = "category",
                        targetValue = deepLink.categoryKey,
                        topic = topic
                    )
                }
            }

            is NetodayDeepLink.ArticleByUrl -> {
                if (isFromNotification) {
                    appContainer.analytics.logNotificationDeepLink(
                        targetType = "article_url",
                        targetValue = deepLink.url,
                        topic = topic
                    )
                }
                lifecycleScope.launch {
                    val resolvedId = appContainer.articleRepository.resolveArticleIdFromUrl(deepLink.url)
                    if (resolvedId != null && resolvedId > 0L) {
                        pendingDeepLinkArticleId = resolvedId
                    } else {
                        // Fallback for non-post trusted https://netoday.in/... pages: open original URL in external browser
                        UrlValidator.openInExternalBrowser(this@MainActivity, deepLink.url)
                    }
                }
            }

            NetodayDeepLink.None -> Unit
        }
    }
}
