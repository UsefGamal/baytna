package com.baytna.domain.finance

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// ---------------------------------------------------------------------------------------------------------------
// Category trends
// ---------------------------------------------------------------------------------------------------------------

enum class ChangeDirection { UP, DOWN, UNCHANGED, NEW, STOPPED }

/**
 * Net spending (expenses minus refunds, floored at zero) for one category in the current and previous month.
 * [share] is this category's whole-percent share of the current month's spending; the shares of all rows add up to
 * 100 (largest remainder). Null when the current month has no spending.
 */
data class CategoryTrendRow(val categoryId: String?, val current: Money, val previous: Money, val share: Int? = null) {
    val difference: Money get() = current - previous

    /** Null when the previous month had no spending in this category: a percentage from zero means nothing. */
    val changePercent: Int? get() = Percent.change(current.minor, previous.minor)

    val direction: ChangeDirection
        get() = when {
            !previous.isPositive && current.isPositive -> ChangeDirection.NEW
            !current.isPositive && previous.isPositive -> ChangeDirection.STOPPED
            current > previous -> ChangeDirection.UP
            current < previous -> ChangeDirection.DOWN
            else -> ChangeDirection.UNCHANGED
        }
}

enum class CategoryTrendSort { AMOUNT, LARGEST_INCREASE, LARGEST_DECREASE }

