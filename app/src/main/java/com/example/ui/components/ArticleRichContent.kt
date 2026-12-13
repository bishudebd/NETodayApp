package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.domain.model.ArticleContentBlock
import com.example.domain.model.ArticleInlineLink

@Composable
fun RichContentBlockView(
    block: ArticleContentBlock,
    fontScale: Float,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when (block) {
        is ArticleContentBlock.Heading -> HeadingBlock(block, fontScale, modifier)
        is ArticleContentBlock.Paragraph -> ParagraphBlock(block, fontScale, onLinkClick, modifier)
        is ArticleContentBlock.BulletList -> ListBlock(block, fontScale, onLinkClick, modifier)
        is ArticleContentBlock.KeyValueTable -> KeyValueTableBlock(block, fontScale, onLinkClick, modifier)
        is ArticleContentBlock.DataTable -> MultiColumnTableBlock(block, fontScale, onLinkClick, modifier)
        is ArticleContentBlock.InlineImage -> InlineImageBlock(block, onLinkClick, modifier)
        is ArticleContentBlock.CalloutQuote -> CalloutQuoteBlock(block, fontScale, onLinkClick, modifier)
        is ArticleContentBlock.ActionLink -> ActionLinkBlock(block, onLinkClick, modifier)
    }
}

@Composable
private fun RichTextWithLinks(
    text: String,
    links: List<ArticleInlineLink>,
    style: TextStyle,
    color: Color,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (links.isEmpty()) {
        Text(
            text = text,
            style = style,
            color = color,
            modifier = modifier
        )
        return
    }

    val linkColor = MaterialTheme.colorScheme.secondary
    val annotated = buildAnnotatedString {
        append(text)
        links.forEachIndexed { idx, link ->
            val start = link.start.coerceIn(0, text.length)
            val end = link.end.coerceIn(0, text.length)
            if (end > start) {
                addLink(
                    clickable = LinkAnnotation.Clickable(
                        tag = "link_$idx",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.Underline
                            )
                        ),
                        linkInteractionListener = { onLinkClick(link.url) }
                    ),
                    start = start,
                    end = end
                )
            }
        }
    }

    Text(
        text = annotated,
        style = style,
        color = color,
        modifier = modifier
    )
}

