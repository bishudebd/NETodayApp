package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.ArticleSortOrder
import com.example.domain.model.CategoryItem
import com.example.presentation.CategoryListViewModel
import com.example.ui.components.ArticleCardSkeleton
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EditorialArticleListCard
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialErrorState
import com.example.ui.components.OfflineCacheNoticeBanner
import com.example.ui.components.RegionalFilterBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDetailScreen(
    category: CategoryItem,
    viewModel: CategoryListViewModel,
    onBack: () -> Unit,
    onSearchClick: () -> Unit,
    onArticleClick: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bookmarkedIds by viewModel.bookmarkedIds.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
    }

    val shouldLoadMore by remember(uiState.hasMorePages, uiState.isLoadingMore, uiState.paginationError) {
        derivedStateOf {
            if (!uiState.hasMorePages || uiState.isLoadingMore || uiState.paginationError != null) {
                false
            } else {
                val total = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 3 && lastVisible >= total - 3
            }
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadMore()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Compact Category Sub-Header (sits cleanly below GlobalHeader with zero extra insets)
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("category_detail_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    CategoryIconBadge(
                        categoryKeyOrSlug = category.key,
                        contentDescription = null,
                        boxSize = 34.dp,
                        iconSize = 18.dp,
                        cornerRadius = 9.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${uiState.sortOrder.label} • ${category.subtitle}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("category_detail_sort")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sort updates",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            ArticleSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(if (order == uiState.sortOrder) "✓ ${order.label}" else order.label)
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        viewModel.setSortOrder(order)
                                    }
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (category.key != "tripura-govt-jobs" && category.key != "northeast-govt-jobs") {
                    item(key = "detail_region_filter") {
                        RegionalFilterBar(
                            selectedRegion = uiState.regionFilter,
                            onSelectRegion = { viewModel.setRegionFilter(it) },
                            testTagPrefix = "detail_region"
                        )
                    }
                }

                if (uiState.isOfflineCache) {
                    item(key = "detail_offline") {
                        OfflineCacheNoticeBanner(modifier = Modifier.padding(horizontal = 0.dp))
                    }
                }

                when {
                    uiState.isLoading -> {
                        items(6) { ArticleCardSkeleton() }
                    }
                    uiState.errorMessage != null && uiState.articles.isEmpty() -> {
                        item(key = "detail_error") {
                            EditorialErrorState(
                                message = uiState.errorMessage ?: stringResource(R.string.error_network_desc),
                                onRetry = { viewModel.refresh() }
                            )
                        }
                    }
                    uiState.articles.isEmpty() -> {
                        item(key = "detail_empty") {
                            EditorialEmptyState(
                                title = "No Posts in ${category.shortTitle}",
                                description = "We could not find any published posts under ${category.title} right now. Pull down to refresh.",
                                actionLabel = stringResource(R.string.action_retry),
                                onActionClick = { viewModel.refresh() }
                            )
                        }
                    }
                    else -> {
                        items(uiState.articles, key = { it.id }) { article ->
                            EditorialArticleListCard(
                                article = article,
                                isBookmarked = article.id in bookmarkedIds,
                                onClick = { onArticleClick(article.id) },
                                onBookmarkClick = { viewModel.toggleBookmark(article) }
                            )
                        }
                        if (uiState.hasMorePages || uiState.paginationError != null) {
                            item(key = "detail_load_more") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (uiState.paginationError != null) {
                                        Text(
                                            text = uiState.paginationError!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    if (uiState.isLoadingMore) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.5.dp
                                        )
                                    } else {
                                        OutlinedButton(
                                            onClick = { viewModel.loadMore() },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("category_detail_load_more"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                if (uiState.paginationError != null) "Retry Loading More"
                                                else "Load More"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
