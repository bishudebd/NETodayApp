package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.WbSunny
import com.example.R
import com.example.ads.AdPlacement
import com.example.ads.AdSlotManager
import com.example.domain.model.Article
import com.example.domain.model.HomeLayoutStyle
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.RegionFilter
import com.example.domain.model.SignedInUser
import com.example.notifications.MorningScheduleCalculator
import com.example.presentation.HomeUiState
import com.example.presentation.HomeViewModel
import com.example.ui.components.ArticleCardSkeleton
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialErrorState
import com.example.ui.components.HomeDashboardSkeleton
import com.example.ui.components.OptionalAdSlot
import com.example.ui.components.RegionalFilterBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    adSlotManager: AdSlotManager,
    onSearchClick: () -> Unit,
    onArticleClick: (Long) -> Unit,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    homeLayoutStyle: HomeLayoutStyle = HomeLayoutStyle.BENTO,
    signedInUser: SignedInUser? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bookmarkedIds by viewModel.bookmarkedIds.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableStateOf(DemoTabFilter.LATEST) }
    var currentHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    val showMorningBanner = MorningScheduleCalculator.shouldShowHomeMorningBanner(currentHour)

    LaunchedEffect(homeLayoutStyle) {
        listState.scrollToItem(0)
    }

    // Automatically hide the Good Morning banner at 9:00 AM local time even if the screen stays open
    LaunchedEffect(currentHour) {
        val hideDelayMillis = MorningScheduleCalculator.millisUntilMorningBannerHide(
            nowMillis = System.currentTimeMillis()
        )
        if (hideDelayMillis != null) {
            delay(hideDelayMillis)
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }

    // Keep Tabs layout active tab synced with region filter
    LaunchedEffect(uiState.selectedRegion) {
        if (selectedTab.region != null && selectedTab.region != uiState.selectedRegion) {
            selectedTab = when (uiState.selectedRegion) {
                RegionFilter.ALL_INDIA -> DemoTabFilter.LATEST
                RegionFilter.TRIPURA -> DemoTabFilter.TRIPURA
                RegionFilter.NORTHEAST -> DemoTabFilter.NORTHEAST
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        viewModel.onScreenResumed()
    }

    val shouldLoadMore by remember(
        uiState.hasMorePages,
        uiState.isLoadingMore,
        uiState.paginationError,
        homeLayoutStyle,
        selectedTab
    ) {
        derivedStateOf {
            val isCategoryTab = homeLayoutStyle == HomeLayoutStyle.TABS && selectedTab.categoryKey != null
            if (isCategoryTab || !uiState.hasMorePages || uiState.isLoadingMore || uiState.paginationError != null) {
                false
            } else {
                val total = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 5 && lastVisible >= total - 3
            }
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadMoreLatest()
        }
    }

    val bentoQuickCategories = remember {
        listOf("tripura-govt-jobs", "admit-cards", "exam-results", "central-govt-jobs")
            .mapNotNull { NetodayCatalog.findByKey(it) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (homeLayoutStyle == HomeLayoutStyle.TABS) {
            EditorialUnderlineTabStrip(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    selectedTab = tab
                    tab.region?.let { viewModel.selectRegion(it) }
                    scope.launch { listState.scrollToItem(0) }
                }
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = { viewModel.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("home_feed_list"),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(
                        if (homeLayoutStyle == HomeLayoutStyle.TABS) 0.dp else 14.dp
                    )
                ) {
                    if (showMorningBanner) {
                        item(key = "home_welcome_banner") {
                            HomeWelcomeBanner(
                                currentHour = currentHour,
                                firstName = signedInUser?.displayName,
                                latestCount = uiState.latestArticles.size,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = if (homeLayoutStyle == HomeLayoutStyle.TABS) 10.dp else 0.dp
                                )
                            )
                        }
                    }

                    // Layout-specific top controls
                    when (homeLayoutStyle) {
                        HomeLayoutStyle.MINIMAL -> {
                            item(key = "min_filters") {
                                MinimalFilterPillStrip(
                                    selectedRegion = uiState.selectedRegion,
                                    onSelectRegion = { viewModel.selectRegion(it) },
                                    onCategoryClick = onCategoryClick
                                )
                            }
                        }

                        HomeLayoutStyle.BENTO -> {
                            item(key = "bento_search") {
                                PillSearchTrigger(
                                    onClick = onSearchClick,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            item(key = "bento_four") {
                                BentoQuickFourRow(
                                    categories = bentoQuickCategories,
                                    onCategoryClick = onCategoryClick,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }

                        HomeLayoutStyle.TABS -> Unit
                    }

                    // Loading / Error / Empty states
                    if (uiState.isInitialLoading) {
                        item(key = "home_skeleton") {
                            HomeDashboardSkeleton()
                        }
                    } else if (uiState.isSwitchingRegion) {
                        items(4) {
                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                ArticleCardSkeleton()
                            }
                        }
                    } else if (uiState.errorMessage != null && uiState.latestArticles.isEmpty()) {
                        item(key = "home_error") {
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                EditorialErrorState(
                                    message = uiState.errorMessage ?: stringResource(R.string.error_network_desc),
                                    onRetry = { viewModel.refresh() }
                                )
                            }
                        }
                    } else {
                        val activeArticles = resolveArticlesForLayout(
                            style = homeLayoutStyle,
                            tab = selectedTab,
                            uiState = uiState
                        )

                        if (activeArticles.isEmpty()) {
                            item(key = "home_empty") {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    EditorialEmptyState(
                                        title = "No Updates Yet",
                                        description = "Pull down to refresh or switch back to Latest to browse all live NEToday.in notifications.",
                                        actionLabel = "Show All Latest",
                                        onActionClick = {
                                            selectedTab = DemoTabFilter.LATEST
                                            viewModel.selectRegion(RegionFilter.ALL_INDIA)
                                        }
                                    )
                                }
                            }
                        } else {
                            when (homeLayoutStyle) {
                                HomeLayoutStyle.MINIMAL -> renderMinimalFeed(
                                    articles = activeArticles,
                                    bookmarkedIds = bookmarkedIds,
                                    adSlotManager = adSlotManager,
                                    selectedRegion = uiState.selectedRegion,
                                    onArticleClick = onArticleClick,
                                    onBookmarkClick = viewModel::toggleBookmark
                                )

                                HomeLayoutStyle.BENTO -> renderBentoFeed(
                                    articles = activeArticles,
                                    bookmarkedIds = bookmarkedIds,
                                    adSlotManager = adSlotManager,
                                    selectedRegion = uiState.selectedRegion,
                                    onSelectRegion = viewModel::selectRegion,
                                    onArticleClick = onArticleClick,
                                    onBookmarkClick = viewModel::toggleBookmark
                                )

                                HomeLayoutStyle.TABS -> renderTabsFeed(
                                    articles = activeArticles,
                                    selectedTab = selectedTab,
                                    bookmarkedIds = bookmarkedIds,
                                    adSlotManager = adSlotManager,
                                    onCategoryClick = onCategoryClick,
                                    onArticleClick = onArticleClick,
                                    onBookmarkClick = viewModel::toggleBookmark
                                )
                            }

                            val showPagination = !(homeLayoutStyle == HomeLayoutStyle.TABS && selectedTab.categoryKey != null)
                            if (showPagination && (uiState.hasMorePages || uiState.paginationError != null)) {
                                item(key = "load_more_home") {
                                    HomeLoadMoreFooter(
                                        isLoadingMore = uiState.isLoadingMore,
                                        paginationError = uiState.paginationError,
                                        onLoadMore = { viewModel.loadMoreLatest() }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Floating pill when newly published WordPress posts arrive automatically
            androidx.compose.animation.AnimatedVisibility(
                visible = uiState.newlyPublishedCount > 0,
                enter = slideInVertically(
                    initialOffsetY = { -it },
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)
                ) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                Surface(
                    onClick = {
                        viewModel.dismissNewArticlesBanner()
                        scope.launch { listState.animateScrollToItem(0) }
                    },
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.testTag("new_articles_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        val count = uiState.newlyPublishedCount
                        Text(
                            text = if (count == 1) "1 new article published" else "$count new articles published",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

private fun resolveArticlesForLayout(
    style: HomeLayoutStyle,
    tab: DemoTabFilter,
    uiState: HomeUiState
): List<Article> {
    if (style != HomeLayoutStyle.TABS) return uiState.latestArticles
    return when (tab) {
        DemoTabFilter.ADMIT_CARDS -> uiState.admitCards.ifEmpty { uiState.latestArticles }
        DemoTabFilter.RESULTS -> uiState.examResults.ifEmpty { uiState.latestArticles }
        else -> uiState.latestArticles
    }
}

private fun LazyListScope.renderMinimalFeed(
    articles: List<Article>,
    bookmarkedIds: Set<Long>,
    adSlotManager: AdSlotManager,
    selectedRegion: RegionFilter,
    onArticleClick: (Long) -> Unit,
    onBookmarkClick: (Article) -> Unit
) {
    val lead = articles.first()
    val feed = articles.drop(1)

    item(key = "min_spotlight_${lead.id}") {
        MinimalSpotlightCard(
            article = lead,
            isBookmarked = lead.id in bookmarkedIds,
            onClick = { onArticleClick(lead.id) },
            onBookmarkClick = { onBookmarkClick(lead) },
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }

    item(key = "min_section_label") {
        Text(
            text = when (selectedRegion) {
                RegionFilter.ALL_INDIA -> "Latest Updates"
                RegionFilter.TRIPURA -> "Tripura Updates"
                RegionFilter.NORTHEAST -> "Northeast Updates"
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
        )
    }

    items(feed, key = { "min_item_${it.id}" }) { article ->
        SimpleCleanArticleCard(
            article = article,
            isBookmarked = article.id in bookmarkedIds,
            onClick = { onArticleClick(article.id) },
            onBookmarkClick = { onBookmarkClick(article) },
            modifier = Modifier
                .animateItem()
                .padding(horizontal = 16.dp)
        )
    }

    if (adSlotManager.isPlacementEnabled(AdPlacement.HOME_BANNER)) {
        item(key = "min_ad_slot") {
            OptionalAdSlot(placement = AdPlacement.HOME_BANNER, adSlotManager = adSlotManager)
        }
    }
}

private fun LazyListScope.renderBentoFeed(
    articles: List<Article>,
    bookmarkedIds: Set<Long>,
    adSlotManager: AdSlotManager,
    selectedRegion: RegionFilter,
    onSelectRegion: (RegionFilter) -> Unit,
    onArticleClick: (Long) -> Unit,
    onBookmarkClick: (Article) -> Unit
) {
    val lead = articles.first()
    val feed = articles.drop(1)

    item(key = "bento_lead_${lead.id}") {
        BentoCobaltFeatureCard(
            article = lead,
            isBookmarked = lead.id in bookmarkedIds,
            onClick = { onArticleClick(lead.id) },
            onBookmarkClick = { onBookmarkClick(lead) },
            modifier = Modifier
                .animateItem()
                .padding(horizontal = 16.dp)
        )
    }

    item(key = "bento_region_bar") {
        RegionalFilterBar(
            selectedRegion = selectedRegion,
            onSelectRegion = onSelectRegion,
            modifier = Modifier.padding(horizontal = 16.dp),
            testTagPrefix = "bento_region"
        )
    }

    items(feed, key = { "bento_item_${it.id}" }) { article ->
        SimpleCleanArticleCard(
            article = article,
            isBookmarked = article.id in bookmarkedIds,
            onClick = { onArticleClick(article.id) },
            onBookmarkClick = { onBookmarkClick(article) },
            modifier = Modifier
                .animateItem()
                .padding(horizontal = 16.dp)
        )
    }

    if (adSlotManager.isPlacementEnabled(AdPlacement.HOME_BANNER)) {
        item(key = "bento_ad_slot") {
            OptionalAdSlot(placement = AdPlacement.HOME_BANNER, adSlotManager = adSlotManager)
        }
    }
}

private fun LazyListScope.renderTabsFeed(
    articles: List<Article>,
    selectedTab: DemoTabFilter,
    bookmarkedIds: Set<Long>,
    adSlotManager: AdSlotManager,
    onCategoryClick: (String) -> Unit,
    onArticleClick: (Long) -> Unit,
    onBookmarkClick: (Article) -> Unit
) {
    val lead = articles.first()
    val feed = articles.drop(1)

    item(key = "tabs_hero_${lead.id}") {
        FullBleedHeroImageCard(
            article = lead,
            isBookmarked = lead.id in bookmarkedIds,
            onClick = { onArticleClick(lead.id) },
            onBookmarkClick = { onBookmarkClick(lead) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
        )
    }

    selectedTab.categoryKey?.let { catKey ->
        item(key = "tabs_see_all_$catKey") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${selectedTab.label} Feed",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(onClick = { onCategoryClick(catKey) }) {
                    Text("See All")
                }
            }
        }
    }

    items(feed, key = { "tabs_row_${it.id}" }) { article ->
        CleanNewsReaderRow(
            article = article,
            isBookmarked = article.id in bookmarkedIds,
            onClick = { onArticleClick(article.id) },
            onBookmarkClick = { onBookmarkClick(article) },
            modifier = Modifier.animateItem()
        )
    }

    if (adSlotManager.isPlacementEnabled(AdPlacement.HOME_BANNER)) {
        item(key = "tabs_ad_slot") {
            Box(modifier = Modifier.padding(top = 12.dp)) {
                OptionalAdSlot(placement = AdPlacement.HOME_BANNER, adSlotManager = adSlotManager)
            }
        }
    }
}

@Composable
private fun HomeLoadMoreFooter(
    isLoadingMore: Boolean,
    paginationError: String?,
    onLoadMore: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (paginationError != null) {
            Text(
                text = paginationError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
        if (isLoadingMore) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.5.dp
            )
        } else {
            OutlinedButton(
                onClick = onLoadMore,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("home_load_more_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    if (paginationError != null) "Retry Loading More"
                    else "Load More Updates"
                )
            }
        }
    }
}

@Composable
private fun HomeWelcomeBanner(
    currentHour: Int,
    firstName: String?,
    latestCount: Int,
    modifier: Modifier = Modifier
) {
    val (greetingTitle, greetingSubtitle) = remember(currentHour, firstName) {
        MorningScheduleCalculator.greetingForHour(
            hourOfDay = currentHour,
            firstName = firstName
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_welcome_banner"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = greetingTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = greetingSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
            if (latestCount > 0) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "$latestCount live",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
