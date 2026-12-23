package com.baytna.domain.planning

import com.baytna.domain.money.Money
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate
import java.time.YearMonth
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit

/** A day that comes once a Hijri year. */
data class HijriDay(val month: Int, val day: Int)

/**
 * A big cost that comes once a year. [hijri] kinds move about 11 days earlier each Gregorian year; the others repeat
 * on the same date.
 */
enum class YearlyCostKind(val hijri: HijriDay? = null) {
    SCHOOL,
    RAMADAN(HijriDay(9, 1)),
    EID_FITR(HijriDay(10, 1)),
    EID_ADHA(HijriDay(12, 10)),
    CAR_INSURANCE,
    OTHER;

    /** How the kind is stored: a yearly cost is a savings goal whose icon is this key. */
    val key: String get() = PREFIX + name.lowercase(java.util.Locale.ROOT)

    companion object {
        private const val PREFIX = "yearly_"

        /** Null for an ordinary goal. A kind this version does not know is still a yearly cost. */
        fun fromKey(key: String): YearlyCostKind? =
            if (!key.startsWith(PREFIX)) null else entries.firstOrNull { it.key == key } ?: OTHER
    }
}

object YearlyCostDates {
    /**
     * The first [day] after [after], in the Umm al-Qura calendar. Egypt announces months by moon sighting, so the
     * real day can be one day off.
     */
    fun nextHijri(day: HijriDay, after: LocalDate): LocalDate {
        val year = HijrahDate.from(after).get(ChronoField.YEAR)
        return generateSequence(year) { it + 1 }
            .map { LocalDate.from(HijrahDate.of(it, day.month, day.day)) }
            .first { it.isAfter(after) }
    }

    /** When a cost due on [due] comes again once it is paid: always after both [due] and [today]. */
    fun nextAfterPayment(kind: YearlyCostKind, due: LocalDate, today: LocalDate): LocalDate {
        val after = maxOf(due, today)
        return kind.hijri?.let { nextHijri(it, after) } ?: Recurrence.nextAfter(due, Frequency.YEARLY, 1, after)
    }
}

data class YearlyCostInput(
    val id: String,
    val kind: YearlyCostKind,
    val cost: Money,
    val dueDate: LocalDate,
    val movements: List<GoalMovement>,
)

/** One cost in the current budget month. */
data class YearlyCostStatus(
    val id: String,
    val kind: YearlyCostKind,
    val cost: Money,
    val dueDate: LocalDate,
    val saved: Money,
    /** Budget months left to save in, counting the current one. */
    val monthsLeft: Int,
    /** What this budget month should add. It stays the same while money is added during the month. */
    val monthShare: Money,
    val addedThisMonth: Money,
    /** The day has come and the cost is not marked as paid yet. */
    val isDue: Boolean,
) {
    val remaining: Money get() = Money(maxOf(0L, cost.minor - saved.minor))
    val leftThisMonth: Money get() = Money((monthShare.minor - addedThisMonth.minor).coerceIn(0L, remaining.minor))
    val ready: Boolean get() = !remaining.isPositive
    val percent: Long get() = if (cost.minor <= 0) 0 else (saved.minor.coerceAtLeast(0) * 100 / cost.minor).coerceAtMost(100)
}

/** One budget month of the year ahead: what to set aside in it, and the costs that fall in it. */
data class YearlyCostMonth(val month: YearMonth, val setAside: Money, val dueIds: List<String>, val dueTotal: Money)

data class YearlyCostPlan(val costs: List<YearlyCostStatus>, val months: List<YearlyCostMonth>) {
    val yearTotal: Money get() = Money(costs.sumOf { it.cost.minor })
    val monthShare: Money get() = Money(costs.sumOf { it.monthShare.minor })
    val leftThisMonth: Money get() = Money(costs.sumOf { it.leftThisMonth.minor })

    /**
     * This month's share that is still in everyday accounts and should not look free to spend. Marking money as set
     * aside does not move it, so only transfers to savings beyond what the [savings] plan asks for ([moved] is net)
     * take it off. Costs in [billedIds] are left out, for callers that already count their bill.
     */
    fun toHold(savings: SavingsPlan, moved: Money, billedIds: Set<String> = emptySet()): Money {
        val share = costs.filter { it.id !in billedIds }.sumOf { it.monthShare.minor }
        val alreadyMoved = (moved.minor - savings.monthly.minor).coerceAtLeast(0)
        return Money((share - alreadyMoved).coerceAtLeast(0))
    }
}

