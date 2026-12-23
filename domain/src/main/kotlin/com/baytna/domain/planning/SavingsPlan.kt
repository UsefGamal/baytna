package com.baytna.domain.planning

import com.baytna.domain.finance.Percent
import com.baytna.domain.finance.SavingsMovement
import com.baytna.domain.money.Money

/**
 * The household's monthly savings plan: a fixed amount to move to savings each budget month, and the percentage of
 * that amount meant for investments, spread over investment types by [mix]. It is a plan only: it never creates transactions or changes balances.
 */
data class SavingsPlan(val monthly: Money, val investPercent: Int, val mix: InvestMix = InvestMix.SUGGESTED) {
    val isSet: Boolean get() = monthly.isPositive

    /** The part of [monthly] to invest, rounded down to a piastre. */
    val toInvest: Money get() = Money(Math.multiplyExact(monthly.minor, investPercent.toLong()) / 100)

    /** The rest, kept as plain savings. Always adds up with [toInvest] to exactly [monthly]. */
    val toKeep: Money get() = monthly - toInvest

    companion object {
        const val DEFAULT_INVEST_PERCENT = 50
        const val INVEST_STEP = 5

        /** Reads stored or synced values safely: a negative amount means no plan, the percentage stays in 0-100. */
        fun of(monthlyMinor: Long, investPercent: Int, mix: String? = null) = SavingsPlan(
            Money(monthlyMinor.coerceAtLeast(0)), investPercent.coerceIn(0, 100), InvestMix.decode(mix) ?: InvestMix.SUGGESTED,
        )
    }
}

/** How one budget month stands against a [plan]. [moved] is net: taking money back out of savings undoes progress. */
data class SavingsPlanMonth(val plan: SavingsPlan, val moved: Money, val income: Money) {
    val remaining: Money get() = Money((plan.monthly.minor - moved.minor).coerceAtLeast(0))
    val done: Boolean get() = plan.isSet && remaining.minor == 0L
    val percent: Long get() = (Percent.of(moved.minor.coerceAtLeast(0), plan.monthly.minor) ?: 0).coerceAtMost(if (done) 100 else 99).toLong()

    /** The plan as a whole percent of this month's income; null before any income. */
    val shareOfIncome: Int? get() = Percent.of(plan.monthly.minor, income.minor)

    /**
     * What to set aside from [available] money for the part of the plan not moved yet. Never more than what is
     * there, so holding the plan cannot push the available amount below zero.
     */
    fun held(available: Money): Money = Money(minOf(remaining.minor, available.minor.coerceAtLeast(0)))

    companion object {
        fun of(plan: SavingsPlan, movement: SavingsMovement, income: Money) = SavingsPlanMonth(plan, movement.net, income)
    }
}
