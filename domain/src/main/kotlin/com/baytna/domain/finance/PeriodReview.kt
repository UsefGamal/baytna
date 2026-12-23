package com.baytna.domain.finance

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate
import java.time.YearMonth

/** A quarter or a year made of whole budget months, so it follows the household's month start day. */
data class ReviewSpan(val months: List<YearMonth>, val kind: Kind, val year: Int, val quarter: Int? = null) {
    enum class Kind { QUARTER, YEAR }

    fun period(starts: MonthStarts): Period =
        Period(Period.month(months.first(), starts).startDate, Period.month(months.last(), starts).endDateInclusive)

    /** The span just before this one, of the same length. */
    fun previous(): ReviewSpan = when (kind) {
        Kind.QUARTER -> if (quarter == 1) quarter(year - 1, 4) else quarter(year, quarter!! - 1)
        Kind.YEAR -> year(year - 1)
    }

    /** Route-safe id: "2026-Q4" or "2026". */
    val id: String get() = if (kind == Kind.QUARTER) "$year-Q$quarter" else "$year"

    companion object {
        fun quarter(year: Int, q: Int): ReviewSpan {
            require(q in 1..4)
            return ReviewSpan((0 until 3).map { YearMonth.of(year, (q - 1) * 3 + 1 + it) }, Kind.QUARTER, year, q)
        }

        fun year(year: Int): ReviewSpan = ReviewSpan((1..12).map { YearMonth.of(year, it) }, Kind.YEAR, year)

        fun quarterOf(month: YearMonth): ReviewSpan = quarter(month.year, (month.monthValue - 1) / 3 + 1)

        /** The last quarter whose final budget month has ended before [today]. */
        fun lastCompleteQuarter(today: LocalDate, starts: MonthStarts): ReviewSpan = quarterOf(budgetMonthOf(today, starts)).previous()

        fun parse(id: String): ReviewSpan? {
            val q = Regex("""(\d{4})-Q([1-4])""").matchEntire(id)
            if (q != null) return quarter(q.groupValues[1].toInt(), q.groupValues[2].toInt())
            return id.toIntOrNull()?.takeIf { it in 2000..2100 }?.let { year(it) }
        }
    }
}

data class MonthFigures(val month: YearMonth, val income: Money, val expenses: Money, val savedNet: Money, val hasData: Boolean) {
    /** Net moved to savings as a share of income, in tenths of a percent; null without income. */
    val savingsRateTenths: Long? get() = Percent.tenths(savedNet.minor, income.minor)
}

/** A category's monthly average in the reviewed span against the span before. */
data class CategoryDrift(val categoryId: String?, val before: Money, val now: Money) {
    val difference: Money get() = now - before
}

data class PeriodReview(
    val span: ReviewSpan,
    val months: List<MonthFigures>,
    val income: Money,
    val expenses: Money,
    val savings: SavingsMovement,
    val previousExpenses: Money?,
    val drift: List<CategoryDrift>,
) {
    val savedNet: Money get() = savings.net
    val savingsRateTenths: Long? get() = Percent.tenths(savings.net.minor, income.minor)
    val hasData: Boolean get() = months.any { it.hasData }
}

object PeriodReviewCalculator {
    const val DRIFT_CATEGORIES = 6

    /**
     * Figures for [span] from [spendable] (savings accounts' own income and expenses already removed; transfers kept, so
     * savings movements can be found with [savingsAccountIds]). Category drift compares monthly averages, so a quarter
     * and the quarter before compare fairly even when one has a missing month.
     */
    fun build(spendable: List<LedgerEntry>, span: ReviewSpan, starts: MonthStarts, savingsAccountIds: Set<String>): PeriodReview {
        val live = spendable.filter { !it.deleted }
        fun inMonth(ym: YearMonth): List<LedgerEntry> {
            val p = Period.month(ym, starts)
            return live.filter { p.contains(it.occurredAtEpochMs) }
        }
        val months = span.months.map { ym ->
            val entries = inMonth(ym)
            val flow = CashFlowCalculator.summarize(entries)
            val saved = CashFlowCalculator.savingsMovements(entries, savingsAccountIds)
            MonthFigures(ym, flow.income, flow.expenses, saved.net, entries.isNotEmpty())
        }
        val period = span.period(starts)
        val current = live.filter { period.contains(it.occurredAtEpochMs) }
        val flow = CashFlowCalculator.summarize(current)
        val savings = CashFlowCalculator.savingsMovements(current, savingsAccountIds)

        val prevSpan = span.previous()
        val prevPeriod = prevSpan.period(starts)
        val previous = live.filter { prevPeriod.contains(it.occurredAtEpochMs) }
        val prevMonthsWithData = prevSpan.months.count { inMonth(it).isNotEmpty() }
        val monthsWithData = months.count { it.hasData }

        val drift = if (prevMonthsWithData == 0 || monthsWithData == 0) emptyList() else {
            val now = CashFlowCalculator.spendingByCategory(current)
            val before = CashFlowCalculator.spendingByCategory(previous)
            (now.keys + before.keys).map { id ->
                CategoryDrift(id, Money((before[id]?.minor ?: 0L) / prevMonthsWithData), Money((now[id]?.minor ?: 0L) / monthsWithData))
            }.filter { it.now.isPositive || it.before.isPositive }
                .sortedByDescending { maxOf(it.now.minor, it.before.minor) }
                .take(DRIFT_CATEGORIES)
        }
        return PeriodReview(
            span, months, flow.income, flow.expenses, savings,
            previousExpenses = if (prevMonthsWithData > 0) CashFlowCalculator.summarize(previous).expenses else null,
            drift = drift,
        )
    }
}
