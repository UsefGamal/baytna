package com.baytna.domain

import com.baytna.domain.invest.Bucket
import com.baytna.domain.invest.CertificateSchedule
import com.baytna.domain.invest.CertificateTerms
import com.baytna.domain.invest.HoldingInput
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.PayoutFrequency
import com.baytna.domain.invest.Portfolio
import com.baytna.domain.money.Money
import com.baytna.domain.money.Rates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class InvestingTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val nbe = CertificateTerms(Money(400_000_00), 1775, d("2026-09-01"), 36, PayoutFrequency.MONTHLY)

    @Test fun monthlyPayoutIsPrincipalTimesRateOverTwelve() {
        assertEquals(Money(5_916_67), CertificateSchedule.payoutAmount(nbe))
        assertEquals(36, CertificateSchedule.payoutCount(nbe))
        assertEquals(d("2029-09-01"), CertificateSchedule.maturity(nbe))
        assertEquals(Money(5_916_67L * 36), CertificateSchedule.totalInterest(nbe))
    }

    @Test fun paidSoFarCountsPayoutsOnOrBeforeToday() {
        assertEquals(Money(0), CertificateSchedule.paidSoFar(nbe, d("2026-09-30")))
        assertEquals(Money(5_916_67L * 3), CertificateSchedule.paidSoFar(nbe, d("2026-12-01")))
        assertEquals(d("2027-01-01"), CertificateSchedule.nextPayout(nbe, d("2026-12-20")))
        assertNull(CertificateSchedule.nextPayout(nbe, d("2029-09-01")))
    }

    @Test fun quarterlyAnnualAndAtMaturity() {
        val q = nbe.copy(rateBps = 1785, payout = PayoutFrequency.QUARTERLY)
        assertEquals(Money(17_850_00), CertificateSchedule.payoutAmount(q))
        assertEquals(12, CertificateSchedule.payoutCount(q))
        val y = nbe.copy(payout = PayoutFrequency.ANNUAL)
        assertEquals(Money(71_000_00), CertificateSchedule.payoutAmount(y))
        assertEquals(listOf(d("2027-09-01"), d("2028-09-01"), d("2029-09-01")), CertificateSchedule.payoutDates(y))
        val m = CertificateTerms(Money(100_000_00), 2200, d("2026-01-15"), 18, PayoutFrequency.AT_MATURITY)
        assertEquals(listOf(d("2027-07-15")), CertificateSchedule.payoutDates(m))
        assertEquals(Money(33_000_00), CertificateSchedule.payoutAmount(m))
        assertEquals(Money(33_000_00), CertificateSchedule.totalInterest(m))
    }

    @Test fun startOn31stFollowsMonthEndsAndReturns() {
        val t = nbe.copy(start = d("2027-01-31"), termMonths = 3)
        assertEquals(listOf(d("2027-02-28"), d("2027-03-31"), d("2027-04-30")), CertificateSchedule.payoutDates(t))
        val leap = nbe.copy(start = d("2027-12-31"), termMonths = 2)
        assertEquals(listOf(d("2028-01-31"), d("2028-02-29")), CertificateSchedule.payoutDates(leap))
    }

    @Test fun termNotDivisibleByPeriodRoundsDown() {
        val t = nbe.copy(termMonths = 13, payout = PayoutFrequency.QUARTERLY)
        assertEquals(4, CertificateSchedule.payoutCount(t))
    }

    @Test fun zeroOrMissingTermsGiveNothing() {
        assertEquals(Money.ZERO, CertificateSchedule.payoutAmount(nbe.copy(rateBps = 0)))
        assertEquals(0, CertificateSchedule.payoutCount(nbe.copy(termMonths = 0)))
        assertEquals(emptyList<LocalDate>(), CertificateSchedule.payoutDates(nbe.copy(termMonths = 0)))
    }

    @Test fun progressAndMonthsLeft() {
        assertEquals(0, CertificateSchedule.progressPercent(nbe, d("2026-08-01")))
        assertEquals(100, CertificateSchedule.progressPercent(nbe, d("2030-01-01")))
        assertEquals(32L, CertificateSchedule.monthsLeft(nbe, d("2026-12-20")))
        assertEquals(0L, CertificateSchedule.monthsLeft(nbe, d("2030-01-01")))
    }

    private val rates = Rates(mapOf("USD" to 54_30, "GOLD21" to 5_785_00, "GOLD24" to 6_611_00))

    private val sample = listOf(
        HoldingInput("c", HoldingKind.CERTIFICATE, "EGP", Money(400_000_00), principal = Money(400_000_00)),
        HoldingInput("g", HoldingKind.GOLD, "GOLD21", Money(80_000_00), amountMinor = 15_00),
        HoldingInput("u", HoldingKind.FOREIGN_CURRENCY, "USD", Money(100_000_00), amountMinor = 2_000_00),
        // 2,912.5 units at EGP 41.20.
        HoldingInput("f", HoldingKind.FUND, "EGP", Money(118_000_00), unitsMicro = 2_912_500_000, priceMicro = 41_200_000),
        HoldingInput("m", HoldingKind.MONEY_MARKET, "EGP", Money(150_000_00), unitsMicro = 1_000_000_000, priceMicro = null),
    )

    @Test fun valuesEachKindInEgp() {
        assertEquals(Money(400_000_00), Portfolio.value(sample[0], rates))
        assertEquals(Money(86_775_00), Portfolio.value(sample[1], rates))
        assertEquals(Money(108_600_00), Portfolio.value(sample[2], rates))
        assertEquals(Money(119_995_00), Portfolio.value(sample[3], rates))
        assertNull(Portfolio.value(sample[4], rates))
        assertNull(Portfolio.value(sample[1], Rates.NONE))
    }

    @Test fun summaryLeavesUnpricedOutOfTotalAndGain() {
        val s = Portfolio.summarize(sample, rates)
        assertEquals(Money(400_000_00 + 86_775_00 + 108_600_00 + 119_995_00), s.total)
        assertEquals(Money(400_000_00 + 80_000_00 + 100_000_00 + 118_000_00), s.costOfValued)
        assertEquals(Money(17_370_00), s.gain)
        assertEquals(1, s.unpriced)
        assertEquals(100, s.buckets.sumOf { it.percent })
        assertEquals(listOf(Bucket.CERTIFICATES, Bucket.GOLD, Bucket.FOREIGN_CURRENCY, Bucket.STOCKS_AND_FUNDS), s.buckets.map { it.bucket })
    }

    @Test fun nativeAmountsKeepEachCurrencyApart() {
        val n = Portfolio.native(sample).associate { it.currency to it.amountMinor }
        assertEquals(400_000_00L + 119_995_00L, n["EGP"])
        assertEquals(2_000_00L, n["USD"])
        assertEquals(15_00L, n["GOLD21"])
        assertNull(n["GOLD24"])
    }

    @Test fun distributeAlwaysSumsTo100() {
        assertEquals(listOf(34, 33, 33), Portfolio.distribute(listOf(1, 1, 1)))
        assertEquals(listOf(0, 0), Portfolio.distribute(listOf(0, 0)))
        assertEquals(100, Portfolio.distribute(listOf(600, 150, 113, 108, 120)).sum())
    }
}

class ScaledParserTest {
    @Test fun parsesUnitsAndPricesWithSixDecimals() {
        assertEquals(2_912_500_000L, com.baytna.domain.money.MoneyParser.parseScaled("2,912.5", 6))
        assertEquals(152_081_200L, com.baytna.domain.money.MoneyParser.parseScaled("١٥٢٫٠٨١٢", 6))
        assertNull(com.baytna.domain.money.MoneyParser.parseScaled("1.1234567", 6))
        assertNull(com.baytna.domain.money.MoneyParser.parseScaled("abc", 6))
        assertEquals("2912.5", com.baytna.domain.money.MoneyParser.toEditableScaled(2_912_500_000L, 6))
        assertEquals("41.2", com.baytna.domain.money.MoneyParser.toEditableScaled(41_200_000L, 6))
    }
}
