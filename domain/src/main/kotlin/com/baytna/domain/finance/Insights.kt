package com.baytna.domain.finance

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.ZoneId

/**
 * Shared numbers for Home, Insights and Reports, so every screen shows the same figure for the same metric.
 * The UI formats these values; it does not recompute them.
 */
object Percent {
    /**
     * [part] as a whole percent of [total], rounded half-up from the raw minor units. Each share is rounded on its
     * own and never adjusted, so a list of shares can add up to 99 or 101. Null when [total] is not positive.
     */
    fun of(part: Long, total: Long): Int? {
        if (total <= 0) return null
        return BigDecimal.valueOf(part).multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(total), 0, RoundingMode.HALF_UP).toInt()
    }

    /**
     * Whole-percent shares of [parts] that add up to exactly 100, by largest remainder: each part gets the floor of
     * its exact share, then the leftover points go to the largest remainders (ties to the earlier part). Negative
     * parts count as zero. Null when the parts do not add up to a positive total, so a zero total shows no shares.
     */
    fun distribute(parts: List<Long>): List<Int>? {
        val clean = parts.map { if (it < 0) 0L else it }
        val total = clean.fold(BigDecimal.ZERO) { a, v -> a + BigDecimal.valueOf(v) }
        if (total.signum() <= 0) return null
        val exact = clean.map { BigDecimal.valueOf(it).multiply(BigDecimal(100)) }
        val floors = exact.map { it.divide(total, 0, RoundingMode.DOWN).toInt() }.toMutableList()
        val remainders = exact.mapIndexed { i, e -> i to (e - BigDecimal(floors[i]).multiply(total)) }
        var left = 100 - floors.sum()
        for ((i, _) in remainders.sortedWith(compareByDescending<Pair<Int, BigDecimal>> { it.second }.thenBy { it.first })) {
            if (left <= 0) break
            floors[i] += 1
            left--
        }
        return floors
    }

    /**
     * [part] / [total] in tenths of a percent (867 = 86.7%), rounded half-up away from zero, never capped: a ratio
     * can be negative or above 100%. Null when [total] is not positive.
     */
    fun tenths(part: Long, total: Long): Long? {
        if (total <= 0) return null
        return BigDecimal.valueOf(part).multiply(BigDecimal(1000))
            .divide(BigDecimal.valueOf(total), 0, RoundingMode.HALF_UP).toLong()
    }

    /** Change from [previous] to [current] in whole percent. Null when there is no positive previous value to compare with. */
    fun change(current: Long, previous: Long): Int? {
        if (previous <= 0) return null
        return BigDecimal.valueOf(current - previous).multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(previous), 0, RoundingMode.HALF_UP).toInt()
    }
}

/** (income - expenses) / income in tenths of a percent (954 = 95.4%), rounded half-up. Null without income. */
val CashFlowSummary.netCashFlowRateTenths: Long?
    get() = Percent.tenths(net.minor, income.minor)

/**
 * The financial summary of one budget period, used by the Insights overview and each trend month.
 *
 * - Net cash flow = income - expenses (refunds net expenses; transfers excluded).
 * - Net savings movement = moved into savings - taken from savings.
 * - Remaining after expenses & savings = net cash flow - net savings movement. A reconciliation of recorded flows,
 *   not an account balance and not money guaranteed to be available.
 * - Ratios are in tenths of a percent of income and are null unless income is positive. They are never capped.
 */
data class FinancialSummary(val flow: CashFlowSummary, val savings: SavingsMovement) {
    val income: Money get() = flow.income
    val expenses: Money get() = flow.expenses
    val netCashFlow: Money get() = flow.net
    val netSavingsMovement: Money get() = savings.net
    val remainingAfterSavings: Money get() = flow.net - savings.net

    val expenseRatioTenths: Long? get() = Percent.tenths(expenses.minor, income.minor)
    val savingsTransferRateTenths: Long? get() = Percent.tenths(savings.net.minor, income.minor)
    val remainingRatioTenths: Long? get() = Percent.tenths(remainingAfterSavings.minor, income.minor)
}

data class CategoryShare(val categoryId: String?, val amount: Money, val percent: Int, val count: Int)

data class PayerShare(val userId: String, val amount: Money, val percent: Int)

data class PersonalShare(val userId: String, val amount: Money, val percent: Int?)

