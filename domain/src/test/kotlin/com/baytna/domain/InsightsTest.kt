package com.baytna.domain

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.finance.Percent
import com.baytna.domain.finance.netCashFlowRateTenths
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.INCOME
import com.baytna.domain.model.TransactionType.REFUND
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class InsightsTest {
    // The review's December example: 51,000 in, 2,350 out across four categories.
    private val december = listOf(
        entry(INCOME, 51_000_00, account = "bank", category = "salary"),
        entry(EXPENSE, 1_077_00, category = "transport", payer = "joe", ownership = Ownership.PERSONAL, owner = "joe"),
        entry(EXPENSE, 633_00, category = "groceries", payer = "mona"),
        entry(EXPENSE, 520_00, category = "fun", payer = "joe"),
        entry(EXPENSE, 120_00, category = "personal", payer = "joe"),
        entry(TRANSFER, 10_000_00, account = "bank", destination = "cash"),
    )

    @Test fun savingsAccountIncomeAndExpensesStayOutOfCashFlow() {
        val withSavings = december + listOf(
            entry(INCOME, 500_00, account = "savings", category = "interest"),
            entry(EXPENSE, 300_00, account = "savings", category = "fun"),
            entry(TRANSFER, 5_000_00, account = "bank", destination = "savings"),
        )
        val spendable = CashFlowCalculator.spendable(withSavings, setOf("savings"))
        val flow = CashFlowCalculator.summarize(spendable)
        assertEquals(Money(51_000_00), flow.income)
        assertEquals(Money(2_350_00), flow.expenses)
        assertEquals(Money(2_350_00), InsightsCalculator.forPeriod(spendable, listOf("joe", "mona")).categoryTotal)
        // Transfers are kept for account activity.
        assertEquals(2, spendable.count { it.type == TRANSFER })
        assertEquals(withSavings, CashFlowCalculator.spendable(withSavings, emptySet()))
    }

    @Test fun movedToSavingsNetsTransfersInAndOut() {
        val ledger = december + listOf(
            entry(TRANSFER, 5_100_00, account = "bank", destination = "savings"),
            entry(TRANSFER, 100_00, account = "savings", destination = "cash"),
            entry(TRANSFER, 50_00, account = "savings", destination = "savings2"),
        )
        assertEquals(Money(5_000_00), CashFlowCalculator.movedToSavings(ledger, setOf("savings", "savings2")))
        assertEquals(Money(0), CashFlowCalculator.movedToSavings(ledger, emptySet()))
    }

    @Test fun categoryPercentsUseNormalRoundingFromRawValues() {
        val i = InsightsCalculator.forPeriod(december, listOf("joe", "mona"))
        assertEquals(listOf(46, 27, 22, 5), i.categories.map { it.percent })
        assertEquals(Money(2_350_00), i.categoryTotal)
        assertEquals(listOf(1, 1, 1, 1), i.categories.map { it.count })
    }

    @Test fun percentsAreNotForcedToHundred() {
        // Three equal parts round to 33 each: 99, left as is.
        assertEquals(33, Percent.of(1, 3))
        assertEquals(67, Percent.of(2, 3))
        assertNull(Percent.of(5, 0))
    }

    @Test fun netRateHasOneDecimal() {
        val flow = CashFlowCalculator.summarize(december)
        assertEquals(Money(48_650_00), flow.net)
        assertEquals(954L, flow.netCashFlowRateTenths)
        assertNull(CashFlowCalculator.summarize(listOf(entry(EXPENSE, 1_00))).netCashFlowRateTenths)
    }

    @Test fun payersAreByWhoPaidWithShares() {
        val i = InsightsCalculator.forPeriod(december, listOf("joe", "mona"))
        assertEquals(listOf("joe", "mona"), i.payers.map { it.userId })
        assertEquals(Money(1_717_00), i.payers[0].amount)
        assertEquals(listOf(73, 27), i.payers.map { it.percent })
    }

    @Test fun ownershipListsEveryMemberAndReconciles() {
        val i = InsightsCalculator.forPeriod(december, listOf("joe", "mona"))
        assertEquals(Money(1_273_00), i.ownership.shared)
        assertEquals(listOf("joe", "mona"), i.ownership.personal.map { it.userId })
        assertEquals(Money(0), i.ownership.personal[1].amount)
        assertEquals(i.flow.expenses, i.ownership.total)
    }

    @Test fun refundsReduceCategoryAndPayer() {
        val t = listOf(entry(EXPENSE, 100_00, category = "a"), entry(REFUND, 40_00, category = "a"))
        val i = InsightsCalculator.forPeriod(t, listOf("yusuf"))
        assertEquals(Money(60_00), i.categories.single().amount)
        assertEquals(Money(60_00), i.payers.single().amount)
    }

    @Test fun comparisonNeedsPreviousData() {
        val prev = CashFlowCalculator.summarize(listOf(entry(INCOME, 100_00, category = null), entry(EXPENSE, 50_00)))
        val cur = CashFlowCalculator.summarize(listOf(entry(INCOME, 112_00, category = null), entry(EXPENSE, 54_00)))
        val c = InsightsCalculator.compare(cur, prev)
        assertEquals(12, c.incomeChangePercent)
        assertEquals(8, c.expensesChangePercent)
        val none = InsightsCalculator.compare(cur, CashFlowCalculator.summarize(emptyList()))
        assertTrue(none.isEmpty)
    }

    @Test fun trendSeparatesMissingFromZeroMonths() {
        val oct = Period.month(YearMonth.of(2026, 10)).startEpochMs + 1
        val dec = Period.month(YearMonth.of(2026, 12)).startEpochMs + 1
        val ledger = listOf(entry(TRANSFER, 5_00, destination = "bank", at = oct), entry(INCOME, 300_00, category = null, at = dec))
        val t = InsightsCalculator.trend(ledger, YearMonth.of(2026, 12), MonthStarts.CALENDAR, nowEpochMs = dec)
        assertEquals(listOf(false, false, false, true, true, true), t.months.map { it.hasData })
        assertTrue(t.months[3].isZeroActivity)
        assertFalse(t.months[5].isZeroActivity)
        assertTrue(t.hasHistory)
        // December is in progress, so only October and November (zero activity) are averaged.
        assertTrue(t.months[5].inProgress)
        assertEquals(2, t.completeMonths)
        assertEquals(Money.ZERO, t.averageIncome)
        assertFalse(InsightsCalculator.trend(emptyList(), YearMonth.of(2026, 12), MonthStarts.CALENDAR, dec).hasHistory)
    }

    @Test fun trendSplitsIncomeBySavingsTransfers() {
        val nov = Period.month(YearMonth.of(2026, 11)).startEpochMs + 1
        val dec = Period.month(YearMonth.of(2026, 12)).startEpochMs + 1
        val ledger = listOf(
            entry(INCOME, 51_000_00, account = "bank", category = "salary", at = nov),
            entry(TRANSFER, 20_000_00, account = "bank", destination = "savings", at = nov),
            entry(EXPENSE, 17_000_00, account = "bank", category = "fun", at = nov),
            entry(INCOME, 10_000_00, account = "bank", category = "salary", at = dec),
            entry(TRANSFER, 8_000_00, account = "savings", destination = "bank", at = dec),
            entry(TRANSFER, 1_000_00, account = "bank", destination = "savings", at = dec),
            entry(EXPENSE, 16_000_00, account = "bank", category = "fun", at = dec),
        )
        val t = InsightsCalculator.trend(ledger, YearMonth.of(2026, 12), MonthStarts.CALENDAR, nowEpochMs = dec, savingsAccountIds = setOf("savings"))
        val n = t.months[4]
        assertEquals(Money(20_000_00), n.savings.movedIn)
        assertEquals(Money.ZERO, n.savings.takenOut)
        assertEquals(Money(14_000_00), n.remainingAfterSavings)
        val d = t.months[5]
        // Gross movements stay separate; the net is in minus out.
        assertEquals(Money(1_000_00), d.savings.movedIn)
        assertEquals(Money(8_000_00), d.savings.takenOut)
        assertEquals(Money(-7_000_00), d.movedToSavings)
        assertEquals(Money(1_000_00), d.remainingAfterSavings)
        assertTrue(t.savingsTracked)
        assertTrue(t.hasSavingsMovements)
        // Without savings accounts nothing is identified as a savings movement.
        val plain = InsightsCalculator.trend(ledger, YearMonth.of(2026, 12), MonthStarts.CALENDAR, nowEpochMs = dec)
        assertTrue(plain.months[4].savings.isEmpty)
        assertFalse(plain.savingsTracked)
        assertFalse(plain.hasSavingsMovements)
    }
}
