package com.baytna.domain

import com.baytna.domain.invest.AutoPrice
import com.baytna.domain.invest.ManualRate
import com.baytna.domain.invest.PriceDecision
import com.baytna.domain.invest.PriceMath
import com.baytna.domain.invest.PriceResolver
import com.baytna.domain.invest.PriceSchedule
import com.baytna.domain.invest.PriceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

class PricesTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L
    private val auto = AutoPrice(47_60, "currency-api", now - 2 * 60 * 60 * 1000)

    @Test fun typedPriceAlwaysWins() {
        val manual = ManualRate(50_00, now - 90 * day)
        val r = PriceResolver.resolve("USD", manual, auto, now)
        assertEquals(PriceSource.MANUAL, r.source)
        assertEquals(50_00L, r.rateMinor)
        assertEquals(auto, r.auto)
    }

    @Test fun useAutomaticFollowsTheFetchedPrice() {
        val r = PriceResolver.resolve("USD", ManualRate(50_00, now, useAuto = true), auto, now)
        assertEquals(PriceSource.AUTO, r.source)
        assertEquals(47_60L, r.rateMinor)
        assertFalse(r.stale)
    }

    @Test fun useAutomaticWithNothingFetchedKeepsTheTypedPrice() {
        val r = PriceResolver.resolve("USD", ManualRate(50_00, now, useAuto = true), null, now)
        assertEquals(PriceSource.MANUAL, r.source)
        assertEquals(50_00L, r.rateMinor)
    }

    @Test fun automaticPriceGoesStaleAfterThreeDays() {
        val old = auto.copy(fetchedAt = now - 4 * day)
        assertTrue(PriceResolver.resolve("USD", null, old, now).stale)
        assertEquals(PriceSource.NONE, PriceResolver.resolve("EUR", null, null, now).source)
    }

    @Test fun rateMapMixesTypedAndAutomatic() {
        val map = PriceResolver.rateMap(
            mapOf("USD" to ManualRate(50_00, now)),
            mapOf("USD" to auto, "GOLD21" to AutoPrice(5_577_00, "goldprice.dev", now)),
            now,
        )
        assertEquals(mapOf("USD" to 50_00L, "GOLD21" to 5_577_00L), map)
        assertEquals(6, PriceResolver.resolveAll(emptyMap(), emptyMap(), now).size)
    }

    @Test fun convertsQuotesToPiastres() {
        assertEquals(4_760L, PriceMath.piastres(BigDecimal("47.6012")))
        assertNull(PriceMath.piastres(BigDecimal.ZERO))
        assertNull(PriceMath.piastres(BigDecimal("-3")))
        // 1 EGP buys 0.021 dollars, so a dollar is 47.619... EGP.
        assertEquals(4_762L, PriceMath.piastresFromInverse(BigDecimal("0.021")))
        assertNull(PriceMath.piastresFromInverse(BigDecimal.ZERO))
        assertNull(PriceMath.piastres(BigDecimal("1e12")))
    }

    @Test fun karatPricesFromTwentyFour() {
        assertEquals(5_577_00L, PriceMath.karatFrom24(6_373_71, 21))
        assertEquals(4_780_28L, PriceMath.karatFrom24(6_373_71, 18))
        assertEquals("GOLD21", PriceMath.goldCode(21))
        assertNull(PriceMath.goldCode(22))
    }

    @Test fun bigJumpsAreHeld() {
        assertEquals(PriceDecision.APPLY, PriceMath.decide(auto, 48_00))
        assertEquals(PriceDecision.APPLY, PriceMath.decide(auto, 59_50)) // exactly 25%
        assertEquals(PriceDecision.HOLD, PriceMath.decide(auto, 59_51))
        assertEquals(PriceDecision.HOLD, PriceMath.decide(auto, 35_00))
        assertEquals(PriceDecision.APPLY, PriceMath.decide(null, 47_60))
        // A held price clears once the feed is back near the stored price.
        assertEquals(PriceDecision.APPLY, PriceMath.decide(auto.copy(heldRateMinor = 90_00), 47_70))
    }

    @Test fun changeInPermille() {
        assertEquals(12L, PriceMath.changePermille(100_00, 101_20))
        assertEquals(-50L, PriceMath.changePermille(100_00, 95_00))
        assertNull(PriceMath.changePermille(null, 1))
    }

    @Test fun dailyRunIsAtTwoPmCairo() {
        val cairo = ZoneId.of("Africa/Cairo")
        assertEquals(Duration.ofHours(4), PriceSchedule.delayToNextRun(ZonedDateTime.of(2026, 12, 20, 10, 0, 0, 0, cairo)))
        assertEquals(Duration.ofHours(23), PriceSchedule.delayToNextRun(ZonedDateTime.of(2026, 12, 20, 15, 0, 0, 0, cairo)))
        assertEquals(Duration.ofHours(24), PriceSchedule.delayToNextRun(ZonedDateTime.of(2026, 12, 20, 14, 0, 0, 0, cairo)))
    }

    @Test fun fetchOnlyWhenSomethingIsMissingOrOld() {
        val fresh = mapOf("USD" to auto, "EUR" to auto)
        assertFalse(PriceSchedule.needsFetch(fresh, listOf("USD", "EUR"), now))
        assertTrue(PriceSchedule.needsFetch(fresh, listOf("USD", "EUR", "SAR"), now))
        assertTrue(PriceSchedule.needsFetch(mapOf("USD" to auto.copy(fetchedAt = now - 21 * 60 * 60 * 1000)), listOf("USD"), now))
    }
}
