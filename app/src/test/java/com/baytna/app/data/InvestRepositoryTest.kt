package com.baytna.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.CertificateDraft
import com.baytna.app.data.repo.HoldingDraft
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.app.data.repo.InvestRepository
import com.baytna.app.data.repo.Payloads
import com.baytna.app.data.repo.ValidationException
import com.baytna.app.data.repo.toInput
import com.baytna.app.data.sync.Records
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.PayoutFrequency
import com.baytna.domain.invest.RateType
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Frequency
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class InvestRepositoryTest {
    private lateinit var db: BaytnaDatabase
    private lateinit var repo: BaytnaRepository
    private lateinit var invest: InvestRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaytnaDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = BaytnaRepository(db)
        invest = InvestRepository(db, repo)
    }

    @After fun tearDown() = db.close()

    private suspend fun expectError(error: ValidationError, block: suspend () -> Unit) {
        try {
            block()
            fail("expected $error")
        } catch (e: ValidationException) {
            assertTrue(e.errors.toString(), error in e.errors)
        }
    }

    @Test fun certificateCreatesPayoutRuleAndNeverTouchesBalances() = runTest {
        repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Bank", AccountType.BANK, 1_000_00)), "en"))
        val h = repo.observeSnapshot().first()!!.household.id
        val bank = repo.observeSnapshot().first()!!.accounts.single().id
        val savings = repo.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 0, true, null)
        val cert = CertificateDraft("NBE", 1775, RateType.FIXED, LocalDate.of(2026, 1, 10), 36, PayoutFrequency.MONTHLY, bank)
        val draft = HoldingDraft(kind = HoldingKind.CERTIFICATE, name = "NBE 3y", accountId = savings,
            cost = Money(400_000_00), principal = Money(400_000_00), certificate = cert)

        // Holdings live only in Savings accounts, so old phones can never count them as spendable.
        expectError(ValidationError.ACCOUNT_REQUIRED) { invest.save(h, draft.copy(accountId = bank)) }

        val before = repo.observeSnapshot().first()!!.transactions
        val id = invest.save(h, draft)
        val holding = db.investDao().get(id)!!
        val rule = db.planningDao().getRule(holding.recurringRuleId!!)!!
        assertEquals(591_667L, rule.amountMinor)
        assertEquals(bank, rule.accountId)
        assertEquals(Frequency.MONTHLY, rule.frequency)
        assertEquals("2026-02-10", rule.nextDueDate)
        assertEquals("2029-01-10", rule.endDate)
        assertEquals(before, repo.observeSnapshot().first()!!.transactions)

        // Synced payload reads back to the same row.
        assertEquals(holding, Records.holding(JSONObject(Payloads.of(holding))))

        invest.close(id, holding.version)
        assertNotNull(db.investDao().get(id)!!.closedAt)
        assertFalse(db.planningDao().getRule(rule.id)!!.isActive)

        val closed = db.investDao().get(id)!!
        invest.delete(id, closed.version)
        assertTrue(invest.observeHoldings(h).first().isEmpty())
    }

    @Test fun fundPriceCanBeSetButCertificatesHaveNoPrice() = runTest {
        repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Bank", AccountType.BANK, 0)), "en"))
        val h = repo.observeSnapshot().first()!!.household.id
        val savings = repo.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 0, true, null)
        val id = invest.save(h, HoldingDraft(kind = HoldingKind.MONEY_MARKET, name = "Azimut", accountId = savings,
            cost = Money(10_000_00), unitsMicro = 500_000_000))
        val fund = db.investDao().get(id)!!
        assertNull(fund.priceMicro)
        assertNull(fund.recurringRuleId)
        invest.setPrice(id, 21_500_000, fund.version)
        assertEquals(21_500_000L, db.investDao().get(id)!!.priceMicro)
        expectError(ValidationError.AMOUNT_NOT_POSITIVE) { invest.setPrice(id, 0, fund.version + 1) }
    }

    @Test fun stockTickerFillsAndScreenshotPrices() = runTest {
        repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Bank", AccountType.BANK, 1_000_00)), "en"))
        val h = repo.observeSnapshot().first()!!.household.id
        val savings = repo.saveAccount(h, null, null, "Thndr", AccountType.SAVINGS, 0, true, null)
        val id = invest.save(h, HoldingDraft(kind = HoldingKind.STOCK, name = "CIB", accountId = savings,
            unitsMicro = 100_000_000, priceMicro = 80_000_000, cost = Money(8_000_00), symbol = " comi.ca "))
        assertEquals("COMI", db.investDao().get(id)!!.symbol)
        assertEquals(listOf("COMI"), invest.tickers(h))
        // The ticker syncs with the holding.
        assertEquals("COMI", Records.holding(JSONObject(Payloads.of(db.investDao().get(id)!!))).symbol)

        // A filled buy adds units and cost; the fill price becomes the latest price.
        invest.applyFill(id, com.baytna.domain.invest.FillSide.BUY, 50_000_000, 82_000_000, db.investDao().get(id)!!.version)
        var s = db.investDao().get(id)!!
        assertEquals(150_000_000L, s.unitsMicro)
        assertEquals(8_000_00L + 4_100_00L, s.costMinor)
        assertEquals(82_000_000L, s.priceMicro)

        // A sale takes out average cost.
        invest.applyFill(id, com.baytna.domain.invest.FillSide.SELL, 75_000_000, 90_000_000, s.version)
        s = db.investDao().get(id)!!
        assertEquals(75_000_000L, s.unitsMicro)
        assertEquals(6_050_00L, s.costMinor)

        // A screenshot sets units and price.
        invest.applySnapshot(id, 80_000_000, 85_500_000, s.version)
        s = db.investDao().get(id)!!
        assertEquals(80_000_000L, s.unitsMicro)
        assertEquals(85_500_000L, s.priceMicro)

        // A newer automatic price wins over the typed one; a newer typed one wins back.
        val auto = mapOf("COMI" to com.baytna.domain.invest.AutoPrice(90_000_000, "Yahoo Finance", s.priceUpdatedAt!! + 1))
        assertEquals(90_000_000L, s.toInput(auto)?.priceMicro)
        assertEquals(85_500_000L, s.copy(priceUpdatedAt = s.priceUpdatedAt!! + 2).toInput(auto)?.priceMicro)

        // A fill with no matching holding can start one.
        val newId = invest.createFromFill(h, savings, "TMGH", "TMGH", 10_000_000, 55_000_000)
        val created = db.investDao().get(newId)!!
        assertEquals("TMGH", created.symbol)
        assertEquals(550_00L, created.costMinor)
    }
}
