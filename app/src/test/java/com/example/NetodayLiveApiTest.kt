package com.example

import com.example.data.local.CachedArticleDao
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CachedCategoryDao
import com.example.data.local.CachedCategoryEntity
import com.example.data.local.RecentSearchDao
import com.example.data.local.RecentSearchEntity
import com.example.data.repository.ArticleRepository
import com.example.domain.model.ArticleSortOrder
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.RegionFilter
import com.example.domain.parser.HtmlArticleParser
import com.example.network.NetworkClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end integration tests exercising the live https://netoday.in/wp-json/wp/v2/ API
 * through Retrofit + kotlinx.serialization + ArticleRepository.
 */
class NetodayLiveApiTest {

    private fun createLiveRepository(): ArticleRepository {
        val api = NetworkClient.createWordPressApi(cacheDir = null)
        return ArticleRepository(
            api = api,
            articleDao = InMemoryArticleDao(),
            categoryDao = InMemoryCategoryDao(),
            recentSearchDao = InMemorySearchDao()
        )
    }

    @Test
    fun liveWordPressApiFetchesPostsCategoriesMediaAndArticleDetails() = runTest {
        val repo = createLiveRepository()

        // 1. Dynamic categories & tags resolution against real netoday.in
        val resolvedCatalog = repo.getResolvedCategories(forceRefresh = true)
        val liveWpCats = repo.getLiveWordPressCategories(forceRefresh = false)
        assertTrue("Expected live WP categories from netoday.in", liveWpCats.size >= 8)

        val tripuraDesk = resolvedCatalog.first { it.key == "tripura-govt-jobs" }
        val centralDesk = resolvedCatalog.first { it.key == "central-govt-jobs" }
        val admitDesk = resolvedCatalog.first { it.key == "admit-cards" }
        val resultsDesk = resolvedCatalog.first { it.key == "exam-results" }
        val scholarshipDesk = resolvedCatalog.first { it.key == "scholarships" }
        val bankingDesk = resolvedCatalog.first { it.key == "banking-jobs" }
        val sscDesk = resolvedCatalog.first { it.key == "ssc" }
        val railwayDesk = resolvedCatalog.first { it.key == "railway" }

        assertTrue("Tripura Jobs should resolve live WP tag IDs", tripuraDesk.resolvedWpTagIds.isNotEmpty())
        assertTrue("Central Govt should resolve live WP category IDs", centralDesk.resolvedWpCategoryIds.isNotEmpty())
        assertNotNull("Admit Cards should resolve live WP category ID", admitDesk.resolvedWpId)
        assertNotNull("Exam Results should resolve live WP category ID", resultsDesk.resolvedWpId)
        assertNotNull("Scholarships should resolve live WP category ID", scholarshipDesk.resolvedWpId)
        assertTrue("Banking should resolve live WP tag IDs", bankingDesk.resolvedWpTagIds.isNotEmpty())
        assertTrue("SSC should resolve live WP tag IDs", sscDesk.resolvedWpTagIds.isNotEmpty())
        assertTrue("Railway should resolve live WP tag IDs", railwayDesk.resolvedWpTagIds.isNotEmpty())

        // 2. Fetch published posts (page 1 & page 2 pagination) + verify embedded featured images & URLs
        val page1 = repo.fetchLatestPosts(page = 1, perPage = 5, forceRefresh = true).getOrThrow()
        assertEquals(5, page1.articles.size)
        assertTrue("Expected multiple pages on netoday.in", page1.totalPages > 1)
        assertTrue(page1.hasMore)
        assertFalse(page1.isFromCache)

        val firstPost = page1.articles.first()
        assertTrue(firstPost.id > 0L)
        assertTrue(firstPost.title.isNotBlank())
        assertTrue(firstPost.excerpt.isNotBlank())
        assertTrue(firstPost.contentHtml.isNotBlank())
        assertTrue(
            "Preserved WordPress URL must point to netoday.in",
            firstPost.link.startsWith("https://netoday.in/")
        )
        assertTrue(
            "Expected embedded featured image on at least one of top 5 posts",
            page1.articles.any { it.featuredImageUrl?.startsWith("https://") == true }
        )

        val page2 = repo.fetchLatestPosts(page = 2, perPage = 5).getOrThrow()
        assertEquals(5, page2.articles.size)
        assertTrue(
            "Page 2 must return distinct articles from Page 1",
            page2.articles.map { it.id }.intersect(page1.articles.map { it.id }.toSet()).isEmpty()
        )

        // 3. Past-end page number must gracefully return empty list (HTTP 400 rest_post_invalid_page_number)
        val pastEnd = repo.fetchLatestPosts(page = 9999, perPage = 5).getOrThrow()
        assertTrue(pastEnd.articles.isEmpty())
        assertFalse(pastEnd.hasMore)

        // 4. Full article detail & HTML parsing + slug URL resolution
        val detail = repo.getArticleDetail(firstPost.id, forceRefresh = true).getOrThrow()
        assertEquals(firstPost.id, detail.id)
        assertEquals(firstPost.link, detail.link)
        val parsed = HtmlArticleParser.parseJobArticle(detail.contentHtml)
        assertTrue("Parsed content blocks should not be empty", parsed.contentBlocks.isNotEmpty())
        parsed.applyOnlineUrl?.let { url ->
            assertTrue("Apply Online URL must be external to netoday.in: $url", com.example.utils.UrlValidator.isExternalToNetoday(url))
            assertFalse("Apply Online URL must not be a social link: $url", com.example.utils.UrlValidator.isSocialOrCommunityUrl(url))
        }
        parsed.officialNotificationUrl?.let { url ->
            assertTrue("Notification URL must be safe HTTP(S): $url", com.example.utils.UrlValidator.isSafeExternalUrl(url))
        }

        // Verify multiple real live posts parse cleanly without exceptions or broken link spans
        page1.articles.forEach { post ->
            val postSections = HtmlArticleParser.parseJobArticle(post.contentHtml)
            assertTrue("Live post ${post.id} should produce content blocks", postSections.contentBlocks.isNotEmpty())
            postSections.contentBlocks.forEach { block ->
                if (block is com.example.domain.model.ArticleContentBlock.Paragraph) {
                    block.links.forEach { link ->
                        assertTrue(link.start in 0..block.text.length && link.end in link.start..block.text.length)
                        assertTrue(com.example.utils.UrlValidator.isSafeExternalUrl(link.url))
                    }
                }
            }
        }

        val resolvedIdFromUrl = repo.resolveArticleIdFromUrl(firstPost.link)
        assertEquals(firstPost.id, resolvedIdFromUrl)

        // 5. Related articles exclude current post
        val related = repo.fetchRelatedArticles(detail)
        assertTrue(related.isNotEmpty())
        assertTrue(related.none { it.id == detail.id })
    }

