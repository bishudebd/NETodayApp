package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.NotificationHistoryItem

@Entity(tableName = "notification_history")
data class NotificationHistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    val topicKey: String?,
    val articleId: Long?,
    val articleUrl: String?,
    val categoryKey: String?,
    val imageUrl: String?,
    val receivedAtMillis: Long,
    val isRead: Boolean
) {
    fun toDomain(): NotificationHistoryItem = NotificationHistoryItem(
        id = id,
        title = title,
        body = body,
        topicKey = topicKey,
        articleId = articleId,
        articleUrl = articleUrl,
        categoryKey = categoryKey,
        imageUrl = imageUrl,
        receivedAtMillis = receivedAtMillis,
        isRead = isRead
    )
}
