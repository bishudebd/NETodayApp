package com.example.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ArticleRepository
import com.example.data.repository.BookmarkSyncRepository
import com.example.data.repository.NotificationHistoryRepository
import com.example.domain.model.Article
import com.example.domain.model.JobDetailSections
import com.example.domain.model.NotificationTopic
import com.example.domain.parser.HtmlArticleParser
import com.example.firebase.NetodayAnalytics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ArticleDetailUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val article: Article? = null,
    val parsedSections: JobDetailSections = JobDetailSections(),
    val estimatedReadMinutes: Int = 2,
    val relatedArticles: List<Article> = emptyList(),
    val errorMessage: String? = null
)

class ArticleDetailViewModel(
    private val articleId: Long,
    private val articleRepository: ArticleRepository,
    private val bookmarkSyncRepository: BookmarkSyncRepository,
    private val analytics: NetodayAnalytics,
    private val notificationHistoryRepository: NotificationHistoryRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArticleDetailUiState())
    val uiState: StateFlow<ArticleDetailUiState> = _uiState.asStateFlow()

    val bookmarkedIds: StateFlow<Set<Long>> = bookmarkSyncRepository.bookmarkedIds
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    init {
        loadArticle(isRefresh = false)
    }

    fun refresh() {
        loadArticle(isRefresh = true)
    }

    fun loadArticle(isRefresh: Boolean = false) {
        viewModelScope.launch {
            // Instant local cache render so article opens immediately while live WordPress HTML syncs
            if (!isRefresh && _uiState.value.article == null) {
                val cached = articleRepository.getCachedArticleById(articleId)
                if (cached != null) {
                    applyArticle(cached, isLoading = false, isRefreshing = false)
                } else {
                    _uiState.update { it.copy(isLoading = true, errorMessage = null) }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = !isRefresh && it.article == null,
                        isRefreshing = isRefresh,
                        errorMessage = null
                    )
                }
            }

            val result = articleRepository.getArticleDetail(
                articleId = articleId,
                forceRefresh = isRefresh
            )
            result.onSuccess { article ->
                applyArticle(article, isLoading = false, isRefreshing = false)
                analytics.logArticleViewed(article.id, article.title, article.categoryName)
                val related = articleRepository.fetchRelatedArticles(article)
                _uiState.update { it.copy(relatedArticles = related) }
            }.onFailure { err ->
                // Offline notification fallback: if opened from an alert while offline and not yet cached,
                // render the saved notification headline & summary cleanly until the user reconnects.
                val fallbackFromNotification = if (_uiState.value.article == null) {
                    notificationHistoryRepository?.findLatestByArticleId(articleId)
                } else null

                if (fallbackFromNotification != null) {
                    val topicTitle = NotificationTopic.entries
                        .firstOrNull { it.topicKey == fallbackFromNotification.topicKey }
                        ?.title ?: "NEToday Alert"
                    val offlineStub = Article(
                        id = articleId,
                        title = fallbackFromNotification.title,
                        excerpt = fallbackFromNotification.body,
                        contentHtml = "<p>${fallbackFromNotification.body}</p><p>You are currently offline. Pull down to refresh once connected to load the full WordPress notification, tables, and official application links.</p>",
                        link = fallbackFromNotification.articleUrl ?: "https://netoday.in/?p=$articleId",
                        featuredImageUrl = fallbackFromNotification.imageUrl,
                        publishedDate = "",
                        modifiedDate = "",
                        categoryIds = emptyList(),
                        categoryName = topicTitle,
                        categorySlug = fallbackFromNotification.categoryKey ?: "jobs",
                        authorName = "NEToday Alert Desk"
                    )
                    applyArticle(offlineStub, isLoading = false, isRefreshing = false)
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = if (state.article == null) {
                                err.localizedMessage ?: "Unable to load article details."
                            } else null
                        )
                    }
                }
            }
        }
    }

    private suspend fun applyArticle(article: Article, isLoading: Boolean, isRefreshing: Boolean) {
        val (sections, readMins) = withContext(Dispatchers.Default) {
            val parsed = HtmlArticleParser.parseJobArticle(article.contentHtml)
            val plainWordCount = HtmlArticleParser.stripHtml(article.contentHtml)
                .split(Regex("\\s+"))
                .count { it.isNotBlank() }
            val mins = (plainWordCount / 190).coerceAtLeast(1)
            parsed to mins
        }

        _uiState.update {
            it.copy(
                isLoading = isLoading,
                isRefreshing = isRefreshing,
                article = article,
                parsedSections = sections,
                estimatedReadMinutes = readMins,
                errorMessage = null
            )
        }
    }

    fun toggleBookmark() {
        val current = _uiState.value.article ?: return
        viewModelScope.launch {
            bookmarkSyncRepository.toggleBookmark(current)
        }
    }

    fun toggleBookmarkFor(article: Article) {
        viewModelScope.launch {
            bookmarkSyncRepository.toggleBookmark(article)
        }
    }

    fun logExternalLinkClick(linkType: String) {
        val current = _uiState.value.article ?: return
        analytics.logExternalApplyClick(current.id, linkType)
    }
}
