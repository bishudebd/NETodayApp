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
    val pendingTopicSync: Boolean = false
) {
    val isTokenRegistered: Boolean get() = !fcmToken.isNullOrBlank()
}