/** Expenses split by classification: shared (household) or personal to one member. This is not who paid. */
data class OwnershipBreakdown(
    val shared: Money,
    val sharedPercent: Int?,
    /** One row per member, including members with no personal spending. */
    val personal: List<PersonalShare>,
) {
    val total: Money get() = Money(shared.minor + personal.sumOf { it.amount.minor })
}

/**
 * Income and expense change against the previous budget month. Each percent is null when that comparison is not
 * valid (no previous amount to compare with); the differences are always the plain current minus previous.
 */
data class PeriodComparison(
    val incomeChangePercent: Int?,
    val expensesChangePercent: Int?,
    val incomeDifference: Money = Money.ZERO,
    val expensesDifference: Money = Money.ZERO,
) {
    val isEmpty: Boolean get() = incomeChangePercent == null && expensesChangePercent == null
}

data class PeriodInsights(
    val flow: CashFlowSummary,
    /** Categories with positive net spending, largest first. Percent is of [categoryTotal]. */
    val categories: List<CategoryShare>,
    val categoryTotal: Money,
    /** Members who paid for expenses, largest first. Percent is of [payerTotal]. */
    val payers: List<PayerShare>,
    val payerTotal: Money,
    val ownership: OwnershipBreakdown,
)

/**
 * One month of the trend chart. [hasData] is false for months before the household's first transaction or after
 * today, which are missing rather than empty. A month with data but no income, expenses or savings movement is a
 * zero-activity month.
 */
data class TrendMonth(
    val month: YearMonth,
    val flow: CashFlowSummary,
    val hasData: Boolean,
    /** True for the budget month that contains today: its figures are still partial. */
    val inProgress: Boolean = false,
    /** Gross transfers into and out of savings accounts this month. */
    val savings: SavingsMovement = SavingsMovement.NONE,
) {
    val summary: FinancialSummary get() = FinancialSummary(flow, savings)

    /** Net savings movement (negative when more was taken out of savings than moved in). */
    val movedToSavings: Money get() = savings.net

    /** Net cash flow after net savings movement. See [FinancialSummary.remainingAfterSavings]. */
    val remainingAfterSavings: Money get() = summary.remainingAfterSavings

    val isZeroActivity: Boolean get() = hasData && flow.income.minor == 0L && flow.expenses.minor == 0L

    /** A month that has data and has ended, so it can be averaged and ranked. */
    val isComplete: Boolean get() = hasData && !inProgress
}

/**
 * Partial-month policy: averages and best/worst months use complete months only (months with data that have
 * ended). The month in progress is shown on the chart but never averaged, because a half-finished month would pull
 * every average down. Missing months (before the first transaction) are never counted; zero-activity months are.
 */
data class Trend(
    val months: List<TrendMonth>,
    /** False when the household has no Savings-type account, so savings movements cannot be identified. */
    val savingsTracked: Boolean = false,
) {
    private val complete get() = months.filter { it.isComplete }

    /** False when no month in the window has any income or expenses, so the chart has nothing to show. */
    val hasHistory: Boolean get() = months.any { it.hasData && !it.isZeroActivity }

    /** True when any month with data moved money into or out of savings. */
    val hasSavingsMovements: Boolean get() = savingsTracked && months.any { it.hasData && !it.savings.isEmpty }

    /** Number of complete months the averages are based on. */
    val completeMonths: Int get() = complete.size
    val averageIncome: Money? get() = complete.takeIf { it.isNotEmpty() }?.let { m -> Money(m.sumOf { it.flow.income.minor } / m.size) }
    val averageExpenses: Money? get() = complete.takeIf { it.isNotEmpty() }?.let { m -> Money(m.sumOf { it.flow.expenses.minor } / m.size) }
    val averageNet: Money? get() = complete.takeIf { it.isNotEmpty() }?.let { m -> Money(m.sumOf { it.flow.net.minor } / m.size) }

    /** Highs and best/worst need at least two complete months, otherwise the "highest" month is the only month. */
    private val ranked get() = complete.takeIf { it.size >= MIN_RANKED_MONTHS }
    val highestIncomeMonth: TrendMonth? get() = ranked?.filter { it.flow.income.isPositive }?.maxByOrNull { it.flow.income.minor }
    val highestExpenseMonth: TrendMonth? get() = ranked?.filter { it.flow.expenses.isPositive }?.maxByOrNull { it.flow.expenses.minor }
    val bestNetMonth: TrendMonth? get() = ranked?.maxByOrNull { it.flow.net.minor }
    val worstNetMonth: TrendMonth? get() = ranked?.minByOrNull { it.flow.net.minor }?.takeIf { it.flow.net != bestNetMonth?.flow?.net }

    companion object {
        const val MIN_RANKED_MONTHS = 2
    }
}

