package com.baytna.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.baytna.app.R

/**
 * The House: the household's budget drawn as its building. Text tones keep 4.5:1 on paper, cards and the wall
 * (docs/UI_UX_RULES.md rule 6).
 */
object HouseTokens {
    val Ink = Color(0xFF2A1420)
    val Paper = Color(0xFFFFF8F1)
    val Trim = Color(0xFFFFF1E4)
    val TrimHigh = Color(0xFFFBE4D6)
    val TrimHighest = Color(0xFFF4D8CA)
    val Line = Color(0xFFF0DED5)
    val Muted = Color(0xFF6E5560)
    val Outline = Color(0xFF9A7F86)
    val Shutter = Color(0xFF0E6E73)
    val ShutterSlat = Color(0xFF2B8F92)
    val Lamp = Color(0xFFFFE27A)
    val Clay = Color(0xFFD9772B)
    val Red = Color(0xFFC4203A)
    val RedSlat = Color(0xFFDB4A5E)
    val RedText = Color(0xFFB81C36)
    val Amber = Color(0xFFF0B45C)
    val AmberText = Color(0xFF8A5200)

    val NightSky = Color(0xFF1C2450)
    val NightCard = Color(0xFF262F63)
    val NightHigh = Color(0xFF333D78)
    val NightHighest = Color(0xFF3F4A8A)
    val NightMuted = Color(0xFFC9C4E0)
    val NightOutline = Color(0xFF8289BD)
}

/** The colors of the drawn house on Home, by day and by night. The cat keeps its own colors in both. */
@Immutable
data class HouseColors(
    val sky: Color, val skyline: Color, val onSky: Color, val sun: Color,
    val wall: Color, val onWall: Color, val ground: Color, val door: Color, val street: Color,
    /** The evening over the Roof. */
    val dusk: Color, val duskline: Color, val duskSun: Color,
)

val HouseDay = HouseColors(
    sky = Color(0xFF9FE0E6), skyline = Color(0xFF84D0D8), onSky = HouseTokens.Ink, sun = HouseTokens.Lamp,
    wall = Color(0xFFF59A8B), onWall = HouseTokens.Ink, ground = Color(0xFFE07F74), door = HouseTokens.Shutter,
    street = Color(0xFFF3D9A8),
    dusk = Color(0xFFFFC9A6), duskline = Color(0xFFF0A48F), duskSun = Color(0xFFFFB45E),
)
val HouseNight = HouseColors(
    sky = HouseTokens.NightSky, skyline = Color(0xFF28326A), onSky = HouseTokens.Paper, sun = Color(0xFFFFF0B8),
    wall = Color(0xFFB4506A), onWall = Color(0xFFFFFFFF), ground = Color(0xFF96405A), door = HouseTokens.Lamp,
    street = Color(0xFF2B3468),
    dusk = HouseTokens.NightSky, duskline = Color(0xFF28326A), duskSun = Color(0xFFFFF0B8),
)

val LocalHouseColors = staticCompositionLocalOf { HouseDay }

/** Mishmish, the household's apricot cat. */
object CatTokens {
    val Fur = Color(0xFFF6933F)
    val Stripe = Color(0xFFD9651C)
    val Light = Color(0xFFFFE6CB)
    val Pink = Color(0xFFF2808F)
}

internal val HouseLightFinance = FinanceColors(
    income = Color(0xFF1D6B45), expense = HouseTokens.RedText, warning = Color(0xFF8A5200), transfer = Color(0xFF2D5C9A),
)
internal val HouseDarkFinance = FinanceColors(
    income = Color(0xFF8FDDB0), expense = Color(0xFFFFA3AE), warning = Color(0xFFFFC27A), transfer = Color(0xFFA9C7FF),
)

internal val HouseLightColors = with(HouseTokens) {
    lightColorScheme(
        primary = Shutter, onPrimary = Color.White,
        primaryContainer = Color(0xFFCDEDEE), onPrimaryContainer = Color(0xFF0A4A4E),
        secondary = Muted, onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFEDB0), onSecondaryContainer = Ink,
        tertiary = Color(0xFF8A5200), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFE9C7), onTertiaryContainer = Color(0xFF4A2F00),
        background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink,
        surfaceVariant = Line, onSurfaceVariant = Muted, surfaceTint = Shutter,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Trim, surfaceContainer = Trim,
        surfaceContainerHigh = TrimHigh, surfaceContainerHighest = TrimHighest,
        surfaceBright = Paper, surfaceDim = TrimHigh,
        inverseSurface = Ink, inverseOnSurface = Paper, inversePrimary = Lamp,
        outline = Outline, outlineVariant = Line, error = RedText,
    )
}

internal val HouseDarkColors = with(HouseTokens) {
    darkColorScheme(
        primary = Lamp, onPrimary = Ink,
        primaryContainer = Color(0xFF4A4A6E), onPrimaryContainer = Color(0xFFFFF0B8),
        secondary = NightMuted, onSecondary = Ink,
        secondaryContainer = NightHighest, onSecondaryContainer = Paper,
        tertiary = Color(0xFFFFC27A), onTertiary = Ink,
        tertiaryContainer = Color(0xFF54406A), onTertiaryContainer = Color(0xFFFFE9C7),
        background = NightSky, onBackground = Paper, surface = NightSky, onSurface = Paper,
        surfaceVariant = NightHigh, onSurfaceVariant = NightMuted, surfaceTint = Lamp,
        surfaceContainerLowest = NightSky, surfaceContainerLow = NightCard, surfaceContainer = NightCard,
        surfaceContainerHigh = NightHigh, surfaceContainerHighest = NightHighest,
        surfaceBright = NightHighest, surfaceDim = NightSky,
        inverseSurface = Paper, inverseOnSurface = Ink, inversePrimary = Shutter,
        outline = NightOutline, outlineVariant = Color(0xFF3A447F), error = Color(0xFFFFA3AE),
    )
}

/** Alexandria (OFL, docs/licenses/Alexandria-OFL.txt): one family drawn for Latin and Arabic together, in one variable file. */
@OptIn(ExperimentalTextApi::class)
val Alexandria = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { w ->
        Font(R.font.alexandria, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    },
)

/** Material's sizes in Alexandria. It runs wider than Roboto, so the default tracking is removed. */
internal val BaytnaTypography = Typography().run {
    fun TextStyle.house() = copy(fontFamily = Alexandria, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified)
    copy(
        displayLarge = displayLarge.house(), displayMedium = displayMedium.house(), displaySmall = displaySmall.house(),
        headlineLarge = headlineLarge.house(), headlineMedium = headlineMedium.house(), headlineSmall = headlineSmall.house(),
        titleLarge = titleLarge.house(), titleMedium = titleMedium.house(), titleSmall = titleSmall.house(),
        bodyLarge = bodyLarge.house(), bodyMedium = bodyMedium.house(), bodySmall = bodySmall.house(),
        labelLarge = labelLarge.house(), labelMedium = labelMedium.house(), labelSmall = labelSmall.house(),
    )
}
