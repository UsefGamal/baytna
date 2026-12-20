package com.baytna.domain.invest

import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.money.Rates
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What a holding is. Each kind is valued in its own way (see [Portfolio.value]). */
enum class HoldingKind(val bucket: Bucket) {
    /** A bank certificate or time deposit: valued at its principal; interest is paid out as income. */
    CERTIFICATE(Bucket.CERTIFICATES),
    /** A money market fund: units × price per unit. */
    MONEY_MARKET(Bucket.CASH_FUNDS),
    /** Any other fund (index, fixed income, equity): units × price per unit. */
    FUND(Bucket.STOCKS_AND_FUNDS),
    /** A listed share: units × price per unit. */
    STOCK(Bucket.STOCKS_AND_FUNDS),
    /** Gold in grams (a gold currency: GOLD24, GOLD21, GOLD18), valued at the household's gold rate. */
    GOLD(Bucket.GOLD),
    /** Cash in a foreign currency (USD, EUR, SAR), valued at the household's exchange rate. */
    FOREIGN_CURRENCY(Bucket.FOREIGN_CURRENCY),
    ;

    /** Kinds that count units and need a price per unit. */
    val isPriced: Boolean get() = this == MONEY_MARKET || this == FUND || this == STOCK

    /** Kinds held as an amount in a non-EGP currency (grams of gold, dollars). */
    val isForeignAmount: Boolean get() = this == GOLD || this == FOREIGN_CURRENCY

    companion object {
        fun of(name: String?): HoldingKind? = entries.firstOrNull { it.name == name }
    }
}

/** Groups shown on the allocation bar, in display order. */
enum class Bucket { CERTIFICATES, CASH_FUNDS, GOLD, FOREIGN_CURRENCY, STOCKS_AND_FUNDS }

enum class PayoutFrequency(val monthsPerPeriod: Int) {
    MONTHLY(1), QUARTERLY(3), SEMI_ANNUAL(6), ANNUAL(12), AT_MATURITY(0);

    companion object {
        fun of(name: String?): PayoutFrequency? = entries.firstOrNull { it.name == name }
    }
}

enum class RateType {
    FIXED, VARIABLE;

    companion object {
        fun of(name: String?): RateType? = entries.firstOrNull { it.name == name }
    }
}

/**
 * A certificate's terms. [rateBps] is the yearly rate in basis points (17.75% = 1775). Interest is simple interest
 * on the principal, as Egyptian bank certificates pay it: a monthly payout is principal × rate ÷ 12.
 */
data class CertificateTerms(
    val principal: Money,
    val rateBps: Int,
    val start: LocalDate,
    val termMonths: Int,
    val payout: PayoutFrequency,
)

object CertificateSchedule {
    fun maturity(t: CertificateTerms): LocalDate = t.start.plusMonths(t.termMonths.toLong())

    /** How many payouts the certificate makes over its whole term. A term that is not a whole number of periods rounds down. */
    fun payoutCount(t: CertificateTerms): Int = when {
        t.termMonths <= 0 -> 0
        t.payout == PayoutFrequency.AT_MATURITY -> 1
        else -> t.termMonths / t.payout.monthsPerPeriod
    }

    /**
     * The amount of one payout, rounded half-even to the piastre. At maturity it is the whole term's interest.
     */
    fun payoutAmount(t: CertificateTerms): Money {
        if (t.principal.minor <= 0 || t.rateBps <= 0 || t.termMonths <= 0) return Money.ZERO
        val months = if (t.payout == PayoutFrequency.AT_MATURITY) t.termMonths else t.payout.monthsPerPeriod
        val minor = BigDecimal.valueOf(t.principal.minor)
            .multiply(BigDecimal.valueOf(t.rateBps.toLong()))
            .multiply(BigDecimal.valueOf(months.toLong()))
            .divide(BigDecimal.valueOf(10_000L * 12L), 0, RoundingMode.HALF_EVEN)
        return Money(minor.longValueExact())
    }

    /**
     * Payout dates, always counted from the start date so a certificate bought on the 31st pays on the last day of
     * shorter months and returns to the 31st afterwards.
     */
    fun payoutDates(t: CertificateTerms): List<LocalDate> {
        val n = payoutCount(t)
        if (n == 0) return emptyList()
        if (t.payout == PayoutFrequency.AT_MATURITY) return listOf(maturity(t))
        return (1..n).map { t.start.plusMonths(it.toLong() * t.payout.monthsPerPeriod) }
    }

    fun firstPayout(t: CertificateTerms): LocalDate? = payoutDates(t).firstOrNull()

    fun totalInterest(t: CertificateTerms): Money = Money(Math.multiplyExact(payoutAmount(t).minor, payoutCount(t).toLong()))

    /** Interest whose payout date is on or before [today]. */
    fun paidSoFar(t: CertificateTerms, today: LocalDate): Money {
        val paid = payoutDates(t).count { !it.isAfter(today) }
        return Money(Math.multiplyExact(payoutAmount(t).minor, paid.toLong()))
    }

    fun nextPayout(t: CertificateTerms, today: LocalDate): LocalDate? = payoutDates(t).firstOrNull { it.isAfter(today) }

    /** Share of the term that has passed, 0 to 100. */
    fun progressPercent(t: CertificateTerms, today: LocalDate): Int {
        val end = maturity(t)
        val total = ChronoUnit.DAYS.between(t.start, end)
        if (total <= 0) return 100
        val done = ChronoUnit.DAYS.between(t.start, today).coerceIn(0, total)
        return ((done * 100) / total).toInt()
    }

