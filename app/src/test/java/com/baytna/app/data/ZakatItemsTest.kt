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
import com.baytna.app.data.repo.zakatAssets
import com.baytna.app.data.repo.zakatDebts
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.PayoutFrequency
import com.baytna.domain.invest.RateType
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import com.baytna.domain.zakat.ZakatKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ZakatItemsTest {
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

    @Test fun investedMoneyCountsOnceAndCardsAreDebts() = runTest {
        repo.createHousehold(HouseholdSetup("Home", "A", "B", listOf(AccountSetup("Bank", AccountType.BANK, 10_000_00)), "en"))
        val start = repo.observeSnapshot().first()!!
        val h = start.household.id
        val bank = start.accounts.single().id
        val savings = repo.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 100_000_00, true, null)
        val card = repo.saveAccount(h, null, null, "Card", AccountType.CREDIT_CARD, -3_000_00, true, null)
        val cert = CertificateDraft("NBE", 2000, RateType.FIXED, LocalDate.of(2026, 1, 10), 12, PayoutFrequency.MONTHLY, bank)
        val certId = invest.save(h, HoldingDraft(kind = HoldingKind.CERTIFICATE, name = "Cert", accountId = savings,
            cost = Money(60_000_00), principal = Money(60_000_00), certificate = cert))
        val goldId = invest.save(h, HoldingDraft(kind = HoldingKind.GOLD, name = "Gold", accountId = savings,
            currency = "GOLD21", cost = Money(30_000_00), amountMinor = 10_00))

        // No gold price yet: the gold is listed without a value, and its cost is not counted as cash.
        assertNull(repo.observeSnapshot().first()!!.zakatAssets(invest.observeHoldings(h).first()).single { it.id == goldId }.value)

        repo.setExchangeRate(h, "GOLD21", 4_000_00)
        val snapshot = repo.observeSnapshot().first()!!
        val assets = snapshot.zakatAssets(invest.observeHoldings(h).first()).associateBy { it.id }
        assertEquals(setOf(bank, savings, certId, goldId), assets.keys)
        assertEquals(Money(10_000_00), assets.getValue(savings).value)
        assertEquals(ZakatKind.EVERYDAY, assets.getValue(bank).kind)
        assertEquals(Money(60_000_00), assets.getValue(certId).value)
        assertEquals(Money(12_000_00), assets.getValue(certId).yearlyInterest)
        assertEquals(Money(40_000_00), assets.getValue(goldId).value)

        val debt = snapshot.zakatDebts(emptyList(), emptyList(), emptyList()).single()
        assertEquals(card, debt.id)
        assertEquals(Money(3_000_00), debt.amount)
    }
}
