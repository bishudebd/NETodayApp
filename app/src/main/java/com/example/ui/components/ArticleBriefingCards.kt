package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.JobDetailSections

@Composable
fun ArticleActionBar(
    applyUrl: String?,
    notificationUrl: String?,
    officialWebsiteUrl: String?,
    articleUrl: String,
    onOpenUrl: (url: String, linkType: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasOfficialLink = applyUrl != null || notificationUrl != null || officialWebsiteUrl != null

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            val isCompactWidth = maxWidth < 360.dp

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (hasOfficialLink) "OFFICIAL APPLICATION & NOTIFICATION LINKS" else "ARTICLE SOURCE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )

                if (applyUrl != null && notificationUrl != null) {
                    if (isCompactWidth) {
                        ApplyOnlinePrimaryButton(
                            onClick = { onOpenUrl(applyUrl, "apply_online") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OfficialNotificationButton(
                            onClick = { onOpenUrl(notificationUrl, "official_notification") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ApplyOnlinePrimaryButton(
                                onClick = { onOpenUrl(applyUrl, "apply_online") },
                                modifier = Modifier.weight(1f)
                            )
                            OfficialNotificationButton(
                                onClick = { onOpenUrl(notificationUrl, "official_notification") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else if (applyUrl != null) {
                    ApplyOnlinePrimaryButton(
                        onClick = { onOpenUrl(applyUrl, "apply_online") },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (notificationUrl != null) {
                    Button(
                        onClick = { onOpenUrl(notificationUrl, "official_notification") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("official_notification_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_official_notification),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (officialWebsiteUrl != null) {
                    OutlinedButton(
                        onClick = { onOpenUrl(officialWebsiteUrl, "official_website") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("official_website_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_official_website),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = { onOpenUrl(articleUrl, "netoday_web") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("read_on_website_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_open_website),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (hasOfficialLink) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.article_external_link_notice),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApplyOnlinePrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("apply_online_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.action_apply_online),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OfficialNotificationButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("official_notification_button"),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Description,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.action_official_notification),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun JobHighlightsBriefing(
    sections: JobDetailSections,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "AT-A-GLANCE RECRUITMENT BRIEFING",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary
        )
        if (sections.importantDates.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_important_dates),
                icon = Icons.Rounded.CalendarMonth,
                items = sections.importantDates,
                fontScale = fontScale,
                testTag = "briefing_important_dates"
            )
        }
        if (sections.vacancyDetails.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_vacancy_info),
                icon = Icons.Rounded.Groups,
                items = sections.vacancyDetails,
                fontScale = fontScale,
                testTag = "briefing_vacancy_details"
            )
        }
        if (sections.eligibility.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_qualification_eligibility),
                icon = Icons.Rounded.School,
                items = sections.eligibility,
                fontScale = fontScale,
                testTag = "briefing_eligibility"
            )
        }
        if (sections.ageLimit.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_age_limit),
                icon = Icons.Rounded.Badge,
                items = sections.ageLimit,
                fontScale = fontScale,
                testTag = "briefing_age_limit"
            )
        }
        if (sections.applicationFee.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_application_fees),
                icon = Icons.Rounded.AccountBalanceWallet,
                items = sections.applicationFee,
                fontScale = fontScale,
                testTag = "briefing_application_fee"
            )
        }
        if (sections.selectionProcess.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_selection_process),
                icon = Icons.AutoMirrored.Rounded.FactCheck,
                items = sections.selectionProcess,
                fontScale = fontScale,
                testTag = "briefing_selection_process"
            )
        }
        if (sections.howToApply.isNotEmpty()) {
            StructuredInfoCard(
                title = stringResource(R.string.briefing_how_to_apply),
                icon = Icons.Rounded.HowToReg,
                items = sections.howToApply,
                fontScale = fontScale,
                testTag = "briefing_how_to_apply"
            )
        }
    }
}

@Composable
private fun StructuredInfoCard(
    title: String,
    icon: ImageVector,
    items: List<String>,
    fontScale: Float,
    testTag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            items.forEachIndexed { idx, line ->
                Row(
                    modifier = Modifier.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = (14f * fontScale).sp,
                            lineHeight = (21.5f * fontScale).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 5.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }
}
