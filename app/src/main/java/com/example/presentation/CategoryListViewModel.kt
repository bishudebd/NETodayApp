package com.example.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ArticleRepository
import com.example.data.repository.BookmarkSyncRepository
import com.example.domain.model.Article
import com.example.domain.model.ArticleSortOrder
import com.example.domain.model.CategoryGroup
import com.example.domain.model.CategoryItem
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.RegionFilter
import com.example.firebase.NetodayAnalytics
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryHubUiState(
    val categories: List<CategoryItem> = emptyList(),
    val selectedCategoryKey: String = "",
    val sortOrder: ArticleSortOrder = ArticleSortOrder.LATEST,
    val regionFilter: RegionFilter = RegionFilter.ALL_INDIA,
    val articles: List<Article> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isOfflineCache: Boolean = false,
    val errorMessage: String? = null,
    val paginationError: String? = null,
    val currentPage: Int = 1,
    val totalItems: Int = 0,
    val hasMorePages: Boolean = false
)

class CategoryListViewModel(
    private val group: CategoryGroup,
    private val initialCategoryKey: String?,
    private val articleRepository: ArticleRepository,
    private val bookmarkSyncRepository: BookmarkSyncRepository,
    private val analytics: NetodayAnalytics
) : ViewModel() {

    private val defaultCategories = when (group) {
        CategoryGroup.JOBS -> NetodayCatalog.jobCategories
        CategoryGroup.EDUCATION -> NetodayCatalog.educationCategories
    }

    private val initialResolvedCategories = articleRepository.getInstantResolvedCategories()
        .filter { it.group == group }
        .ifEmpty { defaultCategories }

    private val startCategoryKey = initialCategoryKey ?: initialResolvedCategories.first().key

    private val initialInstantSnapshot = articleRepository.getInstantCategorySnapshot(
        categoryKey = startCategoryKey,
        sortOrder = ArticleSortOrder.LATEST,
        regionFilter = RegionFilter.ALL_INDIA
    )

    private val _uiState = MutableStateFlow(
        CategoryHubUiState(
            categories = initialResolvedCategories,
            selectedCategoryKey = startCategoryKey,
            articles = initialInstantSnapshot?.articles.orEmpty(),
            isLoading = initialInstantSnapshot == null,
            currentPage = initialInstantSnapshot?.currentPage ?: 1,
            totalItems = initialInstantSnapshot?.totalItems ?: 0,
            hasMorePages = initialInstantSnapshot?.hasMore ?: false
        )
    )
    val uiState: StateFlow<CategoryHubUiState> = _uiState.asStateFlow()

    val bookmarkedIds: StateFlow<Set<Long>> = bookmarkSyncRepository.bookmarkedIds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    private var lastLoadedAtMillis: Long = if (initialInstantSnapshot != null) System.currentTimeMillis() else 0L
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        loadCategoryPosts(isRefresh = false, forceRefresh = false)
    }

    fun onScreenResumed() {
        val now = System.currentTimeMillis()
        if (now - lastLoadedAtMillis >= RESUME_REFRESH_GAP_MS &&
            !_uiState.value.isLoading &&
            !_uiState.value.isRefreshing
        ) {
            loadCategoryPosts(isRefresh = false, forceRefresh = false)
        }
    }

    fun selectCategory(categoryKey: String) {
        val current = _uiState.value
        if (current.selectedCategoryKey == categoryKey && current.articles.isNotEmpty()) return
        val cat = current.categories.firstOrNull { it.key == categoryKey }
        if (cat != null) {
            analytics.logCategoryOpened(cat.key, cat.title)
        }

        val instant = articleRepository.getInstantCategorySnapshot(
            categoryKey = categoryKey,
            sortOrder = current.sortOrder,
            regionFilter = current.regionFilter
        )

        _uiState.update {
            it.copy(
                selectedCategoryKey = categoryKey,
                articles = instant?.articles.orEmpty(),
                isLoading = instant == null,
                isLoadingMore = false,
                currentPage = instant?.currentPage ?: 1,
                totalItems = instant?.totalItems ?: 0,
                hasMorePages = instant?.hasMore ?: false,
                errorMessage = null,
                paginationError = null
            )
        }
        loadCategoryPosts(isRefresh = false, forceRefresh = false)
    }

    fun setSortOrder(sortOrder: ArticleSortOrder) {
        val current = _uiState.value
        if (current.sortOrder == sortOrder) return
        val instant = articleRepository.getInstantCategorySnapshot(
            categoryKey = current.selectedCategoryKey,
            sortOrder = sortOrder,
            regionFilter = current.regionFilter
        )
        _uiState.update {
            it.copy(
                sortOrder = sortOrder,
                articles = instant?.articles ?: it.articles,
                isLoading = instant == null && it.articles.isEmpty(),
                isLoadingMore = false,
                currentPage = instant?.currentPage ?: 1,
                totalItems = instant?.totalItems ?: it.totalItems,
                hasMorePages = instant?.hasMore ?: false,
                paginationError = null
            )
        }
        loadCategoryPosts(isRefresh = false, forceRefresh = false)
    }

    fun setRegionFilter(region: RegionFilter) {
        val current = _uiState.value
        if (current.regionFilter == region) return
        val instant = articleRepository.getInstantCategorySnapshot(
            categoryKey = current.selectedCategoryKey,
            sortOrder = current.sortOrder,
            regionFilter = region
        )
        _uiState.update {
            it.copy(
                regionFilter = region,
                articles = instant?.articles.orEmpty(),
                isLoading = instant == null,
                isLoadingMore = false,
                currentPage = instant?.currentPage ?: 1,
                totalItems = instant?.totalItems ?: 0,
                hasMorePages = instant?.hasMore ?: false,
                errorMessage = null,
                paginationError = null
            )
        }
        loadCategoryPosts(isRefresh = false, forceRefresh = false)
    }

    fun refresh() {
        loadCategoryPosts(isRefresh = true, forceRefresh = true)
    }

    fun loadCategoryPosts(isRefresh: Boolean, forceRefresh: Boolean = isRefresh) {
        val state = _uiState.value
        val selected = state.categories.firstOrNull { it.key == state.selectedCategoryKey }
            ?: defaultCategories.first()
        val requestedKey = selected.key
        val requestedSort = state.sortOrder
        val requestedRegion = state.regionFilter

        loadMoreJob?.cancel()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // Instant local cache hydration (memory -> Room SQLite) before network returns
            if (!isRefresh && _uiState.value.articles.isEmpty()) {
                val cachedSnapshot = articleRepository.getCachedCategorySnapshot(
                    category = selected,
                    sortOrder = requestedSort,
                    regionFilter = requestedRegion
                )
                if (cachedSnapshot != null && cachedSnapshot.articles.isNotEmpty() &&
                    _uiState.value.selectedCategoryKey == requestedKey
                ) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            isOfflineCache = cachedSnapshot.isFromCache,
                            articles = cachedSnapshot.articles,
                            currentPage = cachedSnapshot.currentPage,
                            totalItems = cachedSnapshot.totalItems,
                            hasMorePages = cachedSnapshot.hasMore,
                            errorMessage = null
                        )
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.articles.isEmpty(),
                    isRefreshing = isRefresh,
                    isLoadingMore = false,
                    errorMessage = null,
                    paginationError = null
                )
            }

            val resolvedCategories = articleRepository.getResolvedCategories(forceRefresh = isRefresh)
                .filter { it.group == group }
            if (resolvedCategories.isNotEmpty()) {
                _uiState.update { it.copy(categories = resolvedCategories) }
            }

            val latestSelected = _uiState.value.categories.firstOrNull { it.key == requestedKey } ?: selected
            val result = articleRepository.fetchCategoryPosts(
                category = latestSelected,
                page = 1,
                perPage = 15,
                sortOrder = requestedSort,
                regionFilter = requestedRegion,
                forceRefresh = forceRefresh
            )

            // Ignore stale results if user tapped another category/filter while in flight
            val afterState = _uiState.value
            if (afterState.selectedCategoryKey != requestedKey ||
                afterState.sortOrder != requestedSort ||
                afterState.regionFilter != requestedRegion
            ) {
                return@launch
            }

            result.onSuccess { paged ->
                lastLoadedAtMillis = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isOfflineCache = paged.isFromCache,
                        errorMessage = null,
                        paginationError = null,
                        articles = paged.articles,
                        currentPage = paged.currentPage,
                        totalItems = paged.totalItems,
                        hasMorePages = paged.hasMore
                    )
                }
            }.onFailure { err ->
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = if (current.articles.isEmpty()) {
                            err.localizedMessage ?: "Failed to load ${selected.title}"
                        } else null
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || !state.hasMorePages) return
        val selected = state.categories.firstOrNull { it.key == state.selectedCategoryKey } ?: return
        val requestedKey = selected.key
        val requestedSort = state.sortOrder
        val requestedRegion = state.regionFilter
        val nextPage = state.currentPage + 1

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, paginationError = null) }
            val result = articleRepository.fetchCategoryPosts(
                category = selected,
                page = nextPage,
                perPage = 15,
                sortOrder = requestedSort,
                regionFilter = requestedRegion
            )
            val currentState = _uiState.value
            if (currentState.selectedCategoryKey != requestedKey ||
                currentState.sortOrder != requestedSort ||
                currentState.regionFilter != requestedRegion
            ) {
                return@launch
            }
            result.onSuccess { paged ->
                _uiState.update { current ->
                    current.copy(
                        isLoadingMore = false,
                        paginationError = null,
                        articles = (current.articles + paged.articles).distinctBy { it.id },
                        currentPage = paged.currentPage,
                        totalItems = paged.totalItems.coerceAtLeast(current.totalItems),
                        hasMorePages = paged.hasMore
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        paginationError = err.localizedMessage ?: "Unable to load more posts."
                    )
                }
            }
        }
    }

    fun toggleBookmark(article: Article) {
        viewModelScope.launch {
            bookmarkSyncRepository.toggleBookmark(article)
        }
    }

    private companion object {
        const val RESUME_REFRESH_GAP_MS = 3L * 60L * 1000L
    }
}
