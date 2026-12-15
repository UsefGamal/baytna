package com.baytna.domain.finance

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Recurrence
import com.baytna.domain.planning.Frequency
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Where a credit card stands in its monthly cycle. All amounts are in the card's currency and never negative. */
data class CardStatus(
    /** Everything owed on the card right now. */
    val owed: Money,
    /** The next payment due date, today or later. */
    val nextDue: LocalDate,
    /** Days from today until [nextDue]; 0 means due today. */
    val daysLeft: Int,
    /** The statement that [nextDue] pays; null when the card has no statement day. */
    val statementDate: LocalDate?,
    /** False between a due date and the next statement closing: nothing is billed yet. */
    val statementIssued: Boolean,
    /** Still to pay for that statement. The whole [owed] when the card has no statement day. */
    val statementDue: Money,
    /** Owed but not on that statement: spending after it closed, billed next time. */
    val newCharges: Money,
    /** The bank's minimum for [statementDue]: a percent with a floor, never more than [statementDue]. */
    val minimum: Money,
    /** What is still unpaid from the previous statement after its due date passed; zero when none or unknown. */
    val overdue: Money,
) {
    val isOverdue: Boolean get() = overdue.isPositive
}

/**
 * Credit card cycle maths. A card closes a statement on [statementDay] each month and wants it paid by [dueDay];
 * both are 1-28 so every month has them. Charges after a statement closes go on the next one.
 */
object CardCycle {
    const val DEFAULT_MIN_PERCENT = 5

    /** The first [dueDay] that is [today] or later. */
    fun dueOnOrAfter(today: LocalDate, dueDay: Int): LocalDate {
        val thisMonth = today.withDayOfMonth(dueDay.coerceIn(1, today.lengthOfMonth()))
        if (!thisMonth.isBefore(today)) return thisMonth
        val next = today.plusMonths(1)
        return next.withDayOfMonth(dueDay.coerceIn(1, next.lengthOfMonth()))
    }

    /** The latest [statementDay] strictly before [due]: the statement that [due] pays. */
    fun statementFor(due: LocalDate, statementDay: Int): LocalDate {
        val same = due.withDayOfMonth(statementDay.coerceIn(1, due.lengthOfMonth()))
        if (same.isBefore(due)) return same
        val prev = due.minusMonths(1)
        return prev.withDayOfMonth(statementDay.coerceIn(1, prev.lengthOfMonth()))
    }

    fun status(
        cardId: String,
        opening: Money,
        entries: List<LedgerEntry>,
        today: LocalDate,
        zone: ZoneId,
        dueDay: Int,
        statementDay: Int? = null,
        minPercent: Int? = null,
        minFloor: Money? = null,
        /** The day the card was added to Baytna; an earlier statement is never called overdue. */
        trackedSince: LocalDate? = null,
    ): CardStatus {
        val live = entries.filter { !it.deleted && (it.accountId == cardId || it.destinationAccountId == cardId) }
        fun dateOf(e: LedgerEntry) = Instant.ofEpochMilli(e.occurredAtEpochMs).atZone(zone).toLocalDate()
        fun owedAtEndOf(day: LocalDate): Money {
            val bal = BalanceCalculator.balance(cardId, opening, live.filter { !dateOf(it).isAfter(day) })
            return if (bal.isNegative) -bal else Money.ZERO
        }
        /** Money that went into the card (payments, refunds) after [from] up to and including [to]. */
        fun paidIn(from: LocalDate, to: LocalDate): Money {
            var minor = 0L
            for (e in live) {
                val d = dateOf(e)
                if (!d.isAfter(from) || d.isAfter(to)) continue
                minor += when (e.type) {
                    TransactionType.INCOME, TransactionType.REFUND -> if (e.accountId == cardId) e.amount.minor else 0
                    TransactionType.TRANSFER -> if (e.destinationAccountId == cardId) (e.destinationAmount ?: e.amount).minor else 0
                    TransactionType.EXPENSE -> 0
                }
            }
            return Money(minor)
        }

        val balance = BalanceCalculator.balance(cardId, opening, live)
        val owed = if (balance.isNegative) -balance else Money.ZERO
        val nextDue = dueOnOrAfter(today, dueDay)
        val daysLeft = ChronoUnit.DAYS.between(today, nextDue).toInt()

        val statementDate = statementDay?.let { statementFor(nextDue, it) }
        val issued = statementDate != null && !statementDate.isAfter(today)
        val statementDue = when {
            statementDate == null -> owed
            !issued -> Money.ZERO
            else -> minOf(owed, nonNegative(owedAtEndOf(statementDate) - paidIn(statementDate, today)))
        }

        val pct = (minPercent ?: DEFAULT_MIN_PERCENT).coerceIn(0, 100)
        val minimum = if (!statementDue.isPositive) Money.ZERO else {
            val byPercent = Money((statementDue.minor * pct + 99) / 100)
            minOf(statementDue, maxOf(byPercent, minFloor ?: Money.ZERO))
        }

        // The previous cycle: its due date has passed, so anything still unpaid from its statement is late.
        val overdue = if (statementDay == null) Money.ZERO else {
            val prevMonth = nextDue.minusMonths(1)
            val prevDue = prevMonth.withDayOfMonth(dueDay.coerceIn(1, prevMonth.lengthOfMonth()))
            val prevStatement = statementFor(prevDue, statementDay)
            if (!prevDue.isBefore(today) || (trackedSince != null && prevStatement.isBefore(trackedSince))) Money.ZERO
            else minOf(owed, nonNegative(owedAtEndOf(prevStatement) - paidIn(prevStatement, today)))
        }

        return CardStatus(
            owed = owed, nextDue = nextDue, daysLeft = daysLeft, statementDate = statementDate, statementIssued = issued,
            statementDue = statementDue, newCharges = nonNegative(owed - statementDue), minimum = minimum, overdue = overdue,
        )
    }

    /** What an installment plan still has to charge from [nextDue] up to [endDate]; zero once it is done. */
    fun installmentsLeft(start: LocalDate, frequency: Frequency, interval: Int, nextDue: LocalDate, endDate: LocalDate, amount: Money): Money {
        if (nextDue.isAfter(endDate)) return Money.ZERO
        val total = Recurrence.occurrenceNumber(start, frequency, interval, endDate)
        val done = Recurrence.occurrenceNumber(start, frequency, interval, nextDue) - 1
        return Money(amount.minor * (total - done).coerceAtLeast(0))
    }

    private fun nonNegative(m: Money) = if (m.isNegative) Money.ZERO else m
}
