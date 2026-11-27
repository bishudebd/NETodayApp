package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
    outline = DarkOutline,
    outlineVariant = DarkHairline
)

val NetodayShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NetodayTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NetodayDarkColorScheme else NetodayLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NetodayTypography,
        shapes = NetodayShapes,
        content = content
    )
}
