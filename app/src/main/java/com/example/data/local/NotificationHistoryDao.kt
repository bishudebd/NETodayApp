package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationHistoryDao {

    @Query("SELECT * FROM notification_history ORDER BY receivedAtMillis DESC LIMIT :limit")
    fun observeHistory(limit: Int = 100): Flow<List<NotificationHistoryEntity>>

    @Query("SELECT COUNT(*) FROM notification_history WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Query("SELECT * FROM notification_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): NotificationHistoryEntity?

    @Query("SELECT * FROM notification_history WHERE articleId = :articleId ORDER BY receivedAtMillis DESC LIMIT 1")
    suspend fun getLatestByArticleId(articleId: Long): NotificationHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NotificationHistoryEntity)

    @Query("UPDATE notification_history SET isRead = 1 WHERE id = :id")
    suspend fun markAsRead(id: String)

    @Query("UPDATE notification_history SET isRead = 1 WHERE isRead = 0")
    suspend fun markAllAsRead()

    @Query("DELETE FROM notification_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM notification_history")
    suspend fun clearAll()

    @Query(
        """
        DELETE FROM notification_history
        WHERE id NOT IN (
            SELECT id FROM notification_history ORDER BY receivedAtMillis DESC LIMIT :keepLimit
        )
        """
    )
    suspend fun pruneToLimit(keepLimit: Int = 100)
}
