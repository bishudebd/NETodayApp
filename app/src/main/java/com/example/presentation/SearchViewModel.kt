package com.example.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ArticleRepository
import com.example.data.repository.BookmarkSyncRepository
import com.example.domain.model.Article
import com.example.domain.model.CategoryItem
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.RegionFilter
import com.example.firebase.NetodayAnalytics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val regionFilter: RegionFilter = RegionFilter.ALL_INDIA,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasSearched: Boolean = false,
    val isOfflineCache: Boolean = false,
    val errorMessage: String? = null,
    val paginationError: String? = null,
    val articleResults: List<Article> = emptyList(),
    val currentPage: Int = 1,
    val totalResults: Int = 0,
    val hasMorePages: Boolean = false,
    val matchingCategories: List<CategoryItem> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val popularSearches: List<String> = listOf(
        "Tripura Govt Jobs",
        "TPSC",
        "TRBT",
        "Admit Card",
        "SSC",
        "Railway",
        "Banking",
        "Scholarship",
        "Result",
        "Tripura Police"
    )
)

class SearchViewModel(
    private val articleRepository: ArticleRepository,
    private val bookmarkSyncRepository: BookmarkSyncRepository,
    private val analytics: NetodayAnalytics
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val recentSearches: StateFlow<List<String>> = articleRepository.observeRecentSearches()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    val bookmarkedIds: StateFlow<Set<Long>> = bookmarkSyncRepository.bookmarkedIds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    private var resolvedCategories: List<CategoryItem> = NetodayCatalog.allCategories
    private var debounceJob: Job? = null
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        viewModelScope.launch {
            resolvedCategories = articleRepository.getResolvedCategories()
        }
    }

    fun onQueryChanged(newQuery: String) {
        val trimmed = newQuery.trim()
        val matchedCats = if (trimmed.isBlank()) {
            emptyList()
        } else {
            findMatchingCategories(trimmed)
        }

        val suggestions = if (trimmed.length >= 2) {
            (
                resolvedCategories.map { it.title } +
                    _uiState.value.popularSearches
                )
                .distinct()
                .filter { it.contains(trimmed, ignoreCase = true) && !it.equals(trimmed, ignoreCase = true) }
                .take(5)
        } else {
            emptyList()
        }

        _uiState.update {
            it.copy(
                query = newQuery,
                matchingCategories = matchedCats,
                suggestions = suggestions,
                hasSearched = if (trimmed.isBlank()) false else it.hasSearched,
                isSearching = if (trimmed.isBlank()) false else it.isSearching,
                isLoadingMore = false,
                articleResults = if (trimmed.isBlank()) emptyList() else it.articleResults,
                currentPage = if (trimmed.isBlank()) 1 else it.currentPage,
                totalResults = if (trimmed.isBlank()) 0 else it.totalResults,
                hasMorePages = if (trimmed.isBlank()) false else it.hasMorePages,
                errorMessage = null,
                paginationError = null
            )
        }

        debounceJob?.cancel()
        loadMoreJob?.cancel()
        if (trimmed.isBlank()) {
            searchJob?.cancel()
        } else if (trimmed.length >= 2) {
            debounceJob = viewModelScope.launch {
                delay(400L)
                launchSearch(trimmed, saveToHistory = false, forceRefresh = false)
            }
        }
    }

    fun submitSearch(rawQuery: String = _uiState.value.query, forceRefresh: Boolean = true) {
        val trimmed = rawQuery.trim()
        if (trimmed.isBlank()) return
        debounceJob?.cancel()
        loadMoreJob?.cancel()
        _uiState.update { it.copy(query = trimmed, suggestions = emptyList(), isLoadingMore = false) }
        launchSearch(trimmed, saveToHistory = true, forceRefresh = forceRefresh)
    }

    fun setRegionFilter(region: RegionFilter) {
        if (_uiState.value.regionFilter == region) return
        debounceJob?.cancel()
        loadMoreJob?.cancel()
        _uiState.update { it.copy(regionFilter = region, isLoadingMore = false) }
        val trimmed = _uiState.value.query.trim()
        if (trimmed.length >= 2) {
            launchSearch(trimmed, saveToHistory = false, forceRefresh = false)
        }
    }

    private fun launchSearch(
        query: String,
        saveToHistory: Boolean,
        forceRefresh: Boolean
    ) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(query, saveToHistory = saveToHistory, forceRefresh = forceRefresh)
        }
    }

    fun loadMoreResults() {
        val current = _uiState.value
        val trimmed = current.query.trim()
        if (trimmed.isBlank() || current.isLoadingMore || !current.hasMorePages) return
        val requestedRegion = current.regionFilter
        val nextPage = current.currentPage + 1

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, paginationError = null) }
            val result = articleRepository.searchPosts(
                query = trimmed,
                page = nextPage,
                perPage = 15,
                regionFilter = requestedRegion
            )
            val afterState = _uiState.value
            if (afterState.query.trim() != trimmed || afterState.regionFilter != requestedRegion) {
                return@launch
            }
            result.onSuccess { paged ->
                _uiState.update { state ->
                    val merged = (state.articleResults + paged.articles).distinctBy { it.id }
                    state.copy(
                        isLoadingMore = false,
                        paginationError = null,
                        articleResults = merged,
                        currentPage = paged.currentPage,
                        totalResults = paged.totalItems.coerceAtLeast(merged.size),
                        hasMorePages = paged.hasMore
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        paginationError = err.localizedMessage ?: "Unable to load more search results."
                    )
                }
            }
        }
    }

    private suspend fun executeSearch(
        query: String,
        saveToHistory: Boolean,
        forceRefresh: Boolean
    ) {
        _uiState.update {
            it.copy(
                isSearching = true,
                errorMessage = null,
                paginationError = null
            )
        }
        if (saveToHistory) {
            articleRepository.saveRecentSearch(query)
            analytics.logSearch(query)
        }

        val requestedRegion = _uiState.value.regionFilter
        val matchedCats = findMatchingCategories(query)
        val result = articleRepository.searchPosts(
            query = query,
            page = 1,
            perPage = 15,
            regionFilter = requestedRegion,
            forceRefresh = forceRefresh
        )
        if (_uiState.value.query.trim() != query || _uiState.value.regionFilter != requestedRegion) {
            return
        }
        result.onSuccess { paged ->
            _uiState.update {
                it.copy(
                    isSearching = false,
                    hasSearched = true,
                    isOfflineCache = paged.isFromCache,
                    articleResults = paged.articles,
                    currentPage = paged.currentPage,
                    totalResults = paged.totalItems,
                    hasMorePages = paged.hasMore,
                    matchingCategories = matchedCats,
                    errorMessage = null,
                    paginationError = null
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isSearching = false,
                    hasSearched = true,
                    matchingCategories = matchedCats,
                    errorMessage = err.localizedMessage ?: "Search failed. Please try again."
                )
            }
        }
    }

    private fun findMatchingCategories(query: String): List<CategoryItem> {
        return resolvedCategories.filter { cat ->
            cat.title.contains(query, ignoreCase = true) ||
                cat.subtitle.contains(query, ignoreCase = true) ||
                cat.searchKeywords.any { it.contains(query, ignoreCase = true) }
        }
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch {
            articleRepository.removeRecentSearch(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            articleRepository.clearRecentSearches()
        }
    }

    fun toggleBookmark(article: Article) {
        viewModelScope.launch {
            bookmarkSyncRepository.toggleBookmark(article)
        }
    }
}
