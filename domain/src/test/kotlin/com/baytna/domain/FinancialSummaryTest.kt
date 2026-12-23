package com.baytna.domain

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.finance.AdvancedInsightsCalculator
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.CashFlowSummary
import com.baytna.domain.finance.FinancialSummary
import com.baytna.domain.finance.Percent
import com.baytna.domain.finance.SavingsMovement
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.INCOME
import com.baytna.domain.model.TransactionType.REFUND
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.GoalInput
import com.baytna.domain.planning.GoalMovement
import com.baytna.domain.planning.SavingsGoalInsightsCalculator
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** The Insights KPI contract: income, expenses, savings movements, remaining and ratios. */
class FinancialSummaryTest {
    private val savings = setOf("savings")

    @Test fun reconcilesTheReviewedExample() {
        val s = FinancialSummary(
            CashFlowSummary(Money(51_000_00), Money(21_513_00), Money.ZERO),
            SavingsMovement(Money(25_000_00), Money.ZERO),
        )
        assertEquals(Money(29_487_00), s.netCashFlow)
        assertEquals(Money(25_000_00), s.netSavingsMovement)
        assertEquals(Money(4_487_00), s.remainingAfterSavings)
        assertEquals(422L, s.expenseRatioTenths) // 42.2%
        assertEquals(490L, s.savingsTransferRateTenths) // 49.0%
        assertEquals(88L, s.remainingRatioTenths) // 8.8%
    }

    @Test fun remainingUsesNetSavingsMovement() {
        val s = FinancialSummary(
            CashFlowSummary(Money(51_000_00), Money(21_000_00), Money.ZERO),
            SavingsMovement(Money(25_000_00), Money(5_000_00)),
        )
        assertEquals(Money(20_000_00), s.netSavingsMovement)
        // income - expenses - moved in + taken out
        assertEquals(Money(51_000_00 - 21_000_00 - 25_000_00 + 5_000_00), s.remainingAfterSavings)
    }

    @Test fun zeroIncomeSuppressesRatios() {
        val s = FinancialSummary(CashFlowSummary(Money.ZERO, Money(1_000_00), Money.ZERO), SavingsMovement.NONE)
        assertEquals(Money(-1_000_00), s.netCashFlow)
        assertNull(s.expenseRatioTenths)
        assertNull(s.savingsTransferRateTenths)
        assertNull(s.remainingRatioTenths)
    }

    @Test fun ratiosAreNotCapped() {
        val s = FinancialSummary(
            CashFlowSummary(Money(1_000_00), Money(1_500_00), Money.ZERO),
            SavingsMovement(Money.ZERO, Money(800_00)),
        )
        assertEquals(1500L, s.expenseRatioTenths)
        assertEquals(-800L, s.savingsTransferRateTenths)
        assertEquals(Money(300_00), s.remainingAfterSavings)
        assertEquals(300L, s.remainingRatioTenths)
    }

    @Test fun tenthsRoundHalfUpAndNeedPositiveTotal() {
        assertEquals(867L, Percent.tenths(130_000_00, 150_000_00))
        assertNull(Percent.tenths(1, 0))
        assertNull(Percent.tenths(1, -5))
    }

    @Test fun savingsMovementsKeepDirectionAndIgnoreOtherTransfers() {
        val ledger = listOf(
            entry(TRANSFER, 25_000_00, account = "bank", destination = "savings"),
            entry(TRANSFER, 5_000_00, account = "savings", destination = "cash"),
            entry(TRANSFER, 700_00, account = "bank", destination = "cash"), // ordinary transfer
            entry(TRANSFER, 900_00, account = "savings", destination = "savings2"), // savings to savings
            entry(TRANSFER, 1_000_00, account = "bank", destination = "savings", deleted = true),
        )
        val m = CashFlowCalculator.savingsMovements(ledger, setOf("savings", "savings2"))
        assertEquals(Money(25_000_00), m.movedIn)
        assertEquals(Money(5_000_00), m.takenOut)
        assertEquals(Money(20_000_00), m.net)
        // Transfers are never income or expenses.
        val flow = CashFlowCalculator.summarize(ledger)
        assertEquals(Money.ZERO, flow.income)
        assertEquals(Money.ZERO, flow.expenses)
    }

