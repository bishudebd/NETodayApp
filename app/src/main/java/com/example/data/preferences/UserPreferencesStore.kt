package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.DeviceRegistrationState
import com.example.domain.model.HomeLayoutStyle
import com.example.domain.model.NotificationTopic
import com.example.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.netodayPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "netoday_user_settings"
)

class UserPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.netodayPrefsDataStore

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val PREFERRED_CATEGORIES = stringSetPreferencesKey("preferred_categories")
        val NOTIFICATION_TOPICS = stringSetPreferencesKey("notification_topics")
        val DEVICE_ID = stringPreferencesKey("device_installation_id")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
        val FCM_TOKEN_UPDATED_AT = longPreferencesKey("fcm_token_updated_at")
        val PENDING_TOPIC_SYNC = booleanPreferencesKey("pending_topic_sync")
        val HAS_PROMPTED_NOTIFICATION_PERMISSION = booleanPreferencesKey("has_prompted_notification_permission")
        val HOME_LAYOUT_STYLE = stringPreferencesKey("home_layout_style")
    }

    val settingsFlow: Flow<UserSettings> = dataStore.data.map { prefs ->
        val rawTopics = prefs[Keys.NOTIFICATION_TOPICS]
        val normalizedTopics = if (rawTopics == null) {
            NotificationTopic.defaultTopicKeys
        } else {
            NotificationTopic.normalizeTopics(rawTopics)
        }
        UserSettings(
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            preferredCategories = prefs[Keys.PREFERRED_CATEGORIES]
                ?: setOf("tripura-govt-jobs", "central-govt-jobs"),
            notificationTopics = normalizedTopics,
            homeLayoutStyle = HomeLayoutStyle.fromKey(prefs[Keys.HOME_LAYOUT_STYLE])
        )
    }

    val deviceRegistrationFlow: Flow<DeviceRegistrationState> = dataStore.data.map { prefs ->
        DeviceRegistrationState(
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            fcmToken = prefs[Keys.FCM_TOKEN],
            lastRegisteredAtMillis = prefs[Keys.FCM_TOKEN_UPDATED_AT] ?: 0L,
            pendingTopicSync = prefs[Keys.PENDING_TOPIC_SYNC] ?: false
        )
    }

    val hasPromptedNotificationPermissionFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.HAS_PROMPTED_NOTIFICATION_PERMISSION] ?: false
    }

    suspend fun markNotificationPermissionPrompted() {
        dataStore.edit { prefs ->
            prefs[Keys.HAS_PROMPTED_NOTIFICATION_PERMISSION] = true
        }
    }

    /**
     * Returns a stable, alphanumeric per-install device ID (compatible with Firestore `isValidId`).
     */
    suspend fun getOrCreateDeviceId(): String {
        val existing = dataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val generated = "android_${UUID.randomUUID().toString().replace("-", "").take(24)}"
        dataStore.edit { prefs ->
            if (prefs[Keys.DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.DEVICE_ID] = generated
            }
        }
        return dataStore.data.first()[Keys.DEVICE_ID] ?: generated
    }

    suspend fun saveFcmToken(token: String, registeredAtMillis: Long = System.currentTimeMillis()) {
        val safeToken = token.trim().take(300)
        if (safeToken.isBlank()) return
        dataStore.edit { prefs ->
            prefs[Keys.FCM_TOKEN] = safeToken
            prefs[Keys.FCM_TOKEN_UPDATED_AT] = registeredAtMillis
        }
    }

    suspend fun setPendingTopicSync(pending: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_TOPIC_SYNC] = pending
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setHomeLayoutStyle(style: HomeLayoutStyle) {
        dataStore.edit { it[Keys.HOME_LAYOUT_STYLE] = style.key }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setPreferredCategories(categories: Set<String>) {
        dataStore.edit { it[Keys.PREFERRED_CATEGORIES] = categories.take(20).toSet() }
    }

    suspend fun setNotificationTopics(topics: Set<String>) {
        dataStore.edit { it[Keys.NOTIFICATION_TOPICS] = NotificationTopic.normalizeTopics(topics).take(20).toSet() }
    }

    suspend fun applySyncedSettings(settings: UserSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.DARK_MODE] = settings.darkMode
            prefs[Keys.NOTIFICATIONS_ENABLED] = settings.notificationsEnabled
            prefs[Keys.PREFERRED_CATEGORIES] = settings.preferredCategories.take(20).toSet()
            prefs[Keys.NOTIFICATION_TOPICS] = NotificationTopic.normalizeTopics(settings.notificationTopics).take(20).toSet()
        }
    }
}
