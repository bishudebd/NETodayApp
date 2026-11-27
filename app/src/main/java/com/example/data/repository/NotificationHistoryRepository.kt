package com.example.data.repository

import com.example.data.local.NotificationHistoryDao
import com.example.data.local.NotificationHistoryEntity
import com.example.domain.model.NotificationHistoryItem
import com.example.notifications.DeepLinkParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class NotificationHistoryRepository(
    private val dao: NotificationHistoryDao
) {
    fun observeHistory(limit: Int = 100): Flow<List<NotificationHistoryItem>> =
        dao.observeHistory(limit).map { list -> list.map { it.toDomain() } }

    fun observeUnreadCount(): Flow<Int> = dao.observeUnreadCount()

    suspend fun findLatestByArticleId(articleId: Long): NotificationHistoryItem? =
        dao.getLatestByArticleId(articleId)?.toDomain()

    suspend fun hasNotification(id: String): Boolean {
        val safeId = id.trim().take(128)
        if (safeId.isBlank()) return false
        return dao.getById(safeId) != null
    }

    /**
     * Persists a received or tapped push notification locally in Room so users (guest or signed-in)
     * can review alert history and revisit links even while offline.
     * Deduplicates via [messageId] (falling back to a deterministic content key).
     */
    suspend fun recordNotification(
        messageId: String?,
        title: String,
        body: String,
        topicKey: String?,
        articleId: Long?,
        articleUrl: String?,
        categoryKey: String?,
        imageUrl: String? = null,
        receivedAtMillis: Long = System.currentTimeMillis(),
        markAsRead: Boolean = false
    ): String {
        val safeTitle = title.trim().ifBlank { "NEToday Job & Exam Alert" }.take(200)
        val safeBody = body.trim().ifBlank { "Tap to read the latest update on NEToday." }.take(500)
        val safeUrl = DeepLinkParser.sanitizeTrustedNetodayUrl(articleUrl)
        val stableId = messageId?.trim()?.takeIf { it.isNotBlank() }?.take(128)
            ?: buildFallbackId(articleId, safeUrl, safeTitle, receivedAtMillis)

        val existing = dao.getById(stableId)
        val entity = NotificationHistoryEntity(
            id = stableId,
            title = safeTitle,
            body = safeBody,
            topicKey = topicKey?.trim()?.takeIf { it.isNotBlank() }?.take(64),
            articleId = articleId?.takeIf { it > 0L } ?: existing?.articleId,
            articleUrl = safeUrl ?: existing?.articleUrl,
            categoryKey = categoryKey?.trim()?.takeIf { it.isNotBlank() }?.take(64) ?: existing?.categoryKey,
            imageUrl = imageUrl?.trim()?.takeIf { it.startsWith("https://") }?.take(500) ?: existing?.imageUrl,
            receivedAtMillis = existing?.receivedAtMillis ?: receivedAtMillis,
            isRead = (existing?.isRead == true) || markAsRead
        )
        dao.upsert(entity)
        dao.pruneToLimit(MAX_HISTORY_ITEMS)
        return stableId
    }

    suspend fun markAsRead(id: String) {
        if (id.isNotBlank()) {
            dao.markAsRead(id)
        }
    }

    suspend fun markAllAsRead() {
        dao.markAllAsRead()
    }

    suspend fun deleteNotification(id: String) {
        if (id.isNotBlank()) {
            dao.deleteById(id)
        }
    }

    suspend fun clearAllHistory() {
        dao.clearAll()
    }

    private fun buildFallbackId(
        articleId: Long?,
        articleUrl: String?,
        title: String,
        receivedAtMillis: Long
    ): String {
        val bucketMinute = receivedAtMillis / 60_000L
        val target = when {
            articleId != null && articleId > 0L -> "art_$articleId"
            !articleUrl.isNullOrBlank() -> "url_${articleUrl.hashCode().toUInt()}"
            else -> "msg_${title.hashCode().toUInt()}"
        }
        return "${target}_$bucketMinute"
    }

    private companion object {
        const val MAX_HISTORY_ITEMS = 100
    }
}