    @Test
    fun liveWordPressApiSupportsRegionalFilteringCategoriesAndSearch() = runTest {
        val repo = createLiveRepository()

        // 1. Regional filtering: All India, Tripura, Northeast
        val tripuraFeed = repo.fetchLatestPosts(
            page = 1,
            perPage = 5,
            regionFilter = RegionFilter.TRIPURA,
            forceRefresh = true
        ).getOrThrow()
        assertTrue("Tripura regional feed must return real posts", tripuraFeed.articles.isNotEmpty())

        val northeastFeed = repo.fetchLatestPosts(
            page = 1,
            perPage = 5,
            regionFilter = RegionFilter.NORTHEAST,
            forceRefresh = true
        ).getOrThrow()
        assertTrue("Northeast regional feed must return real posts", northeastFeed.articles.isNotEmpty())

        // 2. Category fetching (category-backed Admit Cards + tag-backed Tripura Jobs & Banking)
        val admitCards = repo.fetchCategoryPosts(
            category = NetodayCatalog.findByKey("admit-cards")!!,
            page = 1,
            perPage = 5,
            sortOrder = ArticleSortOrder.LATEST
        ).getOrThrow()
        assertTrue("Admit Cards section must return live posts", admitCards.articles.isNotEmpty())

        val banking = repo.fetchCategoryPosts(
            category = NetodayCatalog.findByKey("banking-jobs")!!,
            page = 1,
            perPage = 5
        ).getOrThrow()
        assertTrue("Banking Jobs section must return live posts", banking.articles.isNotEmpty())

        // 3. Live search & empty search results handling
        val searchTripura = repo.searchPosts(query = "Tripura", page = 1, perPage = 5, forceRefresh = true).getOrThrow()
        assertTrue("Search for 'Tripura' should return live matches", searchTripura.articles.isNotEmpty())

        val searchNoMatch = repo.searchPosts(query = "zzzznonexistentnetoday99999", page = 1, perPage = 5).getOrThrow()
        assertTrue("Unmatched search should cleanly return empty list", searchNoMatch.articles.isEmpty())

        // 4. Automatic new-post delta detection
        val delta = repo.checkForNewPosts(knownTopIds = setOf(1L)).getOrThrow()
        assertTrue("checkForNewPosts must detect unseen top posts", delta.newArticles.isNotEmpty())
    }

