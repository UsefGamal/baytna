package com.baytna.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.backup.Backups
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.app.data.repo.TransactionInput
import com.baytna.app.data.repo.ValidationException
import com.baytna.app.data.sync.Records
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MultiCurrencyTest {
    private lateinit var db: BaytnaDatabase
    private lateinit var repo: BaytnaRepository

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, BaytnaDatabase::class.java).allowMainThreadQueries().build()
        repo = BaytnaRepository(db)
    }

    @After fun tearDown() = db.close()

    private fun input(type: TransactionType, minor: Long, account: String, me: String, category: String? = null,
                      destination: String? = null, base: Money? = null, received: Money? = null) = TransactionInput(
        type = type, amount = Money(minor), accountId = account, destinationAccountId = destination, categoryId = category,
        paidByUserId = me, ownership = Ownership.SHARED, personalOwnerUserId = null, occurredAt = 1_800_000_000_000L,
        note = "", originalTransactionId = null, actorUserId = me, baseAmount = base, destinationAmount = received,
    )

    @Test fun foreignAccountsKeepTheirCurrencyAndFiguresAreInEgp() = runTest {
        val me = repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Bank", AccountType.BANK, 10_000_00)), "en"))
        var s = repo.observeSnapshot().first()!!
        val h = s.household.id
        val bank = s.accounts.single().id
        val food = s.categories.first { it.type == CategoryType.EXPENSE && it.isActive }.id

        // No rate yet: a USD expense cannot be counted in EGP.
        val usd = repo.saveAccount(h, null, null, "Dollars", AccountType.SAVINGS, 0, true, null, currency = "USD")
        try {
            repo.saveTransaction(input(TransactionType.EXPENSE, 10_00, usd, me, food))
            fail("expected MISSING_RATE")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.MISSING_RATE in e.errors)
        }

        repo.setExchangeRate(h, "USD", 50_00)
        // 5,000 EGP bought 100 USD at the bank's rate, not ours.
        repo.saveTransaction(input(TransactionType.TRANSFER, 5_000_00, bank, me, destination = usd, received = Money(100_00)))
        // A 10 USD expense counts as 500 EGP at the rate when it was saved.
        val spent = repo.saveTransaction(input(TransactionType.EXPENSE, 10_00, usd, me, food))

        s = repo.observeSnapshot().first()!!
        assertEquals(Money(90_00), s.balances[usd])
        assertEquals(Money(5_000_00), s.balances[bank])
        assertEquals(Money(4_500_00), s.balanceInBase(usd))
        assertEquals(Money(9_500_00), s.totalBalance)
        val tx = s.transactions.first { it.id == spent }
        assertEquals("USD", tx.currency)
        assertEquals(500_00L, tx.baseAmountMinor)
        assertEquals(Money(500_00), CashFlowCalculator.summarize(s.ledger).expenses)

        // A new rate changes the EGP value of balances, not of saved transactions.
        repo.setExchangeRate(h, "USD", 60_00)
        s = repo.observeSnapshot().first()!!
        assertEquals(Money(5_400_00), s.balanceInBase(usd))
        assertEquals(Money(500_00), CashFlowCalculator.summarize(s.ledger).expenses)

        // The rate syncs as its own record, and the new transaction fields are in the payload.
        val ops = db.outboxDao().getAll()
        val rateOps = ops.filter { it.entityType == Records.RATE }
        assertEquals(2, rateOps.size)
        assertEquals(6000L, JSONObject(rateOps.last().payload).getLong("rateMinor"))
        val txPayload = JSONObject(ops.last { it.entityType == Records.TRANSACTION && it.entityId == spent }.payload)
        assertEquals(500_00L, txPayload.getLong("baseAmountMinor"))
        assertEquals(tx, Records.transaction(txPayload).copy(syncState = tx.syncState))

        // EGP rows carry no EGP value of their own.
        assertNull(s.transactions.first { it.type == TransactionType.TRANSFER }.baseAmountMinor)

        // Backups carry the rates.
        val backups = Backups(db)
        val parsed = backups.read(backups.export())
        assertEquals(1, parsed.rates.size)
    }
}
