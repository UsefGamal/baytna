package com.baytna.app.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.baytna.app.data.prefs.AppPalette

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

/**
 * Nile palette: the optional deep-blue theme (More > Appearance > Color theme). Same roles and contrast rules
 * as Evergreen. Blue is the brand, so green stays for income only and transfers use violet instead of blue.
 */
object NileTokens {
    // Light
    val Nile = Color(0xFF1F5C8B)
    val NileDeep = Color(0xFF123A5A)
    val Mist = Color(0xFFE1ECF5)
    val Porcelain = Color(0xFFF4F7FA)
    val White = Color(0xFFFFFFFF)
    val SurfaceHigh = Color(0xFFE8EEF3)
    val Divider = Color(0xFFE1E7ED)
    val Ink = Color(0xFF1D2A36)
    val MutedGrey = Color(0xFF7A8794) // borders and icons; text uses SecondaryText
    val SecondaryText = Color(0xFF566573)
    val Slate = Color(0xFF4A5C6E)
    val Error = Color(0xFFB3261E)
    val IncomeText = Color(0xFF1B7A4E)
    val ExpenseText = Color(0xFFB23F4A)
    val WarningText = Color(0xFF8A5D12)
    val TransferText = Color(0xFF5A4AA6)

    // Dark
    val DarkBackground = Color(0xFF0F161D)
    val DarkCard = Color(0xFF18212A)
    val DarkElevated = Color(0xFF212C37)
    val DarkHighest = Color(0xFF29353F)
    val DarkPrimary = Color(0xFF8EC1EA)
    val DarkOnPrimary = Color(0xFF0C2C46)
    val DarkPrimaryContainer = Color(0xFF1B3A55)
    val DarkSelected = Color(0xFF21405C)
    val DarkOnSelected = Color(0xFFD6E8F7)
    val DarkText = Color(0xFFEEF3F7)
    val DarkSecondaryText = Color(0xFFA2AFBB)
    val DarkOutline = Color(0xFF6C7A88)
    val DarkDivider = Color(0xFF2F3B47)
    val DarkSlate = Color(0xFFB3C4D4)
    val DarkIncome = Color(0xFF62C291)
    val DarkExpense = Color(0xFFEE8D93)
    val DarkWarning = Color(0xFFE6B866)
    val DarkTransfer = Color(0xFFB4A8F0)
    val DarkError = Color(0xFFFF8A80)
}

private val NileLightFinance = with(NileTokens) {
    FinanceColors(income = IncomeText, expense = ExpenseText, warning = WarningText, transfer = TransferText)
}
private val NileDarkFinance = with(NileTokens) {
    FinanceColors(income = DarkIncome, expense = DarkExpense, warning = DarkWarning, transfer = DarkTransfer)
}

private val NileLightColors = with(NileTokens) {
    lightColorScheme(
        primary = Nile,
        onPrimary = White,
        primaryContainer = Mist,
        onPrimaryContainer = NileDeep,
        secondary = Slate,
        onSecondary = White,
        secondaryContainer = Mist,
        onSecondaryContainer = NileDeep,
        tertiary = WarningText,
        onTertiary = White,
        tertiaryContainer = Color(0xFFF5EAD6),
        onTertiaryContainer = Color(0xFF4A3208),
        background = Porcelain,
        onBackground = Ink,
        surface = Porcelain,
        onSurface = Ink,
        surfaceVariant = Divider,
        onSurfaceVariant = SecondaryText,
        surfaceTint = Nile,
        surfaceContainerLowest = White,
        surfaceContainerLow = White,
        surfaceContainer = White,
        surfaceContainerHigh = SurfaceHigh,
        surfaceContainerHighest = Divider,
        surfaceBright = White,
        surfaceDim = Divider,
        inverseSurface = Ink,
        inverseOnSurface = Porcelain,
        inversePrimary = DarkPrimary,
        outline = MutedGrey,
        outlineVariant = Divider,
        error = Error,
    )
}

private val NileDarkColors = with(NileTokens) {
    darkColorScheme(
        primary = DarkPrimary,
        onPrimary = DarkOnPrimary,
        primaryContainer = DarkPrimaryContainer,
        onPrimaryContainer = DarkOnSelected,
        secondary = DarkSlate,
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
        inversePrimary = Nile,
        outline = DarkOutline,
        outlineVariant = DarkDivider,
        error = DarkError,
    )
}

/**
 * Fresh & calm palette (Insights redesign pack, 2026-12): teal brand on a pale sage background, selectable in
 * More > Appearance > Color theme. The pack's swatches are kept where they pass contrast; text tones are a step
 * deeper where the swatch is below 4.5:1 (secondary text #788780 and expense #C66B70 on light surfaces).
 */