    private class InMemoryArticleDao : CachedArticleDao {
        private val store = MutableStateFlow<Map<Long, CachedArticleEntity>>(emptyMap())
        override fun observeRecentArticles(limit: Int): Flow<List<CachedArticleEntity>> =
            store.map { it.values.sortedByDescending { e -> e.publishedDate }.take(limit) }
        override suspend fun getRecentArticles(limit: Int): List<CachedArticleEntity> =
            store.value.values.sortedByDescending { it.publishedDate }.take(limit)
        override fun observeBookmarkedArticles(): Flow<List<CachedArticleEntity>> =
            store.map { it.values.filter { e -> e.bookmarked } }
        override fun observeBookmarkedIds(): Flow<List<Long>> =
            store.map { it.values.filter { e -> e.bookmarked }.map { e -> e.id } }
        override suspend fun getBookmarkedArticlesSnapshot(): List<CachedArticleEntity> =
            store.value.values.filter { it.bookmarked }
        override suspend fun getArticleById(id: Long): CachedArticleEntity? = store.value[id]
        override suspend fun findArticleByLinkOrSlug(exactUrl: String, slugSegment: String): CachedArticleEntity? =
            store.value.values.firstOrNull { entity ->
                entity.link == exactUrl ||
                    entity.link == "$exactUrl/" ||
                    entity.link.contains("/$slugSegment", ignoreCase = true)
            }
        override fun observeArticleById(id: Long): Flow<CachedArticleEntity?> = store.map { it[id] }
        override suspend fun searchCachedArticles(query: String): List<CachedArticleEntity> =
            store.value.values.filter { it.title.contains(query, ignoreCase = true) }
        override suspend fun upsertArticle(entity: CachedArticleEntity) {
            store.value = store.value + (entity.id to entity)
        }
        override suspend fun upsertArticles(entities: List<CachedArticleEntity>) {
            store.value = store.value + entities.associateBy { it.id }
        }
        override suspend fun updateBookmarkStatus(id: Long, bookmarked: Boolean, bookmarkedAt: Long) {
            val existing = store.value[id] ?: return
            store.value = store.value + (id to existing.copy(bookmarked = bookmarked, bookmarkedAt = bookmarkedAt))
        }
        override suspend fun pruneOldCache(olderThanMillis: Long) = Unit
    }

    private class InMemoryCategoryDao : CachedCategoryDao {
        private val store = MutableStateFlow<List<CachedCategoryEntity>>(emptyList())
        override fun observeCategories(): Flow<List<CachedCategoryEntity>> = store
        override suspend fun getCategoriesSnapshot(): List<CachedCategoryEntity> = store.value
        override suspend fun upsertCategories(entities: List<CachedCategoryEntity>) {
            store.value = entities
        }
        override suspend fun clearAll() {
            store.value = emptyList()
        }
    }

    private class InMemorySearchDao : RecentSearchDao {
        private val store = MutableStateFlow<List<RecentSearchEntity>>(emptyList())
        override fun observeRecentSearches(): Flow<List<RecentSearchEntity>> = store
        override suspend fun upsertSearch(entry: RecentSearchEntity) {
            store.value = listOf(entry) + store.value.filterNot { it.query == entry.query }
        }
        override suspend fun deleteSearch(query: String) {
            store.value = store.value.filterNot { it.query == query }
        }
        override suspend fun clearAll() {
            store.value = emptyList()
        }
    }
}