    /** Whole months left until maturity (0 once matured). */
    fun monthsLeft(t: CertificateTerms, today: LocalDate): Long =
        ChronoUnit.MONTHS.between(today, maturity(t)).coerceAtLeast(0)
}

/**
 * One holding as the portfolio maths needs it.
 * - CERTIFICATE: [principal] in EGP.
 * - GOLD, FOREIGN_CURRENCY: [amountMinor] in [currency]'s minor units (gold: hundredths of a gram; dollars: cents).
 * - MONEY_MARKET, FUND, STOCK: [unitsMicro] units (×1,000,000) and [priceMicro] EGP per unit (×1,000,000), if known.
 * [cost] is what was paid, in EGP, for the gain figure.
 */
data class HoldingInput(
    val id: String,
    val kind: HoldingKind,
    val currency: String,
    val cost: Money,
    val principal: Money = Money.ZERO,
    val amountMinor: Long = 0,
    val unitsMicro: Long = 0,
    val priceMicro: Long? = null,
)

data class HoldingValue(val id: String, val kind: HoldingKind, val value: Money?, val cost: Money) {
    /** Value minus cost; null when the value is unknown (missing price or rate). */
    val gain: Money? get() = value?.let { it - cost }
}

data class BucketShare(val bucket: Bucket, val value: Money, val percent: Int)

/** What the household holds in each currency, before conversion: EGP, dollars, grams of 21K gold and so on. */
data class NativeAmount(val currency: String, val amountMinor: Long)

data class PortfolioSummary(
    val holdings: List<HoldingValue>,
    /** Sum of every value that is known, in EGP. */
    val total: Money,
    /** Sum of the cost of holdings whose value is known, so gain compares like with like. */
    val costOfValued: Money,
    val buckets: List<BucketShare>,
    val native: List<NativeAmount>,
    /** Holdings left out of [total] because their price or rate is missing. */
    val unpriced: Int,
) {
    val gain: Money get() = total - costOfValued

    /** Gain as a percentage of cost, one decimal (36 = 3.6%); null with no cost. */
    val gainPermille: Long? get() = if (costOfValued.minor <= 0) null else
        BigDecimal.valueOf(gain.minor).multiply(BigDecimal.valueOf(1000))
            .divide(BigDecimal.valueOf(costOfValued.minor), 0, RoundingMode.HALF_EVEN).toLong()
}

object Portfolio {
    private val MICRO2 = BigDecimal.valueOf(1_000_000L * 1_000_000L)

    /** Current value in EGP, or null when the price or rate it needs is missing. */
    fun value(h: HoldingInput, rates: Rates): Money? = when (h.kind) {
        HoldingKind.CERTIFICATE -> h.principal
        HoldingKind.GOLD, HoldingKind.FOREIGN_CURRENCY -> rates.toBase(h.amountMinor, h.currency)?.let(::Money)
        HoldingKind.MONEY_MARKET, HoldingKind.FUND, HoldingKind.STOCK -> h.priceMicro?.let { price ->
            // units × price is EGP × 10^12; × 100 for piastres.
            val minor = BigDecimal.valueOf(h.unitsMicro).multiply(BigDecimal.valueOf(price)).multiply(BigDecimal.valueOf(100))
                .divide(MICRO2, 0, RoundingMode.HALF_EVEN)
            Money(minor.longValueExact())
        }
    }

    fun summarize(holdings: List<HoldingInput>, rates: Rates): PortfolioSummary {
        val values = holdings.map { HoldingValue(it.id, it.kind, value(it, rates), it.cost) }
        val known = values.filter { it.value != null }
        val total = Money(known.sumOf { it.value!!.minor })
        val cost = Money(known.sumOf { it.cost.minor })
        val byBucket = Bucket.entries.map { b -> b to known.filter { it.kind.bucket == b }.sumOf { it.value!!.minor } }
            .filter { it.second > 0 }
        val percents = distribute(byBucket.map { it.second })
        val buckets = byBucket.mapIndexed { i, (b, v) -> BucketShare(b, Money(v), percents[i]) }
        return PortfolioSummary(values, total, cost, buckets, native(holdings), values.count { it.value == null })
    }

    /** EGP first (every EGP-valued holding), then each other currency in [CurrencyCode] order. */
    fun native(holdings: List<HoldingInput>): List<NativeAmount> {
        val out = mutableListOf<NativeAmount>()
        val egpHoldings = holdings.filter { !it.kind.isForeignAmount }
        if (egpHoldings.isNotEmpty()) {
            out += NativeAmount(CurrencyCode.EGP.name, egpHoldings.sumOf { value(it, Rates.NONE)?.minor ?: 0L })
        }
        CurrencyCode.entries.filter { it != CurrencyCode.EGP }.forEach { c ->
            val list = holdings.filter { it.kind.isForeignAmount && it.currency == c.name }
            if (list.isNotEmpty()) out += NativeAmount(c.name, list.sumOf { it.amountMinor })
        }
        return out
    }

    /** Whole percentages that add up to exactly 100 (largest remainder), for the allocation bar. */
    fun distribute(values: List<Long>): List<Int> {
        val total = values.sum()
        if (total <= 0) return values.map { 0 }
        val raw = values.map { BigDecimal.valueOf(it).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(total), 6, RoundingMode.DOWN) }
        val floors = raw.map { it.setScale(0, RoundingMode.DOWN).toInt() }.toMutableList()
        var left = 100 - floors.sum()
        raw.indices.sortedByDescending { raw[it] - BigDecimal.valueOf(floors[it].toLong()) }.forEach { i ->
            if (left > 0) { floors[i]++; left-- }
        }
        return floors
    }
}