/** [hasPreviousData] is false when the previous month is missing (before the first transaction), not just empty. */
data class CategoryTrends(val rows: List<CategoryTrendRow>, val hasPreviousData: Boolean) {
    fun sorted(by: CategoryTrendSort): List<CategoryTrendRow> = when (by) {
        CategoryTrendSort.AMOUNT -> rows.sortedWith(compareByDescending<CategoryTrendRow> { it.current.minor }.thenByDescending { it.previous.minor })
        CategoryTrendSort.LARGEST_INCREASE -> rows.sortedWith(compareByDescending<CategoryTrendRow> { it.difference.minor }.thenByDescending { it.current.minor })
        CategoryTrendSort.LARGEST_DECREASE -> rows.sortedWith(compareBy<CategoryTrendRow> { it.difference.minor }.thenByDescending { it.current.minor })
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Payer x ownership
// ---------------------------------------------------------------------------------------------------------------

/**
 * Net spending one member paid for, split by how it is classified. Payer and ownership stay independent: a shared
 * expense stays shared whoever paid. The split says nothing about money owed between members.
 */
data class PayerOwnershipRow(val payerId: String, val shared: Money, val personal: Money) {
    val total: Money get() = shared + personal
}

data class PayerOwnershipBreakdown(val rows: List<PayerOwnershipRow>) {
    val sharedTotal: Money get() = rows.fold(Money.ZERO) { a, r -> a + r.shared }
    val personalTotal: Money get() = rows.fold(Money.ZERO) { a, r -> a + r.personal }
    val total: Money get() = sharedTotal + personalTotal
    val isEmpty: Boolean get() = rows.all { it.shared.minor == 0L && it.personal.minor == 0L }
}

// ---------------------------------------------------------------------------------------------------------------
// Largest expenses
// ---------------------------------------------------------------------------------------------------------------

/**
 * One expense ranked by its net amount: refunds linked to it ([LedgerEntry.originalTransactionId]) in the same
 * period are subtracted, the same netting the period totals use. Transfers and income never appear.
 */
data class LargeExpense(
    val entryId: String,
    val categoryId: String?,
    val paidByUserId: String,
    val accountId: String,
    val occurredAtEpochMs: Long,
    val gross: Money,
    val refunded: Money,
) {
    val net: Money get() = gross - refunded
}

// ---------------------------------------------------------------------------------------------------------------
// History filters
// ---------------------------------------------------------------------------------------------------------------

/**
 * The filters History applies. Every Insights figure opens History through one of these, so the list there adds
 * up to the figure tapped. [spendingOnly] keeps expenses and refunds outside savings accounts: the entries
 * Insights counts. Category, payer and classification use the same rules as the breakdowns; classification only
 * applies to expenses and refunds. An account filter matches either side of a transfer.
 */
data class HistoryFilter(
    val categoryId: String? = null,
    val uncategorized: Boolean = false,
    val payerId: String? = null,
    val ownership: Ownership? = null,
    val accountId: String? = null,
    val spendingOnly: Boolean = false,
) {
    val isEmpty: Boolean get() = this == HistoryFilter()

    fun matches(e: LedgerEntry, savingsAccountIds: Set<String> = emptySet()): Boolean {
        val spend = e.type == TransactionType.EXPENSE || e.type == TransactionType.REFUND
        if (spendingOnly && (e.deleted || !spend || e.accountId in savingsAccountIds)) return false
        if (uncategorized && (e.categoryId != null || e.type == TransactionType.TRANSFER)) return false
        if (categoryId != null && e.categoryId != categoryId) return false
        if (payerId != null && e.paidByUserId != payerId) return false
        if (accountId != null && e.accountId != accountId && e.destinationAccountId != accountId) return false
        return when (ownership) {
            null -> true
            Ownership.PERSONAL -> spend && e.isPersonalSpend
            Ownership.SHARED -> spend && !e.isPersonalSpend
        }
    }

    companion object {
        /** The spending behind one Insights figure. */
        fun spending(categoryId: String? = null, uncategorized: Boolean = false, payerId: String? = null, ownership: Ownership? = null) =
            HistoryFilter(categoryId, uncategorized, payerId, ownership, spendingOnly = true)

        fun spendingIn(categoryId: String?) = spending(categoryId = categoryId, uncategorized = categoryId == null)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Observations
// ---------------------------------------------------------------------------------------------------------------

enum class InsightSection { INCOME_VS_EXPENSES, TREND, CATEGORY_TRENDS, CATEGORIES, LARGEST_EXPENSES, PAYER_OWNERSHIP }

sealed interface ObservationTarget {
    data class Section(val section: InsightSection) : ObservationTarget
    data class Category(val categoryId: String?) : ObservationTarget
    data class Transaction(val entryId: String) : ObservationTarget
}

/**
 * A short, factual statement with the figures behind it. The UI turns each type into a localized sentence; the
 * domain never produces text. Observations describe, they never advise or call a change good or bad.
 */
sealed interface Observation {
    val target: ObservationTarget

    data class ExpensesChanged(val current: Money, val previous: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Section(InsightSection.INCOME_VS_EXPENSES)
    }

    data class IncomeChanged(val current: Money, val previous: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Section(InsightSection.INCOME_VS_EXPENSES)
    }

    data class CategoryIncrease(val categoryId: String?, val current: Money, val previous: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Category(categoryId)
    }

    data class CategoryDecrease(val categoryId: String?, val current: Money, val previous: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Category(categoryId)
    }

    data class TopCategory(val categoryId: String?, val amount: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Category(categoryId)
    }

    data class LargeSingleExpense(val entryId: String, val categoryId: String?, val amount: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Transaction(entryId)
    }

    data class MostlyShared(val shared: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Section(InsightSection.PAYER_OWNERSHIP)
    }

    data class Concentrated(val categoryCount: Int, val amount: Money, val percent: Int) : Observation {
        override val target get() = ObservationTarget.Section(InsightSection.CATEGORIES)
    }
}

/**
 * Minimum data and significance thresholds. Amounts are in piastres.
 *
 * - Nothing is said about a month with fewer than [MIN_EXPENSES] expenses.
 * - A month-over-month change needs a previous month with data and an amount to compare with, a change of at
 *   least [MIN_CHANGE_PERCENT] and at least [MIN_CHANGE_AMOUNT]. A decrease is only reported once the month has
 *   ended, because a month in progress is always "lower" than a finished one.
 * - Category changes need at least [MIN_CATEGORY_PREVIOUS] spent in the previous month.
 */
object ObservationRules {
    const val MIN_EXPENSES = 3
    const val MIN_CHANGE_PERCENT = 10
    const val MIN_CHANGE_AMOUNT = 200_00L
    const val MIN_CATEGORY_CHANGE_PERCENT = 20
    const val MIN_CATEGORY_CHANGE_AMOUNT = 100_00L
    const val MIN_CATEGORY_PREVIOUS = 100_00L
    const val TOP_CATEGORY_PERCENT = 30
    const val LARGE_EXPENSE_PERCENT = 30
    const val LARGE_EXPENSE_MIN_COUNT = 4
    const val MOSTLY_SHARED_PERCENT = 70
    const val CONCENTRATION_CATEGORIES = 3
    const val CONCENTRATION_MIN_CATEGORIES = 5
    const val CONCENTRATION_PERCENT = 75
    const val MAX_OBSERVATIONS = 6
}

// ---------------------------------------------------------------------------------------------------------------
// The whole Insights model for one budget month
// ---------------------------------------------------------------------------------------------------------------

data class AdvancedInsights(
    val period: PeriodInsights,
    /** Income, expenses, savings movements, remaining and ratios for the selected budget month. */
    val summary: FinancialSummary,
    /** False when no account is a Savings-type account, so savings movements cannot be shown. */
    val savingsTracked: Boolean,
    /** Number of expense transactions in the month (refunds not counted). */
    val expenseCount: Int,
    /** True while today falls inside the selected budget month. */
    val inProgress: Boolean,
    /** Previous budget month, or null when it is missing (before the household's first transaction). */
    val previous: TrendMonth?,
    val comparison: PeriodComparison?,
    val trend: Trend,
    val categoryTrends: CategoryTrends,
    val payerOwnership: PayerOwnershipBreakdown,
    /** Largest expenses, up to the limit asked for. */
    val largestExpenses: List<LargeExpense>,
    /** Net total of the top [TOP_EXPENSES] expenses, and its whole-percent share of net expenses (null without expenses). */
    val topExpensesTotal: Money = Money.ZERO,
    val topExpensesPercent: Int? = null,
    /** Most relevant first; Home shows the first one or two. */
    val observations: List<Observation>,
) {
    companion object {
        const val TOP_EXPENSES = 5
    }
}

object AdvancedInsightsCalculator {
    /**
     * Builds every Insights figure for [month] from the spendable ledger (savings accounts already removed), so
     * Home and Insights read the same numbers. Deleted entries are ignored.
     */
    fun build(
        spendableLedger: List<LedgerEntry>,
        month: YearMonth,
        starts: MonthStarts,
        nowEpochMs: Long,
        memberIds: List<String>,
        largestLimit: Int = 10,
        zone: ZoneId = CAIRO,
        savingsAccountIds: Set<String> = emptySet(),
    ): AdvancedInsights {
        val live = spendableLedger.filter { !it.deleted }
        val period = Period.month(month, starts, zone)
        val current = live.filter { period.contains(it.occurredAtEpochMs) }
        val previousPeriod = Period.month(month.minusMonths(1), starts, zone)
        val previousEntries = live.filter { previousPeriod.contains(it.occurredAtEpochMs) }

        val insights = InsightsCalculator.forPeriod(current, memberIds)
        val trend = InsightsCalculator.trend(live, month, starts, nowEpochMs, zone = zone, savingsAccountIds = savingsAccountIds)
        val previous = trend.months.getOrNull(trend.months.size - 2)?.takeIf { it.hasData }
        val comparison = previous?.let { InsightsCalculator.compare(insights.flow, it.flow) }
        val categoryTrends = categoryTrends(current, previousEntries, hasPreviousData = previous != null)
        val largest = largestExpenses(current, largestLimit)
        val expenseCount = current.count { it.type == TransactionType.EXPENSE }
        val inProgress = period.contains(nowEpochMs)

        val topTotal = largest.take(AdvancedInsights.TOP_EXPENSES).sumOf { it.net.minor }
        val result = AdvancedInsights(
            period = insights,
            summary = FinancialSummary(insights.flow, CashFlowCalculator.savingsMovements(current, savingsAccountIds)),
            savingsTracked = savingsAccountIds.isNotEmpty(),
            expenseCount = expenseCount,
            inProgress = inProgress,
            previous = previous,
            comparison = comparison,
            trend = trend,
            categoryTrends = categoryTrends,
            payerOwnership = payerOwnership(current, memberIds),
            largestExpenses = largest,
            topExpensesTotal = Money(topTotal),
            topExpensesPercent = Percent.of(topTotal, insights.flow.expenses.minor),
            observations = emptyList(),
        )
        return result.copy(observations = observations(result))
    }

    fun categoryTrends(current: List<LedgerEntry>, previous: List<LedgerEntry>, hasPreviousData: Boolean): CategoryTrends {
        val cur = CashFlowCalculator.spendingByCategory(current)
        val prev = if (hasPreviousData) CashFlowCalculator.spendingByCategory(previous) else emptyMap()
        val rows = (cur.keys + prev.keys).distinct().map { id ->
            CategoryTrendRow(id, floor(cur[id]), floor(prev[id]))
        }.filter { it.current.isPositive || it.previous.isPositive }
        val shares = Percent.distribute(rows.map { it.current.minor })
        val withShares = if (shares == null) rows else rows.mapIndexed { i, r -> r.copy(share = shares[i]) }
        return CategoryTrends(CategoryTrends(withShares, hasPreviousData).sorted(CategoryTrendSort.AMOUNT), hasPreviousData)
    }

    private fun floor(m: Money?) = if (m == null || m.isNegative) Money.ZERO else m

    fun payerOwnership(entries: List<LedgerEntry>, memberIds: List<String>): PayerOwnershipBreakdown {
        val shared = linkedMapOf<String, Long>()
        val personal = linkedMapOf<String, Long>()
        for (e in entries) {
            if (e.deleted) continue
            val d = when (e.type) {
                TransactionType.EXPENSE -> e.amount.minor
                TransactionType.REFUND -> -e.amount.minor
                else -> continue
            }
            val bucket = if (e.isPersonalSpend) personal else shared
            bucket[e.paidByUserId] = (bucket[e.paidByUserId] ?: 0L) + d
        }
        val ids = (memberIds + shared.keys + personal.keys).distinct()
        return PayerOwnershipBreakdown(ids.map { PayerOwnershipRow(it, Money(shared[it] ?: 0L), Money(personal[it] ?: 0L)) })
    }

    fun largestExpenses(entries: List<LedgerEntry>, limit: Int): List<LargeExpense> {
        val live = entries.filter { !it.deleted }
        val refundsByOriginal = live.filter { it.type == TransactionType.REFUND && it.originalTransactionId != null }
            .groupBy { it.originalTransactionId!! }
            .mapValues { (_, rs) -> rs.sumOf { it.amount.minor } }
        return live.asSequence()
            .filter { it.type == TransactionType.EXPENSE }
            .map { e ->
                val refunded = minOf(refundsByOriginal[e.id] ?: 0L, e.amount.minor)
                LargeExpense(e.id, e.categoryId, e.paidByUserId, e.accountId, e.occurredAtEpochMs, e.amount, Money(refunded))
            }
            .filter { it.net.isPositive }
            .sortedWith(compareByDescending<LargeExpense> { it.net.minor }.thenByDescending { it.occurredAtEpochMs }.thenBy { it.entryId })
            .take(limit.coerceAtLeast(0))
            .toList()
    }

    /** Deterministic rules, most relevant first. See [ObservationRules] for thresholds. */
    fun observations(a: AdvancedInsights): List<Observation> {
        val r = ObservationRules
        val flow = a.period.flow
        if (a.expenseCount < r.MIN_EXPENSES || !flow.expenses.isPositive) return emptyList()
        val out = mutableListOf<Observation>()
        val ended = !a.inProgress

        a.previous?.flow?.let { prev ->
            changed(flow.expenses, prev.expenses, r.MIN_CHANGE_PERCENT, r.MIN_CHANGE_AMOUNT, ended)?.let {
                out += Observation.ExpensesChanged(flow.expenses, prev.expenses, it)
            }
        }

        val increase = a.categoryTrends.rows
            .filter { it.previous.minor >= r.MIN_CATEGORY_PREVIOUS }
            .mapNotNull { row -> changed(row.current, row.previous, r.MIN_CATEGORY_CHANGE_PERCENT, r.MIN_CATEGORY_CHANGE_AMOUNT, ended)?.let { row to it } }
        increase.filter { it.second > 0 }.maxByOrNull { it.first.difference.minor }?.let { (row, pct) ->
            out += Observation.CategoryIncrease(row.categoryId, row.current, row.previous, pct)
        }

        val cats = a.period.categories
        val top = cats.firstOrNull()
        if (top != null && cats.size >= 2 && top.percent >= r.TOP_CATEGORY_PERCENT) {
            out += Observation.TopCategory(top.categoryId, top.amount, top.percent)
        }

        val largest = a.largestExpenses.firstOrNull()
        if (largest != null && a.expenseCount >= r.LARGE_EXPENSE_MIN_COUNT) {
            val pct = Percent.of(largest.net.minor, flow.expenses.minor)
            if (pct != null && pct >= r.LARGE_EXPENSE_PERCENT && pct <= 100) {
                out += Observation.LargeSingleExpense(largest.entryId, largest.categoryId, largest.net, pct)
            }
        }

        a.previous?.flow?.let { prev ->
            if (flow.income.isPositive) {
                changed(flow.income, prev.income, r.MIN_CHANGE_PERCENT, r.MIN_CHANGE_AMOUNT, ended)?.let {
                    out += Observation.IncomeChanged(flow.income, prev.income, it)
                }
            }
        }

        increase.filter { it.second < 0 }.minByOrNull { it.first.difference.minor }?.let { (row, pct) ->
            out += Observation.CategoryDecrease(row.categoryId, row.current, row.previous, pct)
        }

        val o = a.period.ownership
        val sharedPct = o.sharedPercent
        if (sharedPct != null && sharedPct >= r.MOSTLY_SHARED_PERCENT && sharedPct <= 100) {
            out += Observation.MostlyShared(o.shared, sharedPct)
        }

        // Concentration repeats the top-category line when one category already dominates, so skip it then.
        if (cats.size >= r.CONCENTRATION_MIN_CATEGORIES && (top?.percent ?: 0) < 50) {
            val amount = cats.take(r.CONCENTRATION_CATEGORIES).sumOf { it.amount.minor }
            val pct = Percent.of(amount, a.period.categoryTotal.minor)
            if (pct != null && pct >= r.CONCENTRATION_PERCENT) {
                out += Observation.Concentrated(r.CONCENTRATION_CATEGORIES, Money(amount), pct)
            }
        }
        return out.take(r.MAX_OBSERVATIONS)
    }

    /**
     * Whole-percent change when it is significant, else null. A decrease only counts once the period has ended.
     */
    private fun changed(current: Money, previous: Money, minPercent: Int, minAmount: Long, ended: Boolean): Int? {
        val pct = Percent.change(current.minor, previous.minor) ?: return null
        val diff = current.minor - previous.minor
        if (kotlin.math.abs(pct) < minPercent || kotlin.math.abs(diff) < minAmount) return null
        if (diff < 0 && !ended) return null
        return pct
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Budget-dependent insights (only when a budget with allocations exists)
// ---------------------------------------------------------------------------------------------------------------

enum class PaceStatus { AHEAD, ON_PACE, BEHIND }

/**
 * Budget consumed against time elapsed. AHEAD means spending is running faster than the calendar, BEHIND slower.
 * Within [ON_PACE_MARGIN] points counts as on pace.
 */
data class SpendingPace(val consumedPercent: Long, val elapsedPercent: Int, val status: PaceStatus) {
    companion object {
        const val ON_PACE_MARGIN = 5
    }
}

object BudgetInsights {
    /** True when there is something to measure against: at least one category limit with money in it. */
    fun hasActiveBudget(report: BudgetReport?): Boolean = report != null && report.totalAvailable.isPositive

    /**
     * Pace for the budget period containing [nowEpochMs]. Null without an active budget or outside the period
     * (a past month has no pace, it has a result).
     */
    fun pace(report: BudgetReport?, period: Period, nowEpochMs: Long): SpendingPace? {
        if (report == null || !hasActiveBudget(report) || !period.contains(nowEpochMs)) return null
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(period.zone).toLocalDate()
        val totalDays = ChronoUnit.DAYS.between(period.startDate, period.endDateInclusive) + 1
        val elapsedDays = ChronoUnit.DAYS.between(period.startDate, today) + 1
        val elapsed = Percent.of(elapsedDays, totalDays) ?: return null
        val consumed = report.percentUsed
        val status = when {
            consumed > elapsed + SpendingPace.ON_PACE_MARGIN -> PaceStatus.AHEAD
            consumed < elapsed - SpendingPace.ON_PACE_MARGIN -> PaceStatus.BEHIND
            else -> PaceStatus.ON_PACE
        }
        return SpendingPace(consumed, elapsed, status)
    }

    /** True when the zero-based plan has anything planned in it (planning income or any allocation). */
    fun hasPlan(report: BudgetReport?): Boolean =
        report != null && (report.plan.planningIncome.isPositive || report.plan.totalAllocated.isPositive)
}
