package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CatAdmitBg
import com.example.ui.theme.CatAdmitInk
import com.example.ui.theme.CatBankingBg
import com.example.ui.theme.CatBankingInk
import com.example.ui.theme.CatCentralBg
import com.example.ui.theme.CatCentralInk
import com.example.ui.theme.CatDefenceBg
import com.example.ui.theme.CatDefenceInk
import com.example.ui.theme.CatEducationBg
import com.example.ui.theme.CatEducationInk
import com.example.ui.theme.CatNortheastBg
import com.example.ui.theme.CatNortheastInk
import com.example.ui.theme.CatResultsBg
import com.example.ui.theme.CatResultsInk
import com.example.ui.theme.CatTripuraBg
import com.example.ui.theme.CatTripuraInk

data class CategoryVisualStyle(
    val icon: ImageVector,
    val lightContainer: Color,
    val lightInk: Color,
    val darkContainer: Color,
    val darkInk: Color
)

object CategoryIconMapper {
    fun styleFor(categoryKeyOrSlug: String): CategoryVisualStyle {
        val key = categoryKeyOrSlug.lowercase()
        return when {
            "tripura" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.LocationCity,
                lightContainer = CatTripuraBg,
                lightInk = CatTripuraInk,
                darkContainer = Color(0xFF142A52),
                darkInk = Color(0xFF93C5FD)
            )
            "northeast" in key || "assam" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Map,
                lightContainer = CatNortheastBg,
                lightInk = CatNortheastInk,
                darkContainer = Color(0xFF0E332D),
                darkInk = Color(0xFF5EEAD4)
            )
            "central" in key || "india" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Public,
                lightContainer = CatCentralBg,
                lightInk = CatCentralInk,
                darkContainer = Color(0xFF212054),
                darkInk = Color(0xFFA5B4FC)
            )
            "bank" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.AccountBalance,
                lightContainer = CatBankingBg,
                lightInk = CatBankingInk,
                darkContainer = Color(0xFF3E240E),
                darkInk = Color(0xFFFDBA74)
            )
            "upsc" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Gavel,
                lightContainer = CatCentralBg,
                lightInk = CatCentralInk,
                darkContainer = Color(0xFF212054),
                darkInk = Color(0xFFA5B4FC)
            )
            "ssc" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Groups,
                lightContainer = CatTripuraBg,
                lightInk = CatTripuraInk,
                darkContainer = Color(0xFF142A52),
                darkInk = Color(0xFF93C5FD)
            )
            "rail" in key || "rrb" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Train,
                lightContainer = CatAdmitBg,
                lightInk = CatAdmitInk,
                darkContainer = Color(0xFF112D42),
                darkInk = Color(0xFF7DD3FC)
            )
            "teach" in key || "tet" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.School,
                lightContainer = CatEducationBg,
                lightInk = CatEducationInk,
                darkContainer = Color(0xFF2E1A47),
                darkInk = Color(0xFFD8B4FE)
            )
            "police" in key || "defence" in key || "army" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Shield,
                lightContainer = CatDefenceBg,
                lightInk = CatDefenceInk,
                darkContainer = Color(0xFF173322),
                darkInk = Color(0xFF86EFAC)
            )
            "private" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.BusinessCenter,
                lightContainer = CatBankingBg,
                lightInk = CatBankingInk,
                darkContainer = Color(0xFF3E240E),
                darkInk = Color(0xFFFDBA74)
            )
            "apprentice" in key || "iti" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Build,
                lightContainer = CatNortheastBg,
                lightInk = CatNortheastInk,
                darkContainer = Color(0xFF0E332D),
                darkInk = Color(0xFF5EEAD4)
            )
            "admit" in key || "hall" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Badge,
                lightContainer = CatAdmitBg,
                lightInk = CatAdmitInk,
                darkContainer = Color(0xFF112D42),
                darkInk = Color(0xFF7DD3FC)
            )
            "result" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.EmojiEvents,
                lightContainer = CatResultsBg,
                lightInk = CatResultsInk,
                darkContainer = Color(0xFF3F161A),
                darkInk = Color(0xFFFCA5A5)
            )
            "answer" in key -> CategoryVisualStyle(
                icon = Icons.AutoMirrored.Rounded.FactCheck,
                lightContainer = CatNortheastBg,
                lightInk = CatNortheastInk,
                darkContainer = Color(0xFF0E332D),
                darkInk = Color(0xFF5EEAD4)
            )
            "syllabus" in key -> CategoryVisualStyle(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                lightContainer = CatCentralBg,
                lightInk = CatCentralInk,
                darkContainer = Color(0xFF212054),
                darkInk = Color(0xFFA5B4FC)
            )
            "paper" in key || "pyq" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.Description,
                lightContainer = CatTripuraBg,
                lightInk = CatTripuraInk,
                darkContainer = Color(0xFF142A52),
                darkInk = Color(0xFF93C5FD)
            )
            "scholar" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.AssignmentTurnedIn,
                lightContainer = CatBankingBg,
                lightInk = CatBankingInk,
                darkContainer = Color(0xFF3E240E),
                darkInk = Color(0xFFFDBA74)
            )
            "scheme" in key || "yojana" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.VolunteerActivism,
                lightContainer = CatDefenceBg,
                lightInk = CatDefenceInk,
                darkContainer = Color(0xFF173322),
                darkInk = Color(0xFF86EFAC)
            )
            "education" in key -> CategoryVisualStyle(
                icon = Icons.Rounded.School,
                lightContainer = CatEducationBg,
                lightInk = CatEducationInk,
                darkContainer = Color(0xFF2E1A47),
                darkInk = Color(0xFFD8B4FE)
            )
            else -> CategoryVisualStyle(
                icon = Icons.Rounded.Newspaper,
                lightContainer = CatTripuraBg,
                lightInk = CatTripuraInk,
                darkContainer = Color(0xFF142A52),
                darkInk = Color(0xFF93C5FD)
            )
        }
    }

    fun iconFor(categoryKeyOrSlug: String): ImageVector = styleFor(categoryKeyOrSlug).icon
}

@Composable
fun categoryColorsFor(categoryKeyOrSlug: String): Pair<Color, Color> {
    val style = CategoryIconMapper.styleFor(categoryKeyOrSlug)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) style.darkContainer to style.darkInk else style.lightContainer to style.lightInk
}

@Composable
fun CategoryIconBadge(
    categoryKeyOrSlug: String,
    contentDescription: String?,
    boxSize: Dp = 42.dp,
    iconSize: Dp = 21.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val style = CategoryIconMapper.styleFor(categoryKeyOrSlug)
    val (bg, ink) = categoryColorsFor(categoryKeyOrSlug)
    Surface(
        modifier = modifier.size(boxSize),
        shape = RoundedCornerShape(cornerRadius),
        color = bg,
        border = BorderStroke(1.dp, ink.copy(alpha = 0.14f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = style.icon,
                contentDescription = contentDescription,
                tint = ink,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
