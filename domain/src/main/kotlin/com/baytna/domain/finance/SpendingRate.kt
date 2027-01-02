package com.baytna.domain.finance

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * How fast a limit is being spent in the budget month in progress. [perDay] is everyday spending over the days so far,
 * [keepTo] is what is left over the days left, today included (the same figure as [SafeToSpend]).
 */
data class SpendingRate(
    val perDay: Money,
    val keepTo: Money,
    val remaining: Money,
    /** The day the money ends at [perDay]. Null when it lasts to the end of the month, or when it is already used up. */
    val runsOutOn: LocalDate?,
    /** Bills and large one-time payments, which are spent but say nothing about a day. */
    val leftOut: Money,
) {
    val usedUp: Boolean get() = !remaining.isPositive
    val tooFast: Boolean get() = usedUp || runsOutOn != null
}

/**
 * The rate of every limit in [report] and of all of them together. [entries] is the spendable ledger the report was built
 * from. Nothing is said in the first [QUIET_DAYS] days, when one shop would decide the figure, nor outside the month.
 */
class SpendingRates(
    private val report: BudgetReport,
    entries: Iterable<LedgerEntry>,
    private val period: Period,
    private val today: LocalDate,
    isBill: (LedgerEntry) -> Boolean,
) {
    private val daysSoFar = ChronoUnit.DAYS.between(period.startDate, today) + 1
    private val daysLeft = ChronoUnit.DAYS.between(today, period.endDateInclusive) + 1
    private val leftOut: Map<String, Long>

    init {
        val own = report.lines.associateBy { it.allocation.categoryId to it.allocation.accountId }
        val out = mutableMapOf<String, Long>()
        for (e in entries) {
            if (e.deleted || e.type != TransactionType.EXPENSE) continue
            val line = own[e.categoryId to e.accountId] ?: own[e.categoryId to null] ?: continue
            // Half a limit in one payment is a one-time purchase, not a daily habit.
            if (isBill(e) || e.amount.minor * 2 >= line.available.minor) {
                out[line.allocation.id] = (out[line.allocation.id] ?: 0L) + e.amount.minor
            }
        }
        leftOut = out
    }

    val total: SpendingRate? = of(report.lines)

    /** The rate of [lines] together. Null when there is nothing to say: too early, no limit, or no everyday spending. */
    fun of(lines: List<CategoryBudgetLine>): SpendingRate? {
        if (daysSoFar <= QUIET_DAYS || daysLeft <= 0) return null
        if (lines.sumOf { it.available.minor } <= 0) return null
        val actual = lines.sumOf { it.actual.minor }
        val remaining = lines.sumOf { it.remaining.minor }
        val once = lines.sumOf { leftOut[it.allocation.id] ?: 0L }
        val everyday = (actual - once).coerceAtLeast(0)
        if (everyday == 0L && remaining > 0) return null
        // Days the money still covers, today included, rounded up: the last one is only partly covered.
        val covered = if (everyday == 0L || remaining <= 0) 0L else (remaining * daysSoFar + everyday - 1) / everyday
        return SpendingRate(
            perDay = Money(everyday / daysSoFar),
            keepTo = Money(remaining.coerceAtLeast(0) / daysLeft),
            remaining = Money(remaining),
            runsOutOn = if (remaining > 0 && covered < daysLeft) today.plusDays(covered - 1) else null,
            leftOut = Money(once),
        )
    }

    fun of(line: CategoryBudgetLine): SpendingRate? = of(listOf(line))

    /** Limits with a rate, the ones that need attention first: used up, then by the day they run out. */
    fun ranked(): List<Pair<CategoryBudgetLine, SpendingRate>> = report.lines.mapNotNull { l -> of(l)?.let { l to it } }
        .sortedWith(compareByDescending<Pair<CategoryBudgetLine, SpendingRate>> { it.second.usedUp }.thenBy { it.second.runsOutOn ?: LocalDate.MAX })

    companion object {
        const val QUIET_DAYS = 5
    }
}
