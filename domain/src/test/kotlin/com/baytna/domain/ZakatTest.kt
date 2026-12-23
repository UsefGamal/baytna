package com.baytna.domain

import com.baytna.domain.money.Money
import com.baytna.domain.money.Rates
import com.baytna.domain.zakat.CertificateRule
import com.baytna.domain.zakat.ZakatAsset
import com.baytna.domain.zakat.ZakatCalculator
import com.baytna.domain.zakat.ZakatDay
import com.baytna.domain.zakat.ZakatDebt
import com.baytna.domain.zakat.ZakatKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ZakatTest {
    private val nisab = Money(100_000_00)
    private fun asset(id: String, egp: Long?, kind: ZakatKind = ZakatKind.SAVINGS, owner: String? = null, interest: Long = 0) =
        ZakatAsset(id, kind, id, egp?.let { Money(it * 100) }, owner, Money(interest * 100))

    @Test fun nisabIs85GramsOf21K() {
        assertEquals(Money(340_000_00), ZakatCalculator.nisab(Rates(mapOf("GOLD21" to 4_000_00L, "GOLD24" to 9_999_00L))))
        // 24K at 4,800 is 21K at 4,200.
        assertEquals(Money(357_000_00), ZakatCalculator.nisab(Rates(mapOf("GOLD24" to 4_800_00L))))
        assertNull(ZakatCalculator.nisab(Rates.NONE))
    }

    @Test fun takesTwoAndAHalfPercentOfTheWholeAmountFromTheNisabUp() {
        assertEquals(Money(2_500_00), ZakatCalculator.estimate(listOf(asset("a", 100_000)), emptyList(), nisab).zakat)
        val below = ZakatCalculator.estimate(listOf(asset("a", 99_999)), emptyList(), nisab)
        assertEquals(Money.ZERO, below.zakat)
        assertFalse(below.reachesNisab)
    }

    @Test fun debtsComeOffBeforeTheNisabTest() {
        val debts = listOf(ZakatDebt("d", "d", Money(30_000_00)))
        assertEquals(Money(2_500_00), ZakatCalculator.estimate(listOf(asset("a", 130_000)), debts, nisab).zakat)
        assertEquals(Money.ZERO, ZakatCalculator.estimate(listOf(asset("a", 120_000)), debts, nisab).zakat)
        assertEquals(Money.ZERO, ZakatCalculator.estimate(listOf(asset("a", 10_000)), debts, nisab).net)
        assertEquals(Money(3_000_00), ZakatCalculator.estimate(listOf(asset("a", 120_000)), debts, nisab, excluded = setOf("d")).zakat)
    }

    @Test fun leavesOutExcludedAndUnpricedItems() {
        val e = ZakatCalculator.estimate(
            listOf(asset("a", 200_000), asset("ring", 50_000, ZakatKind.GOLD), asset("fund", null, ZakatKind.FUND)),
            emptyList(), nisab, excluded = setOf("ring"),
        )
        assertEquals(Money(200_000_00), e.counted)
        assertEquals(1, e.unpriced)
        assertEquals(Money(5_000_00), e.zakat)
    }

    @Test fun certificatesCanCountTheirInterestInstead() {
        val assets = listOf(asset("a", 40_000), asset("c", 200_000, ZakatKind.CERTIFICATE, interest = 35_000))
        assertEquals(Money(6_000_00), ZakatCalculator.estimate(assets, emptyList(), nisab).zakat)
        val e = ZakatCalculator.estimate(assets, emptyList(), nisab, certificateRule = CertificateRule.INTEREST)
        assertTrue(e.reachesNisab)
        assertEquals(Money(1_000_00 + 3_500_00), e.zakat)
    }

    @Test fun onePersonGetsTheirOwnItemsAndAShareOfSharedOnes() {
        val assets = listOf(asset("shared", 120_000), asset("mine", 60_000, owner = "me"), asset("theirs", 500_000, owner = "them"))
        val e = ZakatCalculator.estimate(assets, emptyList(), nisab, personId = "me", members = 2)
        assertEquals(Money(120_000_00), e.counted)
        assertEquals(Money(3_000_00), e.zakat)
        assertEquals(Money(680_000_00), ZakatCalculator.estimate(assets, emptyList(), nisab, members = 2).counted)
    }

    @Test fun noGoldPriceMeansNoAnswer() = assertNull(ZakatCalculator.estimate(listOf(asset("a", 1)), emptyList(), null).zakat)

    @Test fun zakatDayFollowsTheHijriYear() {
        val set = LocalDate.of(2026, 3, 1)
        val day = ZakatDay.of(set)
        assertEquals(day, ZakatDay.decode(day.encode()))
        assertEquals(set, day.next(set))
        val next = day.next(set.plusDays(1))
        assertTrue(day.daysLeft(set.plusDays(1)) in 352L..354L)
        assertEquals(day, ZakatDay.of(next))
        // The 30th still has a date in every year, including those where the month is short.
        (2026..2036).forEach { y -> ZakatDay(12, 30).next(LocalDate.of(y, 1, 1)) }
        listOf(null, "", "x-1", "13-1", "1-31", "5").forEach { assertNull(ZakatDay.decode(it)) }
    }
}
