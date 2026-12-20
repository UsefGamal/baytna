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
}
