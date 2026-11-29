package com.example.domain.model

data class NotificationHistoryItem(
    val id: String,
    val title: String,
    val body: String,
    val topicKey: String?,
    val articleId: Long?,
    val articleUrl: String?,
    val categoryKey: String?,
    val imageUrl: String?,
    val receivedAtMillis: Long,
    val isRead: Boolean
)

data class DeviceRegistrationState(
    val deviceId: String = "",
    val fcmToken: String? = null,
    val lastRegisteredAtMillis: Long = 0L,
    val pendingTopicSync: Boolean = false,
    val wordPressSyncedToken: String? = null,
    val wordPressSyncedAtMillis: Long = 0L,
    val wordPressSyncedFingerprint: String? = null,
    val pendingWordPressSync: Boolean = false
) {
    val isTokenRegistered: Boolean get() = !fcmToken.isNullOrBlank()
    val isWordPressSynced: Boolean
        get() = !fcmToken.isNullOrBlank() &&
            !wordPressSyncedToken.isNullOrBlank() &&
            fcmToken == wordPressSyncedToken &&
            !pendingWordPressSync
}