    @Test fun advancedInsightsCarriesTheSummaryAndTopExpenseShare() {
        val dec = YearMonth.of(2026, 12)
        val at = Period.month(dec).startEpochMs + 1
        val big = entry(EXPENSE, 6_000_00, account = "bank", at = at)
        val ledger = listOf(
            entry(INCOME, 20_000_00, account = "bank", category = "salary", at = at),
            big,
            entry(REFUND, 1_000_00, account = "bank", original = big.id, at = at),
            entry(EXPENSE, 2_000_00, account = "bank", at = at),
            entry(EXPENSE, 1_000_00, account = "bank", at = at),
            entry(EXPENSE, 500_00, account = "bank", at = at),
            entry(EXPENSE, 300_00, account = "bank", at = at),
            entry(EXPENSE, 200_00, account = "bank", at = at),
            entry(TRANSFER, 4_000_00, account = "bank", destination = "savings", at = at),
            entry(TRANSFER, 1_000_00, account = "savings", destination = "bank", at = at),
        )
        val a = AdvancedInsightsCalculator.build(ledger, dec, MonthStarts.CALENDAR, at, listOf("yusuf"), savingsAccountIds = savings)
        assertEquals(Money(20_000_00), a.summary.income)
        assertEquals(Money(9_000_00), a.summary.expenses) // 10,000 gross - 1,000 refund
        assertEquals(Money(4_000_00), a.summary.savings.movedIn)
        assertEquals(Money(1_000_00), a.summary.savings.takenOut)
        assertEquals(Money(11_000_00 - 3_000_00), a.summary.remainingAfterSavings)
        assertTrue(a.savingsTracked)
        // Top five net: 5,000 + 2,000 + 1,000 + 500 + 300 = 8,800 of 9,000.
        assertEquals(Money(8_800_00), a.topExpensesTotal)
        assertEquals(98, a.topExpensesPercent)

        val none = AdvancedInsightsCalculator.build(ledger, dec, MonthStarts.CALENDAR, at, listOf("yusuf"))
        assertFalse(none.savingsTracked)
        assertTrue(none.summary.savings.isEmpty)
    }

    @Test fun goalBalanceIsProgressNotAMonthlyContribution() {
        val goal = GoalInput(
            "emergency", Money(150_000_00), null,
            listOf(
                GoalMovement(ContributionType.CONTRIBUTION, Money(130_000_00), LocalDate.of(2026, 10, 5)),
            ),
        )
        val dec = SavingsGoalInsightsCalculator.build(listOf(goal), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
            LocalDate.of(2026, 12, 18))
        val g = dec.goals.single()
        assertEquals(Money(130_000_00), g.saved)
        assertEquals(Money(20_000_00), g.remaining)
        assertEquals(867L, g.progressTenths)
        assertEquals(Money.ZERO, g.contributed)
        assertEquals(0, g.movementsInMonth)
        assertFalse(dec.hasMonthActivity)

        val withDec = goal.copy(movements = goal.movements + listOf(
            GoalMovement(ContributionType.CONTRIBUTION, Money(3_000_00), LocalDate.of(2026, 12, 2)),
            GoalMovement(ContributionType.WITHDRAWAL, Money(1_000_00), LocalDate.of(2026, 12, 9)),
        ))
        val d2 = SavingsGoalInsightsCalculator.build(listOf(withDec), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
            LocalDate.of(2026, 12, 18)).goals.single()
        assertEquals(Money(3_000_00), d2.contributed)
        assertEquals(Money(1_000_00), d2.withdrawn)
        assertEquals(Money(132_000_00), d2.saved)
        assertEquals(2, d2.movementsInMonth)

        val noTarget = SavingsGoalInsightsCalculator.build(listOf(goal.copy(target = Money.ZERO)), LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 18)).goals.single()
        assertNull(noTarget.progressTenths)
        assertEquals(Money.ZERO, noTarget.remaining)
    }
}
