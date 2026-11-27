package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedArticleDao {

    @Query("SELECT * FROM cached_articles ORDER BY publishedDate DESC LIMIT :limit")
    fun observeRecentArticles(limit: Int = 50): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles ORDER BY publishedDate DESC LIMIT :limit")
    suspend fun getRecentArticles(limit: Int = 50): List<CachedArticleEntity>

    @Query("SELECT * FROM cached_articles WHERE bookmarked = 1 ORDER BY bookmarkedAt DESC")
    fun observeBookmarkedArticles(): Flow<List<CachedArticleEntity>>

    @Query("SELECT id FROM cached_articles WHERE bookmarked = 1")
    fun observeBookmarkedIds(): Flow<List<Long>>

    @Query("SELECT * FROM cached_articles WHERE bookmarked = 1")
    suspend fun getBookmarkedArticlesSnapshot(): List<CachedArticleEntity>

    @Query("SELECT * FROM cached_articles WHERE id = :id LIMIT 1")
    suspend fun getArticleById(id: Long): CachedArticleEntity?

    @Query("SELECT * FROM cached_articles WHERE id = :id LIMIT 1")
    fun observeArticleById(id: Long): Flow<CachedArticleEntity?>

    @Query("SELECT * FROM cached_articles WHERE link = :exactUrl OR link LIKE '%' || :slugSegment || '%' ORDER BY cachedAt DESC LIMIT 1")
    suspend fun findArticleByLinkOrSlug(exactUrl: String, slugSegment: String): CachedArticleEntity?

    @Query("SELECT * FROM cached_articles WHERE title LIKE '%' || :query || '%' OR excerpt LIKE '%' || :query || '%' OR categoryName LIKE '%' || :query || '%' ORDER BY publishedDate DESC LIMIT 40")
    suspend fun searchCachedArticles(query: String): List<CachedArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticle(entity: CachedArticleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(entities: List<CachedArticleEntity>)

    @Query("UPDATE cached_articles SET bookmarked = :bookmarked, bookmarkedAt = :bookmarkedAt WHERE id = :id")
    suspend fun updateBookmarkStatus(id: Long, bookmarked: Boolean, bookmarkedAt: Long)

    @Query("DELETE FROM cached_articles WHERE bookmarked = 0 AND cachedAt < :olderThanMillis")
    suspend fun pruneOldCache(olderThanMillis: Long)
}
