package com.baytna.domain.finance

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Weeks run Saturday to Friday, the Egyptian week; the check-in looks back at the week that just ended. */
object Weeks {
    val FIRST_DAY: DayOfWeek = DayOfWeek.SATURDAY

    fun of(date: LocalDate, zone: ZoneId = CAIRO): Period {
        val start = date.with(TemporalAdjusters.previousOrSame(FIRST_DAY))
        return Period(start, start.plusDays(6), zone)
    }

    /** The last week that has fully ended before [today]. On a Saturday, that is the week ending yesterday. */
    fun lastComplete(today: LocalDate, zone: ZoneId = CAIRO): Period = of(of(today, zone).startDate.minusDays(1), zone)

    /** The check-in shows from Saturday to Monday: early enough to still change the week ahead. */
    fun isCheckInDay(today: LocalDate): Boolean =
        today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY || today.dayOfWeek == DayOfWeek.MONDAY
}

data class WeekSummary(
    val week: Period,
    /** Expenses net of refunds, spendable accounts only. */
    val spent: Money,
    /** Saturday first, seven entries. Refunds reduce the day they happened on and may make it negative. */
    val daily: List<Money>,
    /** Median spending of earlier weeks that had any entries; null with fewer than [WeekCalculator.MIN_HISTORY_WEEKS]. */
    val usualWeek: Money?,
    /** Days of the week with at least one entry of any kind. */
    val loggedDays: Int,
    val hasEntries: Boolean,
) {
    /** Positive when the week cost less than usual. Null without a usual week. */
    val underUsual: Money? get() = usualWeek?.let { it - spent }

    /** Index of the costliest day, or null when nothing was spent. */
    val peakDay: Int? get() = daily.indices.maxByOrNull { daily[it].minor }?.takeIf { daily[it].isPositive }
}

object WeekCalculator {
    const val HISTORY_WEEKS = 8
    const val MIN_HISTORY_WEEKS = 3

    /**
     * Summary of [week] from [spendable] (already without savings accounts). Earlier weeks without a single entry are
     * missing data, not zero-spend weeks, so they do not pull the usual week down.
     */
    fun summarize(spendable: List<LedgerEntry>, week: Period): WeekSummary {
        val live = spendable.filter { !it.deleted }
        val inWeek = live.filter { week.contains(it.occurredAtEpochMs) }
        val daily = (0 until 7).map { i ->
            val day = Period(week.startDate.plusDays(i.toLong()), week.startDate.plusDays(i.toLong()), week.zone)
            net(inWeek.filter { day.contains(it.occurredAtEpochMs) })
        }
        val logged = inWeek.map { dateOf(it, week.zone) }.distinct().size
        val history = (1..HISTORY_WEEKS).mapNotNull { back ->
            val start = week.startDate.minusWeeks(back.toLong())
            val earlier = Period(start, start.plusDays(6), week.zone)
            val entries = live.filter { earlier.contains(it.occurredAtEpochMs) }
            if (entries.isEmpty()) null else net(entries)
        }
        val usual = if (history.size >= MIN_HISTORY_WEEKS) median(history) else null
        return WeekSummary(week, net(inWeek), daily, usual, logged, inWeek.isNotEmpty())
    }

    private fun net(entries: List<LedgerEntry>): Money {
        var minor = 0L
        for (e in entries) when (e.type) {
            TransactionType.EXPENSE -> minor += e.amount.minor
            TransactionType.REFUND -> minor -= e.amount.minor
            else -> Unit
        }
        return Money(minor)
    }

    private fun dateOf(e: LedgerEntry, zone: ZoneId) = Instant.ofEpochMilli(e.occurredAtEpochMs).atZone(zone).toLocalDate()

    internal fun median(values: List<Money>): Money {
        val sorted = values.map { it.minor }.sorted()
        val mid = sorted.size / 2
        return Money(if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2)
    }
}

/** What is left of the budget, spread over the days left in the budget month (today included). */
data class SafeToSpend(val perDay: Money, val daysLeft: Int)

object SafeToSpendCalculator {
    /** Null outside [period] or without an active budget. Never negative: an overspent month shows zero a day. */
    fun of(report: BudgetReport?, period: Period, today: LocalDate): SafeToSpend? {
        if (report == null || !BudgetInsights.hasActiveBudget(report)) return null
        if (today.isBefore(period.startDate) || today.isAfter(period.endDateInclusive)) return null
        val daysLeft = (ChronoUnit.DAYS.between(today, period.endDateInclusive) + 1).toInt()
        val left = report.totalRemaining.minor.coerceAtLeast(0)
        return SafeToSpend(Money(left / daysLeft), daysLeft)
    }
}
