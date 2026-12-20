package com.baytna.domain

import com.baytna.domain.invest.PortfolioHistory
import com.baytna.domain.invest.PortfolioPoint
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class PortfolioHistoryTest {
    private val period = Period(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 31))
    private fun p(m: Int, d: Int, value: Long, cost: Long) = PortfolioPoint(LocalDate.of(2026, m, d), Money(value), Money(cost))

    @Test fun splitsPutInTakenOutAndMarket() {
        val w = PortfolioHistory.waterfall(listOf(
            p(9, 30, 100_000, 90_000),
            p(10, 15, 160_000, 140_000), // bought 50,000
            p(11, 20, 150_000, 120_000), // sold 20,000 at cost
            p(12, 31, 158_000, 120_000),
            p(1, 5, 999_999, 999_999).copy(day = LocalDate.of(2027, 1, 5)), // after the period: ignored
        ), period)!!
        assertEquals(Money(100_000), w.start)
        assertEquals(Money(50_000), w.putIn)
        assertEquals(Money(20_000), w.takenOut)
        assertEquals(Money(158_000), w.end)
        assertEquals(w.end.minor, w.start.minor + w.putIn.minor - w.takenOut.minor + w.marketChange.minor)
        assertEquals(Money(28_000), w.marketChange)
        assertFalse(w.partial)
    }

    @Test fun historyStartingInsideIsPartial() {
        val w = PortfolioHistory.waterfall(listOf(p(11, 1, 10_000, 10_000), p(12, 1, 11_000, 10_000)), period)!!
        assertTrue(w.partial)
        assertEquals(LocalDate.of(2026, 11, 1), w.from)
        assertEquals(Money(1_000), w.marketChange)
    }

    @Test fun needsTwoDays() {
        assertNull(PortfolioHistory.waterfall(emptyList(), period))
        assertNull(PortfolioHistory.waterfall(listOf(p(11, 1, 10_000, 10_000)), period))
        assertNull(PortfolioHistory.waterfall(listOf(p(9, 1, 10_000, 10_000)), period))
    }
}
