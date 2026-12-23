package com.baytna.domain.planning

import com.baytna.domain.finance.CardCycle
import com.baytna.domain.finance.CardStatus
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class ForecastKind { BILL, INCOME, TRANSFER_IN, TRANSFER_OUT, CARD_PAYMENT, GAMEYA, GAMEYA_PAYOUT, SAVINGS, YEARLY_COSTS, DEBT }

/** One planned movement on the forecast account. [amount] is signed: negative leaves the account. */
data class ForecastItem(
    val kind: ForecastKind,
    val date: LocalDate,
    val amount: Money,
    /** The bill, card, gam'eya or person; empty for savings and yearly costs. */
    val name: String = "",
    /** It was due before today and is still owed, so it counts today. */
    val late: Boolean = false,
    /** Includes charges that have not been billed yet. */
    val estimated: Boolean = false,
)

data class ForecastDay(val date: LocalDate, val items: List<ForecastItem>, val balance: Money)

/** Expected end-of-day balance of one account from today to the day before the next salary. */
data class BalanceForecast(
    val opening: Money,
    /** One entry per day, today first; never empty. */
    val days: List<ForecastDay>,
    /** Income that is due but not recorded yet. It may already be in the balance, so it is listed and not counted. */
    val unconfirmedIncome: List<ForecastItem>,
) {
    val items: List<ForecastItem> get() = days.flatMap { it.items }
    val end: Money get() = days.last().balance
    /** The day with the lowest balance, the earliest one on a tie. */
    val lowest: ForecastDay get() = days.minBy { it.balance.minor }
    val firstBelowZero: ForecastDay? get() = days.firstOrNull { it.balance.isNegative }

    /** The most that can be spent every day, today included, without the balance going below zero on any day. */
    val roomPerDay: Money get() = Money(days.withIndex().minOf { (i, d) -> d.balance.minor.coerceAtLeast(0) / (i + 1) })
}

/** A recurring rule as the forecast needs it. */
data class ForecastRule(
    val name: String,
    val type: TransactionType,
    val amount: Money,
    val accountId: String,
    val destinationAccountId: String?,
    val frequency: Frequency,
    val interval: Int,
    val startDate: LocalDate,
    val nextDueDate: LocalDate,
    val endDate: LocalDate? = null,
)

data class ForecastCard(
    val id: String,
    val name: String,
    val status: CardStatus,
    val dueDay: Int,
    val statementDay: Int?,
    /** The account its payments come from. */
    val payFromAccountId: String,
)

data class ForecastGameya(val name: String, val plan: GameyaPlan, val paidRounds: Set<Int>, val payoutReceived: Boolean)

/** Money we owe someone, with what is left to pay and when. */
data class ForecastDebt(val name: String, val remaining: Money, val dueDate: LocalDate)

data class ForecastInput(
    /** Active rules of the whole household. */
    val rules: List<ForecastRule>,
    val cards: List<ForecastCard>,
    val gameyas: List<ForecastGameya>,
    val debts: List<ForecastDebt>,
    /** What the monthly savings plan still has to move. */
    val savingsLeft: Money,
    val savingsAccountIds: Set<String>,
    /** Gam'eyas, debts and savings are not tied to an account; they are taken from this one. */
    val mainAccountId: String,
    /** This month's share of the yearly costs, without those whose bill is already in [rules]. */
    val yearlyLeft: Money = Money.ZERO,
)

/**
 * Balance forecast built only from what is already planned: recurring rules, card due dates, gam'eyas, debts and the
 * savings plan. Everyday spending is not guessed; [BalanceForecast.roomPerDay] says how much of it fits. It covers one
 * account at a time, because accounts are never added together.
 */
