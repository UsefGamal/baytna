package com.baytna.domain.finance

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One day of a budget month: spending net of refunds, and a heat level 0 (nothing) to 4 (the costliest days). */
data class DaySpend(val date: LocalDate, val spent: Money, val level: Int)

data class MonthDays(
    /** Every day of the budget month up to today (all of it for a past month). */
    val days: List<DaySpend>,
    /** Days with no spending at all (refund-only days count as no spending). */
    val noSpendDays: Int,
    /** Weekday with the highest average spending, or null when nothing was spent. */
    val costliestWeekday: DayOfWeek?,
)

/** Averages of the budget months before the reviewed one that have data; null fields mean no such months. */
data class MonthAverages(val income: Money, val expenses: Money, val savedNet: Money, val months: Int)

object MonthReviewCalculator {
    const val AVERAGE_MONTHS = 3

    fun days(spendable: List<LedgerEntry>, period: Period, today: LocalDate): MonthDays {
        val last = if (today.isBefore(period.endDateInclusive)) today else period.endDateInclusive
        if (last.isBefore(period.startDate)) return MonthDays(emptyList(), 0, null)
        val byDate = HashMap<LocalDate, Long>()
        for (e in spendable) {
            if (e.deleted || !period.contains(e.occurredAtEpochMs)) continue
            val sign = when (e.type) {
                TransactionType.EXPENSE -> 1
                TransactionType.REFUND -> -1
                else -> 0
            }
            if (sign == 0) continue
            val date = Instant.ofEpochMilli(e.occurredAtEpochMs).atZone(period.zone).toLocalDate()
            byDate[date] = (byDate[date] ?: 0L) + sign * e.amount.minor
        }
        val count = ChronoUnit.DAYS.between(period.startDate, last).toInt() + 1
        val dates = (0 until count).map { period.startDate.plusDays(it.toLong()) }
        val amounts = dates.map { (byDate[it] ?: 0L).coerceAtLeast(0) }
        val cuts = quartiles(amounts.filter { it > 0 })
        val days = dates.mapIndexed { i, d -> DaySpend(d, Money(amounts[i]), level(amounts[i], cuts)) }
        val byWeekday = days.groupBy { it.date.dayOfWeek }
            .mapValues { (_, list) -> list.sumOf { it.spent.minor }.toDouble() / list.size }
        val costliest = byWeekday.filter { it.value > 0 }.maxByOrNull { it.value }?.key
        return MonthDays(days, days.count { it.spent.minor == 0L }, costliest)
    }

    /**
     * Averages of up to [AVERAGE_MONTHS] months before [reviewed] in [trend] that have data. A month before the
     * household started is missing, not zero, so it does not pull the average down.
     */
    fun averages(trend: Trend, reviewed: java.time.YearMonth): MonthAverages? {
        val earlier = trend.months.filter { it.month < reviewed && it.hasData }.takeLast(AVERAGE_MONTHS)
        if (earlier.isEmpty()) return null
        val n = earlier.size
        return MonthAverages(
            income = Money(earlier.sumOf { it.flow.income.minor } / n),
            expenses = Money(earlier.sumOf { it.flow.expenses.minor } / n),
            savedNet = Money(earlier.sumOf { it.savings.net.minor } / n),
            months = n,
        )
    }

    /** Whole-percent change from [base] to [value]; null when there is no base to compare with. */
    fun changePercent(value: Money, base: Money): Int? =
        if (base.minor <= 0) null else ((value.minor - base.minor) * 100 / base.minor).toInt()

    private fun quartiles(values: List<Long>): List<Long> {
        if (values.isEmpty()) return emptyList()
        val s = values.sorted()
        return listOf(1, 2, 3).map { q -> s[(s.size * q / 4).coerceAtMost(s.size - 1)] }
    }

    private fun level(amount: Long, cuts: List<Long>): Int = when {
        amount <= 0 || cuts.isEmpty() -> 0
        amount < cuts[0] -> 1
        amount < cuts[1] -> 2
        amount < cuts[2] -> 3
        else -> 4
    }
}
