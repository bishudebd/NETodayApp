package com.example.data.repository

import android.util.Log
import com.example.BuildConfig
import com.example.domain.model.DeviceRegistrationState
import com.example.domain.model.NotificationTopic
import com.example.domain.model.UserSettings
import com.example.network.DeviceRegistrationApiService
import com.example.network.DeviceRegistrationRequest
import com.example.notifications.NotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface DeviceRegistrationStore {
    val settingsFlow: Flow<UserSettings>
    val deviceRegistrationFlow: Flow<DeviceRegistrationState>
    suspend fun getOrCreateDeviceId(): String
    suspend fun saveFcmToken(token: String, registeredAtMillis: Long = System.currentTimeMillis())
    suspend fun markWordPressDeviceSynced(
        token: String,
        fingerprint: String,
        syncedAtMillis: Long = System.currentTimeMillis()
    )
    suspend fun setPendingWordPressDeviceSync(pending: Boolean)
    suspend fun setPendingTopicSync(pending: Boolean)
}

data class DeviceRegistrationOutcome(
    val tokenAvailable: Boolean,
    val topicsSynced: Boolean,
    val wordPressSynced: Boolean
) {
    val isFullySynced: Boolean get() = tokenAvailable && topicsSynced && wordPressSynced
}

/**
 * Production coordinator for automatic Firebase Cloud Messaging (FCM) device registration.
 *
 * - Runs automatically without requiring user login.
 * - Uses ONLY real tokens returned by FirebaseMessaging.getInstance().token / onNewToken().
 * - Subscribes to the general public topic (`netoday-all-updates`) plus selected categories.
 * - Registers and refreshes the device token with WordPress (`POST /wp-json/netoday/v1/devices/register`).
 * - Prevents duplicate device registrations via a stable per-install deviceId, Mutex serialization,
 *   and sync-fingerprint deduplication.
 */
