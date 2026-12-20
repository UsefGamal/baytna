package com.baytna.domain

import com.baytna.domain.finance.CashFlowSummary
import com.baytna.domain.finance.SavingsMovement
import com.baytna.domain.finance.TrendMonth
import com.baytna.domain.invest.EmergencyFund
import com.baytna.domain.invest.FiCalculator
import com.baytna.domain.invest.FiSettings
import com.baytna.domain.invest.MilestoneKind
import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType.CONTRIBUTION
import com.baytna.domain.planning.GoalMovement
import com.baytna.domain.planning.SavingsMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FinancialFreedomTest {
    private val egp = 100L // piastres per pound

    /** [count] complete months of 50k income, 30k spending, 10k moved to savings, then one month in progress. */
    private fun months(count: Int, income: Long = 50_000, spend: Long = 30_000, saved: Long = 10_000): List<TrendMonth> {
        val end = YearMonth.of(2026, 12)
        val done = (count downTo 1).map { back ->
            TrendMonth(end.minusMonths(back.toLong()), CashFlowSummary(Money(income * egp), Money(spend * egp), Money.ZERO), true,
                false, SavingsMovement(Money(saved * egp), Money.ZERO))
        }
        val now = TrendMonth(end, CashFlowSummary(Money(1_000 * egp), Money(99_000 * egp), Money.ZERO), true, true)
        return done + now
    }

    private fun build(
        months: List<TrendMonth>,
        invested: Long,
        savings: Long = 0,
        goal: EmergencyFund? = null,
        overdue: Long = 0,
        settings: FiSettings = FiSettings(),
    ) = FiCalculator.build(months, Money(invested * egp), Money(savings * egp), goal, Money(overdue * egp), settings)

    @Test fun fiNumberIsYearlySpendingTimesThirtyFromCompleteMonthsOnly() {
        val s = build(months(14), invested = 1_080_000)!!
        assertEquals(12, s.basedOnMonths) // only the last 12 complete months
        assertEquals(Money(360_000 * egp), s.yearlySpending) // the month in progress (99k) is ignored
        assertEquals(Money(10_800_000 * egp), s.fiNumber)
        assertEquals(100L, s.progressTenths) // 10.0%
        assertEquals(10, s.progressPercent)
    }

    @Test fun fewerMonthsAreAnnualisedAndMultiplierIsAdjustable() {
        val s = build(months(3), invested = 0, settings = FiSettings(multiplier = 25))!!
        assertEquals(3, s.basedOnMonths)
        assertEquals(Money(9_000_000 * egp), s.fiNumber)
    }

    @Test fun noCompleteMonthMeansNoStatus() {
        assertNull(build(months(0), invested = 1_000))
        assertNull(build(months(3, spend = 0), invested = 1_000))
    }

    @Test fun savingsRateIsNetSavingOverIncome() {
        val s = build(months(12), invested = 0)!!
        assertEquals(200L, s.averageSavingsRateTenths) // 10k of 50k = 20.0%
        assertEquals(12, s.savingsRates.size)
        assertTrue(s.savingsRates.last().inProgress)
        assertEquals(200L, s.savingsRates.first().rateTenths)
    }

    @Test fun milestonesTrackThemselvesInOrder() {
        // FI = 10.8M; one year = 360k; 25% = 2.7M.
        val s = build(months(12), invested = 3_000_000, savings = 200_000, overdue = 0)!!
        val byKind = s.milestones.associateBy { it.kind }
        assertTrue(byKind.getValue(MilestoneKind.EMERGENCY_FUND).reached) // 200k >= 6 × 30k
        assertTrue(byKind.getValue(MilestoneKind.NO_CARD_DEBT).reached)
        assertTrue(byKind.getValue(MilestoneKind.ONE_YEAR_INVESTED).reached)
        assertTrue(byKind.getValue(MilestoneKind.QUARTER_FI).reached)
        assertFalse(byKind.getValue(MilestoneKind.HALF_FI).reached)
        assertEquals(MilestoneKind.HALF_FI, s.next?.kind)
        assertEquals(55, s.next?.percent) // 3M of 5.4M
        assertEquals(4, s.reachedCount)
    }

    @Test fun emergencyGoalAndCardDebtOverrideDefaults() {
        val s = build(months(12), invested = 0, savings = 1_000_000, goal = EmergencyFund(Money(130_000 * egp), Money(150_000 * egp)), overdue = 500)!!
        val e = s.milestones.first { it.kind == MilestoneKind.EMERGENCY_FUND }
        assertFalse(e.reached)
        assertEquals(86, e.percent)
        assertFalse(s.milestones.first { it.kind == MilestoneKind.NO_CARD_DEBT }.reached)
        assertEquals(MilestoneKind.EMERGENCY_FUND, s.next?.kind)
    }

    @Test fun projectionWithoutReturnIsPlainDivisionAndSavingMoreIsSooner() {
        // 10.8M at 10k a month with 0% return = 1,080 months (90 years).
        val s = build(months(12), invested = 0, settings = FiSettings(realReturnBps = 0))!!
        assertEquals(1_080, s.projection.months)
        // 5% of 50k income adds 2.5k: 12.5k a month = 864 months.
        assertEquals(864, s.projection.monthsWithMore)
        assertEquals(216, s.projection.monthsSooner)
    }

    @Test fun projectionCompoundsAndHandlesEdges() {
        assertEquals(0, FiCalculator.monthsToReach(Money(10), Money(10), Money.ZERO, 500))
        assertNull(FiCalculator.monthsToReach(Money.ZERO, Money(10), Money.ZERO, 500))
        val plain = FiCalculator.monthsToReach(Money.ZERO, Money(1_200_000), Money(10_000), 0)!!
        val growing = FiCalculator.monthsToReach(Money.ZERO, Money(1_200_000), Money(10_000), 500)!!
        assertEquals(120, plain)
        assertTrue(growing < plain)
    }

    @Test fun linkedGoalUsesMarketValueButKeepsWhatWasPutIn() {
        val m = listOf(GoalMovement(CONTRIBUTION, Money(100_000 * egp), LocalDate.parse("2026-01-10")))
        val p = SavingsMath.progress(Money(200_000 * egp), m, LocalDate.parse("2026-12-20"), marketGain = Money(20_000 * egp))
        assertEquals(Money(100_000 * egp), p.saved)
        assertEquals(Money(120_000 * egp), p.worth)
        assertEquals(60L, p.percent)
        assertEquals(Money(80_000 * egp), p.remaining)
        val loss = SavingsMath.progress(Money(100_000 * egp), m, LocalDate.parse("2026-12-20"), marketGain = Money(-1 * egp))
        assertFalse(loss.reached)
        assertNull(SavingsMath.progress(Money(1), m, LocalDate.parse("2026-12-20")).worth)
    }
}
