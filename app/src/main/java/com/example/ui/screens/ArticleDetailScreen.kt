package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ads.AdPlacement
import com.example.ads.AdSlotManager
import com.example.presentation.ArticleDetailViewModel
import com.example.ui.components.ArticleDetailSkeleton
import com.example.ui.components.ArticleHeader
import com.example.ui.components.ArticleMetadata
import com.example.ui.components.ArticleSourceCard
import com.example.ui.components.ArticleToolbar
import com.example.ui.components.EditorialArticleListCard
import com.example.ui.components.EditorialErrorState
import com.example.ui.components.FeaturedImage
import com.example.ui.components.OptionalAdSlot
import com.example.ui.components.RecruitmentBriefing
import com.example.ui.components.RichContentBlockView
import com.example.ui.components.SectionHeaderRow
import com.example.utils.UrlValidator

/**
 * Editorial Article Detail Screen.
 * Uses a single Column with a sticky ArticleToolbar above one LazyColumn scroll container.
 * Safe-area status bar and system navigation insets are applied once by the root Scaffold,
 * eliminating all top/bottom double-inset blank spaces.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleDetailScreen(
    viewModel: ArticleDetailViewModel,
    adSlotManager: AdSlotManager,
    onBack: () -> Unit,
    onRelatedArticleClick: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bookmarkedIds by viewModel.bookmarkedIds.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()

    // 0 = Standard (1.0x), 1 = Comfortable (1.12x), 2 = Large (1.24x)
    var fontScaleStep by remember { mutableIntStateOf(0) }
    val fontScale = when (fontScaleStep) {
        1 -> 1.12f
        2 -> 1.24f
        else -> 1.0f
    }

    val readProgress by remember {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems <= 1) 0f
            else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                ((lastVisible + 1).toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val article = uiState.article
    val isBookmarked = article != null && article.id in bookmarkedIds

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Sticky top navigation toolbar (always visible during scroll, zero overlap with title)
        ArticleToolbar(
            title = article?.categoryName?.takeIf { it.isNotBlank() } ?: "NEToday Article",
            hasArticle = article != null,
            isBookmarked = isBookmarked,
            fontScaleStep = fontScaleStep,
            readProgress = readProgress,
            onBack = onBack,
            onCycleFontSize = { fontScaleStep = (fontScaleStep + 1) % 3 },
            onToggleBookmark = { viewModel.toggleBookmark() },
            onShare = {
                article?.let { UrlValidator.shareArticle(context, it.title, it.link) }
            }
        )

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                uiState.isLoading -> {
                    ArticleDetailSkeleton()
                }
                uiState.errorMessage != null && article == null -> {
                    Box(modifier = Modifier.padding(16.dp)) {
                        EditorialErrorState(
                            message = uiState.errorMessage ?: stringResource(R.string.error_network_desc),
                            onRetry = { viewModel.loadArticle() }
                        )
                    }
                }
                article != null -> {
                    val sections = uiState.parsedSections
                    val openSafeLink: (String, String) -> Unit = { url, linkType ->
                        viewModel.logExternalLinkClick(linkType)
                        UrlValidator.openExternalUrl(context, url)
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 720.dp)
                                .testTag("article_detail_content"),
                            contentPadding = PaddingValues(top = 14.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // 1. Article Title + 2. Author Information + 3. Publication Date
                            // (No article description, no excerpt, no introductory summary, no blank space reserved)
                            item(key = "article_title_and_meta") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ArticleHeader(
                                        title = article.title,
                                        fontScale = fontScale
                                    )
                                    ArticleMetadata(
                                        authorName = article.authorName,
                                        publishedDate = article.publishedDate,
                                        modifiedDate = article.modifiedDate
                                    )
                                }
                            }

                            // 4. Featured Article Image
                            item(key = "featured_image") {
                                FeaturedImage(
                                    imageUrl = article.featuredImageUrl,
                                    contentDescription = article.title,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }

                            // 5. Article Source Card with Read on NEToday.in button & official links
                            item(key = "article_source_card") {
                                ArticleSourceCard(
                                    applyUrl = sections.applyOnlineUrl,
                                    notificationUrl = sections.officialNotificationUrl,
                                    officialWebsiteUrl = sections.officialWebsiteUrl,
                                    articleUrl = article.link,
                                    onOpenUrl = openSafeLink,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }

                            // 6. At-a-Glance Recruitment Briefing (only when genuine structured fields exist)
                            if (sections.hasStructuredHighlights) {
                                item(key = "recruitment_briefing") {
                                    RecruitmentBriefing(
                                        sections = sections,
                                        fontScale = fontScale,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }

                            // 7. Complete Article Content
                            if (sections.contentBlocks.isNotEmpty()) {
                                item(key = "full_article_label") {
                                    SectionHeaderRow(
                                        kicker = "COMPLETE ARTICLE",
                                        title = "Full Notification Details",
                                        actionLabel = null
                                    )
                                }
                                items(
                                    items = sections.contentBlocks.withIndex().toList(),
                                    key = { "block_${it.index}" }
                                ) { (_, block) ->
                                    RichContentBlockView(
                                        block = block,
                                        fontScale = fontScale,
                                        onLinkClick = { url -> openSafeLink(url, "inline_link") },
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }

                            // Compact End-of-Article Save & Share Actions
                            item(key = "footer_actions") {
                                ArticleFooterActions(
                                    isBookmarked = isBookmarked,
                                    onBookmarkClick = { viewModel.toggleBookmark() },
                                    onShareClick = {
                                        UrlValidator.shareArticle(context, article.title, article.link)
                                    },
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }

                            // Optional non-intrusive bottom ad slot (only emitted when enabled so zero blank gap)
                            if (adSlotManager.isPlacementEnabled(AdPlacement.ARTICLE_BOTTOM_BANNER)) {
                                item(key = "article_ad_slot") {
                                    OptionalAdSlot(
                                        placement = AdPlacement.ARTICLE_BOTTOM_BANNER,
                                        adSlotManager = adSlotManager
                                    )
                                }
                            }

                            // 8. Related Articles (only when available)
                            if (uiState.relatedArticles.isNotEmpty()) {
                                item(key = "related_header") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant
                                        )
                                        SectionHeaderRow(
                                            kicker = "CONTINUE READING",
                                            title = stringResource(R.string.section_related_articles),
                                            actionLabel = null
                                        )
                                    }
                                }
                                items(uiState.relatedArticles, key = { "rel_${it.id}" }) { related ->
                                    EditorialArticleListCard(
                                        article = related,
                                        isBookmarked = related.id in bookmarkedIds,
                                        onClick = { onRelatedArticleClick(related.id) },
                                        onBookmarkClick = { viewModel.toggleBookmarkFor(related) },
                                        modifier = Modifier.padding(horizontal = 16.dp)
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

@Composable
private fun ArticleFooterActions(
    isBookmarked: Boolean,
    onBookmarkClick: () -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onBookmarkClick,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("article_footer_bookmark"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isBookmarked) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                )
            ) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBookmarked) "Saved" else "Save",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onShareClick,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("article_footer_share"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Share",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
