package com.baytna.domain.money

/**
 * Money is always held as an integer count of minor units (EGP piastres).
 * Never use Float/Double for money.
 */
@JvmInline
value class Money(val minor: Long) : Comparable<Money> {
    operator fun plus(other: Money) = Money(Math.addExact(minor, other.minor))
    operator fun minus(other: Money) = Money(Math.subtractExact(minor, other.minor))
    operator fun unaryMinus() = Money(Math.negateExact(minor))
    override fun compareTo(other: Money) = minor.compareTo(other.minor)
    val isPositive get() = minor > 0
    val isNegative get() = minor < 0

    companion object {
        val ZERO = Money(0)
    }
}

fun Iterable<Money>.sum(): Money = fold(Money.ZERO) { acc, m -> acc + m }

/**
 * Currencies an account can hold, with their minor-unit exponent. EGP is the household's base currency; the others
 * are shown in EGP using rates the household sets itself (see [Fx]). Gold is held in grams with two decimals, by
 * karat, because 24K and 21K are priced differently in Egypt.
 */
enum class CurrencyCode(val minorDigits: Int, val isGold: Boolean = false) {
    EGP(2), USD(2), EUR(2), SAR(2), GOLD24(2, isGold = true), GOLD21(2, isGold = true), GOLD18(2, isGold = true);

    val minorPerMajor: Long get() = pow10(minorDigits)

    companion object {
        val BASE = EGP

        /** Unknown codes (for example from a newer app version) are null rather than an error. */
        fun of(code: String?): CurrencyCode? = entries.firstOrNull { it.name == code }
    }
}

internal fun pow10(n: Int): Long {
    var r = 1L
    repeat(n) { r *= 10 }
    return r
}
