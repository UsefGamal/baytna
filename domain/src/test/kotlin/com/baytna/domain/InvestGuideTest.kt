package com.baytna.domain

import com.baytna.domain.invest.Bucket
import com.baytna.domain.money.Money
import com.baytna.domain.planning.GuideStep
import com.baytna.domain.planning.InvestGuide
import com.baytna.domain.planning.InvestMix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvestGuideTest {
    private val mix = InvestMix.SUGGESTED

    @Test fun stepsGoCardThenEmergencyFundThenInvesting() {
        val income = Money(41_270_00)
        val card = InvestGuide.suggest(income, cardOverdue = true, emergencyFull = true)
        assertEquals(GuideStep.CLEAR_CARD, card.step)
        assertEquals(0, card.investPercent)
        val fund = InvestGuide.suggest(income, cardOverdue = false, emergencyFull = false)
        assertEquals(GuideStep.EMERGENCY_FUND, fund.step)
        assertEquals(0, fund.investPercent)
        val invest = InvestGuide.suggest(income, cardOverdue = false, emergencyFull = true)
        assertEquals(GuideStep.INVEST, invest.step)
        assertEquals(80, invest.investPercent)
        // 20% of 41,270 is 8,254, rounded down to 8,200.
        assertEquals(Money(8_200_00), invest.monthly)
        assertNull(InvestGuide.suggest(null, false, true).monthly)
        assertNull(InvestGuide.suggest(Money(300_00), false, true).monthly)
    }

    @Test fun theMonthTheFundFillsUpInvestsOnlyWhatIsLeft() {
        fun at(gap: Long, planned: Long, full: Boolean = false) =
            InvestGuide.suggest(Money(50_000_00), cardOverdue = false, emergencyFull = full, gapAtMonthStart = Money(gap), planned = Money(planned))
        val s = at(gap = 8_000_00, planned = 10_000_00)
        assertEquals(GuideStep.EMERGENCY_FUND, s.step)
        assertEquals(20, s.investPercent)
        assertEquals(Money(8_000_00), s.fundFirst)
        // Filling the fund during the month keeps the same share until the next month.
        val filled = at(gap = 8_000_00, planned = 10_000_00, full = true)
        assertEquals(GuideStep.INVEST, filled.step)
        assertEquals(20, filled.investPercent)
        assertEquals(80, at(gap = 0, planned = 10_000_00, full = true).investPercent)
        // Rounded down to a step of 5, never above the usual share, nothing while the gap takes it all.
        assertEquals(10, at(gap = 8_700_00, planned = 10_000_00).investPercent)
        assertEquals(80, at(gap = 100_00, planned = 10_000_00).investPercent)
        assertEquals(0, at(gap = 10_000_00, planned = 10_000_00).investPercent)
        assertNull(at(gap = 30_000_00, planned = 10_000_00).fundFirst)
    }

    @Test fun mixRoundTripsAndRejectsBadValues() {
        assertTrue(mix.isValid)
        assertEquals(mix, InvestMix.decode(mix.encode()))
        assertTrue(InvestMix.INVESTING_APP.isValid)
        assertEquals(InvestMix.INVESTING_APP, InvestMix.decode(InvestMix.INVESTING_APP.encode()))
        assertNull(InvestMix.decode(null))
        assertNull(InvestMix.decode("GOLD:50"))
        assertNull(InvestMix.decode("CRYPTO:100"))
        assertNull(InvestMix.decode("GOLD:x"))
        assertNull(InvestMix.decode("GOLD:150,CERTIFICATES:-50"))
    }

    @Test fun anEmptyPortfolioFollowsTheMix() {
        val a = InvestGuide.allocate(Money(10_000_00), mix, emptyMap())
        assertEquals(Money(5_000_00), a[Bucket.CERTIFICATES])
        assertEquals(Money(2_000_00), a[Bucket.GOLD])
        assertEquals(Money(1_500_00), a[Bucket.FOREIGN_CURRENCY])
        assertEquals(Money(1_500_00), a[Bucket.STOCKS_AND_FUNDS])
        assertNull(a[Bucket.CASH_FUNDS])
    }

    @Test fun moneyGoesToWhatIsBelowItsShare() {
        // Far too much in certificates; the cash fund has no share, so it does not count.
        val a = InvestGuide.allocate(Money(10_000_00), mix, mapOf(Bucket.CERTIFICATES to Money(90_000_00), Bucket.CASH_FUNDS to Money(130_000_00)))
        assertEquals(Money.ZERO, a[Bucket.CERTIFICATES])
        assertEquals(Money(4_000_00), a[Bucket.GOLD])
        assertEquals(Money(3_000_00), a[Bucket.FOREIGN_CURRENCY])
        assertEquals(Money(3_000_00), a[Bucket.STOCKS_AND_FUNDS])
    }

    @Test fun partsAlwaysAddUpExactly() {
        for (amount in listOf(1L, 7L, 99L, 100_01L, 3_333_33L)) {
            val a = InvestGuide.allocate(Money(amount), mix, mapOf(Bucket.GOLD to Money(1_234_57)))
            assertEquals(amount, a.values.sumOf { it.minor })
            assertTrue(a.values.none { it.isNegative })
        }
    }
}
