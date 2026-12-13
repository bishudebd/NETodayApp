package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import com.example.ui.components.CategoryIconMapper
import com.example.ui.components.EditorialArticleListCard
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialErrorState
import com.example.ui.components.OfflineCacheNoticeBanner
import com.example.ui.components.RegionalFilterBar
import com.example.ui.components.categoryColorsFor
import com.example.ui.components.pressScale
import com.example.ui.components.rememberPressInteractionSource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryHubScreen(
    hubTitle: String,
    hubSubtitle: String,
    viewModel: CategoryListViewModel,
    onSearchClick: () -> Unit,
    onArticleClick: (Long) -> Unit,
    onOpenDedicatedCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bookmarkedIds by viewModel.bookmarkedIds.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }
    var showAllCategoriesGrid by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
    }

    val shouldLoadMore by remember(uiState.hasMorePages, uiState.isLoadingMore, uiState.paginationError, showAllCategoriesGrid) {
        derivedStateOf {
            if (showAllCategoriesGrid || !uiState.hasMorePages || uiState.isLoadingMore || uiState.paginationError != null) {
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

    val selectedCategory = uiState.categories.firstOrNull { it.key == uiState.selectedCategoryKey }
        ?: uiState.categories.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Compact Section Controls Bar (sits cleanly below GlobalHeader)
        Surface(
            color = MaterialTheme.colorScheme.surface
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = hubTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = hubSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (showAllCategoriesGrid) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            IconButton(
                                onClick = { showAllCategoriesGrid = !showAllCategoriesGrid },
                                modifier = Modifier.testTag("toggle_category_directory")
                            ) {
                                Icon(
                                    imageVector = if (showAllCategoriesGrid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                    contentDescription = "Toggle all categories directory",
                                    tint = if (showAllCategoriesGrid) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Box {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ) {
                                IconButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.testTag("sort_articles_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = "Sort articles",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                ArticleSortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (order == uiState.sortOrder) "✓ ${order.label}" else order.label
                                            )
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
                }

                // Category Filter Chips Strip
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.categories, key = { it.key }) { cat ->
                        val isSelected = cat.key == uiState.selectedCategoryKey && !showAllCategoriesGrid
                        val (_, catInk) = categoryColorsFor(cat.key)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                showAllCategoriesGrid = false
                                viewModel.selectCategory(cat.key)
                            },
                            label = {
                                Text(
                                    text = cat.shortTitle,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = CategoryIconMapper.iconFor(cat.key),
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else catInk,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.testTag("filter_chip_${cat.key}")
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize()
        ) {
            AnimatedContent(
                targetState = showAllCategoriesGrid,
                transitionSpec = {
                    fadeIn(animationSpec = tween(210)) togetherWith fadeOut(animationSpec = tween(160))
                },
                label = "category_hub_mode"
            ) { isGridMode ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isGridMode) {
                    item(key = "directory_heading") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "All Desks & Categories",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${uiState.categories.size} TOTAL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    items(uiState.categories.chunked(2), key = { row -> "dir_row_${row.first().key}" }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { category ->
                                CategoryDirectoryGridCard(
                                    category = category,
                                    onClick = { onOpenDedicatedCategory(category.key) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    // Active Category Summary Banner
                    selectedCategory?.let { cat ->
                        item(key = "selected_cat_banner") {
                            Surface(
                                onClick = { onOpenDedicatedCategory(cat.key) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shadowElevation = 1.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CategoryIconBadge(
                                        categoryKeyOrSlug = cat.key,
                                        contentDescription = cat.title,
                                        boxSize = 46.dp,
                                        iconSize = 23.dp,
                                        cornerRadius = 13.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cat.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = cat.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = uiState.sortOrder.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (cat.key != "tripura-govt-jobs" && cat.key != "northeast-govt-jobs") {
                            item(key = "hub_region_filter") {
                                RegionalFilterBar(
                                    selectedRegion = uiState.regionFilter,
                                    onSelectRegion = { viewModel.setRegionFilter(it) },
                                    testTagPrefix = "hub_region"
                                )
                            }
                        }
                    }

                    if (uiState.isOfflineCache) {
                        item(key = "cat_offline") {
                            OfflineCacheNoticeBanner(modifier = Modifier.padding(horizontal = 0.dp))
                        }
                    }

                    when {
                        uiState.isLoading -> {
                            items(5) { ArticleCardSkeleton() }
                        }
                        uiState.errorMessage != null && uiState.articles.isEmpty() -> {
                            item(key = "cat_error") {
                                EditorialErrorState(
                                    message = uiState.errorMessage ?: stringResource(R.string.error_network_desc),
                                    onRetry = { viewModel.refresh() }
                                )
                            }
                        }
                        uiState.articles.isEmpty() -> {
                            item(key = "cat_empty") {
                                EditorialEmptyState(
                                    title = "No Updates Found Yet",
                                    description = "No live notifications matched ${selectedCategory?.title ?: "this category"} right now. Pull down to refresh or browse all categories.",
                                    actionLabel = "Browse All Categories",
                                    onActionClick = { showAllCategoriesGrid = true }
                                )
                            }
                        }
                        else -> {
                            items(uiState.articles, key = { it.id }) { article ->
                                EditorialArticleListCard(
                                    article = article,
                                    isBookmarked = article.id in bookmarkedIds,
                                    onClick = { onArticleClick(article.id) },
                                    onBookmarkClick = { viewModel.toggleBookmark(article) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                            if (uiState.hasMorePages || uiState.paginationError != null) {
                                item(key = "cat_load_more") {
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
                                                    .testTag("category_load_more_button"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(
                                                    if (uiState.paginationError != null) "Retry Loading More"
                                                    else "Load More Articles"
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
    }
}

@Composable
private fun CategoryDirectoryGridCard(
    category: CategoryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = rememberPressInteractionSource()
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .pressScale(interactionSource, pressedScale = 0.965f)
            .testTag("directory_card_${category.key}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                CategoryIconBadge(
                    categoryKeyOrSlug = category.key,
                    contentDescription = category.title,
                    boxSize = 42.dp,
                    iconSize = 21.dp,
                    cornerRadius = 12.dp
                )
                if (category.postCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(7.dp)
                    ) {
                        Text(
                            text = "${category.postCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = category.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
