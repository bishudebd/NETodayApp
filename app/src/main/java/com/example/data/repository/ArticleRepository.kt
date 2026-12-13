package com.example.data.repository

import android.util.Log
import com.example.data.local.CachedArticleDao
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CachedCategoryDao
import com.example.data.local.CachedCategoryEntity
import com.example.data.local.RecentSearchDao
import com.example.data.local.RecentSearchEntity
import com.example.domain.model.Article
import com.example.domain.model.ArticleSortOrder
import com.example.domain.model.CategoryItem
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.RegionFilter
import com.example.domain.parser.HtmlArticleParser
import com.example.network.WordPressApiService
import com.example.network.WordPressErrorMapper
import com.example.network.WpCategoryDto
import com.example.network.WpPostDto
import com.example.network.WpTagDto
import com.example.notifications.DeepLinkParser
import com.example.utils.UrlValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class PagedArticles(
    val articles: List<Article>,
    val currentPage: Int,
    val totalPages: Int,
    val totalItems: Int = articles.size,
    val isFromCache: Boolean = false
) {
    val hasMore: Boolean get() = !isFromCache && currentPage < totalPages
}

data class NewPostsCheckResult(
    val newArticles: List<Article>,
    val latestPage: PagedArticles
)

class ArticleRepository(
    private val api: WordPressApiService,
    private val articleDao: CachedArticleDao,
    private val categoryDao: CachedCategoryDao,
    private val recentSearchDao: RecentSearchDao
) {
    private val taxonomyMutex = Mutex()
    private var cachedWpCategories: List<WpCategoryDto> = emptyList()
    private var wpCategoriesById: Map<Int, WpCategoryDto> = emptyMap()
    private var cachedWpTags: List<WpTagDto> = emptyList()
    private var wpTagsBySlug: Map<String, WpTagDto> = emptyMap()
    private var resolvedCatalog: List<CategoryItem> = NetodayCatalog.allCategories
    private var lastTaxonomySyncMillis: Long = 0L

    private data class HotCachedPage(
        val paged: PagedArticles,
        val storedAtMillis: Long
    )

    // Concurrency-safe in-memory media URL cache for posts whose _embed omits wp:featuredmedia
    private val resolvedMediaUrlCache = ConcurrentHashMap<Long, String>()

    // Instant in-memory hot cache for category pages so Jobs/Updates tab switches render in 0ms
    private val hotCategoryPageCache = ConcurrentHashMap<String, HotCachedPage>()

    fun observeBookmarkedIds(): Flow<Set<Long>> =
        articleDao.observeBookmarkedIds().map { it.toSet() }

    fun observeBookmarkedArticles(): Flow<List<Article>> =
        articleDao.observeBookmarkedArticles().map { list -> list.map { it.toDomain() } }

    fun observeRecentSearches(): Flow<List<String>> =
        recentSearchDao.observeRecentSearches().map { list -> list.map { it.query } }

    fun getInstantResolvedCategories(): List<CategoryItem> = resolvedCatalog

    /**
     * Synchronous 0ms memory lookup for a category page so UI renders immediately on tab/chip switch.
     */
    fun getInstantCategorySnapshot(
        categoryKey: String,
        sortOrder: ArticleSortOrder = ArticleSortOrder.LATEST,
        regionFilter: RegionFilter = RegionFilter.ALL_INDIA
    ): PagedArticles? {
        val effectiveRegion = normalizeEffectiveRegion(categoryKey, regionFilter)
        val key = categoryCacheKey(categoryKey, sortOrder, effectiveRegion, page = 1)
        return hotCategoryPageCache[key]?.paged
    }

    /**
     * Fast local cache lookup (memory first, then Room SQLite on IO dispatcher) for instant screen open.
     */
    suspend fun getCachedCategorySnapshot(
        category: CategoryItem,
        sortOrder: ArticleSortOrder = ArticleSortOrder.LATEST,
        regionFilter: RegionFilter = RegionFilter.ALL_INDIA
    ): PagedArticles? = withContext(Dispatchers.IO) {
        val effectiveRegion = normalizeEffectiveRegion(category.key, regionFilter)
        val memKey = categoryCacheKey(category.key, sortOrder, effectiveRegion, page = 1)
        hotCategoryPageCache[memKey]?.paged?.let { return@withContext it }

        val matchedCategory = resolvedCatalog.firstOrNull { it.key == category.key } ?: category
        val cached = fallbackToCachedCategory(
            category = matchedCategory,
            page = 1,
            sortOrder = sortOrder,
            regionFilter = effectiveRegion,
            reason = ""
        ).getOrNull()
        cached
    }

    suspend fun getCachedFeedSnapshot(limit: Int = 25): List<Article> = withContext(Dispatchers.IO) {
        articleDao.getRecentArticles(limit).map { it.toDomain() }
    }

    suspend fun getCachedArticleById(articleId: Long): Article? = withContext(Dispatchers.IO) {
        articleDao.getArticleById(articleId)?.toDomain()
    }

    suspend fun saveRecentSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.length >= 2) {
            recentSearchDao.upsertSearch(RecentSearchEntity(query = cleaned))
        }
    }

    suspend fun removeRecentSearch(query: String) {
        recentSearchDao.deleteSearch(query)
    }

    suspend fun clearRecentSearches() {
        recentSearchDao.clearAll()
    }

    /**
     * Dynamically fetches WordPress categories (/wp/v2/categories) and tags (/wp/v2/tags)
     * from NEToday.in, caches categories in Room, and resolves every app section to live IDs.
     */
    suspend fun getResolvedCategories(forceRefresh: Boolean = false): List<CategoryItem> = withContext(Dispatchers.IO) {
        taxonomyMutex.withLock {
            // Hydrate categories from Room on first access so mapping works immediately even offline
            if (cachedWpCategories.isEmpty()) {
                val localDtos = categoryDao.getCategoriesSnapshot().map { it.toDto() }
                if (localDtos.isNotEmpty()) {
                    applyWpTaxonomy(localDtos, cachedWpTags)
                }
            }

            val elapsedSinceSync = System.currentTimeMillis() - lastTaxonomySyncMillis
            val isStale = elapsedSinceSync > TAXONOMY_CACHE_TTL_MS
            val allowForcedRefresh = forceRefresh && elapsedSinceSync > MIN_TAXONOMY_REFRESH_GAP_MS
            val needsNetworkFetch = cachedWpCategories.isEmpty() ||
                (cachedWpTags.isEmpty() && lastTaxonomySyncMillis == 0L) ||
                allowForcedRefresh ||
                isStale

            if (needsNetworkFetch) {
                val cacheHeader = if (forceRefresh) WordPressApiService.CACHE_CONTROL_NO_CACHE else null
                var remoteCategories = cachedWpCategories
                var remoteTags = cachedWpTags

                // Fetch categories and tags in parallel instead of sequentially
                coroutineScope {
                    val catsDeferred = async {
                        try {
                            val fetchedCats = mutableListOf<WpCategoryDto>()
                            var page = 1
                            var totalPages = 1
                            while (page <= totalPages && page <= MAX_TAXONOMY_PAGES) {
                                val response = api.getCategories(
                                    page = page,
                                    perPage = 100,
                                    hideEmpty = false,
                                    cacheControl = cacheHeader
                                )
                                if (!response.isSuccessful) break
                                val body = response.body().orEmpty()
                                fetchedCats.addAll(body)
                                totalPages = response.headers()["X-WP-TotalPages"]?.toIntOrNull() ?: 1
                                if (body.isEmpty()) break
                                page++
                            }
                            fetchedCats
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            safeLogWarn("Failed fetching WP categories: ${e.message}")
                            emptyList()
                        }
                    }

                    val tagsDeferred = async {
                        try {
                            val fetchedTags = mutableListOf<WpTagDto>()
                            var page = 1
                            var totalPages = 1
                            while (page <= totalPages && page <= MAX_TAXONOMY_PAGES) {
                                val response = api.getTags(
                                    page = page,
                                    perPage = 100,
                                    hideEmpty = false,
                                    cacheControl = cacheHeader
                                )
                                if (!response.isSuccessful) break
                                val body = response.body().orEmpty()
                                fetchedTags.addAll(body)
                                totalPages = response.headers()["X-WP-TotalPages"]?.toIntOrNull() ?: 1
                                if (body.isEmpty()) break
                                page++
                            }
                            fetchedTags
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            safeLogWarn("Failed fetching WP tags: ${e.message}")
                            emptyList()
                        }
                    }

                    val fetchedCats = catsDeferred.await()
                    val fetchedTags = tagsDeferred.await()

                    if (fetchedCats.isNotEmpty()) {
                        remoteCategories = fetchedCats
                        categoryDao.upsertCategories(fetchedCats.map { CachedCategoryEntity.fromDto(it) })
                    }
                    if (fetchedTags.isNotEmpty()) {
                        remoteTags = fetchedTags
                    }
                }

                if (remoteCategories.isNotEmpty() || remoteTags.isNotEmpty()) {
                    applyWpTaxonomy(remoteCategories, remoteTags)
                    lastTaxonomySyncMillis = System.currentTimeMillis()
                }
            }
            resolvedCatalog
        }
    }

    /**
     * Exposes the raw live WordPress categories synced from NEToday.in.
     */
    suspend fun getLiveWordPressCategories(forceRefresh: Boolean = false): List<WpCategoryDto> {
        getResolvedCategories(forceRefresh = forceRefresh)
        return cachedWpCategories
    }

    /**
     * Fetches published posts from NEToday.in, optionally filtered by RegionFilter
     * (All India, Tripura, or Northeast) using dynamically resolved WordPress tag IDs.
     */
    suspend fun fetchLatestPosts(
        page: Int = 1,
        perPage: Int = 18,
        regionFilter: RegionFilter = RegionFilter.ALL_INDIA,
        forceRefresh: Boolean = false
    ): Result<PagedArticles> {
        if (regionFilter != RegionFilter.ALL_INDIA) {
            getResolvedCategories(forceRefresh = false)
        }
        val cacheHeader = if (forceRefresh) WordPressApiService.CACHE_CONTROL_NO_CACHE else null
        val regionTagIds = resolveRegionTagIds(regionFilter)
        val regionSearchFallback = if (regionFilter != RegionFilter.ALL_INDIA && regionTagIds.isEmpty()) {
            regionFilter.searchKeywords.firstOrNull()
        } else null

        return withContext(Dispatchers.IO) {
            try {
                val response = api.getPosts(
                    page = page,
                    perPage = perPage,
                    tagIds = regionTagIds.takeIf { it.isNotEmpty() }?.joinToString(","),
                    search = regionSearchFallback,
                    cacheControl = cacheHeader
                )
                if (response.isSuccessful) {
                    val totalPages = response.headers()["X-WP-TotalPages"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val totalItems = response.headers()["X-WP-Total"]?.toIntOrNull()
                    val bookmarkedIds = articleDao.getBookmarkedArticlesSnapshot().map { it.id }.toSet()
                    val articles = mapPostsInParallel(response.body().orEmpty(), bookmarkedIds)
                    cacheArticlesPreservingBookmarks(articles)
                    Result.success(
                        PagedArticles(
                            articles = articles,
                            currentPage = page,
                            totalPages = totalPages,
                            totalItems = totalItems ?: articles.size,
                            isFromCache = false
                        )
                    )
                } else if (WordPressErrorMapper.isInvalidPageNumber(response)) {
                    Result.success(
                        PagedArticles(
                            articles = emptyList(),
                            currentPage = page,
                            totalPages = (page - 1).coerceAtLeast(1),
                            totalItems = 0,
                            isFromCache = false
                        )
                    )
                } else {
                    fallbackToCachedFeed(page, regionFilter, WordPressErrorMapper.mapHttpError(response, "latest updates"))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogWarn("Error fetching latest posts: ${e.message}")
                fallbackToCachedFeed(page, regionFilter, WordPressErrorMapper.mapThrowable(e, "latest updates"))
            }
        }
    }

    /**
     * Live check against WordPress (bypassing HTTP cache) to detect newly published articles
     * immediately so they appear automatically in the app without requiring manual pull-to-refresh.
     */
    suspend fun checkForNewPosts(
        knownTopIds: Set<Long>,
        perPage: Int = 18,
        regionFilter: RegionFilter = RegionFilter.ALL_INDIA
    ): Result<NewPostsCheckResult> {
        return fetchLatestPosts(
            page = 1,
            perPage = perPage,
            regionFilter = regionFilter,
            forceRefresh = true
        ).map { paged ->
            val brandNew = if (knownTopIds.isEmpty()) {
                emptyList()
            } else {
                paged.articles.filter { it.id !in knownTopIds }
            }
            NewPostsCheckResult(
                newArticles = brandNew,
                latestPage = paged
            )
        }
    }

    suspend fun fetchCategoryPosts(
        category: CategoryItem,
        page: Int = 1,
        perPage: Int = 15,
        sortOrder: ArticleSortOrder = ArticleSortOrder.LATEST,
        regionFilter: RegionFilter = RegionFilter.ALL_INDIA,
        forceRefresh: Boolean = false
    ): Result<PagedArticles> = withContext(Dispatchers.IO) {
        val effectiveRegion = normalizeEffectiveRegion(category.key, regionFilter)
        val memCacheKey = categoryCacheKey(category.key, sortOrder, effectiveRegion, page)
        if (!forceRefresh) {
            hotCategoryPageCache[memCacheKey]?.let { entry ->
                val fresh = (System.currentTimeMillis() - entry.storedAtMillis) <= HOT_CACHE_TTL_MS
                if (fresh && entry.paged.articles.size >= perPage.coerceAtMost(entry.paged.totalItems.coerceAtLeast(1))) {
                    return@withContext Result.success(entry.paged)
                }
            }
        }

        val resolvedList = getResolvedCategories(forceRefresh = false)
        val matchedCategory = resolvedList.firstOrNull { it.key == category.key } ?: category
        val cacheHeader = if (forceRefresh) WordPressApiService.CACHE_CONTROL_NO_CACHE else null

        val (orderBy, order) = when (sortOrder) {
            ArticleSortOrder.LATEST -> "date" to "desc"
            ArticleSortOrder.OLDEST -> "date" to "asc"
            ArticleSortOrder.TITLE_ASC -> "title" to "asc"
        }

        val regionTagIds = resolveRegionTagIds(effectiveRegion)

        val categoryIdsParam = matchedCategory.resolvedWpCategoryIds
            .ifEmpty { listOfNotNull(matchedCategory.resolvedWpId) }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(",")

        val categoryTagIdsParam = matchedCategory.resolvedWpTagIds
            .takeIf { it.isNotEmpty() }
            ?.joinToString(",")

        try {
            val response = when {
                // Case 1: Category-backed desk (e.g., Admit Card, Results, Scholarship, Recruitment, Syllabus, Answer Key)
                categoryIdsParam != null -> {
                    val tagsParam = regionTagIds.takeIf { it.isNotEmpty() }?.joinToString(",")
                    val searchParam = if (effectiveRegion != RegionFilter.ALL_INDIA && tagsParam == null) {
                        effectiveRegion.searchKeywords.firstOrNull()
                    } else null
                    api.getPosts(
                        page = page,
                        perPage = perPage,
                        categoryIds = categoryIdsParam,
                        tagIds = tagsParam,
                        search = searchParam,
                        orderBy = orderBy,
                        order = order,
                        cacheControl = cacheHeader
                    )
                }

                // Case 2: Tag-backed desk (e.g., Tripura Jobs, Northeast Jobs, Banking, UPSC, SSC, Railway, Police & Defence, Apprentice)
                categoryTagIdsParam != null -> {
                    val regionSearch = if (effectiveRegion != RegionFilter.ALL_INDIA) {
                        effectiveRegion.searchKeywords.firstOrNull()
                    } else null
                    api.getPosts(
                        page = page,
                        perPage = perPage,
                        tagIds = categoryTagIdsParam,
                        search = regionSearch,
                        orderBy = orderBy,
                        order = order,
                        cacheControl = cacheHeader
                    )
                }

                // Case 3: Pure keyword desk fallback against live WordPress search
                else -> {
                    val baseKeyword = matchedCategory.searchKeywords.firstOrNull() ?: matchedCategory.shortTitle
                    val query = if (effectiveRegion != RegionFilter.ALL_INDIA) {
                        "${effectiveRegion.searchKeywords.firstOrNull().orEmpty()} $baseKeyword".trim()
                    } else baseKeyword
                    api.getPosts(
                        page = page,
                        perPage = perPage,
                        search = query,
                        orderBy = orderBy,
                        order = order,
                        cacheControl = cacheHeader
                    )
                }
            }

            if (response.isSuccessful) {
                var totalPages = response.headers()["X-WP-TotalPages"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                var totalItems = response.headers()["X-WP-Total"]?.toIntOrNull()
                val bookmarkedIds = articleDao.getBookmarkedArticlesSnapshot().map { it.id }.toSet()
                var articles = mapPostsInParallel(response.body().orEmpty(), bookmarkedIds)

                // If category + region tag intersection returned empty on page 1, try category + region keyword search
                if (articles.isEmpty() && page == 1 && categoryIdsParam != null && effectiveRegion != RegionFilter.ALL_INDIA) {
                    val regionKeyword = effectiveRegion.searchKeywords.firstOrNull()
                    if (!regionKeyword.isNullOrBlank()) {
                        val searchResp = api.getPosts(
                            page = 1,
                            perPage = perPage,
                            categoryIds = categoryIdsParam,
                            search = regionKeyword,
                            orderBy = orderBy,
                            order = order,
                            cacheControl = cacheHeader
                        )
                        if (searchResp.isSuccessful) {
                            totalPages = searchResp.headers()["X-WP-TotalPages"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            totalItems = searchResp.headers()["X-WP-Total"]?.toIntOrNull()
                            articles = mapPostsInParallel(searchResp.body().orEmpty(), bookmarkedIds)
                        }
                    }
                }

                // If non-regional category or tag returned empty on page 1, try live keyword search
                if (articles.isEmpty() && page == 1 && effectiveRegion == RegionFilter.ALL_INDIA &&
                    (categoryIdsParam != null || categoryTagIdsParam != null)
                ) {
                    val fallbackKeyword = matchedCategory.searchKeywords.firstOrNull()
                    if (!fallbackKeyword.isNullOrBlank()) {
                        val searchResp = api.getPosts(
                            page = 1,
                            perPage = perPage,
                            search = fallbackKeyword,
                            orderBy = orderBy,
                            order = order,
                            cacheControl = cacheHeader
                        )
                        if (searchResp.isSuccessful) {
                            totalPages = searchResp.headers()["X-WP-TotalPages"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            totalItems = searchResp.headers()["X-WP-Total"]?.toIntOrNull()
                            articles = mapPostsInParallel(searchResp.body().orEmpty(), bookmarkedIds)
                        }
                    }
                }

                cacheArticlesPreservingBookmarks(articles)
                val paged = PagedArticles(
                    articles = articles,
                    currentPage = page,
                    totalPages = totalPages,
                    totalItems = totalItems ?: articles.size,
                    isFromCache = false
                )
                val existingEntry = hotCategoryPageCache[memCacheKey]
                if (existingEntry == null || articles.size >= existingEntry.paged.articles.size || forceRefresh) {
                    hotCategoryPageCache[memCacheKey] = HotCachedPage(paged, System.currentTimeMillis())
                }
                Result.success(paged)
            } else if (WordPressErrorMapper.isInvalidPageNumber(response)) {
                Result.success(
                    PagedArticles(
                        articles = emptyList(),
                        currentPage = page,
                        totalPages = (page - 1).coerceAtLeast(1),
                        totalItems = 0,
                        isFromCache = false
                    )
                )
            } else {
                fallbackToCachedCategory(
                    category = matchedCategory,
                    page = page,
                    sortOrder = sortOrder,
                    regionFilter = effectiveRegion,
                    reason = WordPressErrorMapper.mapHttpError(response, matchedCategory.title)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Error fetching category ${category.key}: ${e.message}")
            fallbackToCachedCategory(
                category = matchedCategory,
                page = page,
                sortOrder = sortOrder,
                regionFilter = effectiveRegion,
                reason = WordPressErrorMapper.mapThrowable(e, matchedCategory.title)
            )
        }
    }

    suspend fun searchPosts(
        query: String,
        page: Int = 1,
        perPage: Int = 15,
        regionFilter: RegionFilter = RegionFilter.ALL_INDIA,
        forceRefresh: Boolean = false
    ): Result<PagedArticles> = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) {
            return@withContext Result.success(PagedArticles(emptyList(), 1, 1, 0))
        }
        if (regionFilter != RegionFilter.ALL_INDIA) {
            getResolvedCategories(forceRefresh = false)
        }
        val regionTagIds = resolveRegionTagIds(regionFilter)
        val effectiveQuery = if (regionFilter != RegionFilter.ALL_INDIA && regionTagIds.isEmpty()) {
            "${regionFilter.searchKeywords.firstOrNull().orEmpty()} $cleaned".trim()
        } else cleaned
        val cacheHeader = if (forceRefresh) WordPressApiService.CACHE_CONTROL_NO_CACHE else null

        try {
            val response = api.getPosts(
                page = page,
                perPage = perPage,
                tagIds = regionTagIds.takeIf { it.isNotEmpty() }?.joinToString(","),
                search = effectiveQuery,
                orderBy = "date",
                order = "desc",
                cacheControl = cacheHeader
            )
            if (response.isSuccessful) {
                val totalPages = response.headers()["X-WP-TotalPages"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val totalItems = response.headers()["X-WP-Total"]?.toIntOrNull()
                val bookmarkedIds = articleDao.getBookmarkedArticlesSnapshot().map { it.id }.toSet()
                val articles = mapPostsInParallel(response.body().orEmpty(), bookmarkedIds)
                cacheArticlesPreservingBookmarks(articles)
                Result.success(
                    PagedArticles(
                        articles = articles,
                        currentPage = page,
                        totalPages = totalPages,
                        totalItems = totalItems ?: articles.size,
                        isFromCache = false
                    )
                )
            } else if (WordPressErrorMapper.isInvalidPageNumber(response)) {
                Result.success(
                    PagedArticles(
                        articles = emptyList(),
                        currentPage = page,
                        totalPages = (page - 1).coerceAtLeast(1),
                        totalItems = 0,
                        isFromCache = false
                    )
                )
            } else {
                val cached = articleDao.searchCachedArticles(cleaned)
                    .map { it.toDomain() }
                    .filterByRegion(regionFilter)
                if (cached.isNotEmpty() && page == 1) {
                    Result.success(PagedArticles(cached, 1, 1, cached.size, isFromCache = true))
                } else {
                    Result.failure(
                        IllegalStateException(WordPressErrorMapper.mapHttpError(response, "search results"))
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val cached = articleDao.searchCachedArticles(cleaned)
                .map { it.toDomain() }
                .filterByRegion(regionFilter)
            if (cached.isNotEmpty() && page == 1) {
                Result.success(PagedArticles(cached, 1, 1, cached.size, isFromCache = true))
            } else {
                Result.failure(IllegalStateException(WordPressErrorMapper.mapThrowable(e, "search results"), e))
            }
        }
    }

    suspend fun getArticleDetail(
        articleId: Long,
        forceRefresh: Boolean = false
    ): Result<Article> = withContext(Dispatchers.IO) {
        val cached = articleDao.getArticleById(articleId)
        val cacheHeader = if (forceRefresh) WordPressApiService.CACHE_CONTROL_NO_CACHE else null
        try {
            val response = api.getPostById(id = articleId, cacheControl = cacheHeader)
            if (response.isSuccessful) {
                val dto = response.body()
                if (dto != null) {
                    val bookmarked = cached?.bookmarked ?: false
                    val bookmarkedIds = if (bookmarked) setOf(articleId) else emptySet()
                    val article = dto.toDomainWithMediaFallback(bookmarkedIds)
                    articleDao.upsertArticle(
                        CachedArticleEntity.fromDomain(
                            article = article,
                            bookmarked = bookmarked,
                            bookmarkedAt = cached?.bookmarkedAt ?: 0L
                        )
                    )
                    return@withContext Result.success(article)
                }
            }
            if (cached != null) {
                Result.success(cached.toDomain())
            } else {
                Result.failure(
                    IllegalStateException(WordPressErrorMapper.mapHttpError(response, "this article"))
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) {
                Result.success(cached.toDomain())
            } else {
                Result.failure(IllegalStateException(WordPressErrorMapper.mapThrowable(e, "this article"), e))
            }
        }
    }

    suspend fun resolveArticleIdFromUrl(url: String): Long? = withContext(Dispatchers.IO) {
        val cleanedUrl = DeepLinkParser.sanitizeTrustedNetodayUrl(url) ?: return@withContext null
        val slug = cleanedUrl.substringBefore('#').substringBefore('?').trimEnd('/').substringAfterLast('/')
        if (slug.isBlank()) return@withContext null
        try {
            val resp = api.getPostBySlug(
                slug = slug,
                cacheControl = WordPressApiService.CACHE_CONTROL_NO_CACHE
            )
            if (resp.isSuccessful) {
                val dto = resp.body()?.firstOrNull()
                if (dto != null) {
                    val bookmarkedIds = articleDao.getBookmarkedArticlesSnapshot().map { it.id }.toSet()
                    val article = dto.toDomainWithMediaFallback(bookmarkedIds)
                    cacheArticlesPreservingBookmarks(listOf(article))
                    return@withContext article.id
                }
            }
            articleDao.findArticleByLinkOrSlug(cleanedUrl, slug)?.id
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            articleDao.findArticleByLinkOrSlug(cleanedUrl, slug)?.id
        }
    }

    suspend fun fetchRelatedArticles(article: Article): List<Article> = withContext(Dispatchers.IO) {
        try {
            val primaryCat = article.categoryIds.firstOrNull()?.toString()
            val response = api.getPosts(
                page = 1,
                perPage = 6,
                categoryIds = primaryCat,
                exclude = article.id.toString()
            )
            if (response.isSuccessful) {
                val bookmarkedIds = articleDao.getBookmarkedArticlesSnapshot().map { it.id }.toSet()
                val related = mapPostsInParallel(response.body().orEmpty().take(5), bookmarkedIds)
                cacheArticlesPreservingBookmarks(related)
                related
            } else {
                articleDao.getRecentArticles(10)
                    .filter { it.id != article.id }
                    .take(5)
                    .map { it.toDomain() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            articleDao.getRecentArticles(10)
                .filter { it.id != article.id }
                .take(5)
                .map { it.toDomain() }
        }
    }

    private fun resolveRegionTagIds(regionFilter: RegionFilter): List<Int> {
        if (regionFilter == RegionFilter.ALL_INDIA) return emptyList()
        return regionFilter.wpTagSlugCandidates
            .mapNotNull { slug -> wpTagsBySlug[slug.lowercase(Locale.ENGLISH)]?.id }
            .distinct()
    }

    private fun List<Article>.filterByRegion(regionFilter: RegionFilter): List<Article> {
        if (regionFilter == RegionFilter.ALL_INDIA) return this
        return filter { article ->
            regionFilter.searchKeywords.any { kw ->
                article.title.contains(kw, ignoreCase = true) ||
                    article.excerpt.contains(kw, ignoreCase = true) ||
                    article.categoryName.contains(kw, ignoreCase = true)
            }
        }
    }

    private suspend fun fallbackToCachedFeed(
        page: Int,
        regionFilter: RegionFilter,
        reason: String
    ): Result<PagedArticles> {
        if (page == 1) {
            val cached = articleDao.getRecentArticles(60)
                .map { it.toDomain() }
                .filterByRegion(regionFilter)
            if (cached.isNotEmpty()) {
                return Result.success(
                    PagedArticles(
                        articles = cached,
                        currentPage = 1,
                        totalPages = 1,
                        totalItems = cached.size,
                        isFromCache = true
                    )
                )
            }
        }
        return Result.failure(IllegalStateException(reason))
    }

    private suspend fun fallbackToCachedCategory(
        category: CategoryItem,
        page: Int,
        sortOrder: ArticleSortOrder,
        regionFilter: RegionFilter,
        reason: String
    ): Result<PagedArticles> {
        if (page == 1) {
            val resolvedCatIds = category.resolvedWpCategoryIds.ifEmpty { listOfNotNull(category.resolvedWpId) }.toSet()
            val filtered = articleDao.getRecentArticles(80)
                .map { it.toDomain() }
                .filter { article ->
                    (resolvedCatIds.isNotEmpty() && article.categoryIds.any { it in resolvedCatIds }) ||
                        category.searchKeywords.any { kw ->
                            article.title.contains(kw, ignoreCase = true) ||
                                article.categoryName.contains(kw, ignoreCase = true)
                        }
                }
                .filterByRegion(regionFilter)
            val sorted = when (sortOrder) {
                ArticleSortOrder.LATEST -> filtered.sortedByDescending { it.publishedDate }
                ArticleSortOrder.OLDEST -> filtered.sortedBy { it.publishedDate }
                ArticleSortOrder.TITLE_ASC -> filtered.sortedBy { it.title.lowercase(Locale.ENGLISH) }
            }
            if (sorted.isNotEmpty()) {
                return Result.success(
                    PagedArticles(
                        articles = sorted,
                        currentPage = 1,
                        totalPages = 1,
                        totalItems = sorted.size,
                        isFromCache = true
                    )
                )
            }
        }
        return Result.failure(IllegalStateException(reason))
    }

    private suspend fun cacheArticlesPreservingBookmarks(articles: List<Article>) {
        if (articles.isEmpty()) return
        val existingBookmarks = articleDao.getBookmarkedArticlesSnapshot().associateBy { it.id }
        val entities = articles.map { article ->
            val prev = existingBookmarks[article.id]
            CachedArticleEntity.fromDomain(
                article = article,
                bookmarked = prev != null,
                bookmarkedAt = prev?.bookmarkedAt ?: 0L
            )
        }
        articleDao.upsertArticles(entities)
        // Prune non-bookmarked cache older than 7 days
        val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        articleDao.pruneOldCache(sevenDaysAgo)
    }

    private fun applyWpTaxonomy(
        remoteCategories: List<WpCategoryDto>,
        remoteTags: List<WpTagDto>
    ) {
        cachedWpCategories = remoteCategories
        wpCategoriesById = remoteCategories.associateBy { it.id }
        cachedWpTags = remoteTags
        wpTagsBySlug = remoteTags
            .filter { !it.slug.isNullOrBlank() }
            .associateBy { it.slug!!.lowercase(Locale.ENGLISH) }
        resolvedCatalog = mapCatalogToWpTaxonomy(remoteCategories, remoteTags)
    }

    private fun mapCatalogToWpTaxonomy(
        remoteCategories: List<WpCategoryDto>,
        remoteTags: List<WpTagDto>
    ): List<CategoryItem> {
        val categoriesBySlug = remoteCategories
            .filter { !it.slug.isNullOrBlank() }
            .associateBy { it.slug!!.lowercase(Locale.ENGLISH) }
        val tagsBySlug = remoteTags
            .filter { !it.slug.isNullOrBlank() }
            .associateBy { it.slug!!.lowercase(Locale.ENGLISH) }

        return NetodayCatalog.allCategories.map { item ->
            val matchedCategories = item.wpSlugCandidates
                .mapNotNull { cand -> categoriesBySlug[cand.lowercase(Locale.ENGLISH)] }
                .distinctBy { it.id }

            val matchedTags = item.wpTagSlugCandidates
                .mapNotNull { cand -> tagsBySlug[cand.lowercase(Locale.ENGLISH)] }
                .distinctBy { it.id }

            val primaryCat = matchedCategories.firstOrNull()
            val estimatedCount = when {
                matchedCategories.isNotEmpty() -> matchedCategories.sumOf { it.count ?: 0 }
                matchedTags.isNotEmpty() -> matchedTags.sumOf { it.count ?: 0 }
                else -> 0
            }

            item.copy(
                resolvedWpId = primaryCat?.id,
                resolvedWpCategoryIds = matchedCategories.map { it.id },
                resolvedWpTagIds = matchedTags.map { it.id },
                postCount = estimatedCount
            )
        }
    }

    /**
     * Resolves featured image URL via multi-stage fallback:
     * 1. _embedded["wp:featuredmedia"] (medium_large -> tenweb_optimizer_mobile -> large -> full -> source_url)
     * 2. jetpack_featured_media_url
     * 3. yoast_head_json.og_image[0].url
     * 4. Direct /wp/v2/media/{featured_media} fetch (cached in memory)
     * 5. First valid <img> inside article HTML
     */
    private suspend fun WpPostDto.toDomainWithMediaFallback(bookmarkedIds: Set<Long>): Article {
        val cleanTitle = HtmlArticleParser.stripHtml(title?.rendered).ifBlank { "NEToday Update" }
        val rawExcerpt = HtmlArticleParser.stripHtml(excerpt?.rendered)
        val cleanExcerpt = if (rawExcerpt.isNotBlank()) {
            rawExcerpt
        } else {
            HtmlArticleParser.stripHtml(content?.rendered).take(180)
        }

        val embeddedMedia = embedded?.featuredMedia?.firstOrNull()
        val embeddedImage = embeddedMedia?.bestImageUrl()

        var resolvedImage = UrlValidator.sanitizeUrl(embeddedImage)
            ?: UrlValidator.sanitizeUrl(jetpackFeaturedMediaUrl)
            ?: UrlValidator.sanitizeUrl(yoastHeadJson?.ogImage?.firstOrNull()?.url)

        val mediaId = featuredMediaId ?: 0L
        if (resolvedImage == null && mediaId > 0L) {
            resolvedImage = resolveMediaUrl(mediaId)
        }
        if (resolvedImage == null) {
            resolvedImage = HtmlArticleParser.firstImageUrl(content?.rendered)
        }

        val allTerms = embedded?.terms?.flatten().orEmpty()
        val categoryTerms = allTerms.filter { it.taxonomy == "category" || it.taxonomy == null }
        val tagTerms = allTerms.filter { it.taxonomy == "post_tag" }

        // Prefer a specific category (e.g. Admit Card, Results, Scholarship, Recruitment) over generic Employment News / Uncategorized
        val primaryTerm = categoryTerms.firstOrNull { term ->
            val slug = term.slug?.lowercase(Locale.ENGLISH).orEmpty()
            slug.isNotBlank() && slug != "uncategorized" && slug != "employment-news"
        } ?: categoryTerms.firstOrNull { term ->
            val slug = term.slug?.lowercase(Locale.ENGLISH).orEmpty()
            slug.isNotBlank() && slug != "uncategorized"
        } ?: categoryTerms.firstOrNull()

        // If the post is tagged specifically as Tripura / TPSC / TRBT, surface that regional badge context when generic
        val regionalTag = tagTerms.firstOrNull { tag ->
            tag.slug?.lowercase(Locale.ENGLISH) in setOf("employment-tripura", "tpsc-recruitment", "trbt-recruitment", "assam-jobs")
        }

        // Fall back to cached WP category dictionary when _embedded terms are absent
        val fallbackWpCat = categories.orEmpty()
            .mapNotNull { wpCategoriesById[it] }
            .firstOrNull {
                val s = (it.slug ?: "").lowercase(Locale.ENGLISH)
                s != "uncategorized" && s != "employment-news"
            } ?: categories.orEmpty().mapNotNull { wpCategoriesById[it] }.firstOrNull()

        val rawCatName = HtmlArticleParser.stripHtml(primaryTerm?.name ?: fallbackWpCat?.name)
        val catName = when {
            rawCatName.equals("Recruitment", ignoreCase = true) && regionalTag?.slug == "employment-tripura" ->
                "Tripura Jobs"
            rawCatName.equals("Recruitment", ignoreCase = true) && regionalTag?.slug == "assam-jobs" ->
                "Northeast Jobs"
            rawCatName.isNotBlank() -> rawCatName
            else -> "NEToday Update"
        }
        val catSlug = when {
            catName == "Tripura Jobs" -> "tripura-govt-jobs"
            catName == "Northeast Jobs" -> "northeast-govt-jobs"
            else -> (primaryTerm?.slug ?: fallbackWpCat?.slug)?.takeIf { it.isNotBlank() } ?: "updates"
        }

        val author = embedded?.author?.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: "NEToday Desk"
        val safeLink = UrlValidator.sanitizeUrl(link) ?: "https://netoday.in/?p=$id"

        return Article(
            id = id,
            title = cleanTitle,
            excerpt = cleanExcerpt,
            contentHtml = content?.rendered.orEmpty(),
            link = safeLink,
            featuredImageUrl = resolvedImage,
            publishedDate = date.orEmpty(),
            modifiedDate = modified ?: date.orEmpty(),
            categoryIds = categories.orEmpty(),
            categoryName = catName,
            categorySlug = catSlug,
            authorName = author,
            isBookmarked = id in bookmarkedIds
        )
    }

    private suspend fun resolveMediaUrl(mediaId: Long): String? {
        resolvedMediaUrlCache[mediaId]?.let { return it }
        return try {
            val response = api.getMediaById(mediaId)
            if (response.isSuccessful) {
                val safe = UrlValidator.sanitizeUrl(response.body()?.bestImageUrl())
                if (safe != null) {
                    resolvedMediaUrlCache[mediaId] = safe
                }
                safe
            } else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun mapPostsInParallel(
        dtos: List<WpPostDto>,
        bookmarkedIds: Set<Long>
    ): List<Article> {
        if (dtos.size <= 1) {
            return dtos.map { it.toDomainWithMediaFallback(bookmarkedIds) }
        }
        return coroutineScope {
            dtos.map { dto ->
                async(Dispatchers.IO) {
                    dto.toDomainWithMediaFallback(bookmarkedIds)
                }
            }.awaitAll()
        }
    }

    private fun normalizeEffectiveRegion(categoryKey: String, regionFilter: RegionFilter): RegionFilter {
        return if (categoryKey == "tripura-govt-jobs" || categoryKey == "northeast-govt-jobs") {
            RegionFilter.ALL_INDIA
        } else {
            regionFilter
        }
    }

    private fun categoryCacheKey(
        categoryKey: String,
        sortOrder: ArticleSortOrder,
        regionFilter: RegionFilter,
        page: Int
    ): String = "$categoryKey|${sortOrder.name}|${regionFilter.name}|$page"

    private fun safeLogWarn(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    private companion object {
        const val TAG = "ArticleRepository"
        const val TAXONOMY_CACHE_TTL_MS = 15L * 60L * 1000L // 15 minutes
        const val MIN_TAXONOMY_REFRESH_GAP_MS = 60L * 1000L // 60s cooldown prevents redundant taxonomy bursts
        const val HOT_CACHE_TTL_MS = 2L * 60L * 1000L // 2-minute hot memory cache for instant tab switching
        const val MAX_TAXONOMY_PAGES = 3
    }
}
