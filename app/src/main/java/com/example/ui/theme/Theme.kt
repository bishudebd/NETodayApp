package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NetodayLightColorScheme = lightColorScheme(
    primary = OxfordNavy,
    onPrimary = Color.White,
    primaryContainer = OxfordNavyContainer,
    onPrimaryContainer = OnOxfordNavyContainer,
    secondary = EditorialCobalt,
    onSecondary = Color.White,
    secondaryContainer = EditorialCobaltContainer,
    onSecondaryContainer = OnEditorialCobaltContainer,
    tertiary = BurnishedGold,
    onTertiary = Color.White,
    tertiaryContainer = BurnishedGoldContainer,
    onTertiaryContainer = OnBurnishedGoldContainer,
    error = BreakingCrimson,
    onError = Color.White,
    errorContainer = BreakingCrimsonSoft,
    onErrorContainer = Color(0xFF7F1D1D),
    background = NewsprintCanvas,
    onBackground = InkHeadline,
    surface = PureWhiteCard,
    onSurface = InkHeadline,
    surfaceVariant = NewsprintSubtleSurface,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = NewsprintContainerLowest,
    surfaceContainerLow = NewsprintContainerLow,
    surfaceContainer = NewsprintContainer,
    surfaceContainerHigh = NewsprintContainerHigh,
    surfaceContainerHighest = NewsprintContainerHighest,
    outline = WarmOutline,
    outlineVariant = WarmHairline
)

private val NetodayDarkColorScheme = darkColorScheme(
    primary = DarkPrimaryBlue,
    onPrimary = DarkOnPrimaryBlue,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondaryBlue,
    onSecondary = DarkOnSecondaryBlue,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkGoldAccent,
    onTertiary = DarkOnGoldAccent,
    tertiaryContainer = DarkGoldContainer,
    onTertiaryContainer = DarkOnGoldContainer,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFECACA),
    background = DarkBroadsheetCanvas,
    onBackground = DarkInkPrimary,
    surface = DarkCardSurface,
    onSurface = DarkInkPrimary,
    surfaceVariant = DarkElevatedSurface,
    onSurfaceVariant = DarkInkSecondary,
    surfaceContainerLowest = DarkContainerLowest,
    surfaceContainerLow = DarkContainerLow,
    surfaceContainer = DarkContainer,
    surfaceContainerHigh = DarkContainerHigh,
    surfaceContainerHighest = DarkContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkHairline
)

val NetodayShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun NetodayTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val targetScheme = if (darkTheme) NetodayDarkColorScheme else NetodayLightColorScheme
    val transitionSpec = tween<Color>(durationMillis = 260)

    val background by animateColorAsState(targetScheme.background, transitionSpec, label = "theme_bg")
    val surface by animateColorAsState(targetScheme.surface, transitionSpec, label = "theme_surface")
    val surfaceVariant by animateColorAsState(targetScheme.surfaceVariant, transitionSpec, label = "theme_surface_var")
    val surfaceContainerLow by animateColorAsState(targetScheme.surfaceContainerLow, transitionSpec, label = "theme_scl")
    val surfaceContainer by animateColorAsState(targetScheme.surfaceContainer, transitionSpec, label = "theme_sc")
    val onBackground by animateColorAsState(targetScheme.onBackground, transitionSpec, label = "theme_on_bg")
    val onSurface by animateColorAsState(targetScheme.onSurface, transitionSpec, label = "theme_on_surface")
    val outlineVariant by animateColorAsState(targetScheme.outlineVariant, transitionSpec, label = "theme_outline_var")

    val animatedScheme = targetScheme.copy(
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        onBackground = onBackground,
        onSurface = onSurface,
        outlineVariant = outlineVariant
    )

    MaterialTheme(
        colorScheme = animatedScheme,
        typography = NetodayTypography,
        shapes = NetodayShapes,
        content = content
    )
}