/**
 * Spreads big yearly costs over the budget months before them. Money set aside is a planning record (see
 * [ContributionType]), so nothing here is an expense or changes a balance.
 */
object YearlyCostPlanner {
    private const val MONTHS_AHEAD = 12

    /**
     * The last budget month that can still save for a cost: the one holding the day before it, because money from a
     * month that starts on the day itself comes too late.
     */
    private fun lastSavingMonth(due: LocalDate, starts: MonthStarts): YearMonth = budgetMonthOf(due.minusDays(1), starts)

    fun build(inputs: List<YearlyCostInput>, today: LocalDate, starts: MonthStarts = MonthStarts.CALENDAR): YearlyCostPlan {
        val current = budgetMonthOf(today, starts)
        val monthStart = Period.month(current, starts).startDate
        val costs = inputs.map { status(it, today, current, monthStart, starts) }.sortedWith(compareBy({ it.dueDate }, { it.id }))
        return YearlyCostPlan(costs, yearAhead(costs, today, current, starts))
    }

    private fun status(c: YearlyCostInput, today: LocalDate, current: YearMonth, monthStart: LocalDate, starts: MonthStarts): YearlyCostStatus {
        val saved = SavingsMath.saved(c.movements)
        val (before, during) = c.movements.partition { it.date.isBefore(monthStart) }
        // Money taken out this month, such as for last year's payment, comes out of what the month started with first.
        val takenOut = during.filter { it.type == ContributionType.WITHDRAWAL }.sumOf { it.amount.minor }
        val startedWith = maxOf(0L, SavingsMath.saved(before).minor - takenOut)
        val monthsLeft = (ChronoUnit.MONTHS.between(current, lastSavingMonth(c.dueDate, starts)) + 1).coerceAtLeast(1)
        return YearlyCostStatus(
            c.id, c.kind, c.cost, c.dueDate, saved, monthsLeft.toInt(),
            monthShare = Money(ceilDiv(maxOf(0L, c.cost.minor - startedWith), monthsLeft)),
            addedThisMonth = Money(maxOf(0L, saved.minor - startedWith)),
            isDue = !c.dueDate.isAfter(today),
        )
    }

    /** The next [MONTHS_AHEAD] budget months if every share is set aside, with each cost starting again once it is paid. */
    private fun yearAhead(costs: List<YearlyCostStatus>, today: LocalDate, current: YearMonth, starts: MonthStarts): List<YearlyCostMonth> {
        val months = (0L until MONTHS_AHEAD).map { current.plusMonths(it) }
        val setAside = months.associateWith { 0L }.toMutableMap()
        val due = months.associateWith { mutableListOf<YearlyCostStatus>() }
        fun spread(amount: Long, from: YearMonth, count: Long) {
            var left = amount
            for (i in 0 until count) {
                val part = ceilDiv(left, count - i)
                setAside.computeIfPresent(from.plusMonths(i)) { _, v -> v + part }
                left -= part
            }
        }
        for (c in costs) {
            // This month counts in full, whether or not its share was already added.
            setAside[current] = setAside.getValue(current) + c.monthShare.minor
            val afterThisMonth = maxOf(0L, c.remaining.minor - c.leftThisMonth.minor)
            if (c.monthsLeft > 1) spread(afterThisMonth, current.plusMonths(1), c.monthsLeft - 1L)

            var dueDate = c.dueDate
            var from = maxOf(current, lastSavingMonth(dueDate, starts)).plusMonths(1)
            due[maxOf(current, budgetMonthOf(dueDate, starts))]?.add(c)
            while (!from.isAfter(months.last())) {
                dueDate = YearlyCostDates.nextAfterPayment(c.kind, dueDate, today)
                val last = maxOf(from, lastSavingMonth(dueDate, starts))
                spread(c.cost.minor, from, ChronoUnit.MONTHS.between(from, last) + 1)
                due[budgetMonthOf(dueDate, starts)]?.add(c)
                from = last.plusMonths(1)
            }
        }
        return months.map { m ->
            val dueNow = due.getValue(m)
            YearlyCostMonth(m, Money(setAside.getValue(m)), dueNow.map { it.id }, Money(dueNow.sumOf { it.cost.minor }))
        }
    }

    private fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b
}
