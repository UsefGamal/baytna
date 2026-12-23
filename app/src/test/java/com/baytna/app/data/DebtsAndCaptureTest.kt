package com.baytna.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.DraftStatus
import com.baytna.app.data.prefs.SettingsStore
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.CaptureChannel
import com.baytna.app.data.repo.CaptureRepository
import com.baytna.app.data.repo.DebtRepository
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.app.data.repo.ValidationException
import com.baytna.app.data.repo.noonCairo
import com.baytna.app.data.sync.Records
import com.baytna.app.notify.Reminders
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.Frequency
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
class DebtsAndCaptureTest {
    private lateinit var context: Context
    private lateinit var db: BaytnaDatabase
    private lateinit var repo: BaytnaRepository
    private lateinit var debts: DebtRepository
    private lateinit var capture: CaptureRepository
    private var clock = 1_800_000_000_000L

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BaytnaDatabase::class.java).allowMainThreadQueries().build()
        repo = BaytnaRepository(db)
        debts = DebtRepository(db, repo)
        capture = CaptureRepository(db, now = { clock })
    }

    @After fun tearDown() = db.close()

    private suspend fun household(): Pair<String, String> {
        val me = repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Cash", AccountType.CASH, 1_000_00)), "en"))
        return repo.observeSnapshot().first()!!.household.id to me
    }

    private suspend fun expectError(error: ValidationError, block: suspend () -> Unit) {
        try {
            block()
            fail("expected $error")
        } catch (e: ValidationException) {
            assertTrue(e.errors.toString(), error in e.errors)
        }
    }

    @Test fun debtRepaymentsSyncAndCannotOverpay() = runTest {
        val (h, me) = household()
        val balanceBefore = repo.observeSnapshot().first()!!.totalBalance
        val id = debts.saveDebt(h, null, null, "Ahmed", DebtDirection.LENT, Money(1_000_00), null, "", LocalDate.of(2026, 11, 1), null)
        debts.addPayment(id, Money(400_00), me, "", noonCairo(LocalDate.of(2026, 11, 20)))
        expectError(ValidationError.PAYMENT_EXCEEDS_REMAINING) { debts.addPayment(id, Money(700_00), me, "", noonCairo(LocalDate.of(2026, 11, 21))) }
        expectError(ValidationError.PAYMENT_EXCEEDS_REMAINING) {
            debts.saveDebt(h, id, 1, "Ahmed", DebtDirection.LENT, Money(300_00), null, "", LocalDate.of(2026, 11, 1), null)
        }
        // Debts are planning records: balances do not move.
        assertEquals(balanceBefore, repo.observeSnapshot().first()!!.totalBalance)
        val types = db.outboxDao().getAll().map { it.entityType }
        assertTrue(Records.DEBT in types && Records.DEBT_PAYMENT in types)
        val p = debts.observePayments(h).first().single()
        debts.deletePayment(p.id, p.version)
        assertTrue(debts.observePayments(h).first().isEmpty())
        val d = debts.observeDebts(h).first().single()
        debts.deleteDebt(d.id, d.version)
        assertTrue(debts.observeDebts(h).first().isEmpty())
    }

    @Test fun gameyaRoundsAndValidation() = runTest {
        val (h, _) = household()
        expectError(ValidationError.INVALID_GAMEYA) {
            debts.saveGameya(h, null, null, "Work", Money(1_000_00), 5, 6, Frequency.MONTHLY, LocalDate.of(2026, 10, 1), null, "")
        }
        val id = debts.saveGameya(h, null, null, "Work", Money(1_000_00), 10, 4, Frequency.MONTHLY, LocalDate.of(2026, 10, 1), null, "")
        debts.setRoundPaid(id, 1, 1, true)
        debts.setRoundPaid(id, 2, 2, true)
        val g = debts.observeGameyas(h).first().single()
        assertEquals("1,2", g.paidRounds)
        debts.setPayoutReceived(id, g.version, true)
        assertTrue(debts.observeGameyas(h).first().single().payoutReceived)
    }

    @Test fun debtAndGameyaReminders() = runTest {
        val (h, _) = household()
        val today = LocalDate.of(2026, 12, 2)
        debts.saveDebt(h, null, null, "Ahmed", DebtDirection.LENT, Money(500_00), null, "", today.minusDays(30), today.minusDays(1))
        debts.saveDebt(h, null, null, "Later", DebtDirection.BORROWED, Money(500_00), null, "", today, today.plusDays(20))
        debts.saveGameya(h, null, null, "Work", Money(1_000_00), 10, 3, Frequency.MONTHLY, LocalDate.of(2026, 10, 2), null, "")
        val keys = Reminders(context, repo, SettingsStore(context), debts).compute(today).map { it.key }
        assertTrue(keys.toString(), keys.any { it.startsWith("debt:") && it.contains(":late:") })
        assertEquals(1, keys.count { it.startsWith("debt:") })
        // Round 3 (Dec 2) is today and unpaid, and it is our turn.
        assertTrue(keys.toString(), keys.any { it.contains(":round:3:today") })
        assertTrue(keys.toString(), keys.any { it.endsWith(":turn") })
    }

    @Test fun alertsBecomeLocalDraftsOnly() = runTest {
        val (h, _) = household()
        val sms = "Your credit card ending with 1234 was charged for EGP 1,250.00 at CARREFOUR MAADI on 02/12/26"
        // Unknown senders are ignored; known banks become drafts; the same alert again is a duplicate.
        assertNull(capture.capture(sms, CaptureChannel.SMS, sender = "+201001234567"))
        val id = capture.capture(sms, CaptureChannel.SMS, sender = "CIB", receivedAt = clock)
        assertNotNull(id)
        assertNull(capture.capture(sms, CaptureChannel.NOTIFICATION, packageName = "com.cibeg.mobile", receivedAt = clock + 60_000))
        // Shared text needs no known sender.
        assertNotNull(capture.capture("You have received EGP 750.00 from Ahmed Ali via InstaPay.", CaptureChannel.SHARE))
        assertNull(capture.capture("Your OTP is 123456", CaptureChannel.SHARE))

        val drafts = capture.observePending(h).first()
        assertEquals(2, drafts.size)
        val d = drafts.first { it.id == id }
        assertEquals(125_000L, d.amountMinor)
        assertEquals("CARREFOUR MAADI", d.counterparty)
        assertEquals("1234", d.last4)

        capture.dismiss(id!!)
        val dismissed = capture.get(id)!!
        assertEquals(DraftStatus.DISMISSED, dismissed.status)
        assertNull(dismissed.rawText)
        // Alert text never goes into the sync outbox.
        assertTrue(db.outboxDao().getAll().none { it.payload.contains("CARREFOUR") })
    }

    @Test fun certificateInterestAndThndrFillsBecomeInvestmentDrafts() = runTest {
        val (h, _) = household()
        val invest = com.baytna.app.data.repo.InvestRepository(db, repo)
        val cash = repo.observeSnapshot().first()!!.accounts.single().id
        val savings = repo.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 0, true, null)
        val cert = invest.save(h, com.baytna.app.data.repo.HoldingDraft(
            kind = com.baytna.domain.invest.HoldingKind.CERTIFICATE, name = "NBE 3y", accountId = savings, principal = Money(400_000_00),
            certificate = com.baytna.app.data.repo.CertificateDraft("NBE", 1775, com.baytna.domain.invest.RateType.FIXED,
                LocalDate.of(2026, 1, 10), 36, com.baytna.domain.invest.PayoutFrequency.MONTHLY, cash),
        ))
        val stock = invest.save(h, com.baytna.app.data.repo.HoldingDraft(
            kind = com.baytna.domain.invest.HoldingKind.STOCK, name = "CIB", accountId = savings, unitsMicro = 10_000_000, symbol = "COMI",
        ))

        // 400,000 at 17.75% pays 5,916.67 a month.
        val payout = capture.capture("Certificate interest of EGP 5,916.67 has been credited to your account ***1234", CaptureChannel.SMS,
            sender = "NBE", receivedAt = clock)!!
        val p = db.captureDao().get(payout)!!
        assertEquals("CERTIFICATE_PAYOUT", p.kind)
        assertEquals(cert, p.holdingId)
        assertEquals(5_916_67L, p.amountMinor)

        val fill = capture.capture("Your buy order of 100 COMI shares at EGP 82.50 has been executed.", CaptureChannel.NOTIFICATION,
            packageName = "com.thndr.app", receivedAt = clock)!!
        val f = db.captureDao().get(fill)!!
        assertEquals("BROKER_FILL", f.kind)
        assertEquals("BUY", f.direction)
        assertEquals(stock, f.holdingId)
        assertEquals(100_000_000L, f.unitsMicro)
        assertEquals(82_500_000L, f.priceMicro)
        // The same notice twice is one draft; other Thndr notices are not drafts.
        assertNull(capture.capture("Your buy order of 100 COMI shares at EGP 82.50 has been executed.", CaptureChannel.NOTIFICATION,
            packageName = "com.thndr.app", receivedAt = clock + 1_000))
        assertNull(capture.capture("Your deposit of EGP 5,000 has been received", CaptureChannel.NOTIFICATION, packageName = "com.thndr.app"))
    }
}
