package com.baytna.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Baytna Evergreen palette. Every color the app uses is defined here (plus [CategoryPalette]); screens read
 * them through MaterialTheme.colorScheme or [LocalFinanceColors] and never hardcode hex values.
 *
 * Evergreen is the brand (buttons, active navigation). Emerald is reserved for positive money. Light-theme
 * text tones are a step deeper than the swatch tones so text stays at 4.5:1 or more on ivory, white cards and
 * surfaceContainerHigh (docs/UI_UX_RULES.md rule 6).
 */
object EvergreenTokens {
    // Light
    val Evergreen = Color(0xFF176B52)
    val EvergreenDeep = Color(0xFF0F4A38)
    val SageMist = Color(0xFFE5F1EA)
    val WarmIvory = Color(0xFFF6F7F2)
    val White = Color(0xFFFFFFFF)
    val SurfaceHigh = Color(0xFFECEFE8)
    val Divider = Color(0xFFE7EBE5)
    val Charcoal = Color(0xFF26352E)
    val MutedGrey = Color(0xFF77827B) // borders and icons; text uses SecondaryText
    val SecondaryText = Color(0xFF5F6B64)
    val Sage = Color(0xFF4F6359)
    val Error = Color(0xFFB3261E)

    // Swatch tones from the brief, and their text-safe light variants.
    val Emerald = Color(0xFF21865B)
    val EmeraldText = Color(0xFF1C7A50)
    val MutedRed = Color(0xFFC45B5B)
    val MutedRedText = Color(0xFFB04848)
    val Amber = Color(0xFFC18A36)
    val AmberText = Color(0xFF8A5F16)
    val Info = Color(0xFF4D83B5)
    val InfoText = Color(0xFF3A6E9E)

    // Dark
    val DarkBackground = Color(0xFF121A16)
    val DarkCard = Color(0xFF1D2822)
    val DarkElevated = Color(0xFF26332B)
    val DarkHighest = Color(0xFF2E3C33)
    val DarkPrimary = Color(0xFF83C5A5)
    val DarkOnPrimary = Color(0xFF0B3828)
    val DarkPrimaryContainer = Color(0xFF1F4D3C)
    val DarkSelected = Color(0xFF2C4A3B)
    val DarkOnSelected = Color(0xFFD7EEDF)
    val DarkText = Color(0xFFF0F4F0)
    val DarkSecondaryText = Color(0xFFA4B0A7)
    val DarkOutline = Color(0xFF6E7B72)
    val DarkDivider = Color(0xFF344139)
    val DarkSage = Color(0xFFB4CCBC)
    val DarkIncome = Color(0xFF5FC08F)
    val DarkExpense = Color(0xFFE58B87)
    val DarkWarning = Color(0xFFE3B567)
    val DarkInfo = Color(0xFF8DB6E0)
    val DarkError = Color(0xFFFF8A80)
}

/** Semantic finance colors, independent of the Material scheme. Never used for category identity. */
@Immutable
data class FinanceColors(val income: Color, val expense: Color, val warning: Color, val transfer: Color)

private val LightFinance = with(EvergreenTokens) {
    FinanceColors(income = EmeraldText, expense = MutedRedText, warning = AmberText, transfer = InfoText)
}
private val DarkFinance = with(EvergreenTokens) {
    FinanceColors(income = DarkIncome, expense = DarkExpense, warning = DarkWarning, transfer = DarkInfo)
}

val LocalFinanceColors = staticCompositionLocalOf { LightFinance }

private val LightColors = with(EvergreenTokens) {
    lightColorScheme(
        primary = Evergreen,
        onPrimary = White,
        primaryContainer = SageMist,
        onPrimaryContainer = EvergreenDeep,
        secondary = Sage,
        onSecondary = White,
        // Selected navigation item and other selected states: pale sage, not the Material default purple.
        secondaryContainer = SageMist,
        onSecondaryContainer = EvergreenDeep,
        tertiary = AmberText,
        onTertiary = White,
        tertiaryContainer = Color(0xFFF5EAD6),
        onTertiaryContainer = Color(0xFF4A3208),
        background = WarmIvory,
        onBackground = Charcoal,
        surface = WarmIvory,
        onSurface = Charcoal,
        surfaceVariant = Divider,
        onSurfaceVariant = SecondaryText,
        surfaceTint = Evergreen,
        surfaceContainerLowest = White,
        surfaceContainerLow = White,
        surfaceContainer = White,
        surfaceContainerHigh = SurfaceHigh,
        surfaceContainerHighest = Divider,
        surfaceBright = White,
        surfaceDim = Divider,
        inverseSurface = Charcoal,
        inverseOnSurface = WarmIvory,
        inversePrimary = DarkPrimary,
        outline = MutedGrey,
        outlineVariant = Divider,
        error = Error,
    )
}

private val DarkColors = with(EvergreenTokens) {
    darkColorScheme(
        primary = DarkPrimary,
        onPrimary = DarkOnPrimary,
        primaryContainer = DarkPrimaryContainer,
        onPrimaryContainer = DarkOnSelected,
        secondary = DarkSage,
        onSecondary = DarkOnPrimary,
        secondaryContainer = DarkSelected,
        onSecondaryContainer = DarkOnSelected,
        tertiary = DarkWarning,
        onTertiary = Color(0xFF3D2A05),
        tertiaryContainer = Color(0xFF4A3A1C),
        onTertiaryContainer = Color(0xFFF5E2BF),
        background = DarkBackground,
        onBackground = DarkText,
        surface = DarkBackground,
        onSurface = DarkText,
        surfaceVariant = DarkElevated,
        onSurfaceVariant = DarkSecondaryText,
        surfaceTint = DarkPrimary,
        surfaceContainerLowest = DarkBackground,
        surfaceContainerLow = DarkCard,
        surfaceContainer = DarkCard,
        surfaceContainerHigh = DarkElevated,
        surfaceContainerHighest = DarkHighest,
        surfaceBright = DarkHighest,
        surfaceDim = DarkBackground,
        inverseSurface = DarkText,
        inverseOnSurface = DarkBackground,
        inversePrimary = Evergreen,
        outline = DarkOutline,
        outlineVariant = DarkDivider,
        error = DarkError,
    )
}

@Composable
fun BaytnaTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFinanceColors provides if (darkTheme) DarkFinance else LightFinance) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
    }
}