class DeviceRegistrationRepository(
    private val api: DeviceRegistrationApiService,
    private val store: DeviceRegistrationStore,
    private val enableFcmAutoInit: () -> Unit = { NotificationHelper.enableFcmAutoInit() },
    private val fetchTokenProvider: suspend () -> String? = { NotificationHelper.fetchCurrentFcmToken() },
    private val topicSyncProvider: suspend (Boolean, Set<String>) -> Boolean = { enabled, topics ->
        NotificationHelper.syncTopicSubscriptions(enabled, topics)
    },
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val syncMutex = Mutex()

    /**
     * Fetches the real FCM token via `FirebaseMessaging.getInstance().token`, syncs topic
     * subscriptions (including `netoday-all-updates`), and registers/updates the device in WordPress.
     */
    suspend fun registerCurrentDevice(
        forceWordPressSync: Boolean = false,
        appVersion: String = BuildConfig.VERSION_NAME
    ): DeviceRegistrationOutcome = syncMutex.withLock {
        enableFcmAutoInit()
        val deviceId = store.getOrCreateDeviceId()
        val settings = store.settingsFlow.first()
        val previousState = store.deviceRegistrationFlow.first()

        val token = fetchTokenProvider()?.trim()?.takeIf { it.isNotBlank() }
        val now = nowProvider()

        if (token != null) {
            store.saveFcmToken(token, registeredAtMillis = now)
        }

        val topicsSynced = topicSyncProvider(
            settings.notificationsEnabled,
            settings.effectiveNotificationTopics()
        )
        store.setPendingTopicSync(!topicsSynced || token == null)

        if (token == null) {
            store.setPendingWordPressDeviceSync(true)
            return@withLock DeviceRegistrationOutcome(
                tokenAvailable = false,
                topicsSynced = topicsSynced,
                wordPressSynced = false
            )
        }

        val wpSynced = syncTokenWithWordPressLocked(
            deviceId = deviceId,
            token = token,
            previousToken = previousState.wordPressSyncedToken
                ?.takeIf { it.isNotBlank() && it != token }
                ?: previousState.fcmToken?.takeIf { it.isNotBlank() && it != token },
            settings = settings,
            previousState = previousState,
            appVersion = appVersion,
            registeredAtMillis = now,
            force = forceWordPressSync
        )

        DeviceRegistrationOutcome(
            tokenAvailable = true,
            topicsSynced = topicsSynced,
            wordPressSynced = wpSynced
        )
    }

    /**
     * Handles real-time token rotation from `FirebaseMessagingService.onNewToken(newToken)`.
     * Sends the refreshed token along with the previous token so WordPress updates the existing
     * device row in place instead of creating a duplicate registration.
     */
    suspend fun handleNewToken(
        newToken: String,
        appVersion: String = BuildConfig.VERSION_NAME
    ): DeviceRegistrationOutcome = syncMutex.withLock {
        val cleanToken = newToken.trim()
        if (cleanToken.isBlank()) {
            return@withLock DeviceRegistrationOutcome(
                tokenAvailable = false,
                topicsSynced = false,
                wordPressSynced = false
            )
        }

        val deviceId = store.getOrCreateDeviceId()
        val settings = store.settingsFlow.first()
        val previousState = store.deviceRegistrationFlow.first()
        val previousToken = previousState.wordPressSyncedToken
            ?.takeIf { it.isNotBlank() && it != cleanToken }
            ?: previousState.fcmToken?.takeIf { it.isNotBlank() && it != cleanToken }

        val now = nowProvider()
        store.saveFcmToken(cleanToken, registeredAtMillis = now)

        val topicsSynced = topicSyncProvider(
            settings.notificationsEnabled,
            settings.effectiveNotificationTopics()
        )
        store.setPendingTopicSync(!topicsSynced)

        val wpSynced = syncTokenWithWordPressLocked(
            deviceId = deviceId,
            token = cleanToken,
            previousToken = previousToken,
            settings = settings,
            previousState = previousState,
            appVersion = appVersion,
            registeredAtMillis = now,
            force = true
        )

        DeviceRegistrationOutcome(
            tokenAvailable = true,
            topicsSynced = topicsSynced,
            wordPressSynced = wpSynced
        )
    }

    /**
     * Replays any pending offline topic or WordPress backend registration once connectivity returns.
     */
    suspend fun retryPendingSyncIfNeeded(appVersion: String = BuildConfig.VERSION_NAME): DeviceRegistrationOutcome {
        val state = store.deviceRegistrationFlow.first()
        val needsSync = state.pendingTopicSync ||
            state.pendingWordPressSync ||
            !state.isTokenRegistered ||
            !state.isWordPressSynced
        if (!needsSync) {
            return DeviceRegistrationOutcome(
                tokenAvailable = true,
                topicsSynced = true,
                wordPressSynced = true
            )
        }
        return registerCurrentDevice(forceWordPressSync = false, appVersion = appVersion)
    }

    private suspend fun syncTokenWithWordPressLocked(
        deviceId: String,
        token: String,
        previousToken: String?,
        settings: UserSettings,
        previousState: DeviceRegistrationState,
        appVersion: String,
        registeredAtMillis: Long,
        force: Boolean
    ): Boolean {
        val activeTopics = if (settings.notificationsEnabled) {
            NotificationTopic.normalizeTopics(settings.effectiveNotificationTopics()).sorted()
        } else {
            emptyList()
        }

        val fingerprint = buildSyncFingerprint(
            deviceId = deviceId,
            token = token,
            appVersion = appVersion,
            notificationsEnabled = settings.notificationsEnabled,
            topics = activeTopics
        )

        // Skip redundant network POST if exact same device + token + version + topics already synced
        val alreadySynced = !force &&
            !previousState.pendingWordPressSync &&
            previousState.wordPressSyncedToken == token &&
            previousState.wordPressSyncedFingerprint == fingerprint

        if (alreadySynced) {
            return true
        }

        val request = DeviceRegistrationRequest(
            deviceId = deviceId,
            fcmToken = token,
            previousToken = previousToken,
            platform = PLATFORM_ANDROID,
            appVersion = appVersion,
            registeredAtMillis = registeredAtMillis,
            notificationsEnabled = settings.notificationsEnabled,
            topics = activeTopics
        )

        return try {
            val response = api.registerDevice(request = request)
            val body = response.body()
            if (response.isSuccessful && body?.success == true) {
                store.markWordPressDeviceSynced(
                    token = token,
                    fingerprint = fingerprint,
                    syncedAtMillis = registeredAtMillis
                )
                logDebug("FCM device registered with WordPress (${body.action.ifBlank { "synced" }})")
                true
            } else {
                logWarn("WordPress device registration failed: HTTP ${response.code()}")
                store.setPendingWordPressDeviceSync(true)
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("WordPress device registration deferred (offline/network): ${e.message}")
            store.setPendingWordPressDeviceSync(true)
            false
        }
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(TAG, message) }
    }

    private fun logWarn(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    companion object {
        private const val TAG = "NetodayDeviceReg"
        const val PLATFORM_ANDROID = "android"

        fun buildSyncFingerprint(
            deviceId: String,
            token: String,
            appVersion: String,
            notificationsEnabled: Boolean,
            topics: List<String>
        ): String {
            return "$deviceId|$token|$appVersion|$notificationsEnabled|${topics.sorted().joinToString(",")}"
        }
    }
}
