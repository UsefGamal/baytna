package com.baytna.domain.planning

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.budgetMonthOf
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Money set aside toward a goal. Contributions and withdrawals are planning records, not transactions: the money
 * stays in its account (invariants 7 and 8), so goal progress never changes balances or cash flow.
 */
enum class ContributionType { CONTRIBUTION, WITHDRAWAL }

data class GoalMovement(val type: ContributionType, val amount: Money, val date: LocalDate)

data class GoalProgress(
    val target: Money,
    val saved: Money,
    /** Integer percent of the target saved, capped at 100. */
    val percent: Long,
    val remaining: Money,
    /** Average net saved per month since the first movement; null before anything was saved. */
    val monthlyPace: Money?,
    /** Month the goal is reached at the current pace; null when reached, or when the pace is not positive. */
    val estimatedCompletion: YearMonth?,
    /** Monthly amount needed to reach the target by its date; null without a target date or when reached. */
    val neededPerMonth: Money?,
    /**
     * Market value of what was saved, for a goal that follows an account holding investments: [saved] plus the
     * gain (or loss) of those holdings. Null for every other goal. When set, the bar, [percent] and [remaining]
     * use it, and [saved] is what was put in.
     */
    val worth: Money? = null,
) {
    /** What the bar shows: market value when known, otherwise what was saved. */
    val current: Money get() = worth ?: saved
    val reached: Boolean get() = target.isPositive && current >= target
}

object SavingsMath {
    fun saved(movements: List<GoalMovement>): Money = Money(
        movements.sumOf { if (it.type == ContributionType.CONTRIBUTION) it.amount.minor else -it.amount.minor },
    )

    /** A withdrawal can only take out what was saved. */
    fun canWithdraw(movements: List<GoalMovement>, amount: Money): Boolean = amount.isPositive && amount <= saved(movements)

    /**
     * [marketGain]: gain of the investments in a linked account, so progress follows their market value. Months are the
     * household's budget months ([starts]), so a goal asks for the same monthly amount on every screen.
     */
    fun progress(
        target: Money,
        movements: List<GoalMovement>,
        today: LocalDate,
        targetDate: LocalDate? = null,
        marketGain: Money? = null,
        starts: MonthStarts = MonthStarts.CALENDAR,
    ): GoalProgress {
        val currentMonth = budgetMonthOf(today, starts)
        val saved = saved(movements)
        val worth = marketGain?.let { saved + it }
        val current = worth ?: saved
        val remaining = Money(maxOf(0L, target.minor - current.minor))
        val percent = when {
            target.minor <= 0 -> 0
            else -> minOf(100L, maxOf(0L, current.minor) * 100 / target.minor)
        }
        val first = movements.minOfOrNull { it.date }
        val pace = if (first == null) null else {
            // Budget months elapsed, counting the current one, so a first deposit today gives a pace of that deposit.
            val months = ChronoUnit.MONTHS.between(budgetMonthOf(first, starts), currentMonth) + 1
            Money(saved.minor / months.coerceAtLeast(1))
        }
        val estimate = if (remaining.isPositive && pace != null && pace.isPositive) {
            val monthsLeft = (remaining.minor + pace.minor - 1) / pace.minor
            currentMonth.plusMonths(monthsLeft)
        } else null
        val needed = if (targetDate != null && remaining.isPositive) {
            val months = (ChronoUnit.MONTHS.between(currentMonth, budgetMonthOf(targetDate, starts)) + 1).coerceAtLeast(1)
            Money((remaining.minor + months - 1) / months)
        } else null
        return GoalProgress(target, saved, percent, remaining, pace, estimate, needed, worth)
    }
}

/**
 * A goal linked to a Savings-type account takes its progress from transfers instead of manual entries: a transfer
 * into the account is a contribution and a transfer out of it is a withdrawal. Transfers are never income or
 * expense, and the goal's manual entries are not counted while it is linked, so nothing is counted twice.
 * Only transfers on or after [fromEpochMs] (the goal's creation) count.
 */
object LinkedGoalMath {
    fun transfers(entries: Iterable<LedgerEntry>, accountId: String, fromEpochMs: Long): List<LedgerEntry> = entries.filter {
        !it.deleted && it.type == TransactionType.TRANSFER && it.occurredAtEpochMs >= fromEpochMs &&
            it.accountId != it.destinationAccountId && (it.destinationAccountId == accountId || it.accountId == accountId)
    }

    fun movements(entries: Iterable<LedgerEntry>, accountId: String, fromEpochMs: Long, zone: ZoneId = CAIRO): List<GoalMovement> =
        transfers(entries, accountId, fromEpochMs).map {
            GoalMovement(
                if (it.destinationAccountId == accountId) ContributionType.CONTRIBUTION else ContributionType.WITHDRAWAL,
                it.amount,
                Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate(),
            )
        }
}

