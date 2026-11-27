package com.example.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ArticleRepository
import com.example.data.repository.NotificationHistoryRepository
import com.example.domain.model.NotificationHistoryItem
import com.example.notifications.DeepLinkParser
import com.example.notifications.NetodayDeepLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NotificationHistoryViewModel(
    private val historyRepository: NotificationHistoryRepository,
    private val articleRepository: ArticleRepository
) : ViewModel() {

    val history: StateFlow<List<NotificationHistoryItem>> =
        historyRepository.observeHistory(limit = 100)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val unreadCount: StateFlow<Int> =
        historyRepository.observeUnreadCount()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = 0
            )

    private val _resolvingItemId = MutableStateFlow<String?>(null)
    val resolvingItemId: StateFlow<String?> = _resolvingItemId.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun markAsRead(id: String) {
        viewModelScope.launch {
            historyRepository.markAsRead(id)
        }
    }

    fun markAllAsRead() {
        viewModelScope.launch {
            historyRepository.markAllAsRead()
        }
    }

    fun deleteNotification(id: String) {
        viewModelScope.launch {
            historyRepository.deleteNotification(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyRepository.clearAllHistory()
        }
    }

    /**
     * Marks the notification read and opens the target WordPress article or category desk.
     * Supports both online slug resolution and offline cached article fallback.
     */
    fun openNotification(
        item: NotificationHistoryItem,
        onOpenArticle: (Long) -> Unit,
        onOpenCategory: (String) -> Unit,
        onOpenTrustedUrl: (String) -> Unit
    ) {
        viewModelScope.launch {
            historyRepository.markAsRead(item.id)

            if (item.articleId != null && item.articleId > 0L) {
                onOpenArticle(item.articleId)
                return@launch
            }

            if (!item.articleUrl.isNullOrBlank()) {
                val parsed = DeepLinkParser.parseFromUrl(item.articleUrl)
                when (parsed) {
                    is NetodayDeepLink.ArticleById -> {
                        onOpenArticle(parsed.articleId)
                        return@launch
                    }
                    is NetodayDeepLink.CategoryByKey -> {
                        onOpenCategory(parsed.categoryKey)
                        return@launch
                    }
                    is NetodayDeepLink.ArticleByUrl -> {
                        _resolvingItemId.value = item.id
                        val resolvedId = articleRepository.resolveArticleIdFromUrl(parsed.url)
                        _resolvingItemId.value = null
                        if (resolvedId != null && resolvedId > 0L) {
                            onOpenArticle(resolvedId)
                        } else {
                            onOpenTrustedUrl(parsed.url)
                        }
                        return@launch
                    }
                    NetodayDeepLink.None -> Unit
                }
            }

            if (!item.categoryKey.isNullOrBlank()) {
                onOpenCategory(item.categoryKey)
                return@launch
            }

            _statusMessage.value = "This alert does not have an attached article link."
        }
    }
}
