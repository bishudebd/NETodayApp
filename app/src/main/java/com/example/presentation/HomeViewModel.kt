package com.example.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ArticleRepository
import com.example.data.repository.BookmarkSyncRepository
import com.example.domain.model.Article
import com.example.domain.model.CategoryItem
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.RegionFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class HomeUiState(
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isOfflineCache: Boolean = false,
    val errorMessage: String? = null,
    val paginationError: String? = null,
    val breakingArticle: Article? = null,
    val featuredJobs: List<Article> = emptyList(),
    val latestJobs: List<Article> = emptyList(),
    val tripuraJobs: List<Article> = emptyList(),
    val northeastJobs: List<Article> = emptyList(),
    val centralJobs: List<Article> = emptyList(),
    val bankingJobs: List<Article> = emptyList(),
    val admitCards: List<Article> = emptyList(),
    val examResults: List<Article> = emptyList(),
    val scholarships: List<Article> = emptyList(),
    val educationNews: List<Article> = emptyList(),
    val popularCategories: List<CategoryItem> = NetodayCatalog.allCategories.take(10),
    val latestArticles: List<Article> = emptyList(),
    val currentPage: Int = 1,
    val hasMorePages: Boolean = false,
    val totalArticlesCount: Int = 0,
    val newlyPublishedCount: Int = 0,
    val lastSyncedAtMillis: Long? = null,
    val selectedRegion: RegionFilter = RegionFilter.ALL_INDIA,
    val isSwitchingRegion: Boolean = false
)

