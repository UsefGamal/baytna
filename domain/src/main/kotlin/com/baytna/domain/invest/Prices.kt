package com.baytna.domain.invest

import com.baytna.domain.money.CurrencyCode
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.ZonedDateTime

/** Where the price in use for a currency came from. */
enum class PriceSource { MANUAL, AUTO, NONE }

/** A rate the household typed: [rateMinor] EGP piastres for one unit. [useAuto] means "follow the automatic price". */
data class ManualRate(val rateMinor: Long, val updatedAt: Long, val useAuto: Boolean = false)

/**
 * A price fetched automatically, shared by both phones. [heldRateMinor] is a newer price that moved more than
 * [PriceMath.JUMP_PERCENT] in one go and waits for someone to confirm it.
 */
data class AutoPrice(
    val rateMinor: Long,
    val source: String,
    val fetchedAt: Long,
    val estimate: Boolean = false,
    val heldRateMinor: Long? = null,
)

/** The price a currency is valued at, and why. */
data class ResolvedPrice(
    val currency: String,
    val rateMinor: Long?,
    val source: PriceSource,
    /** The automatic price, when there is one, even if a typed price wins. */
    val auto: AutoPrice?,
    /** When the price in use was typed or fetched. */
    val updatedAt: Long?,
    /** Worked out from the world gold price, not a local quote. */
    val estimate: Boolean,
    /** An automatic price that has not been refreshed for [PriceResolver.STALE_MS]. */
    val stale: Boolean,
)

/**
 * Picks the price for each currency. A typed price always wins over an automatic one, until someone taps
 * "Use automatic price" (which sets [ManualRate.useAuto]). With nothing automatic yet, a typed price is used either way.
 */
object PriceResolver {
    const val STALE_MS = 3L * 24 * 60 * 60 * 1000

    fun resolve(currency: String, manual: ManualRate?, auto: AutoPrice?, now: Long): ResolvedPrice {
        val typed = manual?.takeIf { it.rateMinor > 0 }
        val fetched = auto?.takeIf { it.rateMinor > 0 }
        return when {
            typed != null && (!typed.useAuto || fetched == null) ->
                ResolvedPrice(currency, typed.rateMinor, PriceSource.MANUAL, fetched, typed.updatedAt, estimate = false, stale = false)
            fetched != null ->
                ResolvedPrice(currency, fetched.rateMinor, PriceSource.AUTO, fetched, fetched.fetchedAt, fetched.estimate,
                    stale = now - fetched.fetchedAt > STALE_MS)
            else -> ResolvedPrice(currency, null, PriceSource.NONE, null, null, estimate = false, stale = false)
        }
    }

    /** Every non-EGP currency the app knows, in [CurrencyCode] order. */
    fun resolveAll(manual: Map<String, ManualRate>, auto: Map<String, AutoPrice>, now: Long): List<ResolvedPrice> =
        CurrencyCode.entries.filter { it != CurrencyCode.BASE }.map { resolve(it.name, manual[it.name], auto[it.name], now) }

    /** The rates to value money with, by currency code (EGP piastres per unit), leaving out currencies with no price. */
    fun rateMap(manual: Map<String, ManualRate>, auto: Map<String, AutoPrice>, now: Long): Map<String, Long> =
        (manual.keys + auto.keys).mapNotNull { c -> resolve(c, manual[c], auto[c], now).rateMinor?.let { c to it } }.toMap()
}

/** What to do with a freshly fetched price: store it, or keep the old one and hold the new one for confirmation. */
enum class PriceDecision { APPLY, HOLD }

object PriceMath {
    /** A move bigger than this, in percent, waits for a person to confirm it (a bad feed must not rewrite values). */
    const val JUMP_PERCENT = 25

    /** Prices above this (EGP 100 million for one unit) are treated as a broken feed. */
    private const val MAX_RATE_MINOR = 10_000_000_000L

    /** EGP piastres for one unit, from a price quoted in EGP ("47.6012"). */
    fun piastres(egp: BigDecimal): Long? {
        if (egp.signum() <= 0) return null
        val minor = egp.movePointRight(2).setScale(0, RoundingMode.HALF_EVEN)
        return minor.toLong().takeIf { it in 1..MAX_RATE_MINOR }
    }

    /** EGP piastres for one unit, from how much of that unit one EGP buys (0.0210 dollars per pound). */
    fun piastresFromInverse(unitsPerEgp: BigDecimal): Long? {
        if (unitsPerEgp.signum() <= 0) return null
        return piastres(BigDecimal.ONE.divide(unitsPerEgp, 10, RoundingMode.HALF_EVEN))
    }

    /** A karat's price per gram from the 24K price: 21K is 87.5% gold and 18K is 75%. */
    fun karatFrom24(price24Minor: Long, karat: Int): Long =
        BigDecimal.valueOf(price24Minor).multiply(BigDecimal.valueOf(karat.toLong()))
            .divide(BigDecimal.valueOf(24), 0, RoundingMode.HALF_EVEN).toLong()

    /** The gold currency for a karat (24 → GOLD24), or null for karats the app does not hold. */
    fun goldCode(karat: Int): String? = CurrencyCode.of("GOLD$karat")?.name

    fun isBigJump(old: Long?, new: Long): Boolean =
        old != null && old > 0 && Math.abs(new - old).toBigDecimal().multiply(BigDecimal.valueOf(100)) >
            BigDecimal.valueOf(old).multiply(BigDecimal.valueOf(JUMP_PERCENT.toLong()))

    /**
     * Compares a fetched price with the automatic price already stored. A big move is held for confirmation and stays
     * held while fetches keep showing it; it clears by itself once the feed is back near the stored price. The first
     * price is stored as it comes: a typed price, if there is one, still wins over it.
     */
    fun decide(current: AutoPrice?, fetchedMinor: Long): PriceDecision =
        if (isBigJump(current?.rateMinor, fetchedMinor)) PriceDecision.HOLD else PriceDecision.APPLY

    /** Change from [old] to [new] in tenths of a percent (12 = +1.2%), or null without an old price. */
    fun changePermille(old: Long?, new: Long): Long? = if (old == null || old <= 0) null else
        BigDecimal.valueOf(new - old).multiply(BigDecimal.valueOf(1000)).divide(BigDecimal.valueOf(old), 0, RoundingMode.HALF_EVEN).toLong()
}

/** When the daily price fetch runs and whether it needs to. */
object PriceSchedule {
    /** Around 2 PM Cairo, after the Central Bank of Egypt publishes the day's rates. */
    const val HOUR = 14

    /** Prices younger than this are left alone, so when one phone has fetched, the other just reads them through sync. */
    const val FRESH_MS = 20L * 60 * 60 * 1000

    fun delayToNextRun(now: ZonedDateTime, hour: Int = HOUR): Duration {
        var next = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** True when any of [currencies] has no automatic price or one older than [FRESH_MS]. */
    fun needsFetch(auto: Map<String, AutoPrice>, currencies: Collection<String>, now: Long): Boolean =
        currencies.any { c -> auto[c]?.let { now - it.fetchedAt >= FRESH_MS } ?: true }
}
