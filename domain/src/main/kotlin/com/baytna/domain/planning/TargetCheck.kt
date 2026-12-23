package com.baytna.domain.planning

import com.baytna.domain.invest.Bucket
import com.baytna.domain.invest.Portfolio
import com.baytna.domain.money.Money
import java.math.BigDecimal
import java.math.RoundingMode

enum class TargetStatus { BELOW, ON_TARGET, ABOVE }

/** One investment type of the target mix: what it is worth, and its share now against its target share. */
data class TargetRow(val bucket: Bucket, val value: Money, val actualPercent: Int, val targetPercent: Int) {
    /** Percentage points above (positive) or below (negative) the target. */
    val drift: Int get() = actualPercent - targetPercent
    val status: TargetStatus get() = when {
        drift > TargetCheck.TOLERANCE -> TargetStatus.ABOVE
        drift < -TargetCheck.TOLERANCE -> TargetStatus.BELOW
        else -> TargetStatus.ON_TARGET
    }
}

/** What to buy with [amount], largest part first. [nextMonth] is set once this month's investing is done. */
data class BuyNext(val amount: Money, val parts: List<Pair<Bucket, Money>>, val nextMonth: Boolean)

/**
 * The real investments against the target mix. Shares are of the types in the mix only, the same basis as
 * [InvestGuide.allocate]; [outside] lists what is held in types that have no target.
 */
data class TargetCheck(
    val rows: List<TargetRow>,
    val outside: List<Pair<Bucket, Money>>,
    /** New money that would put every type exactly on its target without selling, at today's prices. */
    val topUp: Money,
    /** Months of the plan's investment money that [topUp] takes; null when the plan invests nothing. */
    val months: Long?,
    /** Null when the plan invests nothing. */
    val buy: BuyNext?,
) {
    /** False also when nothing is held in the types of the mix. */
    val onTarget: Boolean get() = rows.any { it.value.isPositive } && rows.all { it.status == TargetStatus.ON_TARGET }

    companion object {
        /** A type counts as on target within this many percentage points. */
        const val TOLERANCE = 5

        /**
         * [current] is today's value per type, without the emergency fund's own holdings. [monthly] is the plan's
         * investment money for a month and [invested] is how much of it went into investments this month so far.
         */
        fun of(mix: InvestMix, current: Map<Bucket, Money>, monthly: Money, invested: Money = Money.ZERO): TargetCheck {
            fun held(b: Bucket) = (current[b]?.minor ?: 0L).coerceAtLeast(0)
            val buckets = Bucket.entries.filter { mix.percent(it) > 0 }
            val shares = Portfolio.distribute(buckets.map(::held))
            val rows = buckets.mapIndexed { i, b -> TargetRow(b, Money(held(b)), shares[i], mix.percent(b)) }
            // The type furthest above its share sets the total at which nothing is above its share any more.
            val total = buckets.maxOfOrNull {
                BigDecimal.valueOf(held(it)).multiply(BigDecimal(100))
                    .divide(BigDecimal(mix.percent(it)), 0, RoundingMode.UP).toLong()
            } ?: 0L
            val topUp = (total - buckets.sumOf(::held)).coerceAtLeast(0)
            val left = (monthly.minor - invested.minor.coerceAtLeast(0)).coerceAtLeast(0)
            val buy = if (!monthly.isPositive) null else {
                val amount = if (left > 0) Money(left) else monthly
                val parts = InvestGuide.allocate(amount, mix, current).toList()
                    .filter { it.second.isPositive }.sortedByDescending { it.second.minor }
                BuyNext(amount, parts, nextMonth = left == 0L)
            }
            return TargetCheck(
                rows = rows,
                outside = Bucket.entries.filter { mix.percent(it) == 0 && held(it) > 0 }.map { it to Money(held(it)) },
                topUp = Money(topUp),
                months = if (monthly.isPositive) (topUp + monthly.minor - 1) / monthly.minor else null,
                buy = buy,
            )
        }
    }
}
