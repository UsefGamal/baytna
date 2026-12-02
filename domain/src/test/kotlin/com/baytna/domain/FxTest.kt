package com.baytna.domain

import com.baytna.domain.finance.AccountActivityCalculator
import com.baytna.domain.finance.BalanceCalculator
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Fx
import com.baytna.domain.money.Money
import com.baytna.domain.money.Rates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FxTest {
    @Test fun convertsToAndFromEgpExactly() {
        // $12.34 at 48.50 EGP = 598.49 EGP (598.490 rounds half-even).
        assertEquals(598_49, Fx.toBase(12_34, CurrencyCode.USD, 48_50))
        // 2.5 g of 21K gold at 4,100 EGP/g = 10,250 EGP.
        assertEquals(10_250_00, Fx.toBase(2_50, CurrencyCode.GOLD21, 4_100_00))
        assertEquals(12_34, Fx.fromBase(598_49, CurrencyCode.USD, 48_50))
        assertEquals(1_000_00, Fx.toBase(1_000_00, CurrencyCode.EGP, 0))
        assertEquals(48_50L, Fx.impliedRate(100_00, CurrencyCode.USD, 4_850_00))
    }

    @Test fun ratesTreatEgpAsOneAndMissingRatesAsUnknown() {
        val rates = Rates(mapOf("USD" to 50_00L, "GOLD24" to 0L))
        assertEquals(100_00L, rates.toBase(100_00, "EGP"))
        assertEquals(5_000_00L, rates.toBase(100_00, "USD"))
        assertNull(rates.toBase(1_00, "GOLD24"))
        assertNull(rates.toBase(1_00, "XYZ"))
        assertEquals(2_00L, rates.convert(100_00, "EGP", "USD"))
        assertNull(rates.convert(1_00, "USD", "GOLD24"))
    }

    @Test fun crossCurrencyTransferCreditsTheDestinationAmount() {
        // 5,000 EGP from the bank bought 100 USD in the dollar account.
        val t = entry(TRANSFER, 5_000_00, account = "bank", destination = "usd").copy(destinationAmount = Money(100_00))
        val balances = BalanceCalculator.balances(mapOf("bank" to Money(10_000_00), "usd" to Money.ZERO), listOf(t))
        assertEquals(Money(5_000_00), balances["bank"])
        assertEquals(Money(100_00), balances["usd"])
        assertEquals(Money(100_00), AccountActivityCalculator.summarize("usd", listOf(t)).transfersIn)
    }

    @Test fun unknownCodesAreNull() {
        assertNull(CurrencyCode.of("BTC"))
        assertEquals(CurrencyCode.GOLD21, CurrencyCode.of("GOLD21"))
    }
}
