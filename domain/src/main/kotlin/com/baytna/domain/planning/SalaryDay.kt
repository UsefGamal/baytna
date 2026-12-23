package com.baytna.domain.planning

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** What to do when the salary arrives, in order. */
enum class SalaryStep { START_MONTH, MOVE_SAVINGS, INVEST }

/**
 * The salaries that pay for the budget month [month]. With more than one, [date] is the first to arrive (the month
 * starts with it), [amount] is all of them together and [accountId] is where the largest one went.
 */
data class SalaryArrival(val month: YearMonth, val date: LocalDate, val amount: Money, val accountId: String)

/** [marked]: ticked or skipped by hand, rather than done according to the records. */
data class SalaryStepState(val step: SalaryStep, val done: Boolean, val marked: Boolean)

data class SalaryChecklist(val arrival: SalaryArrival, val steps: List<SalaryStepState>) {
    val doneCount: Int get() = steps.count { it.done }
    val allDone: Boolean get() = doneCount == steps.size
    val next: SalaryStep? get() = steps.firstOrNull { !it.done }?.step

    /** Home shows the checklist for two weeks after the salary, or until every step is done. */
    fun isCurrent(today: LocalDate): Boolean = !allDone && ChronoUnit.DAYS.between(arrival.date, today) in 0..HOME_DAYS

    private companion object {
        const val HOME_DAYS = 14L
    }
}

object SalaryDay {
    /** Long enough to find last month's salary, and both salaries of a couple paid on different days. */
    private const val LOOK_BACK_DAYS = 45L

    /** The newest budget month with a salary: income in [salaryCategoryIds] up to [today]. Null when there is none. */
    fun latest(entries: List<LedgerEntry>, salaryCategoryIds: Set<String>, starts: MonthStarts, today: LocalDate): SalaryArrival? {
        val since = today.minusDays(LOOK_BACK_DAYS)
        val salaries = entries
            .filter { !it.deleted && it.type == TransactionType.INCOME && it.categoryId in salaryCategoryIds }
            .map { Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(CAIRO).toLocalDate() to it }
            .filter { (date, _) -> date in since..today }
        val (month, paying) = salaries.groupBy { (date, _) -> monthPaidFor(date, starts) }.maxByOrNull { it.key } ?: return null
        return SalaryArrival(
            month, paying.minOf { it.first }, Money(paying.sumOf { it.second.amount.minor }),
            paying.maxBy { it.second.amount.minor }.second.accountId,
        )
    }

    /**
     * The budget month a salary on [date] pays for: the one already set to start that day, else the one whose usual
     * start is nearest. So with calendar months, a salary on 28 December pays for January.
     */
    fun monthPaidFor(date: LocalDate, starts: MonthStarts): YearMonth {
        starts.dates.entries.firstOrNull { it.value == date }?.let { return it.key }
        val usual = MonthStarts(starts.usualDay)
        val current = budgetMonthOf(date, usual)
        val next = current.plusMonths(1)
        val sinceCurrent = ChronoUnit.DAYS.between(usual.startOf(current), date)
        val untilNext = ChronoUnit.DAYS.between(date, usual.startOf(next))
        return if (untilNext < sinceCurrent) next else current
    }

    /**
     * The date to offer as the month's start; null when it already starts then or cannot move there. A month with a date of
     * its own keeps it, unless the salary came before it: that salary would count in the month before.
     */
    fun newStart(arrival: SalaryArrival, starts: MonthStarts): LocalDate? = arrival.date.takeIf {
        val start = starts.startOf(arrival.month)
        start != it && (arrival.month !in starts.dates || it.isBefore(start)) && it in starts.allowedStarts(arrival.month)
    }

    /** Where savings and investments count for the checklist: the budget month, plus any days between the salary and its start. */
    fun period(arrival: SalaryArrival, starts: MonthStarts): Period {
        val month = Period.month(arrival.month, starts)
        return month.copy(startDate = minOf(month.startDate, arrival.date))
    }

    /**
     * [moved] and [invested] are net amounts within [period]; [invested] is null when it is not known yet. [marked]
     * holds the steps ticked by hand. The investing step is left out when the plan invests nothing.
     */
    fun checklist(
        arrival: SalaryArrival,
        starts: MonthStarts,
        plan: SavingsPlan,
        moved: Money,
        invested: Money?,
        marked: Set<SalaryStep>,
    ): SalaryChecklist {
        fun state(step: SalaryStep, recorded: Boolean) = SalaryStepState(step, recorded || step in marked, !recorded && step in marked)
        return SalaryChecklist(
            arrival,
            listOfNotNull(
                state(SalaryStep.START_MONTH, newStart(arrival, starts) == null),
                state(SalaryStep.MOVE_SAVINGS, plan.isSet && moved >= plan.monthly),
                if (plan.isSet && plan.toInvest.isPositive) {
                    state(SalaryStep.INVEST, invested != null && invested >= plan.toInvest)
                } else {
                    null
                },
            ),
        )
    }
}
