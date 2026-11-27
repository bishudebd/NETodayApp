package com.example.ui.screens

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.AboutBlueHairline
import com.example.ui.theme.AboutSoftBlueCanvas
import com.example.ui.theme.PureWhiteCard
import com.example.utils.UrlValidator

private data class AppVersionInfo(
    val versionName: String,
    val buildNumber: Long
)

private fun resolveAppVersionInfo(context: Context): AppVersionInfo {
    return try {
        val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        val buildNumber = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        AppVersionInfo(versionName = versionName, buildNumber = buildNumber)
    } catch (_: Exception) {
        AppVersionInfo(
            versionName = BuildConfig.VERSION_NAME,
            buildNumber = BuildConfig.VERSION_CODE.toLong()
        )
    }
}

/**
 * Premium About NEToday.in screen inside Settings -> About App.
 * Sits cleanly below the centralized GlobalHeader with zero nested Scaffold/TopAppBar
 * so system bar spacing is handled once with no excessive blank spaces.
 */
@Composable
fun AboutAppScreen(
    onBack: () -> Unit,
    founderPhotoUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val versionInfo = remember(context) { resolveAppVersionInfo(context) }

    val screenBg = if (isDark) MaterialTheme.colorScheme.background else AboutSoftBlueCanvas
    val cardBorderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else AboutBlueHairline
    val cardElevation = if (isDark) 0.dp else 1.dp

    val websiteDisplay = stringResource(R.string.about_app_website_display)
    val websiteUrl = stringResource(R.string.website_url)
    val contactEmail = stringResource(R.string.contact_email)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        // Compact Sticky Sub-Toolbar (Back + About App title)
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("about_app_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = stringResource(R.string.about_app_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
                HorizontalDivider(
                    thickness = 1.dp,
                    color = cardBorderColor
                )
            }
        }

        // Single vertical scrolling container with natural content height
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .testTag("about_app_scroll_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. App Branding Hero Card
                item(key = "about_branding_card") {
                    AboutBrandingHeroCard(
                        versionName = versionInfo.versionName,
                        buildNumber = versionInfo.buildNumber,
                        isDark = isDark,
                        borderColor = cardBorderColor,
                        elevation = cardElevation
                    )
                }

                // 2. Founder & Developer Card
                item(key = "about_founder_card") {
                    FounderDeveloperCard(
                        founderPhotoUrl = founderPhotoUrl,
                        borderColor = cardBorderColor,
                        elevation = cardElevation
                    )
                }

                // 3. Contact Information Card
                item(key = "about_contact_card") {
                    ContactInformationCard(
                        websiteDisplay = websiteDisplay,
                        contactEmail = contactEmail,
                        borderColor = cardBorderColor,
                        elevation = cardElevation,
                        onWebsiteClick = {
                            UrlValidator.openExternalUrl(context, websiteUrl)
                        },
                        onEmailClick = {
                            UrlValidator.sendSupportEmail(
                                context = context,
                                email = contactEmail,
                                subject = "NEToday.in Android App Inquiry"
                            )
                        }
                    )
                }

                // 4. About the App Card
                item(key = "about_description_card") {
                    AboutPortalDescriptionCard(
                        borderColor = cardBorderColor,
                        elevation = cardElevation
                    )
                }

                // 5. Compact Copyright Footer
                item(key = "about_footer") {
                    Text(
                        text = stringResource(R.string.about_app_footer),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutBrandingHeroCard(
    versionName: String,
    buildNumber: Long,
    isDark: Boolean,
    borderColor: Color,
    elevation: Dp
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_branding_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = elevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Framed original NEToday logo badge
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = PureWhiteCard,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isDark) PureWhiteCard.copy(alpha = 0.85f) else borderColor
                )
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.splash_netoday_logo),
                        contentDescription = stringResource(R.string.about_app_brand_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .height(52.dp)
                            .widthIn(max = 200.dp)
                            .testTag("about_app_logo")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.about_app_brand_name),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold
                ),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = stringResource(R.string.about_app_tagline),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Dynamic Version & Build Badge
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("about_app_version_badge"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Version $versionName  •  Build $buildNumber",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun FounderDeveloperCard(
    founderPhotoUrl: String?,
    borderColor: Color,
    elevation: Dp
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_founder_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = elevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AboutCardSectionHeader(
                icon = Icons.Rounded.Person,
                title = stringResource(R.string.about_app_founder_section)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Founder Avatar (profile photo if available, otherwise clean monogram placeholder)
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary
                                )
                            )
                        )
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (!founderPhotoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = founderPhotoUrl,
                            contentDescription = stringResource(R.string.about_app_founder_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = "BD",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.about_app_founder_name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.about_app_founder_designation),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f))
            ) {
                Text(
                    text = stringResource(R.string.about_app_founder_description),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun ContactInformationCard(
    websiteDisplay: String,
    contactEmail: String,
    borderColor: Color,
    elevation: Dp,
    onWebsiteClick: () -> Unit,
    onEmailClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_contact_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = elevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 8.dp)
        ) {
            Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                AboutCardSectionHeader(
                    icon = Icons.Rounded.Language,
                    title = stringResource(R.string.about_app_contact_section)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            ContactDetailRow(
                icon = Icons.Rounded.Public,
                label = stringResource(R.string.about_app_label_website),
                value = websiteDisplay,
                isActionable = true,
                onClick = onWebsiteClick,
                testTag = "about_contact_website"
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 18.dp),
                color = borderColor.copy(alpha = 0.75f)
            )

            ContactDetailRow(
                icon = Icons.Rounded.Language,
                label = stringResource(R.string.about_app_label_country),
                value = stringResource(R.string.about_app_country_value),
                isActionable = false,
                onClick = null,
                testTag = "about_contact_country"
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 18.dp),
                color = borderColor.copy(alpha = 0.75f)
            )

            ContactDetailRow(
                icon = Icons.Rounded.Email,
                label = stringResource(R.string.about_app_label_email),
                value = contactEmail,
                isActionable = true,
                onClick = onEmailClick,
                testTag = "about_contact_email"
            )
        }
    }
}

@Composable
private fun ContactDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    isActionable: Boolean,
    onClick: (() -> Unit)?,
    testTag: String
) {
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .let { base ->
            if (isActionable && onClick != null) {
                base.clickable(onClick = onClick)
            } else {
                base
            }
        }
        .padding(horizontal = 18.dp, vertical = 11.dp)
        .testTag(testTag)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = if (isActionable) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isActionable) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open $label",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AboutPortalDescriptionCard(
    borderColor: Color,
    elevation: Dp
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("about_description_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = elevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AboutCardSectionHeader(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.about_app_section_about)
            )
            Text(
                text = stringResource(R.string.about_app_description),
                style = MaterialTheme.typography.bodyMedium.copy(
                    lineHeight = 23.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun AboutCardSectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.primary
        )
    }
}