object BalanceForecasts {
    /**
     * When the next salary is expected. The budget month's start says so when the household set one; with plain calendar
     * months it is the largest monthly income rule's next date, and without one the 1st of next month.
     */
    fun nextSalary(today: LocalDate, starts: MonthStarts, incomeRules: List<ForecastRule>): LocalDate {
        val nextMonth = budgetMonthOf(today, starts).plusMonths(1)
        val nextStart = starts.startOf(nextMonth)
        if (starts.usualDay != 1 || nextMonth in starts.dates) return nextStart
        return incomeRules
            .filter { it.type == TransactionType.INCOME && it.frequency == Frequency.MONTHLY && it.interval <= 1 }
            .sortedByDescending { it.amount.minor }
            .firstNotNullOfOrNull { r ->
                Recurrence.nextAfter(r.startDate, r.frequency, r.interval, maxOf(today, r.nextDueDate.minusDays(1)))
                    .takeIf { r.endDate == null || !it.isAfter(r.endDate) }
            } ?: nextStart
    }

    fun build(accountId: String, opening: Money, today: LocalDate, nextSalary: LocalDate, input: ForecastInput): BalanceForecast {
        val lastDay = maxOf(today, nextSalary.minusDays(1))
        val due = input.rules.flatMap { r -> dates(r, lastDay).map { r to it } }
        val items = mutableListOf<ForecastItem>()
        val unconfirmed = mutableListOf<ForecastItem>()
        fun add(kind: ForecastKind, date: LocalDate, amount: Money, name: String = "", estimated: Boolean = false) {
            if (amount.minor != 0L) items += ForecastItem(kind, date, amount, name, late = date.isBefore(today), estimated = estimated)
        }

        for ((r, date) in due) when (r.type) {
            TransactionType.EXPENSE -> if (r.accountId == accountId) add(ForecastKind.BILL, date, -r.amount, r.name)
            TransactionType.INCOME -> if (r.accountId == accountId) {
                if (date.isAfter(today)) add(ForecastKind.INCOME, date, r.amount, r.name)
                else unconfirmed += ForecastItem(ForecastKind.INCOME, date, r.amount, r.name)
            }
            TransactionType.TRANSFER -> {
                if (r.accountId == accountId) add(ForecastKind.TRANSFER_OUT, date, -r.amount, r.name)
                if (r.destinationAccountId == accountId) {
                    // Both sides of an open transfer are still to come, so a late one counts today like a late bill.
                    add(ForecastKind.TRANSFER_IN, date, r.amount, r.name)
                }
            }
            TransactionType.REFUND -> Unit
        }
        for (card in input.cards) if (card.payFromAccountId == accountId) items += cardPayments(card, due, today, lastDay)
        if (accountId == input.mainAccountId) {
            for (g in input.gameyas) {
                for (round in 1..g.plan.members) {
                    val date = Gameyas.roundDate(g.plan, round)
                    if (round in g.paidRounds || date.isAfter(lastDay)) continue
                    // The same payment may also be set up as a recurring bill or transfer; count it once.
                    val planned = due.any { (r, d) ->
                        d == date && r.amount == g.plan.contribution && (r.type == TransactionType.EXPENSE || r.type == TransactionType.TRANSFER)
                    }
                    if (!planned) add(ForecastKind.GAMEYA, date, -g.plan.contribution, g.name)
                }
                val turn = Gameyas.roundDate(g.plan, g.plan.myTurn)
                if (!g.payoutReceived && !turn.isAfter(lastDay)) {
                    if (turn.isAfter(today)) add(ForecastKind.GAMEYA_PAYOUT, turn, Gameyas.payout(g.plan), g.name)
                    else unconfirmed += ForecastItem(ForecastKind.GAMEYA_PAYOUT, turn, Gameyas.payout(g.plan), g.name)
                }
            }
            for (d in input.debts) if (!d.dueDate.isAfter(lastDay)) add(ForecastKind.DEBT, d.dueDate, -d.remaining, d.name)
            // Planned transfers into savings are part of the savings plan, not on top of it. The rest has no date, so it
            // leaves today: the forecast then never shows it as money to spend.
            val planned = due.filter { (r, _) ->
                r.type == TransactionType.TRANSFER && r.destinationAccountId in input.savingsAccountIds && r.accountId !in input.savingsAccountIds
            }.sumOf { (r, _) -> r.amount.minor }
            add(ForecastKind.SAVINGS, today, Money(-(input.savingsLeft.minor - planned).coerceAtLeast(0)))
            // Transfers beyond the savings plan can cover the yearly costs' share.
            val spare = (planned - input.savingsLeft.minor).coerceAtLeast(0)
            add(ForecastKind.YEARLY_COSTS, today, Money(-(input.yearlyLeft.minor - spare).coerceAtLeast(0)))
        }

        val byDay = items.sortedBy { it.date }.groupBy { maxOf(it.date, today) }
        var balance = opening.minor
        val days = (0..ChronoUnit.DAYS.between(today, lastDay)).map { i ->
            val date = today.plusDays(i)
            val dayItems = byDay[date].orEmpty()
            balance += dayItems.sumOf { it.amount.minor }
            ForecastDay(date, dayItems, Money(balance))
        }
        return BalanceForecast(opening, days, unconfirmed.sortedBy { it.date })
    }

