package com.baytna.domain.planning

import com.baytna.domain.money.Money
import java.time.LocalDate

/** LENT: someone outside the household owes us. BORROWED: we owe them. */
enum class DebtDirection { LENT, BORROWED }

data class DebtStatus(
    val paid: Money,
    val remaining: Money,
    val settled: Boolean,
    val overdue: Boolean,
    /** Days until the due date (negative when late); null when there is no due date or it is settled. */
    val daysToDue: Long?,
)

data class DebtTotals(val owedToUs: Money, val weOwe: Money)

/**
 * Money lent to or borrowed from people outside the household. Like savings goals these are planning records:
 * they never change account balances, so lending is not counted as spending.
 */
object Debts {
    fun status(amount: Money, repayments: List<Money>, dueDate: LocalDate?, today: LocalDate): DebtStatus {
        val paid = repayments.sumOf { it.minor }
        val remaining = (amount.minor - paid).coerceAtLeast(0)
        val settled = remaining == 0L
        val days = if (settled || dueDate == null) null else java.time.temporal.ChronoUnit.DAYS.between(today, dueDate)
        return DebtStatus(Money(paid), Money(remaining), settled, overdue = days != null && days < 0, daysToDue = days)
    }

    fun totals(items: List<Pair<DebtDirection, Money>>): DebtTotals = DebtTotals(
        owedToUs = Money(items.filter { it.first == DebtDirection.LENT }.sumOf { it.second.minor }),
        weOwe = Money(items.filter { it.first == DebtDirection.BORROWED }.sumOf { it.second.minor }),
    )

    /** A reminder is due on the due date and in the [leadDays] before it, and every day after while unsettled. */
    fun needsReminder(status: DebtStatus, leadDays: Long = 2): Boolean =
        !status.settled && status.daysToDue != null && status.daysToDue <= leadDays
}

data class GameyaStatus(
    /** Latest round whose date has come (1-based); 0 before the first round. */
    val currentRound: Int,
    val totalRounds: Int,
    /** Rounds that have come but are not marked paid. */
    val unpaidDue: List<Int>,
    /** Next round still to come, and its date; null after the last round. */
    val nextRound: Int?,
    val nextRoundDate: LocalDate?,
    val myTurnDate: LocalDate,
    val payout: Money,
    val paidSoFar: Money,
    val leftToPay: Money,
    val payoutReceived: Boolean,
    val finished: Boolean,
)

/**
 * A gam'eya (جمعية, rotating savings circle): [members] people each pay [contribution] every round and one of them
 * takes the whole pot, round by round. Our turn is [myTurn]. Like goals and debts it never changes account balances.
 */
data class GameyaPlan(
    val start: LocalDate,
    val frequency: Frequency,
    val members: Int,
    val contribution: Money,
    val myTurn: Int,
)

object Gameyas {
    const val MAX_MEMBERS = 60

    fun isValid(plan: GameyaPlan): Boolean =
        plan.members in 2..MAX_MEMBERS && plan.myTurn in 1..plan.members && plan.contribution.isPositive

    fun roundDate(plan: GameyaPlan, round: Int): LocalDate =
        Recurrence.occurrence(plan.start, plan.frequency, 1, (round - 1).toLong().coerceAtLeast(0))

    fun payout(plan: GameyaPlan): Money = Money(plan.contribution.minor * plan.members)

    fun status(plan: GameyaPlan, paidRounds: Set<Int>, payoutReceived: Boolean, today: LocalDate): GameyaStatus {
        val current = (1..plan.members).lastOrNull { !roundDate(plan, it).isAfter(today) } ?: 0
        val next = (1..plan.members).firstOrNull { roundDate(plan, it).isAfter(today) }
        val paid = paidRounds.count { it in 1..plan.members }
        return GameyaStatus(
            currentRound = current,
            totalRounds = plan.members,
            unpaidDue = (1..current).filter { it !in paidRounds },
            nextRound = next,
            nextRoundDate = next?.let { roundDate(plan, it) },
            myTurnDate = roundDate(plan, plan.myTurn),
            payout = payout(plan),
            paidSoFar = Money(plan.contribution.minor * paid),
            leftToPay = Money(plan.contribution.minor * (plan.members - paid)),
            payoutReceived = payoutReceived,
            finished = paid >= plan.members && payoutReceived,
        )
    }

    /** Paid rounds kept as one text field, "1,2,5". */
    fun encodeRounds(rounds: Set<Int>): String = rounds.filter { it > 0 }.sorted().joinToString(",")

    fun decodeRounds(text: String?): Set<Int> = text.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
}
