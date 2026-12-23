package com.baytna.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.baytna.app.R
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

@Composable
@ReadOnlyComposable
fun currentLocale(): Locale {
    val locales = LocalConfiguration.current.locales
    return if (locales.isEmpty) Locale.getDefault() else locales[0]
}

object Fmt {
    /** Formats minor units exactly (BigDecimal, no floating point) using the locale's digits and separators. */
    fun money(context: Context, money: Money, locale: Locale, signed: Boolean = false, currency: String = CurrencyCode.BASE.name, whole: Boolean = false): String =
        withCurrency(context, number(money, locale, signed, currency, whole), currency)

    /**
     * The amount without its currency. [whole] rounds pounds to the nearest one for summaries; amounts under one pound
     * and other currencies (gold is in grams) keep their decimals.
     */
    fun number(money: Money, locale: Locale, signed: Boolean = false, currency: String = CurrencyCode.BASE.name, whole: Boolean = false): String {
        val code = CurrencyCode.of(currency) ?: CurrencyCode.BASE
        val rounded = whole && code == CurrencyCode.BASE && kotlin.math.abs(money.minor) >= code.minorPerMajor
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = if (rounded || money.minor % code.minorPerMajor == 0L) 0 else code.minorDigits
            maximumFractionDigits = if (rounded) 0 else code.minorDigits
            roundingMode = java.math.RoundingMode.HALF_UP
        }
        val value = BigDecimal.valueOf(kotlin.math.abs(money.minor), code.minorDigits)
        val number = nf.format(value)
        val sign = when {
            money.minor < 0 -> "−"
            signed && money.minor > 0 -> "+"
            else -> ""
        }
        return sign + number
    }

    /** "1,250 EGP" for EGP; "1,250 USD" or "2.5 g 21K" for other currencies. */
    fun withCurrency(context: Context, number: String, currency: String): String =
        if (currency == CurrencyCode.BASE.name || CurrencyCode.of(currency) == null) context.getString(R.string.money_format, number)
        else context.getString(R.string.money_format_foreign, number, context.getString(currencySymbolRes(currency)))

    fun currencySymbolRes(currency: String): Int = when (CurrencyCode.of(currency)) {
        CurrencyCode.USD -> R.string.cur_usd
        CurrencyCode.EUR -> R.string.cur_eur
        CurrencyCode.SAR -> R.string.cur_sar
        CurrencyCode.GOLD24 -> R.string.cur_gold24
        CurrencyCode.GOLD21 -> R.string.cur_gold21
        CurrencyCode.GOLD18 -> R.string.cur_gold18
        CurrencyCode.EGP, null -> R.string.currency_symbol
    }

    fun currencyNameRes(currency: String): Int = when (CurrencyCode.of(currency)) {
        CurrencyCode.USD -> R.string.cur_name_usd
        CurrencyCode.EUR -> R.string.cur_name_eur
        CurrencyCode.SAR -> R.string.cur_name_sar
        CurrencyCode.GOLD24 -> R.string.cur_name_gold24
        CurrencyCode.GOLD21 -> R.string.cur_name_gold21
        CurrencyCode.GOLD18 -> R.string.cur_name_gold18
        CurrencyCode.EGP, null -> R.string.cur_name_egp
    }

    /** Dates use the same digits as amounts. A plain formatter always writes Western digits, also in Arabic. */
    fun dateFormat(pattern: String, locale: Locale): DateTimeFormatter =
        DateTimeFormatter.ofPattern(pattern, locale).withDecimalStyle(DecimalStyle.of(locale))

    fun dateFormat(style: FormatStyle, locale: Locale): DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(style).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))

    fun monthTitle(month: YearMonth, locale: Locale): String =
        month.format(dateFormat("LLLL yyyy", locale))

    /** "25 Nov – 24 Dec" for a budget month that does not start on the 1st. */
    fun periodRange(period: Period, locale: Locale): String {
        val f = dateFormat("d MMM", locale)
        return "${period.startDate.format(f)} – ${period.endDateInclusive.format(f)}"
    }

    fun date(epochMs: Long, locale: Locale): String =
        Instant.ofEpochMilli(epochMs).atZone(CAIRO).toLocalDate()
            .format(dateFormat(FormatStyle.MEDIUM, locale))

    fun dayHeader(date: LocalDate, locale: Locale): String =
        date.format(dateFormat("EEEE, d MMMM", locale))

    fun localDate(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(CAIRO).toLocalDate()

    fun percent(value: Long, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(value / 100.0)
}

/** True while privacy mode is on. Provided once at the app root from the saved setting. */
val LocalHideAmounts = staticCompositionLocalOf { false }

/** Shown instead of the number while amounts are hidden; same width for every amount so nothing leaks. */
const val HIDDEN_AMOUNT = "••••"

/**
 * Every on-screen amount goes through here, so privacy mode applies across the whole app in one place.
 * Amounts often sit inside sentences ("Spent X of Y"), so they are masked as text rather than blurred:
 * a blur would hide the words around them too, and masking works on every Android version.
 */
@Composable
fun money(m: Money, signed: Boolean = false, currency: String = CurrencyCode.BASE.name, whole: Boolean = false): String =
    if (LocalHideAmounts.current) {
        Fmt.withCurrency(LocalContext.current, HIDDEN_AMOUNT, currency)
    } else {
        Fmt.money(LocalContext.current, m, currentLocale(), signed, currency, whole)
    }

/** A whole-pound amount without "EGP", for small figures under a total that already shows the currency. */
@Composable
fun shortAmount(m: Money): String = if (LocalHideAmounts.current) HIDDEN_AMOUNT else Fmt.number(m, currentLocale(), whole = true)

/** The symbol shown after an amount field for [currency]. */
@Composable
fun currencySymbol(currency: String): String = androidx.compose.ui.res.stringResource(Fmt.currencySymbolRes(currency))

@Composable
fun currencyName(currency: String): String = androidx.compose.ui.res.stringResource(Fmt.currencyNameRes(currency))
