package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.repository.DeviceRegistrationStore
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

class UserPreferencesStore(context: Context) : DeviceRegistrationStore {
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
        val WP_SYNCED_FCM_TOKEN = stringPreferencesKey("wp_synced_fcm_token")
        val WP_SYNCED_AT = longPreferencesKey("wp_synced_at")
        val WP_SYNCED_FINGERPRINT = stringPreferencesKey("wp_synced_fingerprint")
        val PENDING_WP_DEVICE_SYNC = booleanPreferencesKey("pending_wp_device_sync")
        val HAS_PROMPTED_NOTIFICATION_PERMISSION = booleanPreferencesKey("has_prompted_notification_permission")
        val HOME_LAYOUT_STYLE = stringPreferencesKey("home_layout_style")
        val MORNING_NOTIFICATION_ENABLED = booleanPreferencesKey("morning_notification_enabled")
        val MORNING_NOTIFICATION_HOUR = intPreferencesKey("morning_notification_hour")
        val MORNING_NOTIFICATION_MINUTE = intPreferencesKey("morning_notification_minute")
        val BREAKING_NEWS_ALERTS_ENABLED = booleanPreferencesKey("breaking_news_alerts_enabled")
        val LAST_MORNING_SENT_DATE = stringPreferencesKey("last_morning_sent_date")
    }

    override val settingsFlow: Flow<UserSettings> = dataStore.data.map { prefs ->
        val rawTopics = prefs[Keys.NOTIFICATION_TOPICS]
        val normalizedTopics = if (rawTopics == null) {
            NotificationTopic.defaultTopicKeys
        } else {
            NotificationTopic.normalizeTopics(rawTopics)
        }
        UserSettings(
            darkMode = prefs[Keys.DARK_MODE] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: false,
            preferredCategories = prefs[Keys.PREFERRED_CATEGORIES]
                ?: setOf("tripura-govt-jobs", "central-govt-jobs"),
            notificationTopics = normalizedTopics,
            homeLayoutStyle = HomeLayoutStyle.fromKey(prefs[Keys.HOME_LAYOUT_STYLE]),
            morningNotificationEnabled = prefs[Keys.MORNING_NOTIFICATION_ENABLED] ?: true,
            morningNotificationHour = (prefs[Keys.MORNING_NOTIFICATION_HOUR] ?: 8).coerceIn(0, 23),
            morningNotificationMinute = (prefs[Keys.MORNING_NOTIFICATION_MINUTE] ?: 0).coerceIn(0, 59),
            breakingNewsAlertsEnabled = prefs[Keys.BREAKING_NEWS_ALERTS_ENABLED] ?: true,
            lastMorningSentDate = prefs[Keys.LAST_MORNING_SENT_DATE]?.takeIf { it.isNotBlank() }
        )
    }

    override val deviceRegistrationFlow: Flow<DeviceRegistrationState> = dataStore.data.map { prefs ->
        DeviceRegistrationState(
            deviceId = prefs[Keys.DEVICE_ID].orEmpty(),
            fcmToken = prefs[Keys.FCM_TOKEN],
            lastRegisteredAtMillis = prefs[Keys.FCM_TOKEN_UPDATED_AT] ?: 0L,
            pendingTopicSync = prefs[Keys.PENDING_TOPIC_SYNC] ?: false,
            wordPressSyncedToken = prefs[Keys.WP_SYNCED_FCM_TOKEN],
            wordPressSyncedAtMillis = prefs[Keys.WP_SYNCED_AT] ?: 0L,
            wordPressSyncedFingerprint = prefs[Keys.WP_SYNCED_FINGERPRINT],
            pendingWordPressSync = prefs[Keys.PENDING_WP_DEVICE_SYNC] ?: false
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
     * Returns a stable, alphanumeric per-install device ID (compatible with WordPress & Firestore).
     */
    override suspend fun getOrCreateDeviceId(): String {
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

    override suspend fun saveFcmToken(token: String, registeredAtMillis: Long) {
        val safeToken = token.trim().take(300)
        if (safeToken.isBlank()) return
        dataStore.edit { prefs ->
            prefs[Keys.FCM_TOKEN] = safeToken
            prefs[Keys.FCM_TOKEN_UPDATED_AT] = registeredAtMillis
        }
    }

    override suspend fun markWordPressDeviceSynced(
        token: String,
        fingerprint: String,
        syncedAtMillis: Long
    ) {
        val safeToken = token.trim().take(300)
        if (safeToken.isBlank()) return
        dataStore.edit { prefs ->
            prefs[Keys.WP_SYNCED_FCM_TOKEN] = safeToken
            prefs[Keys.WP_SYNCED_FINGERPRINT] = fingerprint
            prefs[Keys.WP_SYNCED_AT] = syncedAtMillis
            prefs[Keys.PENDING_WP_DEVICE_SYNC] = false
        }
    }

    override suspend fun setPendingWordPressDeviceSync(pending: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_WP_DEVICE_SYNC] = pending
        }
    }

    override suspend fun setPendingTopicSync(pending: Boolean) {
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

    suspend fun setMorningNotificationEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MORNING_NOTIFICATION_ENABLED] = enabled }
    }

    suspend fun setMorningNotificationTime(hour: Int, minute: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.MORNING_NOTIFICATION_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.MORNING_NOTIFICATION_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setBreakingNewsAlertsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BREAKING_NEWS_ALERTS_ENABLED] = enabled }
    }

    suspend fun getLastMorningSentDate(): String? {
        return dataStore.data.first()[Keys.LAST_MORNING_SENT_DATE]?.takeIf { it.isNotBlank() }
    }

    suspend fun markMorningSentForDate(localDateKey: String) {
        val clean = localDateKey.trim().take(16)
        if (clean.isBlank()) return
        dataStore.edit { it[Keys.LAST_MORNING_SENT_DATE] = clean }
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