/** Shared-vs-personal rule used everywhere: personal only when marked personal and an owner is set. */
val LedgerEntry.isPersonalSpend: Boolean get() = ownership == Ownership.PERSONAL && personalOwnerUserId != null

object InsightsCalculator {
    private fun netSpend(e: LedgerEntry): Long? = when (e.type) {
        TransactionType.EXPENSE -> e.amount.minor
        TransactionType.REFUND -> -e.amount.minor
        else -> null
    }

    fun forPeriod(entries: List<LedgerEntry>, memberIds: List<String>): PeriodInsights {
        val live = entries.filter { !it.deleted }
        val flow = CashFlowCalculator.summarize(live)

        val catAmount = linkedMapOf<String?, Long>()
        val catCount = linkedMapOf<String?, Int>()
        val payer = linkedMapOf<String, Long>()
        var shared = 0L
        val personal = linkedMapOf<String, Long>()
        for (e in live) {
            val d = netSpend(e) ?: continue
            catAmount[e.categoryId] = (catAmount[e.categoryId] ?: 0L) + d
            if (e.type == TransactionType.EXPENSE) catCount[e.categoryId] = (catCount[e.categoryId] ?: 0) + 1
            payer[e.paidByUserId] = (payer[e.paidByUserId] ?: 0L) + d
            val owner = e.personalOwnerUserId
            if (e.isPersonalSpend && owner != null) personal[owner] = (personal[owner] ?: 0L) + d else shared += d
        }

        val positiveCats = catAmount.filterValues { it > 0 }
        val catTotal = positiveCats.values.sum()
        val categories = positiveCats.entries.sortedByDescending { it.value }.map { (id, v) ->
            CategoryShare(id, Money(v), Percent.of(v, catTotal) ?: 0, catCount[id] ?: 0)
        }

        val positivePayers = payer.filterValues { it > 0 }
        val payerTotal = positivePayers.values.sum()
        val payers = positivePayers.entries.sortedByDescending { it.value }.map { (id, v) ->
            PayerShare(id, Money(v), Percent.of(v, payerTotal) ?: 0)
        }

        val ownershipTotal = shared + personal.values.sum()
        val ids = (memberIds + personal.keys).distinct()
        val ownership = OwnershipBreakdown(
            shared = Money(shared),
            sharedPercent = Percent.of(shared, ownershipTotal),
            personal = ids.map { id -> (personal[id] ?: 0L).let { PersonalShare(id, Money(it), Percent.of(it, ownershipTotal)) } },
        )
        return PeriodInsights(flow, categories, Money(catTotal), payers, Money(payerTotal), ownership)
    }

    /**
     * Compares [current] with [previous]. Income change needs previous income, expense change needs previous expenses,
     * so a month after an empty month shows no comparison instead of a meaningless percentage.
     */
    fun compare(current: CashFlowSummary, previous: CashFlowSummary) = PeriodComparison(
        incomeChangePercent = Percent.change(current.income.minor, previous.income.minor),
        expensesChangePercent = Percent.change(current.expenses.minor, previous.expenses.minor),
        incomeDifference = current.income - previous.income,
        expensesDifference = current.expenses - previous.expenses,
    )

    /** The [count] budget months ending with [endMonth], oldest first. */
    fun trend(
        ledger: List<LedgerEntry>,
        endMonth: YearMonth,
        starts: MonthStarts,
        nowEpochMs: Long,
        count: Int = 6,
        zone: ZoneId = CAIRO,
        savingsAccountIds: Set<String> = emptySet(),
    ): Trend {
        val live = ledger.filter { !it.deleted }
        val first = live.minOfOrNull { it.occurredAtEpochMs }
        val months = (count - 1 downTo 0).map { back ->
            val m = endMonth.minusMonths(back.toLong())
            val p = Period.month(m, starts, zone)
            val hasData = first != null && p.endEpochMsExclusive > first && p.startEpochMs <= nowEpochMs
            val inMonth = live.filter { p.contains(it.occurredAtEpochMs) }
            TrendMonth(
                m, CashFlowCalculator.summarize(inMonth), hasData, p.contains(nowEpochMs),
                CashFlowCalculator.savingsMovements(inMonth, savingsAccountIds),
            )
        }
        return Trend(months, savingsTracked = savingsAccountIds.isNotEmpty())
    }
}
