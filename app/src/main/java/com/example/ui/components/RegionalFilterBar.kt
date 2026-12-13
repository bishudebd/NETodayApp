package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.RegionFilter

/**
 * Editorial 3-edition regional selector supporting All India, Tripura, and Northeast filtering
 * across live WordPress feeds, categories, and search.
 */
@Composable
fun RegionalFilterBar(
    selectedRegion: RegionFilter,
    onSelectRegion: (RegionFilter) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "region_filter"
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RegionFilter.entries.forEach { region ->
                val selected = region == selectedRegion
                val icon = when (region) {
                    RegionFilter.ALL_INDIA -> Icons.Rounded.Public
                    RegionFilter.TRIPURA -> Icons.Rounded.LocationOn
                    RegionFilter.NORTHEAST -> Icons.Rounded.Explore
                }
                val interactionSource = rememberPressInteractionSource()
                val containerColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = tween(durationMillis = 210),
                    label = "region_bg_${region.key}"
                )
                val iconTint by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.secondary,
                    animationSpec = tween(durationMillis = 210),
                    label = "region_icon_${region.key}"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 210),
                    label = "region_text_${region.key}"
                )
                val elevation by animateDpAsState(
                    targetValue = if (selected) 2.dp else 0.dp,
                    animationSpec = tween(durationMillis = 210),
                    label = "region_elev_${region.key}"
                )

                Surface(
                    onClick = { onSelectRegion(region) },
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .pressScale(interactionSource, pressedScale = 0.96f)
                        .testTag("${testTagPrefix}_${region.key}"),
                    shape = RoundedCornerShape(12.dp),
                    color = containerColor,
                    shadowElevation = elevation
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = region.shortLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