class HomeViewModel(
    private val articleRepository: ArticleRepository,
    private val bookmarkSyncRepository: BookmarkSyncRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val bookmarkedIds: StateFlow<Set<Long>> = bookmarkSyncRepository.bookmarkedIds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    private var lastAutoCheckMillis: Long = 0L
    private var loadHomeJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        hydrateCacheThenLoadLive()
        startPeriodicNewPostPolling()
    }

    private fun hydrateCacheThenLoadLive() {
        viewModelScope.launch {
            // Instant local cache hydration if returning user already has cached articles
            val cached = articleRepository.getCachedFeedSnapshot(limit = 18)
            if (cached.isNotEmpty() && _uiState.value.latestArticles.isEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        isInitialLoading = false,
                        isOfflineCache = true,
                        breakingArticle = cached.firstOrNull(),
                        featuredJobs = cached.take(5),
                        latestJobs = cached.drop(1).take(6),
                        latestArticles = cached
                    )
                }
            }
            loadHome(isRefresh = false, forceNetwork = false)
        }
    }

    private fun startPeriodicNewPostPolling() {
        viewModelScope.launch {
            while (isActive) {
                delay(AUTO_SYNC_INTERVAL_MS)
                checkForNewArticlesSilently()
            }
        }
    }

    /**
     * Triggered when the app returns to foreground (ON_RESUME) so newly published
     * WordPress articles automatically appear without manual refresh.
     */
    fun onScreenResumed() {
        val now = System.currentTimeMillis()
        if (now - lastAutoCheckMillis >= FOREGROUND_SYNC_MIN_GAP_MS) {
            viewModelScope.launch {
                checkForNewArticlesSilently()
            }
        }
    }

    fun dismissNewArticlesBanner() {
        _uiState.update { it.copy(newlyPublishedCount = 0) }
    }

    fun selectRegion(region: RegionFilter) {
        if (_uiState.value.selectedRegion == region) return
        loadMoreJob?.cancel()
        _uiState.update {
            it.copy(
                selectedRegion = region,
                isSwitchingRegion = true,
                isLoadingMore = false,
                errorMessage = null,
                paginationError = null,
                newlyPublishedCount = 0
            )
        }
        loadHome(isRefresh = false, forceNetwork = false, regionOverride = region)
    }

    fun refresh() {
        loadHome(isRefresh = true, forceNetwork = true)
    }

    fun loadHome(
        isRefresh: Boolean,
        forceNetwork: Boolean = isRefresh,
        regionOverride: RegionFilter? = null
    ) {
        val activeRegion = regionOverride ?: _uiState.value.selectedRegion
        loadMoreJob?.cancel()
        loadHomeJob?.cancel()
        loadHomeJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isInitialLoading = !isRefresh && !state.isSwitchingRegion && state.latestArticles.isEmpty(),
                    isRefreshing = isRefresh,
                    isLoadingMore = false,
                    errorMessage = null,
                    paginationError = null,
                    newlyPublishedCount = if (isRefresh) 0 else state.newlyPublishedCount
                )
            }

            val (categories, latestResult) = coroutineScope {
                val catsDeferred = async {
                    articleRepository.getResolvedCategories(forceRefresh = isRefresh)
                }
                val latestDeferred = async {
                    articleRepository.fetchLatestPosts(
                        page = 1,
                        perPage = 18,
                        regionFilter = activeRegion,
                        forceRefresh = forceNetwork
                    )
                }
                catsDeferred.await() to latestDeferred.await()
            }

            // Ignore stale response if the user switched region while request was in flight
            if (_uiState.value.selectedRegion != activeRegion) return@launch

            if (latestResult.isFailure) {
                val err = latestResult.exceptionOrNull()?.localizedMessage
                    ?: "Unable to load latest updates from NEToday.in"
                _uiState.update {
                    it.copy(
                        isInitialLoading = false,
                        isRefreshing = false,
                        isSwitchingRegion = false,
                        errorMessage = err
                    )
                }
                return@launch
            }

            val paged = latestResult.getOrThrow()
            val allLatest = paged.articles
            val breaking = allLatest.firstOrNull()
            val featured = allLatest.take(5)
            val latestJobList = allLatest.drop(1).take(6)

            val popularSorted = categories
                .sortedByDescending { it.postCount }
                .take(10)

            val now = System.currentTimeMillis()
            if (!paged.isFromCache) {
                lastAutoCheckMillis = now
            }

            _uiState.update {
                it.copy(
                    isInitialLoading = false,
                    isRefreshing = false,
                    isSwitchingRegion = false,
                    isOfflineCache = paged.isFromCache,
                    errorMessage = null,
                    paginationError = null,
                    breakingArticle = breaking,
                    featuredJobs = featured,
                    latestJobs = latestJobList,
                    popularCategories = popularSorted,
                    latestArticles = allLatest,
                    currentPage = paged.currentPage,
                    hasMorePages = paged.hasMore,
                    totalArticlesCount = paged.totalItems,
                    lastSyncedAtMillis = if (!paged.isFromCache) now else it.lastSyncedAtMillis
                )
            }

            if (activeRegion == RegionFilter.ALL_INDIA) {
                loadCategoryRails(categories = categories, forceRefresh = forceNetwork)
            }
        }
    }

    private suspend fun checkForNewArticlesSilently() {
        val current = _uiState.value
        if (current.isInitialLoading || current.isRefreshing || current.isSwitchingRegion) return
        lastAutoCheckMillis = System.currentTimeMillis()
        val activeRegion = current.selectedRegion

        val knownIds = current.latestArticles.map { it.id }.toSet()
        val checkResult = articleRepository.checkForNewPosts(
            knownTopIds = knownIds,
            perPage = 18,
            regionFilter = activeRegion
        )
        checkResult.onSuccess { delta ->
            if (_uiState.value.selectedRegion != activeRegion) return@onSuccess
            val paged = delta.latestPage
            if (paged.isFromCache || paged.articles.isEmpty()) return@onSuccess

            val now = System.currentTimeMillis()
            val mergedLatest = (paged.articles + current.latestArticles).distinctBy { it.id }
            val newCount = delta.newArticles.size

            _uiState.update { state ->
                state.copy(
                    isOfflineCache = false,
                    errorMessage = null,
                    breakingArticle = mergedLatest.firstOrNull(),
                    featuredJobs = mergedLatest.take(5),
                    latestJobs = mergedLatest.drop(1).take(6),
                    latestArticles = mergedLatest,
                    hasMorePages = state.hasMorePages || paged.hasMore,
                    totalArticlesCount = paged.totalItems.coerceAtLeast(mergedLatest.size),
                    newlyPublishedCount = if (newCount > 0) state.newlyPublishedCount + newCount else state.newlyPublishedCount,
                    lastSyncedAtMillis = now
                )
            }

            if (newCount > 0 && activeRegion == RegionFilter.ALL_INDIA) {
                val categories = articleRepository.getResolvedCategories(forceRefresh = true)
                loadCategoryRails(categories = categories, forceRefresh = true)
            }
        }
    }

    private suspend fun loadCategoryRails(categories: List<CategoryItem>, forceRefresh: Boolean) {
        coroutineScope {
            val tripuraCat = categories.firstOrNull { it.key == "tripura-govt-jobs" }
            val northeastCat = categories.firstOrNull { it.key == "northeast-govt-jobs" }
            val centralCat = categories.firstOrNull { it.key == "central-govt-jobs" }
            val bankingCat = categories.firstOrNull { it.key == "banking-jobs" }
            val admitCat = categories.firstOrNull { it.key == "admit-cards" }
            val resultsCat = categories.firstOrNull { it.key == "exam-results" }
            val scholarshipCat = categories.firstOrNull { it.key == "scholarships" }
            val educationCat = categories.firstOrNull { it.key == "education-updates" }

            val tripuraDef = async { fetchSection(tripuraCat, forceRefresh, perPage = 15) }
            val northeastDef = async { fetchSection(northeastCat, forceRefresh) }
            val centralDef = async { fetchSection(centralCat, forceRefresh) }
            val bankingDef = async { fetchSection(bankingCat, forceRefresh) }
            val admitDef = async { fetchSection(admitCat, forceRefresh, perPage = 15) }
            val resultsDef = async { fetchSection(resultsCat, forceRefresh) }
            val scholarshipDef = async { fetchSection(scholarshipCat, forceRefresh) }
            val educationDef = async { fetchSection(educationCat, forceRefresh) }

            _uiState.update { state ->
                state.copy(
                    tripuraJobs = tripuraDef.await().ifEmpty { state.tripuraJobs },
                    northeastJobs = northeastDef.await().ifEmpty { state.northeastJobs },
                    centralJobs = centralDef.await().ifEmpty { state.centralJobs },
                    bankingJobs = bankingDef.await().ifEmpty { state.bankingJobs },
                    admitCards = admitDef.await().ifEmpty { state.admitCards },
                    examResults = resultsDef.await().ifEmpty { state.examResults },
                    scholarships = scholarshipDef.await().ifEmpty { state.scholarships },
                    educationNews = educationDef.await().ifEmpty { state.educationNews }
                )
            }
        }
    }

    private suspend fun fetchSection(
        category: CategoryItem?,
        forceRefresh: Boolean,
        perPage: Int = 6
    ): List<Article> {
        if (category == null) return emptyList()
        return articleRepository.fetchCategoryPosts(
            category = category,
            page = 1,
            perPage = perPage,
            forceRefresh = forceRefresh
        ).getOrNull()?.articles.orEmpty()
    }

    fun loadMoreLatest() {
        val current = _uiState.value
        if (current.isLoadingMore || !current.hasMorePages) return
        val nextPage = current.currentPage + 1
        val activeRegion = current.selectedRegion

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, paginationError = null) }
            val result = articleRepository.fetchLatestPosts(
                page = nextPage,
                perPage = 15,
                regionFilter = activeRegion
            )
            if (_uiState.value.selectedRegion != activeRegion) return@launch
            result.onSuccess { paged ->
                _uiState.update { state ->
                    val merged = (state.latestArticles + paged.articles).distinctBy { it.id }
                    state.copy(
                        isLoadingMore = false,
                        paginationError = null,
                        latestArticles = merged,
                        currentPage = paged.currentPage,
                        hasMorePages = paged.hasMore
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingMore = false,
                        paginationError = err.localizedMessage ?: "Could not load older articles."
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
        const val FOREGROUND_SYNC_MIN_GAP_MS = 45_000L
        const val AUTO_SYNC_INTERVAL_MS = 3L * 60L * 1000L
    }
}
