package com.baytna.domain.invest

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Egyptian Exchange tickers. A holding stores the bare ticker ("COMI"); Yahoo Finance quotes it as "COMI.CA", and the
 * household's synced price row for it is keyed "EGX:COMI". The EGX30 index is "^CASE30" on Yahoo.
 */
object EgxSymbols {
    const val KEY_PREFIX = "EGX:"
    const val EGX30 = "^CASE30"

    private val TICKER = Regex("^[A-Z][A-Z0-9]{1,7}$")

    /** "comi", " COMI.CA ", "EGX:COMI" → "COMI"; "EGX30", "^case30" → "^CASE30"; null for anything that is not a ticker. */
    fun normalize(raw: String?): String? {
        var s = raw?.trim()?.uppercase() ?: return null
        if (s.startsWith(KEY_PREFIX)) s = s.removePrefix(KEY_PREFIX)
        if (s.endsWith(".CA")) s = s.removeSuffix(".CA")
        if (s == "EGX30" || s == "^CASE30" || s == "CASE30") return EGX30
        return s.takeIf { TICKER.matches(it) }
    }

    /** The symbol Yahoo Finance uses. */
    fun yahoo(symbol: String): String = if (symbol == EGX30) EGX30 else "$symbol.CA"

    /** The id (and currency) of the household's synced price row for [symbol]. */
    fun key(symbol: String): String = KEY_PREFIX + symbol

    fun isKey(key: String): Boolean = key.startsWith(KEY_PREFIX)

    fun symbolOf(key: String): String? = if (isKey(key)) key.removePrefix(KEY_PREFIX) else null
}

/** Where the price a fund or stock is valued at came from. */
enum class HoldingPriceSource { TYPED, AUTO, NONE }

data class HoldingPrice(val priceMicro: Long?, val source: HoldingPriceSource, val at: Long?)

/**
 * Picks the price per unit of a stock. Unlike exchange rates (where a typed rate stays until "Use automatic price"),
 * a share price moves every trading day, so the newest one wins: a price typed or read from a screenshot is used until
 * a newer automatic price arrives, and an automatic price is used until someone types a newer one.
 */
object StockPricing {
    fun choose(typedMicro: Long?, typedAt: Long?, autoMicro: Long?, autoAt: Long?): HoldingPrice {
        val typed = typedMicro?.takeIf { it > 0 }
        val auto = autoMicro?.takeIf { it > 0 }
        return when {
            typed != null && (auto == null || (typedAt ?: 0) >= (autoAt ?: 0)) -> HoldingPrice(typed, HoldingPriceSource.TYPED, typedAt)
            auto != null -> HoldingPrice(auto, HoldingPriceSource.AUTO, autoAt)
            else -> HoldingPrice(null, HoldingPriceSource.NONE, null)
        }
    }

    /** Largest price accepted from a feed: EGP 1,000,000 a share (×1,000,000), or an index level of 1,000,000. */
    private const val MAX_MICRO = 1_000_000L * 1_000_000L

    /** A quoted price ("82.35") as × 1,000,000, or null for zero, negative or absurd values. */
    fun micro(price: BigDecimal): Long? {
        if (price.signum() <= 0) return null
        val m = price.movePointRight(6).setScale(0, RoundingMode.HALF_EVEN)
        return m.toLong().takeIf { it in 1..MAX_MICRO }
    }

    /** [unitsMicro] × [priceMicro] in EGP piastres. */
    fun valueMinor(unitsMicro: Long, priceMicro: Long): Long =
        BigDecimal.valueOf(unitsMicro).multiply(BigDecimal.valueOf(priceMicro))
            .movePointLeft(10).setScale(0, RoundingMode.HALF_EVEN).toLong()

    /** EGP piastres per unit as × 1,000,000 from a total value and units held, or null when units are zero. */
    fun priceFromValue(valueMinor: Long, unitsMicro: Long): Long? {
        if (unitsMicro <= 0 || valueMinor <= 0) return null
        return BigDecimal.valueOf(valueMinor).movePointRight(10)
            .divide(BigDecimal.valueOf(unitsMicro), 0, RoundingMode.HALF_EVEN).toLong().takeIf { it > 0 }
    }
}

/** A buy or sell order that was filled at the broker. */
enum class FillSide { BUY, SELL }

/** What a holding looks like after a filled order: units, and cost (sales take out the average cost of what was sold). */
data class FillResult(val unitsMicro: Long, val costMinor: Long)

object Fills {
    fun apply(unitsMicro: Long, costMinor: Long, side: FillSide, fillUnitsMicro: Long, fillPriceMicro: Long?): FillResult = when (side) {
        FillSide.BUY -> FillResult(
            Math.addExact(unitsMicro, fillUnitsMicro),
            costMinor + (fillPriceMicro?.let { StockPricing.valueMinor(fillUnitsMicro, it) } ?: 0L),
        )
        FillSide.SELL -> {
            val sold = minOf(fillUnitsMicro, unitsMicro)
            val left = unitsMicro - sold
            val costLeft = if (unitsMicro <= 0) 0L else BigDecimal.valueOf(costMinor).multiply(BigDecimal.valueOf(left))
                .divide(BigDecimal.valueOf(unitsMicro), 0, RoundingMode.HALF_EVEN).toLong()
            FillResult(left, costLeft)
        }
    }
}
