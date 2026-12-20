package com.baytna.domain.invest

import com.baytna.domain.finance.Percent
import com.baytna.domain.finance.TrendMonth
import com.baytna.domain.money.Money
import java.time.YearMonth
import kotlin.math.pow

/**
 * Financial freedom (FI): the household's investments can pay its yearly spending, so work becomes optional.
 *
 * - FI number = yearly spending × [multiplier]. ×30 (a ~3.3% withdrawal) instead of the US ×25 leaves room for
 *   Egypt's higher inflation and pound risk. Everything is in today's pounds, so the return is a *real* return
 *   (after inflation).
 * - Yearly spending = the average of the last 12 complete budget months × 12 (fewer months are annualised the
 *   same way and the card says how many months it used).
 * - Savings rate = net moved to Savings accounts ÷ income, the same "net saving" the Insights saving bar uses.
 */
data class FiSettings(
    val multiplier: Int = DEFAULT_MULTIPLIER,
    /** Assumed yearly return above inflation, in basis points (500 = 5%). */
    val realReturnBps: Int = DEFAULT_REAL_RETURN_BPS,
    /** Savings-rate target in whole percent, or null when none is set. */
    val savingsRateTarget: Int? = null,
) {
    companion object {
        const val DEFAULT_MULTIPLIER = 30
        const val DEFAULT_REAL_RETURN_BPS = 500
        val MULTIPLIERS = 20..40
        val REAL_RETURNS_BPS = 0..1000
        /** "What if we saved 5% more" adds this share of monthly income to the monthly saving. */
        const val EXTRA_SAVING_PERCENT = 5
        /** An emergency fund without its own goal is this many months of spending. */
        const val EMERGENCY_MONTHS = 6
        const val MAX_MONTHS = 100 * 12
    }
}

enum class MilestoneKind { EMERGENCY_FUND, NO_CARD_DEBT, ONE_YEAR_INVESTED, QUARTER_FI, HALF_FI, FULL_FI }

/** One step on the way to FI. [current] and [target] are null for the card-debt milestone, which is yes or no. */
data class Milestone(val kind: MilestoneKind, val reached: Boolean, val current: Money? = null, val target: Money? = null) {
    /** Whole percent of the way there, capped at 100. */
    val percent: Int get() = when {
        reached -> 100
        current == null || target == null || target.minor <= 0 -> 0
        else -> (maxOf(0L, current.minor) * 100 / target.minor).toInt().coerceIn(0, 100)
    }
}

/** A month of the savings-rate line. [rateTenths] is null when the month has no income (or no data). */
data class SavingsRatePoint(val month: YearMonth, val rateTenths: Long?, val inProgress: Boolean)

data class FiProjection(
    /** Average net saving per month the projection adds. */
    val monthlySaving: Money,
    /** Months until FI at today's pace; 0 when already there, null when the pace never gets there. */
    val months: Int?,
    /** Months until FI when saving [FiSettings.EXTRA_SAVING_PERCENT]% more of income. */
    val monthsWithMore: Int?,
) {
    /** Months the extra saving would gain; null when it can't be compared. */
    val monthsSooner: Int? get() = if (months != null && monthsWithMore != null) months - monthsWithMore else null
}

/** What the household's savings account into the emergency fund milestone. */
data class EmergencyFund(val current: Money, val target: Money)

data class FiStatus(
    val yearlySpending: Money,
    /** Complete months behind [yearlySpending]. */
    val basedOnMonths: Int,
    val fiNumber: Money,
    val invested: Money,
    /** Progress toward [fiNumber] in tenths of a percent (not capped, so 1,050 = 105%). */
    val progressTenths: Long,
    val milestones: List<Milestone>,
    val savingsRates: List<SavingsRatePoint>,
    /** Net saving ÷ income across the complete months, in tenths of a percent; null without income. */
    val averageSavingsRateTenths: Long?,
    val projection: FiProjection,
) {
    val next: Milestone? get() = milestones.firstOrNull { !it.reached }
    val reachedCount: Int get() = milestones.count { it.reached }
    /** Progress for a bar: whole percent, capped at 100. */
    val progressPercent: Int get() = (progressTenths / 10).toInt().coerceIn(0, 100)
}

