package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.Article

@Entity(tableName = "cached_articles")
data class CachedArticleEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val excerpt: String,
    val contentHtml: String,
    val link: String,
    val featuredImageUrl: String?,
    val publishedDate: String,
    val modifiedDate: String,
    val categoryIdsCsv: String,
    val categoryName: String,
    val categorySlug: String,
    val authorName: String,
    val bookmarked: Boolean = false,
    val bookmarkedAt: Long = 0L,
    val cachedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Article = Article(
        id = id,
        title = title,
        excerpt = excerpt,
        contentHtml = contentHtml,
        link = link,
        featuredImageUrl = featuredImageUrl,
        publishedDate = publishedDate,
        modifiedDate = modifiedDate,
        categoryIds = categoryIdsCsv
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() },
        categoryName = categoryName,
        categorySlug = categorySlug,
        authorName = authorName,
        isBookmarked = bookmarked
    )

    companion object {
        fun fromDomain(
            article: Article,
            bookmarked: Boolean = article.isBookmarked,
            bookmarkedAt: Long = if (bookmarked) System.currentTimeMillis() else 0L
        ): CachedArticleEntity = CachedArticleEntity(
            id = article.id,
            title = article.title,
            excerpt = article.excerpt,
            contentHtml = article.contentHtml,
            link = article.link,
            featuredImageUrl = article.featuredImageUrl,
            publishedDate = article.publishedDate,
            modifiedDate = article.modifiedDate,
            categoryIdsCsv = article.categoryIds.joinToString(","),
            categoryName = article.categoryName,
            categorySlug = article.categorySlug,
            authorName = article.authorName,
            bookmarked = bookmarked,
            bookmarkedAt = bookmarkedAt,
            cachedAt = System.currentTimeMillis()
        )
    }
}
