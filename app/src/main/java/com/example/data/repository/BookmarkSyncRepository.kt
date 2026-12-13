package com.example.data.repository

import android.util.Log
import com.example.BuildConfig
import com.example.data.local.CachedArticleDao
import com.example.data.local.CachedArticleEntity
import com.example.data.preferences.UserPreferencesStore
import com.example.domain.model.Article
import com.example.domain.model.DeviceRegistrationState
import com.example.domain.model.HomeLayoutStyle
import com.example.domain.model.SignedInUser
import com.example.domain.model.UserSettings
import com.example.firebase.FirestoreUserRepository
import com.example.firebase.NetodayAnalytics
import com.example.firebase.SyncedBookmarkDoc
import com.example.notifications.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class BookmarkSyncRepository(
    private val articleDao: CachedArticleDao,
    private val preferencesStore: UserPreferencesStore,
    private val firestoreRepo: FirestoreUserRepository,
    private val analytics: NetodayAnalytics,
    private val deviceRegistrationRepository: DeviceRegistrationRepository? = null
) {
    val bookmarkedArticles: Flow<List<Article>> = articleDao.observeBookmarkedArticles()
        .map { list -> list.map { it.toDomain() } }

    val bookmarkedIds: Flow<Set<Long>> = articleDao.observeBookmarkedIds()
        .map { list -> list.toSet() }

    val userSettings: Flow<UserSettings> = preferencesStore.settingsFlow

    val deviceRegistrationState: Flow<DeviceRegistrationState> = preferencesStore.deviceRegistrationFlow

    suspend fun toggleBookmark(article: Article): Boolean {
        val existing = articleDao.getArticleById(article.id)
        val newBookmarked = !(existing?.bookmarked ?: article.isBookmarked)
        val now = if (newBookmarked) System.currentTimeMillis() else 0L

        if (existing != null) {
            articleDao.updateBookmarkStatus(article.id, newBookmarked, now)
        } else {
            articleDao.upsertArticle(
                CachedArticleEntity.fromDomain(
                    article = article,
                    bookmarked = newBookmarked,
                    bookmarkedAt = now
                )
            )
        }

        analytics.logBookmarkToggled(article.id, newBookmarked)

        if (Firebase.auth.currentUser != null) {
            if (newBookmarked) {
                firestoreRepo.upsertBookmark(article.copy(isBookmarked = true))
            } else {
                firestoreRepo.removeBookmark(article.id)
            }
        }
        return newBookmarked
    }

    suspend fun removeBookmarkById(articleId: Long) {
        articleDao.updateBookmarkStatus(articleId, false, 0L)
        analytics.logBookmarkToggled(articleId, false)
        if (Firebase.auth.currentUser != null) {
            firestoreRepo.removeBookmark(articleId)
        }
    }

    /**
     * Registers or refreshes the device FCM token, subscribes to public alert topics
     * (including `netoday-all-updates`), and syncs the device with WordPress REST API.
     * Works automatically without requiring user login.
     */
    suspend fun registerDeviceTokenAndTopics(
        forceWordPressSync: Boolean = false,
        appVersion: String = BuildConfig.VERSION_NAME
    ): Boolean {
        val current = preferencesStore.settingsFlow.first()
        val deviceId = preferencesStore.getOrCreateDeviceId()

        val outcome = if (deviceRegistrationRepository != null) {
            deviceRegistrationRepository.registerCurrentDevice(
                forceWordPressSync = forceWordPressSync,
                appVersion = appVersion
            )
        } else {
            NotificationHelper.enableFcmAutoInit()
            val token = NotificationHelper.fetchCurrentFcmToken()
            if (!token.isNullOrBlank()) {
                preferencesStore.saveFcmToken(token)
            }
            val topicsSynced = NotificationHelper.syncTopicSubscriptions(
                notificationsEnabled = current.notificationsEnabled,
                selectedTopicKeys = current.effectiveNotificationTopics()
            )
            preferencesStore.setPendingTopicSync(!topicsSynced || token.isNullOrBlank())
            DeviceRegistrationOutcome(
                tokenAvailable = !token.isNullOrBlank(),
                topicsSynced = topicsSynced,
                wordPressSynced = false
            )
        }

        val latestToken = preferencesStore.deviceRegistrationFlow.first().fcmToken
        if (Firebase.auth.currentUser != null && !latestToken.isNullOrBlank()) {
            firestoreRepo.registerOrRefreshDeviceToken(
                deviceId = deviceId,
                fcmToken = latestToken,
                appVersion = appVersion,
                notificationsEnabled = current.notificationsEnabled,
                notificationTopics = current.notificationTopics
            )
        }
        return outcome.isFullySynced
    }

    suspend fun retryPendingSyncIfNeeded(appVersion: String = BuildConfig.VERSION_NAME) {
        if (deviceRegistrationRepository != null) {
            deviceRegistrationRepository.retryPendingSyncIfNeeded(appVersion)
        } else {
            val state = preferencesStore.deviceRegistrationFlow.first()
            if (state.pendingTopicSync || !state.isTokenRegistered) {
                registerDeviceTokenAndTopics(appVersion = appVersion)
            }
        }
    }

    suspend fun syncDeviceTopicSubscriptions() {
        registerDeviceTokenAndTopics(forceWordPressSync = true)
    }

    suspend fun setHomeLayoutStyle(style: HomeLayoutStyle) {
        preferencesStore.setHomeLayoutStyle(style)
    }

    suspend fun setMorningNotificationEnabled(enabled: Boolean) {
        preferencesStore.setMorningNotificationEnabled(enabled)
    }

    suspend fun setMorningNotificationTime(hour: Int, minute: Int) {
        preferencesStore.setMorningNotificationTime(hour, minute)
    }

    suspend fun setBreakingNewsAlertsEnabled(enabled: Boolean) {
        preferencesStore.setBreakingNewsAlertsEnabled(enabled)
        val updated = preferencesStore.settingsFlow.first()
        if (deviceRegistrationRepository != null) {
            deviceRegistrationRepository.registerCurrentDevice(forceWordPressSync = false)
        } else {
            val topicsSynced = NotificationHelper.syncTopicSubscriptions(
                notificationsEnabled = updated.notificationsEnabled,
                selectedTopicKeys = updated.effectiveNotificationTopics()
            )
            preferencesStore.setPendingTopicSync(!topicsSynced)
        }
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings): UserSettings {
        val current = preferencesStore.settingsFlow.first()
        val updated = transform(current)
        preferencesStore.applySyncedSettings(updated)

        if (deviceRegistrationRepository != null) {
            deviceRegistrationRepository.registerCurrentDevice(forceWordPressSync = false)
        } else {
            val topicsSynced = NotificationHelper.syncTopicSubscriptions(
                notificationsEnabled = updated.notificationsEnabled,
                selectedTopicKeys = updated.effectiveNotificationTopics()
            )
            preferencesStore.setPendingTopicSync(!topicsSynced)
        }

        if (Firebase.auth.currentUser != null) {
            firestoreRepo.updateUserSettings(updated)
            val reg = preferencesStore.deviceRegistrationFlow.first()
            val token = reg.fcmToken ?: NotificationHelper.fetchCurrentFcmToken()
            if (!token.isNullOrBlank()) {
                val deviceId = preferencesStore.getOrCreateDeviceId()
                firestoreRepo.registerOrRefreshDeviceToken(
                    deviceId = deviceId,
                    fcmToken = token,
                    appVersion = BuildConfig.VERSION_NAME,
                    notificationsEnabled = updated.notificationsEnabled,
                    notificationTopics = updated.notificationTopics
                )
            }
        }
        return updated
    }

    /**
     * Runs strictly after Google Sign-In resolves with a non-blank UID and BEFORE real-time
     * snapshot reconciliation starts:
     * 1. Fetches current FCM registration token and persists locally
     * 2. Ensures Firestore user profile + `/users/{uid}/devices/{deviceId}` record exist
     * 3. Uploads any local offline bookmarks to Firestore so nothing is lost on sign-in
     * 4. Synchronizes FCM topic subscriptions
     */
    suspend fun initializeCloudSession(user: SignedInUser): Result<Unit> {
        if (user.uid.isBlank() || Firebase.auth.currentUser?.uid != user.uid) {
            return Result.failure(IllegalStateException("User not authenticated."))
        }
        val localSettings = preferencesStore.settingsFlow.first()
        val deviceId = preferencesStore.getOrCreateDeviceId()
        val fcmToken = NotificationHelper.fetchCurrentFcmToken()
        if (!fcmToken.isNullOrBlank()) {
            preferencesStore.saveFcmToken(fcmToken)
        }

        val profileResult = firestoreRepo.ensureUserProfile(
            displayName = user.displayName,
            email = user.email,
            photoUrl = user.photoUrl,
            initialSettings = localSettings,
            fcmToken = fcmToken
        )
        if (profileResult.isFailure) return profileResult

        if (!fcmToken.isNullOrBlank()) {
            firestoreRepo.registerOrRefreshDeviceToken(
                deviceId = deviceId,
                fcmToken = fcmToken,
                appVersion = BuildConfig.VERSION_NAME,
                notificationsEnabled = localSettings.notificationsEnabled,
                notificationTopics = localSettings.notificationTopics
            )
        }

        val localBookmarks = articleDao.getBookmarkedArticlesSnapshot()
        for (entity in localBookmarks) {
            firestoreRepo.upsertBookmark(entity.toDomain())
        }

        val topicsSynced = NotificationHelper.syncTopicSubscriptions(
            notificationsEnabled = localSettings.notificationsEnabled,
            selectedTopicKeys = localSettings.effectiveNotificationTopics()
        )
        preferencesStore.setPendingTopicSync(!topicsSynced)
        return Result.success(Unit)
    }

    /**
     * Collects real-time cloud profile updates for the authenticated user and updates local preferences + FCM topics.
     */
    suspend fun collectCloudProfileSync(
        userId: String,
        onSynced: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (userId.isBlank() || Firebase.auth.currentUser?.uid != userId) return
        firestoreRepo.observeUserProfile(userId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val msg = (firestoreError ?: error).message ?: "Profile sync interrupted"
                Log.w(TAG, "Profile sync stream error: $msg")
                onError(msg)
            }
            .collect { doc ->
                if (doc != null) {
                    val synced = UserSettings(
                        darkMode = doc.darkMode,
                        notificationsEnabled = doc.notificationsEnabled,
                        preferredCategories = doc.preferredCategories.toSet(),
                        notificationTopics = doc.notificationTopics.toSet()
                    )
                    preferencesStore.applySyncedSettings(synced)
                    val localAfterSync = preferencesStore.settingsFlow.first()
                    val topicsSynced = NotificationHelper.syncTopicSubscriptions(
                        notificationsEnabled = localAfterSync.notificationsEnabled,
                        selectedTopicKeys = localAfterSync.effectiveNotificationTopics()
                    )
                    preferencesStore.setPendingTopicSync(!topicsSynced)
                    onSynced()
                }
            }
    }

    /**
     * Collects real-time cloud bookmarks for the authenticated user and reconciles both additions
     * and remote removals into Room offline storage.
     */
    suspend fun collectCloudBookmarksSync(
        userId: String,
        onSynced: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (userId.isBlank() || Firebase.auth.currentUser?.uid != userId) return
        firestoreRepo.observeBookmarks(userId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val msg = (firestoreError ?: error).message ?: "Bookmarks sync interrupted"
                Log.w(TAG, "Bookmarks sync stream error: $msg")
                onError(msg)
            }
            .collect { cloudDocs ->
                reconcileCloudBookmarksIntoRoom(cloudDocs)
                onSynced()
            }
    }

    private suspend fun reconcileCloudBookmarksIntoRoom(cloudDocs: List<SyncedBookmarkDoc>) {
        val cloudIds = mutableSetOf<Long>()
        for (doc in cloudDocs) {
            if (doc.articleId <= 0L) continue
            cloudIds.add(doc.articleId)
            val existing = articleDao.getArticleById(doc.articleId)
            val timestampMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
            if (existing == null) {
                articleDao.upsertArticle(
                    CachedArticleEntity(
                        id = doc.articleId,
                        title = doc.title,
                        excerpt = doc.excerpt,
                        contentHtml = "<p>${doc.excerpt}</p>",
                        link = doc.link,
                        featuredImageUrl = doc.featuredImageUrl,
                        publishedDate = doc.publishedDate,
                        modifiedDate = doc.publishedDate,
                        categoryIdsCsv = "",
                        categoryName = doc.categoryName,
                        categorySlug = doc.categorySlug,
                        authorName = "NEToday Desk",
                        bookmarked = true,
                        bookmarkedAt = timestampMillis,
                        cachedAt = System.currentTimeMillis()
                    )
                )
            } else if (!existing.bookmarked) {
                articleDao.updateBookmarkStatus(doc.articleId, true, timestampMillis)
            }
        }

        // Propagate cross-device bookmark removals into local Room cache
        val localBookmarked = articleDao.getBookmarkedArticlesSnapshot()
        for (local in localBookmarked) {
            if (local.id !in cloudIds) {
                articleDao.updateBookmarkStatus(local.id, false, 0L)
            }
        }
    }

    private companion object {
        const val TAG = "BookmarkSyncRepo"
    }
}
