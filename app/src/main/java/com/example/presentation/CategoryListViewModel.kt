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

    private val _uiState = MutableStateFlow(
        CategoryHubUiState(
            categories = defaultCategories,
            selectedCategoryKey = initialCategoryKey ?: defaultCategories.first().key
        )
    )
    val uiState: StateFlow<CategoryHubUiState> = _uiState.asStateFlow()

    val bookmarkedIds: StateFlow<Set<Long>> = bookmarkSyncRepository.bookmarkedIds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    private var lastLoadedAtMillis: Long = 0L

    init {
        viewModelScope.launch {
            val resolved = articleRepository.getResolvedCategories()
                .filter { it.group == group }
            if (resolved.isNotEmpty()) {
                _uiState.update { it.copy(categories = resolved) }
            }
            loadCategoryPosts(isRefresh = false, forceRefresh = true)
        }
    }

    fun onScreenResumed() {
        val now = System.currentTimeMillis()
        if (now - lastLoadedAtMillis >= 60_000L && !_uiState.value.isLoading && !_uiState.value.isRefreshing) {
            loadCategoryPosts(isRefresh = false, forceRefresh = true)
        }
    }

    fun selectCategory(categoryKey: String) {
        if (_uiState.value.selectedCategoryKey == categoryKey && _uiState.value.articles.isNotEmpty()) return
        val cat = _uiState.value.categories.firstOrNull { it.key == categoryKey }
        if (cat != null) {
            analytics.logCategoryOpened(cat.key, cat.title)
        }
        _uiState.update {
            it.copy(
                selectedCategoryKey = categoryKey,
                articles = emptyList(),
                currentPage = 1,
                totalItems = 0,
                hasMorePages = false,
                errorMessage = null,
                paginationError = null
            )
        }
        loadCategoryPosts(isRefresh = false, forceRefresh = false)
    }

    fun setSortOrder(sortOrder: ArticleSortOrder) {
        if (_uiState.value.sortOrder == sortOrder) return
        _uiState.update {
            it.copy(
                sortOrder = sortOrder,
                currentPage = 1,
                hasMorePages = false,
                paginationError = null
            )
        }
        loadCategoryPosts(isRefresh = false, forceRefresh = false)
    }

    fun setRegionFilter(region: RegionFilter) {
        if (_uiState.value.regionFilter == region) return
        _uiState.update {
            it.copy(
                regionFilter = region,
                articles = emptyList(),
                currentPage = 1,
                totalItems = 0,
                hasMorePages = false,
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

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.articles.isEmpty(),
                    isRefreshing = isRefresh,
                    errorMessage = null,
                    paginationError = null
                )
            }

            if (forceRefresh) {
                val refreshedCategories = articleRepository.getResolvedCategories(forceRefresh = true)
                    .filter { it.group == group }
                if (refreshedCategories.isNotEmpty()) {
                    _uiState.update { it.copy(categories = refreshedCategories) }
                }
            }

            val latestSelected = _uiState.value.categories.firstOrNull { it.key == selected.key } ?: selected
            val result = articleRepository.fetchCategoryPosts(
                category = latestSelected,
                page = 1,
                perPage = 15,
                sortOrder = state.sortOrder,
                regionFilter = state.regionFilter,
                forceRefresh = forceRefresh
            )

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
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = err.localizedMessage ?: "Failed to load ${selected.title}"
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoadingMore || !state.hasMorePages) return
        val selected = state.categories.firstOrNull { it.key == state.selectedCategoryKey } ?: return
        val nextPage = state.currentPage + 1

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, paginationError = null) }
            val result = articleRepository.fetchCategoryPosts(
                category = selected,
                page = nextPage,
                perPage = 15,
                sortOrder = state.sortOrder,
                regionFilter = state.regionFilter
            )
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
}
