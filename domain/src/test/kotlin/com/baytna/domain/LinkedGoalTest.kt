package com.baytna.domain

import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType.CONTRIBUTION
import com.baytna.domain.planning.ContributionType.WITHDRAWAL
import com.baytna.domain.planning.GoalInput
import com.baytna.domain.planning.GoalMonthStatus
import com.baytna.domain.planning.GoalMovement
import com.baytna.domain.planning.LinkedGoalMath
import com.baytna.domain.planning.SavingsGoalInsightsCalculator
import com.baytna.domain.planning.SavingsMath
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class LinkedGoalTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun at(s: String) = d(s).atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli()
    private var n = 0
    private fun transfer(from: String, to: String, amount: Long, date: String, deleted: Boolean = false) =
        LedgerEntry("t${n++}", TransactionType.TRANSFER, Money(amount), from, to, null, "u1", occurredAtEpochMs = at(date), deleted = deleted)
    private fun expense(account: String, amount: Long, date: String) =
        LedgerEntry("e${n++}", TransactionType.EXPENSE, Money(amount), account, null, "food", "u1", occurredAtEpochMs = at(date))

    @Test fun transfersIntoTheLinkedAccountAreContributionsAndOutAreWithdrawals() {
        val ledger = listOf(
            transfer("bank", "sav", 5_000_00, "2026-10-01"), // before the goal: not counted
            transfer("bank", "sav", 2_000_00, "2026-11-02"),
            transfer("sav", "bank", 500_00, "2026-11-10"),
            transfer("bank", "other", 9_000_00, "2026-11-11"), // other account
            transfer("bank", "sav", 1_000_00, "2026-11-12", deleted = true),
            expense("sav", 300_00, "2026-11-13"), // not a transfer
        )
        val m = LinkedGoalMath.movements(ledger, "sav", at("2026-11-01"))
        assertEquals(listOf(CONTRIBUTION, WITHDRAWAL), m.map { it.type })
        assertEquals(Money(1_500_00), SavingsMath.saved(m))
    }

    @Test fun contributionsAreNeverExpensesOrIncome() {
        val ledger = listOf(transfer("bank", "sav", 2_000_00, "2026-11-02"), expense("bank", 100_00, "2026-11-03"))
        val s = CashFlowCalculator.summarize(ledger)
        assertEquals(Money(100_00), s.expenses)
        assertEquals(Money.ZERO, s.income)
    }

    @Test fun monthInsightsSplitOnTrackBehindAndReached() {
        val start = d("2026-11-25"); val end = d("2026-12-24"); val today = d("2026-12-01")
        val onTrack = GoalInput("a", Money(12_000_00), d("2027-10-30"),
            listOf(GoalMovement(CONTRIBUTION, Money(1_000_00), d("2026-11-26"))))
        val behind = GoalInput("b", Money(12_000_00), d("2027-10-30"),
            listOf(GoalMovement(CONTRIBUTION, Money(200_00), d("2026-11-26"))))
        val reached = GoalInput("c", Money(1_000_00), null,
            listOf(GoalMovement(CONTRIBUTION, Money(1_000_00), d("2026-10-01"))))
        val open = GoalInput("d", Money(1_000_00), null,
            listOf(GoalMovement(CONTRIBUTION, Money(300_00), d("2026-11-30")), GoalMovement(WITHDRAWAL, Money(100_00), d("2026-12-01"))))
        val r = SavingsGoalInsightsCalculator.build(listOf(onTrack, behind, reached, open), start, end, today)
        assertEquals(listOf(GoalMonthStatus.ON_TRACK, GoalMonthStatus.BEHIND, GoalMonthStatus.REACHED, GoalMonthStatus.NO_DEADLINE),
            r.goals.map { it.status })
        // 12,000 over Nov..Oct = 12 months -> 1,000 a month
        assertEquals(Money(1_000_00), r.goals[0].needed)
        assertNull(r.goals[3].needed)
        assertEquals(Money(1_500_00), r.contributed)
        assertEquals(Money(100_00), r.withdrawn)
        assertEquals(Money(1_000_00 + 200_00 + 1_000_00 + 200_00), r.totalSaved)
        assertEquals(1, r.reachedCount)
    }

    @Test fun goalAsksForTheSameAmountOnGoalsAndInsights() {
        val starts = MonthStarts(25)
        val period = Period.month(YearMonth.of(2026, 12), starts)
        val g = GoalInput("a", Money(5_000_00), d("2027-04-20"), emptyList())
        // December to April is five budget months, whichever day of December it is.
        for (today in listOf(d("2026-11-26"), d("2026-12-05"))) {
            assertEquals(Money(1_000_00), SavingsMath.progress(g.target, g.movements, today, g.targetDate, starts = starts).neededPerMonth)
            val r = SavingsGoalInsightsCalculator.build(listOf(g), period.startDate, period.endDateInclusive, today, starts)
            assertEquals(Money(1_000_00), r.goals.single().needed)
        }
    }

    @Test fun marketGainCountsOnlyInTheMonthInProgress() {
        val g = GoalInput("a", Money(5_000_00), null, listOf(GoalMovement(CONTRIBUTION, Money(1_000_00), d("2026-11-10"))), Money(200_00))
        fun saved(today: String) = SavingsGoalInsightsCalculator.build(listOf(g), d("2026-11-01"), d("2026-11-30"), d(today)).goals.single().saved
        assertEquals(Money(1_200_00), saved("2026-11-30"))
        assertEquals(Money(1_000_00), saved("2026-12-01"))
    }

    @Test fun aPassedDeadlineIsBehindUntilReached() {
        val g = GoalInput("a", Money(1_000_00), d("2026-10-01"), listOf(GoalMovement(CONTRIBUTION, Money(100_00), d("2026-09-01"))))
        val r = SavingsGoalInsightsCalculator.build(listOf(g), d("2026-11-01"), d("2026-11-30"), d("2026-11-15"))
        assertEquals(GoalMonthStatus.BEHIND, r.goals.single().status)
    }
}
