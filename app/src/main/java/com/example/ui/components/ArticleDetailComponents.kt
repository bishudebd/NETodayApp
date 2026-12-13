package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.Article
import com.example.domain.model.JobDetailSections
import com.example.utils.DateUtils

/**
 * Sticky editorial navigation toolbar for the Article Detail screen.
 * Does not apply extra status bar insets because the root app Scaffold already handles WindowInsets.safeDrawing.
 */
@Composable
fun ArticleToolbar(
    title: String,
    hasArticle: Boolean,
    isBookmarked: Boolean,
    fontScaleStep: Int,
    readProgress: Float,
    onBack: () -> Unit,
    onCycleFontSize: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("article_toolbar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("article_detail_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )

                if (hasArticle) {
                    IconButton(
                        onClick = onCycleFontSize,
                        modifier = Modifier.testTag("article_font_size_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = "Adjust reading text size",
                            tint = if (fontScaleStep > 0) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.testTag("article_detail_bookmark")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = stringResource(
                                if (isBookmarked) R.string.action_unbookmark else R.string.action_bookmark
                            ),
                            tint = if (isBookmarked) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("article_detail_share")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.action_share),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (hasArticle) {
                LinearProgressIndicator(
                    progress = { readProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            } else {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    }
}

/**
 * Editorial Article Title block.
 * Intentionally displays ONLY the headline with zero description/excerpt or placeholder space below it.
 */
@Composable
fun ArticleHeader(
    title: String,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall.copy(
            fontSize = (20f * fontScale).sp,
            lineHeight = (27f * fontScale).sp,
            letterSpacing = (-0.25).sp,
            fontWeight = FontWeight.Bold
        ),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier
            .fillMaxWidth()
            .testTag("article_detail_title")
    )
}

/**
 * Compact editorial author & publication date block placed directly beneath the article title.
 */
@Composable
fun ArticleMetadata(
    authorName: String,
    publishedDate: String,
    modifiedDate: String,
    modifier: Modifier = Modifier
) {
    val publishedLabel = DateUtils.formatEditorialDate(publishedDate)
    val updatedLabel = DateUtils.formatEditorialDate(modifiedDate)
    val hasDistinctUpdate = modifiedDate.isNotBlank() &&
        modifiedDate != publishedDate &&
        updatedLabel != publishedLabel

    val cleanAuthor = authorName.trim()
    val authorDisplay = when {
        cleanAuthor.isBlank() -> "NEToday Editorial"
        cleanAuthor.contains("netoday", ignoreCase = true) -> cleanAuthor
        cleanAuthor.equals("admin", ignoreCase = true) -> "NEToday Desk"
        else -> "$cleanAuthor • NEToday Editorial"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("article_detail_metadata"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PersonOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = authorDisplay,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarToday,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Published $publishedLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (hasDistinctUpdate) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Update,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Updated $updatedLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
        )
    }
}

/**
 * Responsive 16:9 featured article image frame without distortion.
 */
@Composable
fun FeaturedImage(
    imageUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("article_featured_image"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp
    ) {
        ArticleCoverImage(
            imageUrl = imageUrl,
            contentDescription = contentDescription,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        )
    }
}

/**
 * Article Source Card containing the Read on NEToday.in button and verified official links.
 */
@Composable
fun ArticleSourceCard(
    applyUrl: String?,
    notificationUrl: String?,
    officialWebsiteUrl: String?,
    articleUrl: String,
    onOpenUrl: (url: String, linkType: String) -> Unit,
    modifier: Modifier = Modifier
) {
    ArticleActionBar(
        applyUrl = applyUrl,
        notificationUrl = notificationUrl,
        officialWebsiteUrl = officialWebsiteUrl,
        articleUrl = articleUrl,
        onOpenUrl = onOpenUrl,
        modifier = modifier.testTag("article_source_card")
    )
}

/**
 * At-a-Glance Recruitment Briefing component for structured recruitment details.
 */
@Composable
fun RecruitmentBriefing(
    sections: JobDetailSections,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    JobHighlightsBriefing(
        sections = sections,
        fontScale = fontScale,
        modifier = modifier.testTag("article_recruitment_briefing")
    )
}
