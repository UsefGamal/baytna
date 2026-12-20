package com.baytna.domain

import com.baytna.domain.capture.InvestAlerts
import com.baytna.domain.invest.EgxSymbols
import com.baytna.domain.invest.FillSide
import com.baytna.domain.invest.Fills
import com.baytna.domain.invest.HoldingMatcher
import com.baytna.domain.invest.HoldingPriceSource
import com.baytna.domain.invest.OcrLine
import com.baytna.domain.invest.ScreenshotParser
import com.baytna.domain.invest.StockPricing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class StocksAndImportTest {

    // ---- tickers and prices ----

    @Test fun normalizesTickers() {
        assertEquals("COMI", EgxSymbols.normalize(" comi "))
        assertEquals("COMI", EgxSymbols.normalize("COMI.CA"))
        assertEquals("COMI", EgxSymbols.normalize("EGX:COMI"))
        assertEquals(EgxSymbols.EGX30, EgxSymbols.normalize("egx30"))
        assertEquals("COMI.CA", EgxSymbols.yahoo("COMI"))
        assertEquals("^CASE30", EgxSymbols.yahoo(EgxSymbols.EGX30))
        assertEquals("EGX:COMI", EgxSymbols.key("COMI"))
        assertNull(EgxSymbols.normalize("Commercial bank"))
        assertNull(EgxSymbols.normalize(""))
    }

    @Test fun newestStockPriceWins() {
        val typedNewer = StockPricing.choose(80_000_000, 2_000, 82_000_000, 1_000)
        assertEquals(HoldingPriceSource.TYPED, typedNewer.source)
        assertEquals(80_000_000L, typedNewer.priceMicro)
        val autoNewer = StockPricing.choose(80_000_000, 1_000, 82_000_000, 2_000)
        assertEquals(HoldingPriceSource.AUTO, autoNewer.source)
        assertEquals(HoldingPriceSource.AUTO, StockPricing.choose(null, null, 82_000_000, 2_000).source)
        assertEquals(HoldingPriceSource.TYPED, StockPricing.choose(80_000_000, null, null, null).source)
        assertEquals(HoldingPriceSource.NONE, StockPricing.choose(null, null, null, null).source)
    }

    @Test fun microAndValue() {
        assertEquals(82_350_000L, StockPricing.micro(BigDecimal("82.35")))
        assertNull(StockPricing.micro(BigDecimal.ZERO))
        // 100 shares at EGP 82.35 = EGP 8,235.00
        assertEquals(823_500L, StockPricing.valueMinor(100_000_000, 82_350_000))
        assertEquals(82_350_000L, StockPricing.priceFromValue(823_500, 100_000_000))
        assertNull(StockPricing.priceFromValue(823_500, 0))
    }

    @Test fun fillsMoveUnitsAndCost() {
        val bought = Fills.apply(100_000_000, 800_000, FillSide.BUY, 50_000_000, 82_000_000)
        assertEquals(150_000_000L, bought.unitsMicro)
        assertEquals(800_000L + 410_000L, bought.costMinor)
        val sold = Fills.apply(100_000_000, 800_000, FillSide.SELL, 25_000_000, 90_000_000)
        assertEquals(75_000_000L, sold.unitsMicro)
        assertEquals(600_000L, sold.costMinor)
        val oversold = Fills.apply(10_000_000, 100_000, FillSide.SELL, 50_000_000, null)
        assertEquals(0L, oversold.unitsMicro)
        assertEquals(0L, oversold.costMinor)
    }

    // ---- certificate interest ----

    @Test fun detectsCertificateInterest() {
        assertTrue(InvestAlerts.isCertificatePayout("تم إضافة عائد شهادة بمبلغ 1,479.17 جنيه إلى حسابكم رقم ***1234"))
        assertTrue(InvestAlerts.isCertificatePayout("Certificate interest of EGP 1,479.17 has been credited to your account"))
        assertTrue(InvestAlerts.isCertificatePayout("Time deposit interest EGP 500 credited"))
        assertFalse(InvestAlerts.isCertificatePayout("EGP 1,479.17 credited to your account from AHMED"))
        assertFalse(InvestAlerts.isCertificatePayout("Your certificate was issued"))
    }

    @Test fun matchesPayoutToCertificate() {
        val today = LocalDate.of(2026, 12, 20)
        val c = listOf(
            InvestAlerts.PayoutCandidate("a", 147_917, LocalDate.of(2026, 12, 21)),
            InvestAlerts.PayoutCandidate("b", 500_000, LocalDate.of(2026, 12, 20)),
            InvestAlerts.PayoutCandidate("c", 147_917, LocalDate.of(2027, 3, 1)),
        )
        assertEquals("a", InvestAlerts.matchPayout(147_917, today, c))
        assertEquals("b", InvestAlerts.matchPayout(499_000, today, c)) // within 1%
        assertNull(InvestAlerts.matchPayout(300_000, today, c))
    }

    // ---- broker fills ----

    @Test fun parsesEnglishBuyFill() {
        val f = InvestAlerts.parseFill("Your buy order of 100 COMI shares at EGP 82.50 has been executed.")!!
        assertEquals(FillSide.BUY, f.side)
        assertEquals(100_000_000L, f.unitsMicro)
        assertEquals(82_500_000L, f.priceMicro)
        assertEquals("COMI", f.symbol)
    }

    @Test fun parsesSellFillWithNameAndTicker() {
        val f = InvestAlerts.parseFill("Order filled: you sold 25 shares of Talaat Moustafa Group (TMGH) @ 55.20 EGP")!!
        assertEquals(FillSide.SELL, f.side)
        assertEquals(25_000_000L, f.unitsMicro)
        assertEquals(55_200_000L, f.priceMicro)
        assertEquals("TMGH", f.symbol)
    }

    @Test fun parsesArabicFill() {
        val f = InvestAlerts.parseFill("تم تنفيذ أمر شراء ١٠٠ سهم COMI بسعر ٨٢٫٥٠ جنيه")!!
        assertEquals(FillSide.BUY, f.side)
        assertEquals(100_000_000L, f.unitsMicro)
        assertEquals(82_500_000L, f.priceMicro)
        assertEquals("COMI", f.symbol)
    }

    @Test fun partialFillTakesFilledUnits() {
        val f = InvestAlerts.parseFill("Your buy order for COMI was partially filled: 30 of 100 shares at EGP 80")!!
        assertEquals(30_000_000L, f.unitsMicro)
    }

    @Test fun ignoresOrdersNotFilled() {
        assertNull(InvestAlerts.parseFill("Your buy order of 100 COMI shares has been placed"))
        assertNull(InvestAlerts.parseFill("Your buy order of 100 COMI shares was cancelled"))
        assertNull(InvestAlerts.parseFill("Your deposit of EGP 5,000 has been received"))
        assertTrue(InvestAlerts.isBroker("com.thndr.app", ""))
        assertFalse(InvestAlerts.isBroker("com.cib.mobile", "EGP 10 debited"))
    }

    // ---- screenshots ----

    private fun lines(vararg rows: String): List<OcrLine> = rows.mapIndexed { i, r ->
        // "left | right" puts two boxes on the same row.
        val parts = r.split(" | ")
        parts.mapIndexed { j, p -> OcrLine(p, j * 500, i * 60, j * 500 + 400, i * 60 + 40) }
    }.flatten()

    @Test fun readsThndrStyleList() {
        val read = ScreenshotParser.parse(lines(
            "Portfolio",
            "Total value | EGP 25,480.00",
            "COMI",
            "Commercial International Bank",
            "100 Shares | EGP 8,250.00",
            "+250.00 (3.1%)",
            "AZM Money Market Fund",
            "Units | 1,200.5",
            "NAV | 14.2500",
            "Market value | 17,107.13",
        ))
        assertEquals(2, read.size)
        val comi = read[0]
        assertEquals("COMI", comi.symbol)
        assertEquals("Commercial International Bank", comi.name)
        assertEquals(100_000_000L, comi.unitsMicro)
        assertEquals(825_000L, comi.valueMinor)
        assertEquals(82_500_000L, comi.priceMicro)
        val fund = read[1]
        assertEquals("AZM Money Market Fund", fund.name)
        assertEquals(1_200_500_000L, fund.unitsMicro)
        assertEquals(14_250_000L, fund.priceMicro)
        assertEquals(1_710_713L, fund.valueMinor)
    }

    @Test fun readsLabelsAboveValuesAndArabic() {
        val read = ScreenshotParser.parse(lines(
            "صندوق بنك مصر النقدي",
            "عدد الوثائق | سعر الوثيقة",
            "٢٥٠ | ١٨٫٧٥",
        ))
        assertEquals(1, read.size)
        assertEquals("صندوق بنك مصر النقدي", read[0].name)
        assertEquals(250_000_000L, read[0].unitsMicro)
        assertEquals(18_750_000L, read[0].priceMicro)
        assertEquals(468_750L, read[0].valueMinor)
    }

    @Test fun skipsReturnsAndAverageCost() {
        val read = ScreenshotParser.parse(lines(
            "Gold ETF",
            "Units 50",
            "Avg. cost 30.00",
            "Return +12.5%",
            "Value EGP 1,750.00",
        ))
        assertEquals(1, read.size)
        assertEquals(50_000_000L, read[0].unitsMicro)
        assertEquals(175_000L, read[0].valueMinor)
        assertEquals(35_000_000L, read[0].priceMicro)
    }

    @Test fun nothingReadFromUnrelatedScreen() {
        assertTrue(ScreenshotParser.parse(lines("Settings", "Dark mode", "Language | English")).isEmpty())
    }

    @Test fun matchesNamesAndTickers() {
        val c = listOf(
            HoldingMatcher.Candidate("1", "AZM money market", null),
            HoldingMatcher.Candidate("2", "CIB shares", "COMI"),
            HoldingMatcher.Candidate("3", "Banque Misr cash fund", null),
        )
        assertEquals("2", HoldingMatcher.best("Commercial International Bank", "COMI", c))
        assertEquals("1", HoldingMatcher.best("AZM Money Market Fund", null, c))
        assertEquals("3", HoldingMatcher.best("Banque Misr Cash Fund", null, c))
        assertNull(HoldingMatcher.best("Fawry", null, c))
    }
}