object FiCalculator {
    /**
     * [months] is a trend ending with the month in progress (oldest first); the last 12 complete months are used.
     * [invested] is the portfolio's market value in EGP. [savingsBalance] is what sits in Savings accounts, in EGP,
     * used for the emergency fund when [emergencyGoal] is null. [cardOverdue] is any unpaid past-due card statement.
     * Returns null until there is at least one complete month with spending.
     */
    fun build(
        months: List<TrendMonth>,
        invested: Money,
        savingsBalance: Money,
        emergencyGoal: EmergencyFund?,
        cardOverdue: Money,
        settings: FiSettings = FiSettings(),
    ): FiStatus? {
        val complete = months.filter { it.isComplete }.takeLast(12)
        val spent = complete.sumOf { it.flow.expenses.minor }
        if (complete.isEmpty() || spent <= 0) return null
        val monthly = spent / complete.size
        val yearly = Money(monthly * 12)
        val fi = Money(Math.multiplyExact(yearly.minor, settings.multiplier.toLong()))
        val progress = Percent.tenths(maxOf(0L, invested.minor), fi.minor) ?: 0L

        val emergency = emergencyGoal ?: EmergencyFund(savingsBalance, Money(monthly * FiSettings.EMERGENCY_MONTHS))
        fun reach(kind: MilestoneKind, target: Money) = Milestone(kind, invested.minor >= target.minor, invested, target)
        val milestones = listOf(
            Milestone(MilestoneKind.EMERGENCY_FUND, emergency.target.isPositive && emergency.current >= emergency.target,
                emergency.current, emergency.target),
            Milestone(MilestoneKind.NO_CARD_DEBT, !cardOverdue.isPositive),
            reach(MilestoneKind.ONE_YEAR_INVESTED, yearly),
            reach(MilestoneKind.QUARTER_FI, Money(fi.minor / 4)),
            reach(MilestoneKind.HALF_FI, Money(fi.minor / 2)),
            reach(MilestoneKind.FULL_FI, fi),
        )

        val window = months.takeLast(12)
        val rates = window.map { m ->
            SavingsRatePoint(m.month, if (m.hasData) Percent.tenths(m.savings.net.minor, m.flow.income.minor) else null, m.inProgress)
        }
        val income = complete.sumOf { it.flow.income.minor }
        val saved = complete.sumOf { it.savings.net.minor }
        val avgRate = Percent.tenths(saved, income)

        val monthlySaving = Money(saved / complete.size)
        val extra = income / complete.size * FiSettings.EXTRA_SAVING_PERCENT / 100
        val projection = FiProjection(
            monthlySaving,
            monthsToReach(invested, fi, monthlySaving, settings.realReturnBps),
            monthsToReach(invested, fi, Money(monthlySaving.minor + extra), settings.realReturnBps),
        )
        return FiStatus(yearly, complete.size, fi, invested, progress, milestones, rates, avgRate, projection)
    }

    /**
     * Months until [start] grows to [target], adding [monthly] at the end of each month and earning [realReturnBps]
     * a year (compounded monthly). 0 when already there; null when it takes more than [FiSettings.MAX_MONTHS].
     */
    fun monthsToReach(start: Money, target: Money, monthly: Money, realReturnBps: Int): Int? {
        if (start >= target) return 0
        val r = (1 + realReturnBps / 10_000.0).pow(1.0 / 12) - 1
        var balance = start.minor.toDouble()
        val add = monthly.minor.toDouble()
        for (m in 1..FiSettings.MAX_MONTHS) {
            balance = balance * (1 + r) + add
            if (balance >= target.minor) return m
        }
        return null
    }
}
