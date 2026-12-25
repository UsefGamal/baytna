package com.baytna.domain

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.finance.AdvancedInsightsCalculator
import com.baytna.domain.finance.Allocation
import com.baytna.domain.finance.BudgetInsights
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CategoryTrendSort
import com.baytna.domain.finance.ChangeDirection
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.finance.Observation
import com.baytna.domain.finance.PaceStatus
import com.baytna.domain.finance.Percent
import com.baytna.domain.finance.HistoryFilter
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.INCOME
import com.baytna.domain.model.TransactionType.REFUND
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class AdvancedInsightsTest {
    private val nov = YearMonth.of(2026, 11)
    private val dec = YearMonth.of(2026, 12)
    private fun day(m: YearMonth, d: Int) = Period.month(m).startEpochMs + (d - 1) * 86_400_000L + 3_600_000L
    private val midDec = day(dec, 15)
    private val jan = day(YearMonth.of(2027, 1), 10)
    private val members = listOf("joe", "mona")

    private val november = listOf(
        entry(INCOME, 40_000_00, account = "bank", category = "salary", at = day(nov, 1)),
        entry(EXPENSE, 1_000_00, category = "transport", payer = "joe", at = day(nov, 3)),
        entry(EXPENSE, 1_000_00, category = "groceries", payer = "mona", at = day(nov, 4)),
        entry(EXPENSE, 1_000_00, category = "fun", payer = "joe", at = day(nov, 5)),
    )
    private val december = listOf(
        entry(INCOME, 40_000_00, account = "bank", category = "salary", at = day(dec, 1)),
        entry(EXPENSE, 1_500_00, category = "transport", payer = "joe", at = day(dec, 3)),
        entry(EXPENSE, 1_100_00, category = "groceries", payer = "mona", at = day(dec, 4)),
        entry(EXPENSE, 500_00, category = "fun", payer = "joe", ownership = Ownership.PERSONAL, owner = "joe", at = day(dec, 5)),
        entry(EXPENSE, 200_00, category = "health", payer = "mona", ownership = Ownership.PERSONAL, owner = "joe", at = day(dec, 6)),
        entry(TRANSFER, 5_000_00, account = "bank", destination = "cash", at = day(dec, 7)),
    )

    @Test fun categoryTrendsCompareWithPreviousMonthAndAvoidPercentFromZero() {
        val t = AdvancedInsightsCalculator.categoryTrends(december, november, hasPreviousData = true)
        val byId = t.rows.associateBy { it.categoryId }
        assertEquals(50, byId["transport"]!!.changePercent)
        assertEquals(Money(500_00), byId["transport"]!!.difference)
        assertEquals(ChangeDirection.UP, byId["transport"]!!.direction)
        assertEquals(-50, byId["fun"]!!.changePercent)
        assertNull(byId["health"]!!.changePercent)
        assertEquals(ChangeDirection.NEW, byId["health"]!!.direction)
        assertEquals("transport", t.sorted(CategoryTrendSort.LARGEST_INCREASE).first().categoryId)
        assertEquals("fun", t.sorted(CategoryTrendSort.LARGEST_DECREASE).first().categoryId)
        assertEquals("transport", t.sorted(CategoryTrendSort.AMOUNT).first().categoryId)
    }

    @Test fun categorySharesAddUpToExactlyOneHundred() {
        // 1,500 / 1,100 / 500 / 200 of 3,300: rounded on their own these give 45 + 33 + 15 + 6 = 99.
        val t = AdvancedInsightsCalculator.categoryTrends(december, november, hasPreviousData = true)
        val byId = t.rows.associateBy { it.categoryId }
        assertEquals(46, byId["transport"]!!.share)
        assertEquals(33, byId["groceries"]!!.share)
        assertEquals(15, byId["fun"]!!.share)
        assertEquals(6, byId["health"]!!.share)
        assertEquals(100, t.rows.sumOf { it.share ?: 0 })
    }

    @Test fun categorySharesAreNullWithoutSpendingThisMonth() {
        // Only last month had spending: rows remain for the comparison, but there is no share of a zero total.
        val t = AdvancedInsightsCalculator.categoryTrends(emptyList(), november, hasPreviousData = true)
        assertTrue(t.rows.isNotEmpty())
        assertTrue(t.rows.all { it.share == null })
    }

    @Test fun distributeUsesLargestRemainderAndHandlesEdgeCases() {
        assertEquals(listOf(34, 33, 33), Percent.distribute(listOf(1L, 1L, 1L)))
        assertEquals(listOf(100), Percent.distribute(listOf(7L)))
        assertEquals(listOf(0, 100), Percent.distribute(listOf(0L, 5L)))
        assertNull(Percent.distribute(listOf(0L, 0L)))
        assertNull(Percent.distribute(emptyList<Long>()))
        // Very large piastre amounts do not overflow.
        val big = Percent.distribute(listOf(Long.MAX_VALUE / 2, Long.MAX_VALUE / 2))!!
        assertEquals(100, big.sum())
    }

    @Test fun categoryTrendsWithoutPreviousDataHaveNoPreviousAmounts() {
        val t = AdvancedInsightsCalculator.categoryTrends(december, november, hasPreviousData = false)
        assertFalse(t.hasPreviousData)
        assertTrue(t.rows.all { it.previous == Money.ZERO && it.changePercent == null })
    }

    @Test fun payerAndOwnershipStayIndependent() {
        val b = AdvancedInsightsCalculator.payerOwnership(december, members)
        val joe = b.rows.first { it.payerId == "joe" }
        val mona = b.rows.first { it.payerId == "mona" }
        assertEquals(Money(1_500_00), joe.shared)
        assertEquals(Money(500_00), joe.personal)
        // Mona paid for something personal to Joe: it is personal, and it is still Mona who paid.
        assertEquals(Money(1_100_00), mona.shared)
        assertEquals(Money(200_00), mona.personal)
        assertEquals(Money(3_300_00), b.total)
        assertEquals(InsightsCalculator.forPeriod(december, members).ownership.shared, b.sharedTotal)
    }

    @Test fun largestExpensesNetLinkedRefundsAndSkipTransfersAndDeleted() {
        val big = entry(EXPENSE, 3_000_00, at = day(dec, 2))
        val ledger = listOf(
            big,
            entry(REFUND, 2_500_00, original = big.id, at = day(dec, 9)),
            entry(EXPENSE, 900_00, at = day(dec, 3)),
            entry(EXPENSE, 9_000_00, deleted = true, at = day(dec, 3)),
            entry(TRANSFER, 50_000_00, account = "bank", destination = "cash", at = day(dec, 3)),
        )
        val top = AdvancedInsightsCalculator.largestExpenses(ledger, 5)
        assertEquals(listOf(Money(900_00), Money(500_00)), top.map { it.net })
        assertEquals(Money(2_500_00), top[1].refunded)
        assertTrue(AdvancedInsightsCalculator.largestExpenses(emptyList(), 5).isEmpty())
    }

    @Test fun historyAveragesUseCompleteMonthsOnly() {
        val t = InsightsCalculator.trend(november + december, dec, MonthStarts.CALENDAR, nowEpochMs = midDec)
        assertEquals(1, t.completeMonths)
        assertEquals(Money(40_000_00), t.averageIncome)
        assertEquals(Money(3_000_00), t.averageExpenses)
        assertNull("one complete month cannot be ranked", t.bestNetMonth)

        val later = InsightsCalculator.trend(november + december, dec, MonthStarts.CALENDAR, nowEpochMs = jan)
        assertEquals(2, later.completeMonths)
        assertEquals(dec, later.highestExpenseMonth?.month)
        assertEquals(nov, later.bestNetMonth?.month)
        assertEquals(dec, later.worstNetMonth?.month)
    }

    @Test fun comparisonCarriesAbsoluteDifferences() {
        val a = AdvancedInsightsCalculator.build(november + december, dec, MonthStarts.CALENDAR, midDec, members)
        assertEquals(Money(300_00), a.comparison!!.expensesDifference)
        assertEquals(10, a.comparison!!.expensesChangePercent)
    }

    @Test fun observationsAreGroundedAndSkipDecreasesWhileMonthIsInProgress() {
        val a = AdvancedInsightsCalculator.build(november + december, dec, MonthStarts.CALENDAR, midDec, members)
        val inc = a.observations.filterIsInstance<Observation.CategoryIncrease>().single()
        assertEquals("transport", inc.categoryId)
        assertEquals(50, inc.percent)
        assertTrue(a.observations.none { it is Observation.CategoryDecrease })
        assertTrue(a.observations.filterIsInstance<Observation.ExpensesChanged>().all { it.percent > 0 })
        assertNotNull(a.observations.filterIsInstance<Observation.TopCategory>().singleOrNull())

        val ended = AdvancedInsightsCalculator.build(november + december, dec, MonthStarts.CALENDAR, jan, members)
        val dropped = ended.observations.filterIsInstance<Observation.CategoryDecrease>().single()
        assertEquals("fun", dropped.categoryId)
        assertEquals(ended.observations, ended.observations.distinct())
    }

    @Test fun noObservationsWithTooLittleData() {
        val a = AdvancedInsightsCalculator.build(november.take(2), nov, MonthStarts.CALENDAR, day(nov, 20), members)
        assertTrue(a.observations.isEmpty())
        assertNull(a.previous)
        assertNull(a.comparison)
    }

    @Test fun spendingFilterMatchesTheBreakdownRules() {
        val personalForJoe = HistoryFilter.spending(payerId = "mona", ownership = Ownership.PERSONAL)
        assertEquals(listOf("health"), december.filter { personalForJoe.matches(it) }.map { it.categoryId })
        assertTrue(december.none { HistoryFilter.spending(categoryId = "salary").matches(it) })
        assertTrue(december.filter { HistoryFilter.spendingIn(null).matches(it) }.isEmpty())
    }

    @Test fun historyFilterKeepsOtherTypesUnlessSpendingOnly() {
        assertEquals(listOf(INCOME), december.filter { HistoryFilter(categoryId = "salary").matches(it) }.map { it.type })
        // A transfer has no category, but it is not "uncategorized" spending either.
        assertTrue(december.none { HistoryFilter(uncategorized = true).matches(it) })
        // Classification is a spending rule: income and transfers never match it.
        assertTrue(december.filter { HistoryFilter(ownership = Ownership.SHARED).matches(it) }.all { it.type == EXPENSE })
        // An account filter matches both sides of a transfer.
        assertEquals(listOf(INCOME, TRANSFER), december.filter { HistoryFilter(accountId = "bank").matches(it) }.map { it.type })
        assertTrue(december.any { HistoryFilter(accountId = "cash").matches(it) && it.type == TRANSFER })
        assertTrue(HistoryFilter().isEmpty)
        assertFalse(HistoryFilter.spending().isEmpty)
    }

    @Test fun spendingOnlyDropsSavingsAccounts() {
        val onSavings = december + entry(EXPENSE, 300_00, account = "vault", category = "fun", payer = "joe", at = day(dec, 8))
        val matched = onSavings.filter { HistoryFilter.spendingIn("fun").matches(it, savingsAccountIds = setOf("vault")) }
        assertEquals(listOf(500_00L), matched.map { it.amount.minor })
    }

    @Test fun budgetInsightsStayHiddenWithoutABudget() {
        val period = Period.month(dec)
        assertNull(BudgetInsights.pace(null, period, midDec))
        val empty = BudgetMath.report(Money.ZERO, emptyList(), emptyList())
        assertFalse(BudgetInsights.hasActiveBudget(empty))
        assertFalse(BudgetInsights.hasPlan(empty))
        assertNull(BudgetInsights.pace(empty, period, midDec))
    }

    @Test fun spendingPaceComparesConsumedWithElapsed() {
        val period = Period.month(dec)
        val report = BudgetMath.report(
            Money(40_000_00),
            listOf(Allocation("a", AllocationType.CATEGORY_LIMIT, "transport", Money(2_000_00))),
            listOf(entry(com.baytna.domain.model.TransactionType.EXPENSE, 1_500_00, category = "transport")),
        )
        val pace = BudgetInsights.pace(report, period, midDec)!!
        assertEquals(75L, pace.consumedPercent)
        assertEquals(48, pace.elapsedPercent) // 15 of 31 days
        assertEquals(PaceStatus.AHEAD, pace.status)
        assertNull("a past month has no pace", BudgetInsights.pace(report, period, jan))
    }
}