object FreshTokens {
    // Light
    val Teal = Color(0xFF477F75)
    val TealDeep = Color(0xFF2C534C)
    val Sage = Color(0xFFB9D6CC)
    val SageMist = Color(0xFFE3EFEA)
    val Background = Color(0xFFF4F7F6)
    val White = Color(0xFFFFFFFF)
    val SurfaceHigh = Color(0xFFE9EFEC)
    val Divider = Color(0xFFDDE6E2)
    val Text = Color(0xFF263832)
    val MutedGrey = Color(0xFF788780) // borders and icons; text uses SecondaryText
    val SecondaryText = Color(0xFF5E6D66)
    val Slate = Color(0xFF4C625A)
    val Error = Color(0xFFB3261E)
    val IncomeText = Color(0xFF247A59)
    val ExpenseText = Color(0xFFA84F56)
    val WarningText = Color(0xFF8A5F16)
    val TransferText = Color(0xFF3A6E9E)

    // Dark
    val DarkBackground = Color(0xFF17221F)
    val DarkCard = Color(0xFF24332E)
    val DarkElevated = Color(0xFF2C3D37)
    val DarkHighest = Color(0xFF344740)
    val DarkPrimary = Color(0xFFA3D0C0)
    val DarkOnPrimary = Color(0xFF17221F)
    val DarkPrimaryContainer = Color(0xFF2F4D45)
    val DarkSelected = Color(0xFF35564C)
    val DarkOnSelected = Color(0xFFDDEFE8)
    val DarkText = Color(0xFFF0F5F2)
    val DarkSecondaryText = Color(0xFFA5B5AE)
    val DarkOutline = Color(0xFF71827B)
    val DarkDivider = Color(0xFF364740)
    val DarkSlate = Color(0xFFB9D6CC)
    val DarkIncome = Color(0xFF7FD0A6)
    val DarkExpense = Color(0xFFEE949A)
    val DarkWarning = Color(0xFFE3B567)
    val DarkTransfer = Color(0xFF8DB6E0)
    val DarkError = Color(0xFFFF8A80)
}

private val FreshLightFinance = with(FreshTokens) {
    FinanceColors(income = IncomeText, expense = ExpenseText, warning = WarningText, transfer = TransferText)
}
private val FreshDarkFinance = with(FreshTokens) {
    FinanceColors(income = DarkIncome, expense = DarkExpense, warning = DarkWarning, transfer = DarkTransfer)
}

private val FreshLightColors = with(FreshTokens) {
    lightColorScheme(
        primary = Teal,
        onPrimary = White,
        primaryContainer = SageMist,
        onPrimaryContainer = TealDeep,
        secondary = Slate,
        onSecondary = White,
        secondaryContainer = Sage,
        onSecondaryContainer = TealDeep,
        tertiary = WarningText,
        onTertiary = White,
        tertiaryContainer = Color(0xFFF5EAD6),
        onTertiaryContainer = Color(0xFF4A3208),
        background = Background,
        onBackground = Text,
        surface = Background,
        onSurface = Text,
        surfaceVariant = Divider,
        onSurfaceVariant = SecondaryText,
        surfaceTint = Teal,
        surfaceContainerLowest = White,
        surfaceContainerLow = White,
        surfaceContainer = White,
        surfaceContainerHigh = SurfaceHigh,
        surfaceContainerHighest = Divider,
        surfaceBright = White,
        surfaceDim = Divider,
        inverseSurface = Text,
        inverseOnSurface = Background,
        inversePrimary = DarkPrimary,
        outline = MutedGrey,
        outlineVariant = Divider,
        error = Error,
    )
}

private val FreshDarkColors = with(FreshTokens) {
    darkColorScheme(
        primary = DarkPrimary,
        onPrimary = DarkOnPrimary,
        primaryContainer = DarkPrimaryContainer,
        onPrimaryContainer = DarkOnSelected,
        secondary = DarkSlate,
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
        inversePrimary = Teal,
        outline = DarkOutline,
        outlineVariant = DarkDivider,
        error = DarkError,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BaytnaTheme(darkTheme: Boolean, palette: AppPalette = AppPalette.HOUSE, content: @Composable () -> Unit) {
    val (colors, finance) = when (palette) {
        AppPalette.HOUSE -> if (darkTheme) HouseDarkColors to HouseDarkFinance else HouseLightColors to HouseLightFinance
        AppPalette.EVERGREEN -> if (darkTheme) DarkColors to DarkFinance else LightColors to LightFinance
        AppPalette.NILE -> if (darkTheme) NileDarkColors to NileDarkFinance else NileLightColors to NileLightFinance
        AppPalette.FRESH -> if (darkTheme) FreshDarkColors to FreshDarkFinance else FreshLightColors to FreshLightFinance
    }
    CompositionLocalProvider(LocalFinanceColors provides finance, LocalHouseColors provides if (darkTheme) HouseNight else HouseDay) {
        // Expressive springs everywhere Material components animate; standard (calmer) springs when the phone asks for
        // less motion. Material 3 1.5+.
        val motion = if (com.baytna.app.ui.rememberReduceMotion()) MotionScheme.standard() else MotionScheme.expressive()
        MaterialTheme(colorScheme = colors, motionScheme = motion, typography = BaytnaTypography, content = content)
    }
}
