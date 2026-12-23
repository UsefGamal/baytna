package com.baytna.domain.planning

import com.baytna.domain.invest.Bucket
import com.baytna.domain.money.Money
import java.math.BigDecimal
import java.math.RoundingMode

/** The target share of each investment type, in whole percent adding up to 100. */
data class InvestMix(val percents: Map<Bucket, Int>) {
    val total: Int get() = percents.values.sum()
    val isValid: Boolean get() = total == 100 && percents.values.all { it in 0..100 }

    fun percent(b: Bucket): Int = percents[b] ?: 0

    fun encode(): String = Bucket.entries.filter { percent(it) > 0 }.joinToString(",") { "${it.name}:${percent(it)}" }

    companion object {
        /** Starting mix from the household's investing guide. A suggestion to adjust, not a rule. */
        val SUGGESTED = InvestMix(
            mapOf(Bucket.CERTIFICATES to 50, Bucket.GOLD to 20, Bucket.FOREIGN_CURRENCY to 15, Bucket.STOCKS_AND_FUNDS to 15),
        )

        /** The same idea without bank products, for someone investing through an app such as Thndr. */
        val INVESTING_APP = InvestMix(mapOf(Bucket.CASH_FUNDS to 50, Bucket.GOLD to 35, Bucket.STOCKS_AND_FUNDS to 15))

        /** Null for nothing stored, or for a value this version cannot read in full. */
        fun decode(text: String?): InvestMix? {
            if (text.isNullOrBlank()) return null
            val parts = text.split(",").map { part ->
                val bucket = Bucket.entries.firstOrNull { it.name == part.substringBefore(":") } ?: return null
                bucket to (part.substringAfter(":", "").toIntOrNull() ?: return null)
            }
            return InvestMix(parts.toMap()).takeIf { it.isValid }
        }
    }
}

/** Steps in order: clearing late card debt beats any investment, then a safety cushion, then investing. */
enum class GuideStep { CLEAR_CARD, EMERGENCY_FUND, INVEST }

/**
 * [monthly] is null until there is a complete month with income. [fundFirst] is set in the month the savings are
 * enough to finish the emergency fund: put that much into the fund, then invest [investPercent] from what is left.
 */
data class PlanSuggestion(val step: GuideStep, val monthly: Money?, val investPercent: Int, val fundFirst: Money? = null)

object InvestGuide {
    const val SAVE_PERCENT = 20
    const val INVEST_PERCENT = 80
    private const val ROUND_TO = 100_00L

    /**
     * [averageIncome] is a usual month's income. The suggested amount is rounded down to EGP 100. [gapAtMonthStart]
     * is what the emergency fund was missing when the budget month began, so filling it mid-month does not raise
     * the share for money that already went into the fund. [planned] is the household's own monthly amount, if set.
     */
    fun suggest(
        averageIncome: Money?,
        cardOverdue: Boolean,
        emergencyFull: Boolean,
        gapAtMonthStart: Money = Money.ZERO,
        planned: Money? = null,
    ): PlanSuggestion {
        val step = when {
            cardOverdue -> GuideStep.CLEAR_CARD
            !emergencyFull -> GuideStep.EMERGENCY_FUND
            else -> GuideStep.INVEST
        }
        val monthly = averageIncome?.takeIf { it.isPositive }
            ?.let { Money(it.minor / 100 * SAVE_PERCENT / ROUND_TO * ROUND_TO) }?.takeIf { it.isPositive }
        if (step == GuideStep.CLEAR_CARD) return PlanSuggestion(step, monthly, 0)
        if (gapAtMonthStart.isPositive) {
            val amount = planned?.takeIf { it.isPositive } ?: monthly
            val left = if (amount == null) 0L else (amount.minor - gapAtMonthStart.minor).coerceAtLeast(0)
            if (amount == null || left == 0L) return PlanSuggestion(step, monthly, 0)
            // Rounded down to the slider's step, so the fund always gets its full share.
            val percent = (left * 100 / amount.minor).toInt() / SavingsPlan.INVEST_STEP * SavingsPlan.INVEST_STEP
            return PlanSuggestion(step, monthly, percent.coerceAtMost(INVEST_PERCENT), gapAtMonthStart)
        }
        return PlanSuggestion(step, monthly, if (step == GuideStep.INVEST) INVEST_PERCENT else 0)
    }

    /**
     * Splits [amount] between the types in [mix] so the portfolio moves toward the mix without selling anything:
     * money goes to the types that are below their share, in proportion to how far below. [current] is today's value
     * per type; types with no share in the mix are left out of the sum. Leave out the emergency fund's own holdings.
     * The parts add up to exactly [amount].
     */
    fun allocate(amount: Money, mix: InvestMix, current: Map<Bucket, Money>): Map<Bucket, Money> {
        val buckets = Bucket.entries.filter { mix.percent(it) > 0 }
        if (!amount.isPositive || !mix.isValid) return buckets.associateWith { Money.ZERO }
        val held = buckets.map { (current[it]?.minor ?: 0L).coerceAtLeast(0) }
        val total = held.sum() + amount.minor
        val gaps = buckets.mapIndexed { i, b ->
            val target = BigDecimal.valueOf(total).multiply(BigDecimal.valueOf(mix.percent(b).toLong()))
                .divide(BigDecimal(100), 0, RoundingMode.DOWN).toLong()
            (target - held[i]).coerceAtLeast(0)
        }
        val gapSum = gaps.sum()
        // Rounding can leave no gap for a tiny amount: fall back to the mix itself.
        val weights = if (gapSum > 0) gaps else buckets.map { mix.percent(it).toLong() }
        val weightSum = weights.sum()
        val parts = weights.map {
            BigDecimal.valueOf(amount.minor).multiply(BigDecimal.valueOf(it))
                .divide(BigDecimal.valueOf(weightSum), 0, RoundingMode.DOWN).toLong()
        }.toMutableList()
        val largest = weights.indices.maxByOrNull { weights[it] } ?: 0
        parts[largest] += amount.minor - parts.sum()
        return buckets.mapIndexed { i, b -> b to Money(parts[i]) }.toMap()
    }
}
