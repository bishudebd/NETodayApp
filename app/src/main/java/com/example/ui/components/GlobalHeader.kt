package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Centralized global application header rendered once in the root navigation shell
 * for Home, Jobs, Updates, Saved, Profile, Search, Notifications, and Category screens.
 * Displays the original clickable NEToday logo on the top-left and consistent quick actions.
 */
@Composable
fun GlobalHeader(
    isDarkMode: Boolean,
    unreadNotificationCount: Int,
    isSearchActive: Boolean,
    isNotificationsActive: Boolean,
    onLogoClick: () -> Unit,
    onSearchClick: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onNotificationsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searchBg by animateColorAsState(
        targetValue = if (isSearchActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(200),
        label = "header_search_bg"
    )
    val notificationsBg by animateColorAsState(
        targetValue = if (isNotificationsActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(200),
        label = "header_notif_bg"
    )
    val logoSurfaceColor by animateColorAsState(
        targetValue = if (isDarkMode) Color.White else Color.Transparent,
        animationSpec = tween(240),
        label = "header_logo_bg"
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_header")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Clickable original NEToday logo — navigates to Home from any screen
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onLogoClick)
                        .padding(horizontal = 2.dp)
                        .testTag("global_header_logo"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = logoSurfaceColor
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.splash_netoday_logo),
                            contentDescription = "${stringResource(R.string.app_name)} — Go to Home",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .height(32.dp)
                                .padding(
                                    horizontal = if (isDarkMode) 6.dp else 0.dp,
                                    vertical = if (isDarkMode) 2.dp else 0.dp
                                )
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = searchBg
                    ) {
                        IconButton(
                            onClick = onSearchClick,
                            modifier = Modifier.testTag("global_header_search")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.action_search),
                                tint = if (isSearchActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleDarkMode,
                        modifier = Modifier.testTag("global_header_theme_toggle")
                    ) {
                        AnimatedContent(
                            targetState = isDarkMode,
                            transitionSpec = {
                                (fadeIn(tween(180)) + scaleIn(initialScale = 0.78f, animationSpec = tween(220)))
                                    .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.78f, animationSpec = tween(160)))
                            },
                            label = "theme_icon_swap"
                        ) { dark ->
                            Icon(
                                imageVector = if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Toggle dark mode",
                                tint = if (dark) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = notificationsBg
                    ) {
                        IconButton(
                            onClick = onNotificationsClick,
                            modifier = Modifier.testTag("global_header_notifications")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (unreadNotificationCount > 0) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ) {
                                            Text(
                                                text = if (unreadNotificationCount > 9) "9+" else unreadNotificationCount.toString(),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsNone,
                                    contentDescription = "Notification history and alerts",
                                    tint = if (isNotificationsActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
            )
        }
    }
}
