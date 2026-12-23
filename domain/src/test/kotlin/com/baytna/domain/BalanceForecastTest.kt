package com.baytna.domain

import com.baytna.domain.finance.CardStatus
import com.baytna.domain.model.TransactionType
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.INCOME
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.Money
import com.baytna.domain.planning.BalanceForecast
import com.baytna.domain.planning.BalanceForecasts
import com.baytna.domain.planning.ForecastCard
import com.baytna.domain.planning.ForecastDebt
import com.baytna.domain.planning.ForecastGameya
import com.baytna.domain.planning.ForecastInput
import com.baytna.domain.planning.ForecastKind
import com.baytna.domain.planning.ForecastRule
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.GameyaPlan
import com.baytna.domain.time.MonthStarts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BalanceForecastTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val today = d("2026-12-10")
    private val salary = d("2026-12-25")

    private fun rule(type: TransactionType, minor: Long, next: String, account: String = "bank", to: String? = null,
        name: String = "rule", end: String? = null, frequency: Frequency = Frequency.MONTHLY) =
        ForecastRule(name, type, Money(minor), account, to, frequency, 1, d(next), d(next), end?.let(::d))

    private fun input(rules: List<ForecastRule> = emptyList(), cards: List<ForecastCard> = emptyList(),
        gameyas: List<ForecastGameya> = emptyList(), debts: List<ForecastDebt> = emptyList(), savingsLeft: Long = 0) =
        ForecastInput(rules, cards, gameyas, debts, Money(savingsLeft), setOf("savings"), mainAccountId = "bank")

    private fun build(input: ForecastInput, opening: Long = 1_000_00, account: String = "bank", until: LocalDate = salary) =
        BalanceForecasts.build(account, Money(opening), today, until, input)

    private fun BalanceForecast.on(date: String) = days.first { it.date == d(date) }.balance.minor

    private fun card(owed: Long, statementDue: Long, nextDue: String, issued: Boolean, overdue: Long = 0, statementDay: Int? = 11,
        from: String = "bank") = ForecastCard(
        "card", "Card",
        CardStatus(Money(owed), d(nextDue), 0, null, issued, Money(statementDue), Money(owed - statementDue), Money.ZERO, Money(overdue)),
        dueDay = d(nextDue).dayOfMonth, statementDay = statementDay, payFromAccountId = from,
    )

    @Test fun coversTodayToTheDayBeforeSalary() {
        val f = build(input())
        assertEquals(today, f.days.first().date)
        assertEquals(d("2026-12-24"), f.days.last().date)
        assertEquals(15, f.days.size)
        assertEquals(1_000_00, f.end.minor)
        assertEquals(1, build(input(), until = today).days.size)
    }

    @Test fun billsLeaveOnTheirDayAndLateOnesToday() {
        val f = build(input(listOf(rule(EXPENSE, 200_00, "2026-12-15"), rule(EXPENSE, 50_00, "2026-12-05"), rule(EXPENSE, 999_00, "2026-12-25"),
            rule(EXPENSE, 999_00, "2026-12-15", account = "cash"))))
        assertEquals(950_00, f.on("2026-12-10"))
        assertTrue(f.days.first().items.single().late)
        assertEquals(950_00, f.on("2026-12-14"))
        assertEquals(750_00, f.on("2026-12-15"))
        assertEquals(750_00, f.end.minor)
    }

    @Test fun weeklyRulesRepeatAndInstallmentsStop() {
        val f = build(input(listOf(rule(EXPENSE, 10_00, "2026-12-11", frequency = Frequency.WEEKLY),
            rule(EXPENSE, 100_00, "2026-12-12", end = "2026-12-12", frequency = Frequency.WEEKLY))))
        assertEquals(1_000_00L - 2 * 10_00 - 100_00, f.end.minor)
    }

    @Test fun incomeAlreadyDueIsListedButNotCounted() {
        val f = build(input(listOf(rule(INCOME, 300_00, "2026-12-10"), rule(INCOME, 70_00, "2026-12-20"))))
        assertEquals(1_070_00, f.end.minor)
        assertEquals(300_00, f.unconfirmedIncome.single().amount.minor)
    }

    @Test fun transfersMoveBetweenAccounts() {
        val i = input(listOf(rule(TRANSFER, 100_00, "2026-12-12", to = "cash")))
        assertEquals(900_00, build(i).end.minor)
        assertEquals(150_00, build(i, opening = 50_00, account = "cash").end.minor)
    }

    @Test fun billedCardIsPaidOnItsDueDate() {
        val f = build(input(cards = listOf(card(owed = 500_00, statementDue = 400_00, nextDue = "2026-12-20", issued = true))))
        val item = f.items.single()
        assertEquals(d("2026-12-20"), item.date)
        assertEquals(-400_00, item.amount.minor)
        assertFalse(item.estimated)
    }

    @Test fun overdueCardAmountLeavesTodayAndIsNotAskedTwice() {
        val f = build(input(cards = listOf(card(owed = 500_00, statementDue = 400_00, nextDue = "2026-12-20", issued = true, overdue = 150_00))))
        assertEquals(listOf(-150_00L, -250_00L), f.items.map { it.amount.minor })
        assertTrue(f.items.first().late)
    }

    @Test fun openStatementAddsBillsChargedBeforeItCloses() {
        val rules = listOf(rule(EXPENSE, 30_00, "2026-12-11", account = "card"), rule(EXPENSE, 70_00, "2026-12-12", account = "card"))
        val f = build(input(rules, listOf(card(owed = 500_00, statementDue = 0, nextDue = "2026-12-24", issued = false))))
        assertEquals(-530_00, f.items.single().amount.minor)
        assertTrue(f.items.single().estimated)
    }

    @Test fun aSecondDueDateAsksOnlyForWhatIsNew() {
        val f = build(input(cards = listOf(card(owed = 500_00, statementDue = 400_00, nextDue = "2026-12-20", issued = true))), until = d("2027-01-25"))
        assertEquals(listOf(-400_00L, -100_00L), f.items.map { it.amount.minor })
    }

    @Test fun plannedTransferIntoTheCardIsThePayment() {
        val c = card(owed = 400_00, statementDue = 400_00, nextDue = "2026-12-20", issued = true)
        val f = build(input(listOf(rule(TRANSFER, 300_00, "2026-12-18", to = "card")), listOf(c)))
        assertEquals(600_00, f.end.minor)
        assertEquals(setOf(ForecastKind.TRANSFER_OUT, ForecastKind.CARD_PAYMENT), f.items.map { it.kind }.toSet())
        assertTrue(build(input(cards = listOf(c)), account = "cash").items.isEmpty())
    }

    private val gameya = ForecastGameya("Family", GameyaPlan(d("2026-11-15"), Frequency.MONTHLY, 10, Money(100_00), myTurn = 2), setOf(1), false)

    @Test fun gameyaPaysItsRoundAndBringsThePayout() {
        val f = build(input(gameyas = listOf(gameya)))
        assertEquals(1_900_00, f.end.minor)
        assertTrue(build(input(gameyas = listOf(gameya)), account = "cash").items.isEmpty())
    }

    @Test fun gameyaSetUpAsABillTooCountsOnce() {
        val f = build(input(listOf(rule(EXPENSE, 100_00, "2026-12-15")), gameyas = listOf(gameya.copy(payoutReceived = true))))
        assertEquals(900_00, f.end.minor)
    }

    @Test fun savingsLeaveTodayMinusPlannedTransfers() {
        val f = build(input(listOf(rule(TRANSFER, 200_00, "2026-12-20", to = "savings")), savingsLeft = 500_00))
        assertEquals(700_00, f.on("2026-12-10"))
        assertEquals(500_00, f.end.minor)
        assertEquals(800_00, build(input(listOf(rule(TRANSFER, 200_00, "2026-12-20", to = "savings")), savingsLeft = 100_00)).end.minor)
    }

    @Test fun debtsLeaveWhenDue() {
        val f = build(input(debts = listOf(ForecastDebt("Ali", Money(80_00), d("2026-12-13")), ForecastDebt("Later", Money(80_00), d("2027-01-13")))))
        assertEquals(920_00, f.end.minor)
    }

    @Test fun roomPerDayIsHeldByTheTightestDay() {
        // 1,900 over all 15 days is tighter than 900 over the first 4.
        val f = build(input(listOf(rule(EXPENSE, 100_00, "2026-12-13"), rule(INCOME, 1_000_00, "2026-12-14"))))
        assertEquals(1_900_00L / 15, f.roomPerDay.minor)
        val tight = build(input(listOf(rule(EXPENSE, 960_00, "2026-12-13"), rule(INCOME, 1_000_00, "2026-12-14"))))
        assertEquals(10_00, tight.roomPerDay.minor)
        assertEquals(d("2026-12-13"), tight.lowest.date)
        assertNull(tight.firstBelowZero)
        val short = build(input(listOf(rule(EXPENSE, 1_200_00, "2026-12-13"))))
        assertEquals(0, short.roomPerDay.minor)
        assertEquals(d("2026-12-13"), short.firstBelowZero?.date)
    }

    @Test fun nextSalaryFollowsTheBudgetMonthThenTheIncomeRule() {
        val rules = listOf(rule(INCOME, 100_00, "2026-12-12"), rule(INCOME, 900_00, "2026-12-28"))
        assertEquals(d("2026-12-25"), BalanceForecasts.nextSalary(today, MonthStarts(25), rules))
        assertEquals(d("2026-12-27"), BalanceForecasts.nextSalary(today, MonthStarts(1, mapOf(YearMonth.of(2027, 1) to d("2026-12-27"))), rules))
        assertEquals(d("2026-12-28"), BalanceForecasts.nextSalary(today, MonthStarts(), rules))
        assertEquals(d("2027-01-28"), BalanceForecasts.nextSalary(d("2026-12-28"), MonthStarts(), rules))
        assertEquals(d("2027-01-01"), BalanceForecasts.nextSalary(today, MonthStarts(), emptyList()))
    }

    @Test fun yearlyCostsShareIsNotRoomToSpend() {
        val share = input(savingsLeft = 200_00).copy(yearlyLeft = Money(150_00))
        val f = build(share)
        assertEquals(650_00L, f.end.minor)
        assertEquals(listOf(ForecastKind.SAVINGS, ForecastKind.YEARLY_COSTS), f.days.first().items.map { it.kind })
        // A planned transfer of 300 covers the savings plan and 100 of the yearly costs.
        val transfer = rule(TransactionType.TRANSFER, 300_00, "2026-12-15", to = "savings")
        val covered = build(share.copy(rules = listOf(transfer)))
        assertEquals(listOf(-50_00L), covered.days.first().items.map { it.amount.minor })
        assertEquals(650_00L, covered.end.minor)
        assertTrue(build(share, account = "cash").days.all { it.items.isEmpty() })
    }
}