    /**
     * What each due date up to [lastDay] asks for: the billed statement, or, when it has not closed yet, what is owed now
     * plus the bills that will be charged to the card before it closes. Planned transfers into the card pay part of it.
     */
    private fun cardPayments(card: ForecastCard, due: List<Pair<ForecastRule, LocalDate>>, today: LocalDate, lastDay: LocalDate): List<ForecastItem> {
        val s = card.status
        val charges = due.filter { (r, _) -> r.type == TransactionType.EXPENSE && r.accountId == card.id }
            .map { (r, d) -> maxOf(d, today) to r.amount.minor }
        val transfers = due.filter { (r, _) -> r.type == TransactionType.TRANSFER && r.destinationAccountId == card.id }
            .map { (r, d) -> maxOf(d, today) to r.amount.minor }
        val out = mutableListOf<ForecastItem>()
        var asked = 0L
        var usedTransfers = 0L
        /** Asks for everything billed up to [total], minus what earlier dates asked for and what transfers bring by [date]. */
        fun ask(date: LocalDate, total: Long, late: Boolean, estimated: Boolean) {
            val amount = (total - asked).coerceAtLeast(0)
            asked += amount
            val byTransfer = minOf(amount, (transfers.filter { !it.first.isAfter(date) }.sumOf { it.second } - usedTransfers).coerceAtLeast(0))
            usedTransfers += byTransfer
            if (amount > byTransfer) {
                out += ForecastItem(ForecastKind.CARD_PAYMENT, date, Money(byTransfer - amount), card.name, late, estimated)
            }
        }
        ask(today, s.overdue.minor, late = true, estimated = false)
        var date = s.nextDue
        while (!date.isAfter(lastDay)) {
            if (date == s.nextDue && s.statementIssued) {
                ask(date, s.statementDue.minor, late = false, estimated = false)
            } else {
                val closes = card.statementDay?.let { CardCycle.statementFor(date, it) } ?: date
                val added = charges.filter { !it.first.isAfter(closes) }.sumOf { it.second }
                ask(date, s.owed.minor + added, late = false, estimated = card.statementDay != null || added > 0)
            }
            date = CardCycle.dueOnOrAfter(date.plusDays(1), card.dueDay)
        }
        return out
    }

    /** Open occurrences of [rule] up to [lastDay], late ones included. */
    private fun dates(rule: ForecastRule, lastDay: LocalDate): List<LocalDate> =
        Recurrence.dueUntil(rule.startDate, rule.frequency, rule.interval, rule.nextDueDate, lastDay, limit = 62)
            .filter { rule.endDate == null || !it.isAfter(rule.endDate) }
}