/**
 * One goal in a budget month. [saved] is the cumulative amount recorded toward the goal up to the end of the month
 * (or what it is worth today, for the month in progress): it is progress, never a monthly contribution. [contributed] and [withdrawn]
 * come only from the goal's own movement records dated inside the month.
 */
data class GoalMonth(
    val goalId: String,
    val contributed: Money,
    val withdrawn: Money,
    /** Monthly amount needed as the month began; null without a target date, or when it was already reached. */
    val needed: Money?,
    val status: GoalMonthStatus,
    val saved: Money = Money.ZERO,
    val target: Money = Money.ZERO,
    /** Number of movement records dated inside the month. */
    val movementsInMonth: Int = 0,
) {
    val net: Money get() = contributed - withdrawn

    /** Left to reach the target, never below zero. Zero without a target. */
    val remaining: Money get() = Money(maxOf(0L, target.minor - saved.minor))

    /** Progress in tenths of a percent (867 = 86.7%), not capped. Null without a positive target. */
    val progressTenths: Long? get() = com.baytna.domain.finance.Percent.tenths(saved.minor, target.minor)
}

enum class GoalMonthStatus { REACHED, ON_TRACK, BEHIND, NO_DEADLINE }

data class GoalInput(
    val id: String,
    val target: Money,
    val targetDate: LocalDate?,
    val movements: List<GoalMovement>,
    /** Today's gain of the investments in the goal's linked account; see [SavingsMath.progress]. */
    val marketGain: Money? = null,
)

data class SavingsGoalInsights(
    val goals: List<GoalMonth>,
    val totalSaved: Money,
    val totalTarget: Money,
    val reachedCount: Int,
) {
    val contributed: Money get() = Money(goals.sumOf { it.contributed.minor })
    val withdrawn: Money get() = Money(goals.sumOf { it.withdrawn.minor })
    val net: Money get() = contributed - withdrawn

    /** True when any goal has a contribution or withdrawal recorded in the month. */
    val hasMonthActivity: Boolean get() = goals.any { it.movementsInMonth > 0 }
    val behind: List<GoalMonth> get() = goals.filter { it.status == GoalMonthStatus.BEHIND }
    val onTrack: List<GoalMonth> get() = goals.filter { it.status == GoalMonthStatus.ON_TRACK }
}

/**
 * Goal figures for one budget month. Contributions are planning records or transfers, never expenses, so these
 * numbers sit beside cash flow and are never added to or taken from it.
 */
object SavingsGoalInsightsCalculator {
    fun build(
        goals: List<GoalInput>, monthStart: LocalDate, monthEndInclusive: LocalDate, today: LocalDate, starts: MonthStarts = MonthStarts.CALENDAR,
    ): SavingsGoalInsights {
        val asOf = minOf(today, monthEndInclusive)
        val rows = goals.map { g ->
            // Only today's gain is known, so a finished month shows what was put in by then.
            val gain = g.marketGain.takeIf { !today.isAfter(monthEndInclusive) }
            val inMonth = g.movements.filter { !it.date.isBefore(monthStart) && !it.date.isAfter(monthEndInclusive) }
            val before = g.movements.filter { it.date.isBefore(monthStart) }
            val atStart = SavingsMath.progress(g.target, before, monthStart, g.targetDate, gain, starts)
            val now = SavingsMath.progress(g.target, g.movements.filter { !it.date.isAfter(asOf) }, asOf, g.targetDate, gain, starts)
            val contributed = Money(inMonth.filter { it.type == ContributionType.CONTRIBUTION }.sumOf { it.amount.minor })
            val withdrawn = Money(inMonth.filter { it.type == ContributionType.WITHDRAWAL }.sumOf { it.amount.minor })
            val needed = atStart.neededPerMonth.takeIf { g.targetDate != null && !g.targetDate.isBefore(monthStart) }
            val status = when {
                now.reached -> GoalMonthStatus.REACHED
                g.targetDate == null -> GoalMonthStatus.NO_DEADLINE
                needed != null && (contributed - withdrawn) >= needed -> GoalMonthStatus.ON_TRACK
                else -> GoalMonthStatus.BEHIND
            }
            GoalMonth(g.id, contributed, withdrawn, needed, status, saved = now.current, target = g.target,
                movementsInMonth = inMonth.size) to now
        }
        return SavingsGoalInsights(
            goals = rows.map { it.first },
            totalSaved = Money(rows.sumOf { maxOf(0L, it.second.current.minor) }),
            totalTarget = Money(goals.sumOf { it.target.minor }),
            reachedCount = rows.count { it.first.status == GoalMonthStatus.REACHED },
        )
    }
}
