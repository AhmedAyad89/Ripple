package app.ripple.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ripple.R
import app.ripple.core.Level

// The design system's colours, under the Material role each one plays:
//   background = Paper, surface = Card, surfaceVariant = Sunken, outlineVariant = Line,
//   onSurface = Ink, onSurfaceVariant = Muted, outline = Faint (outlines only, never text),
//   surfaceContainerHigh = Card and surfaceContainerHighest = Sunken, for Material's own dialogs,
//   primary = Green ink, primaryContainer = Green wash, tertiary = Sleep blue (for sleep only),
//   scrim = what a sheet dims the screen with.
// Screens read these roles and never write a colour of their own.

private val LightColors = lightColorScheme(
    background = Color(0xFFF6F2EA),
    onBackground = Color(0xFF22201C),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF22201C),
    surfaceVariant = Color(0xFFEFE9DE),
    onSurfaceVariant = Color(0xFF6E675C),
    surfaceContainerHigh = Color(0xFFFFFDF9),
    surfaceContainerHighest = Color(0xFFEFE9DE),
    outline = Color(0xFFA39C8F),
    outlineVariant = Color(0xFFECE5D8),
    primary = Color(0xFF1F4539),
    onPrimary = Color(0xFFFFFDF9),
    primaryContainer = Color(0xFFE3ECE6),
    onPrimaryContainer = Color(0xFF1F4539),
    tertiary = Color(0xFF56708F),
    onTertiary = Color(0xFFFFFDF9),
    scrim = Color(0xFF22201C)
)

private val DarkColors = darkColorScheme(
    background = Color(0xFF15171B),
    onBackground = Color(0xFFECE7DC),
    surface = Color(0xFF1E2126),
    onSurface = Color(0xFFECE7DC),
    surfaceVariant = Color(0xFF262A30),
    onSurfaceVariant = Color(0xFFA39C8F),
    surfaceContainerHigh = Color(0xFF1E2126),
    surfaceContainerHighest = Color(0xFF262A30),
    outline = Color(0xFF7D776D),
    outlineVariant = Color(0xFF2A2E35),
    primary = Color(0xFF8FC0A5),
    onPrimary = Color(0xFF15171B),
    primaryContainer = Color(0xFF23332C),
    onPrimaryContainer = Color(0xFF8FC0A5),
    tertiary = Color(0xFF8CA6C4),
    onTertiary = Color(0xFF15171B)
)

/** What a day's levels are drawn in. Nothing else uses these colours. */
@Immutable
data class LevelColors(val fine: Color, val meh: Color, val bad: Color) {
    fun of(level: Level): Color = when (level) {
        Level.Fine -> fine
        Level.Meh -> meh
        Level.Bad -> bad
    }
}

private val LightLevels = LevelColors(fine = Color(0xFF3F8F62), meh = Color(0xFF9A6A14), bad = Color(0xFF6E4A8C))
private val DarkLevels = LevelColors(fine = Color(0xFF5DBD85), meh = Color(0xFFE0B86A), bad = Color(0xFFB9A6E6))

val LocalLevelColors = staticCompositionLocalOf { LightLevels }

@OptIn(ExperimentalTextApi::class)
private fun variableFont(resId: Int, weight: FontWeight) =
    Font(resId, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** The journal's voice: titles, entry names and the coach. */
private val Newsreader = FontFamily(
    variableFont(R.font.newsreader, FontWeight.Normal),
    variableFont(R.font.newsreader, FontWeight.Medium)
)

/** The instrument's voice: labels, numbers and buttons. */
private val Inter = FontFamily(
    variableFont(R.font.inter, FontWeight.Normal),
    variableFont(R.font.inter, FontWeight.Medium),
    variableFont(R.font.inter, FontWeight.SemiBold)
)

private fun style(family: FontFamily, weight: FontWeight, size: Double, lineHeight: Int) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    // Even-width digits, so times and counts line up.
    fontFeatureSettings = "tnum"
)

private val RippleTypography = Typography(
    // Large title
    headlineLarge = style(Newsreader, FontWeight.Medium, 34.0, 40),
    // Title
    headlineMedium = style(Newsreader, FontWeight.Medium, 28.0, 34),
    // Heading
    titleLarge = style(Newsreader, FontWeight.Normal, 20.0, 26),
    // Entry
    titleMedium = style(Newsreader, FontWeight.Normal, 17.0, 22),
    // Body
    bodyMedium = style(Inter, FontWeight.Normal, 15.0, 22),
    // Callout
    labelLarge = style(Inter, FontWeight.Medium, 14.0, 20),
    // Section, written in capitals
    labelMedium = style(Inter, FontWeight.SemiBold, 13.0, 18),
    // Caption
    bodySmall = style(Inter, FontWeight.Normal, 12.5, 17),
    // Small
    labelSmall = style(Inter, FontWeight.Medium, 11.0, 14)
)

// Corners get rounder as things get bigger. Chips and pills are fully round (CircleShape).
private val RippleShapes = Shapes(
    // Control: buttons, inputs, switches
    small = RoundedCornerShape(12.dp),
    // Card
    medium = RoundedCornerShape(18.dp),
    // Sheet
    large = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
)

private val ShadowInk = Color(0xFF3C2D14)

/** The one shadow cards have. In the dark a card is only a lighter surface. */
@Composable
fun Modifier.cardShadow(shape: Shape): Modifier = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
    this
} else {
    dropShadow(shape, Shadow(20.dp, ShadowInk, spread = (-10).dp, offset = DpOffset(0.dp, 6.dp), alpha = 0.18f))
        .dropShadow(shape, Shadow(2.dp, ShadowInk, offset = DpOffset(0.dp, 1.dp), alpha = 0.06f))
}

@Composable
fun RippleTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLevelColors provides if (dark) DarkLevels else LightLevels) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = RippleTypography,
            shapes = RippleShapes,
            content = content
        )
    }
}
