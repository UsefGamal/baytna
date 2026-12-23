package com.baytna.domain

import com.baytna.domain.invest.Bucket
import com.baytna.domain.money.Money
import com.baytna.domain.planning.InvestGuide
import com.baytna.domain.planning.InvestMix
import com.baytna.domain.planning.TargetCheck
import com.baytna.domain.planning.TargetStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetCheckTest {
    private val mix = InvestMix(mapOf(Bucket.CERTIFICATES to 50, Bucket.GOLD to 30, Bucket.STOCKS_AND_FUNDS to 20))
    private val skewed = mapOf(Bucket.CERTIFICATES to Money(7_000_00), Bucket.GOLD to Money(2_800_00), Bucket.STOCKS_AND_FUNDS to Money(200_00))

    @Test fun comparesEachTypeWithItsTarget() {
        val check = TargetCheck.of(mix, skewed, Money(1_000_00))
        assertEquals(listOf(70, 28, 2), check.rows.map { it.actualPercent })
        assertEquals(listOf(20, -2, -18), check.rows.map { it.drift })
        assertEquals(listOf(TargetStatus.ABOVE, TargetStatus.ON_TARGET, TargetStatus.BELOW), check.rows.map { it.status })
        assertFalse(check.onTarget)
        // 7,000 is 50% of 14,000, so 4,000 more is needed: four months of 1,000.
        assertEquals(Money(4_000_00), check.topUp)
        assertEquals(4L, check.months)
    }

    @Test fun fivePointsAwayIsStillOnTarget() {
        val check = TargetCheck.of(mix, mapOf(Bucket.CERTIFICATES to Money(55_00), Bucket.GOLD to Money(25_00), Bucket.STOCKS_AND_FUNDS to Money(20_00)), Money.ZERO)
        assertTrue(check.onTarget)
        val over = TargetCheck.of(mix, mapOf(Bucket.CERTIFICATES to Money(56_00), Bucket.GOLD to Money(26_00), Bucket.STOCKS_AND_FUNDS to Money(18_00)), Money.ZERO)
        assertFalse(over.onTarget)
    }

    @Test fun buysTheMostMissingTypeFirstAndNothingAboveTarget() {
        val buy = TargetCheck.of(mix, skewed, Money(1_000_00)).buy!!
        assertEquals(Bucket.STOCKS_AND_FUNDS, buy.parts.first().first)
        assertTrue(buy.parts.none { it.first == Bucket.CERTIFICATES })
        assertEquals(1_000_00L, buy.parts.sumOf { it.second.minor })
        assertFalse(buy.nextMonth)
    }

    @Test fun moneyAlreadyInvestedThisMonthIsNotSuggestedAgain() {
        val part = TargetCheck.of(mix, skewed, Money(1_000_00), invested = Money(400_00)).buy!!
        assertEquals(Money(600_00), part.amount)
        val done = TargetCheck.of(mix, skewed, Money(1_000_00), invested = Money(1_200_00)).buy!!
        assertTrue(done.nextMonth)
        assertEquals(Money(1_000_00), done.amount)
        // Taking money out of investments does not raise the month's amount.
        assertEquals(Money(1_000_00), TargetCheck.of(mix, skewed, Money(1_000_00), invested = Money(-500_00)).buy!!.amount)
    }

    @Test fun followingTheSuggestionReachesTheTargetInTheMonthsShown() {
        var held = skewed
        val months = TargetCheck.of(mix, held, Money(1_000_00)).months!!
        repeat(months.toInt()) {
            val parts = InvestGuide.allocate(Money(1_000_00), mix, held)
            held = mix.percents.keys.associateWith { held.getValue(it) + parts.getValue(it) }
        }
        val check = TargetCheck.of(mix, held, Money(1_000_00))
        assertEquals(listOf(50, 30, 20), check.rows.map { it.actualPercent })
        assertEquals(Money.ZERO, check.topUp)
    }

    @Test fun typesWithoutATargetAreListedApart() {
        val check = TargetCheck.of(mix, skewed + (Bucket.CASH_FUNDS to Money(50_000_00)), Money(1_000_00))
        assertEquals(listOf(Bucket.CASH_FUNDS to Money(50_000_00)), check.outside)
        assertEquals(listOf(70, 28, 2), check.rows.map { it.actualPercent })
    }

    @Test fun nothingHeldOrNothingToInvest() {
        val empty = TargetCheck.of(mix, emptyMap(), Money(1_000_00))
        assertFalse(empty.onTarget)
        assertEquals(Money.ZERO, empty.topUp)
        assertEquals(3, empty.buy!!.parts.size)
        val noPlan = TargetCheck.of(mix, skewed, Money.ZERO)
        assertNull(noPlan.buy)
        assertNull(noPlan.months)
    }
}