@Composable
private fun HeadingBlock(
    block: ArticleContentBlock.Heading,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.secondary)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = block.text,
            style = if (block.level <= 2) {
                MaterialTheme.typography.headlineSmall.copy(
                    fontSize = (17.5f * fontScale).sp,
                    lineHeight = (23.5f * fontScale).sp
                )
            } else {
                MaterialTheme.typography.titleMedium.copy(
                    fontSize = (15.5f * fontScale).sp,
                    lineHeight = (21.5f * fontScale).sp
                )
            },
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ParagraphBlock(
    block: ArticleContentBlock.Paragraph,
    fontScale: Float,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    RichTextWithLinks(
        text = block.text,
        links = block.links,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = (15.5f * fontScale).sp,
            lineHeight = (25.5f * fontScale).sp
        ),
        color = MaterialTheme.colorScheme.onBackground,
        onLinkClick = onLinkClick,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun ListBlock(
    block: ArticleContentBlock.BulletList,
    fontScale: Float,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            block.items.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = if (block.isOrdered) "${index + 1}." else "▪",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = (14f * fontScale).sp,
                            lineHeight = (22f * fontScale).sp
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(if (block.isOrdered) 26.dp else 18.dp)
                    )
                    RichTextWithLinks(
                        text = item.text,
                        links = item.links,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = (14.5f * fontScale).sp,
                            lineHeight = (22.5f * fontScale).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        onLinkClick = onLinkClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyValueTableBlock(
    block: ArticleContentBlock.KeyValueTable,
    fontScale: Float,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isNarrow = maxWidth < 340.dp
            Column(modifier = Modifier.fillMaxWidth()) {
                block.rows.forEachIndexed { index, row ->
                    val rowBg = when {
                        row.isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        index % 2 == 0 -> MaterialTheme.colorScheme.surface
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    }
                    val shouldStack = isNarrow &&
                        row.actionUrl == null &&
                        !row.isHeader &&
                        row.label.length > 22 &&
                        row.value.length > 28

                    val rowClickable = if (row.actionUrl != null) {
                        Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onLinkClick(row.actionUrl) }
                    } else {
                        Modifier
                    }

                    if (shouldStack) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = row.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = (13.5f * fontScale).sp,
                                    lineHeight = (19f * fontScale).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = row.value,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = (14f * fontScale).sp,
                                    lineHeight = (20.5f * fontScale).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .then(rowClickable)
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = row.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = (13.5f * fontScale).sp,
                                    lineHeight = (19f * fontScale).sp,
                                    fontWeight = if (row.isHeader) FontWeight.Bold else FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(
                                    if (row.value.isBlank() && row.actionUrl == null) 1f else 0.44f
                                )
                            )
                            if (row.actionUrl != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.weight(0.56f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = row.value.ifBlank { "Open Link" },
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = (13f * fontScale).sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Open ${row.label}",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            } else if (row.value.isNotBlank()) {
                                Text(
                                    text = row.value,
                                    style = if (row.isHeader) {
                                        MaterialTheme.typography.labelLarge.copy(
                                            fontSize = (13.5f * fontScale).sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = (14f * fontScale).sp,
                                            lineHeight = (20.5f * fontScale).sp
                                        )
                                    },
                                    color = if (row.isHeader) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.weight(0.56f)
                                )
                            }
                        }
                    }

                    if (index < block.rows.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiColumnTableBlock(
    block: ArticleContentBlock.DataTable,
    fontScale: Float,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colCount = maxOf(
        block.headers.size,
        block.rows.maxOfOrNull { it.size } ?: 0
    ).coerceAtLeast(1)
    val colWidth = if (colCount <= 3) 144.dp else 132.dp
    val scrollState = rememberScrollState()

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
            ) {
                if (block.headers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                            .padding(vertical = 10.dp)
                    ) {
                        block.headers.forEach { header ->
                            Text(
                                text = header,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = (13f * fontScale).sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .width(colWidth)
                                    .padding(horizontal = 12.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                block.rows.forEachIndexed { rowIdx, cells ->
                    val rowBg = if (rowIdx % 2 == 0) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    }
                    Row(
                        modifier = Modifier
                            .background(rowBg)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        cells.forEach { cell ->
                            if (cell.actionUrl != null) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier
                                        .width(colWidth)
                                        .padding(horizontal = 8.dp)
                                        .heightIn(min = 40.dp)
                                        .clickable { onLinkClick(cell.actionUrl) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = cell.text.ifBlank { "Open" },
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontSize = (12.5f * fontScale).sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Open link",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = cell.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = (13.5f * fontScale).sp,
                                        lineHeight = (19.5f * fontScale).sp,
                                        fontWeight = if (cell.isHeader) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (cell.isHeader) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .width(colWidth)
                                        .padding(horizontal = 12.dp)
                                )
                            }
                        }
                    }
                    if (rowIdx < block.rows.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.article_scroll_table_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun InlineImageBlock(
    block: ArticleContentBlock.InlineImage,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clickableModifier = if (block.linkUrl != null) {
        Modifier.clickable { onLinkClick(block.linkUrl) }
    } else {
        Modifier
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(block.imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = block.caption ?: "Article image",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 380.dp)
            )
            if (!block.caption.isNullOrBlank()) {
                Text(
                    text = block.caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun CalloutQuoteBlock(
    block: ArticleContentBlock.CalloutQuote,
    fontScale: Float,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.tertiary)
            )
            Spacer(modifier = Modifier.width(12.dp))
            RichTextWithLinks(
                text = block.text,
                links = block.links,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (15f * fontScale).sp,
                    lineHeight = (23f * fontScale).sp,
                    fontStyle = FontStyle.Italic
                ),
                color = MaterialTheme.colorScheme.onSurface,
                onLinkClick = onLinkClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ActionLinkBlock(
    block: ArticleContentBlock.ActionLink,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = { onLinkClick(block.url) },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = block.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
