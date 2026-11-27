package com.example.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.BookmarkSyncRepository
import com.example.domain.model.Article
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SavedViewModel(
    private val bookmarkSyncRepository: BookmarkSyncRepository
) : ViewModel() {

    val savedArticles: StateFlow<List<Article>> = bookmarkSyncRepository.bookmarkedArticles
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList()
        )

    fun removeBookmark(articleId: Long) {
        viewModelScope.launch {
            bookmarkSyncRepository.removeBookmarkById(articleId)
        }
    }
}
