package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemeMode

// Website palette (style.css :root). Dark only: the website declares
// color-scheme: dark and has no light theme, so the app is forced dark
// whatever themeMode says (the parameter stays for call-site
// compatibility until the About appearance picker is removed there).
private val HextechDarkColorScheme = darkColorScheme(
    primary = BrushedGold,
    onPrimary = DeepGoldOnPrimary,
    primaryContainer = GoldContainerDark,
    onPrimaryContainer = BrightGold,
    secondary = ArcaneCyan,
    onSecondary = DeepCyanOnSecondary,
    secondaryContainer = CyanContainerDark,
    onSecondaryContainer = Color(0xFF8FFBF0),
    tertiary = MythicViolet,
    onTertiary = Color(0xFF170B33),
    tertiaryContainer = VioletContainerDark,
    onTertiaryContainer = Color(0xFFE0D6FF),
    background = ObsidianVoid,
    onBackground = MistText,
    surface = DeepSlate,
    onSurface = MistText,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = MutedSlateText,
    outline = SlateOutline,
    outlineVariant = SlateOutline,
    error = NerfCrimson,
    onError = Color.White,
    errorContainer = Color(0xFF4C141A),
    onErrorContainer = Color(0xFFFFD6D9)
)

@Immutable
data class HextechExtendedColors(
    val isDark: Boolean = true,
    val goldBorder: Color = BrushedGold.copy(alpha = 0.55f),
    val tierS: Color = TierSColor,
    val tierA: Color = TierAColor,
    val tierB: Color = TierBColor,
    val tierC: Color = TierCColor,
    val tierX: Color = TierXColor,
    val buff: Color = BuffEmerald,
    val nerf: Color = NerfCrimson,
    val adjust: Color = AdjustAmber,
    val liveBadge: Color = BrushedGold,
    val pbeBadge: Color = ArcaneCyan
)

val LocalHextechColors = staticCompositionLocalOf { HextechExtendedColors() }

// Website radii: --radius 16, cards 16, rows/comp-cards 14, inputs 12,
// sheets/heroes 20.
private val HextechShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun TacticiansForgeTheme(
    // Kept for call-site compatibility; ignored — always dark (website
    // parity). Removing the parameter is a follow-up once every caller
    // and the About appearance picker are updated.
    @Suppress("UNUSED_PARAMETER") themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val extendedColors = HextechExtendedColors(
        isDark = true,
        goldBorder = BrushedGold.copy(alpha = 0.55f),
        tierS = TierSColor,
        tierA = TierAColor,
        tierB = TierBColor,
        tierC = TierCColor,
        tierX = TierXColor,
        buff = BuffEmerald,
        nerf = NerfCrimson,
        adjust = AdjustAmber,
        liveBadge = BrushedGold,
        pbeBadge = ArcaneCyan
    )

    CompositionLocalProvider(LocalHextechColors provides extendedColors) {
        MaterialTheme(
            colorScheme = HextechDarkColorScheme,
            typography = Typography,
            shapes = HextechShapes,
            content = content
        )
    }
}
