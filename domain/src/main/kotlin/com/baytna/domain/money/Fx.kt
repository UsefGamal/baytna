package com.baytna.domain.money

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Conversion to and from the base currency (EGP) with rates the household enters itself. A rate is the number of
 * base minor units (piastres) one major unit of the other currency is worth: 1 USD = 48.50 EGP is 4850, 1 gram of
 * 21K gold = 4,100 EGP is 410000. Exact decimal arithmetic, rounded half-even to the nearest minor unit.
 */
object Fx {
    fun toBase(amountMinor: Long, from: CurrencyCode, rateMinor: Long): Long {
        if (from == CurrencyCode.BASE) return amountMinor
        return BigDecimal.valueOf(amountMinor).multiply(BigDecimal.valueOf(rateMinor))
            .divide(BigDecimal.valueOf(from.minorPerMajor), 0, RoundingMode.HALF_EVEN).longValueExact()
    }

    fun fromBase(baseMinor: Long, to: CurrencyCode, rateMinor: Long): Long {
        if (to == CurrencyCode.BASE) return baseMinor
        require(rateMinor > 0) { "rate must be positive" }
        return BigDecimal.valueOf(baseMinor).multiply(BigDecimal.valueOf(to.minorPerMajor))
            .divide(BigDecimal.valueOf(rateMinor), 0, RoundingMode.HALF_EVEN).longValueExact()
    }

    /** Rate implied by two amounts (for showing "1 USD = 48.50 EGP" on a converted transaction). */
    fun impliedRate(amountMinor: Long, from: CurrencyCode, baseMinor: Long): Long? {
        if (amountMinor <= 0) return null
        return BigDecimal.valueOf(baseMinor).multiply(BigDecimal.valueOf(from.minorPerMajor))
            .divide(BigDecimal.valueOf(amountMinor), 0, RoundingMode.HALF_EVEN).longValueExact()
    }
}

/** The household's current rates, by currency code. EGP always converts to itself; a missing rate converts to null. */
class Rates(private val rateMinorByCode: Map<String, Long>) {
    fun rate(code: String): Long? = if (code == CurrencyCode.BASE.name) 1L else rateMinorByCode[code]?.takeIf { it > 0 }

    fun toBase(amountMinor: Long, code: String): Long? {
        val currency = CurrencyCode.of(code) ?: return null
        if (currency == CurrencyCode.BASE) return amountMinor
        return rate(code)?.let { Fx.toBase(amountMinor, currency, it) }
    }

    /** Converts between two currencies through EGP, or null if either rate is missing. */
    fun convert(amountMinor: Long, from: String, to: String): Long? {
        if (from == to) return amountMinor
        val base = toBase(amountMinor, from) ?: return null
        val target = CurrencyCode.of(to) ?: return null
        if (target == CurrencyCode.BASE) return base
        return rate(to)?.let { Fx.fromBase(base, target, it) }
    }

    companion object {
        val NONE = Rates(emptyMap())
    }
}
