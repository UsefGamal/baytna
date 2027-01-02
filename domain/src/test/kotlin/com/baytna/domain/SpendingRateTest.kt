package com.baytna.domain

import com.baytna.domain.finance.Allocation
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.SafeToSpendCalculator
import com.baytna.domain.finance.SpendingRates
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.REFUND
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SpendingRateTest {
    private val january = Period(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31))
    private val today = LocalDate.of(2027, 1, 14)

    private fun limit(category: String, pounds: Long, account: String? = null) =
        Allocation("$category-$account", AllocationType.CATEGORY_LIMIT, category, Money(pounds * 100), accountId = account)

    private fun spent(category: String, vararg pounds: Long, account: String = "cash") = pounds.map { entry(EXPENSE, it * 100, category = category, account = account) }

    private fun rates(limits: List<Allocation>, entries: List<LedgerEntry>, on: LocalDate = today, bills: Set<String> = emptySet()) =
        SpendingRates(BudgetMath.report(Money.ZERO, limits, entries), entries, january, on) { it.id in bills }

    @Test fun aFastLimitRunsOutBeforeTheMonthEnds() {
        val r = rates(listOf(limit("food", 6_000)), spent("food", 1_870, 1_250, 800)).total!!
        assertEquals(Money(280_00), r.perDay)
        assertEquals(Money(115_55), r.keepTo)
        // 2,080 covers 7 days and part of an eighth, today included.
        assertEquals(LocalDate.of(2027, 1, 21), r.runsOutOn)
        assertTrue(r.tooFast)
    }

    @Test fun aSlowLimitLastsTheMonth() {
        val r = rates(listOf(limit("clothes", 2_000)), spent("clothes", 300, 400)).total!!
        assertEquals(Money(50_00), r.perDay)
        assertNull(r.runsOutOn)
        assertFalse(r.tooFast)
    }

    @Test fun keepToIsTheSameFigureAsHome() {
        val entries = spent("food", 900, 800)
        val report = BudgetMath.report(Money.ZERO, listOf(limit("food", 6_000)), entries)
        assertEquals(SafeToSpendCalculator.of(report, january, today)!!.perDay, rates(listOf(limit("food", 6_000)), entries).total!!.keepTo)
    }

    @Test fun spendingExactlyTheSafeAmountLasts() {
        // 14 days at 100 leaves 1,800 for the 18 days from today.
        assertNull(rates(listOf(limit("food", 3_200)), spent("food", 700, 700)).total!!.runsOutOn)
    }

    @Test fun billsAndLargePaymentsAreLeftOut() {
        val rent = spent("home", 9_000)
        val internet = entry(EXPENSE, 650_00, category = "food")
        val entries = rent + internet + spent("food", 700, 700)
        val rates = rates(listOf(limit("home", 9_500), limit("food", 6_000)), entries, bills = setOf(internet.id))
        assertEquals(Money(100_00), rates.total!!.perDay)
        assertEquals(Money(9_650_00), rates.total!!.leftOut)
        assertEquals("only the rent was paid, so there is no daily rate", 1, rates.ranked().size)
    }

    @Test fun aUsedUpLimitHasNoDayAndNothingToKeepTo() {
        val r = rates(listOf(limit("car", 2_000)), spent("car", 900, 800, 600)).total!!
        assertTrue(r.usedUp && r.tooFast)
        assertNull(r.runsOutOn)
        assertEquals(Money.ZERO, r.keepTo)
        assertEquals(Money(-300_00), r.remaining)
    }

    @Test fun quietInTheFirstDaysAndOutsideTheMonth() {
        val limits = listOf(limit("food", 6_000))
        val entries = spent("food", 900, 800)
        assertNull(rates(limits, entries, LocalDate.of(2027, 1, 5)).total)
        assertEquals(Money(283_33), rates(limits, entries, LocalDate.of(2027, 1, 6)).total!!.perDay)
        assertNull(rates(limits, entries, LocalDate.of(2027, 2, 1)).total)
        assertNull(rates(limits, emptyList()).total)
        assertNull(rates(emptyList(), entries).total)
    }

    @Test fun refundsLowerTheRateAndAccountLimitsStaySeparate() {
        val limits = listOf(limit("food", 6_000), limit("food", 2_000, account = "card"))
        val entries = spent("food", 1_400, 700) + entry(REFUND, 700_00, category = "food") + spent("food", 900, 920, account = "card")
        val rates = rates(limits, entries)
        val (card, rest) = rates.ranked()
        assertEquals("card", card.first.allocation.accountId)
        assertEquals(Money(130_00), card.second.perDay)
        assertEquals(Money(100_00), rest.second.perDay)
    }
}
