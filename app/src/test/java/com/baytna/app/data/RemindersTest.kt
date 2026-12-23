package com.baytna.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.prefs.Settings
import com.baytna.app.data.prefs.SettingsStore
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.CertificateDraft
import com.baytna.app.data.repo.DebtRepository
import com.baytna.app.data.repo.HoldingDraft
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.app.data.repo.InvestRepository
import com.baytna.app.data.repo.TransactionInput
import com.baytna.app.notify.ReminderTopic
import com.baytna.app.notify.Reminders
import com.baytna.app.ui.HIDDEN_AMOUNT
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.PayoutFrequency
import com.baytna.domain.invest.RateType
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.YearlyCostKind
import com.baytna.domain.zakat.ZakatDay
import com.baytna.domain.time.CAIRO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class RemindersTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: BaytnaDatabase
    private lateinit var repo: BaytnaRepository
    private lateinit var debts: DebtRepository
    private lateinit var invest: InvestRepository
    private lateinit var reminders: Reminders

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, BaytnaDatabase::class.java).allowMainThreadQueries().build()
        repo = BaytnaRepository(db)
        debts = DebtRepository(db, repo)
        invest = InvestRepository(db, repo)
        reminders = Reminders(context, repo, SettingsStore(context), debts, invest)
    }

    @After fun tearDown() = db.close()

    private suspend fun household(): String {
        repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Bank", AccountType.BANK, 0)), "en"))
        return repo.observeSnapshot().first()!!.household.id
    }

    private suspend fun spend(accountId: String, day: LocalDate, minor: Long) {
        val s = repo.observeSnapshot().first()!!
        repo.saveTransaction(
            TransactionInput(type = TransactionType.EXPENSE, amount = Money(minor), accountId = accountId, destinationAccountId = null,
                categoryId = s.categories.first { it.systemKey == "groceries" }.id, paidByUserId = s.members.first().id, ownership = Ownership.SHARED,
                personalOwnerUserId = null, occurredAt = day.atTime(12, 0).atZone(CAIRO).toInstant().toEpochMilli(), note = "",
                originalTransactionId = null, actorUserId = s.members.first().id),
        )
    }

    @Test fun aDebtIsAnnouncedAgainOnItsDayAndOpensItself() = runTest {
        val h = household()
        val due = LocalDate.of(2026, 12, 10)
        debts.saveDebt(h, null, null, "Ahmed", DebtDirection.BORROWED, Money(500_00), null, "", due.minusDays(30), due)
        val before = reminders.compute(due.minusDays(1)).single { it.key.startsWith("debt:") }
        val onDay = reminders.compute(due).single { it.key.startsWith("debt:") }
        assertTrue(before.key != onDay.key)
        assertTrue(onDay.route!!.startsWith("debt/"))
        assertTrue(before.title, before.title.contains("500"))
        val hidden = reminders.compute(due, Settings(hideAmounts = true)).single { it.key.startsWith("debt:") }
        assertTrue(hidden.title, HIDDEN_AMOUNT in hidden.title && "500" !in hidden.title)
    }

    @Test fun certificatesRemindBeforeTheyMature() = runTest {
        val h = household()
        val bank = repo.observeSnapshot().first()!!.accounts.single().id
        val savings = repo.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 0, true, null)
        invest.save(h, HoldingDraft(kind = HoldingKind.CERTIFICATE, name = "NBE 1y", accountId = savings, cost = Money(10_000_00),
            principal = Money(10_000_00),
            certificate = CertificateDraft("NBE", 1775, RateType.FIXED, LocalDate.of(2026, 1, 10), 12, PayoutFrequency.AT_MATURITY, bank)))
        suspend fun step(day: LocalDate) = reminders.compute(day).filter { it.topic == ReminderTopic.PLANNING }.map { it.key.substringAfterLast(':') }
        assertEquals(emptyList<String>(), step(LocalDate.of(2026, 12, 1)))
        assertEquals(listOf("30"), step(LocalDate.of(2026, 12, 20)))
        assertEquals(listOf("7"), step(LocalDate.of(2027, 1, 5)))
        assertEquals(listOf("0"), step(LocalDate.of(2027, 1, 10)))
    }

    @Test fun reviewsNeedEntriesAndTheWeekSurvivesAMissedSaturday() = runTest {
        household()
        val bank = repo.observeSnapshot().first()!!.accounts.single().id
        // 1 January 2027 opens a budget quarter; with nothing recorded there is nothing to review.
        assertTrue(reminders.compute(LocalDate.of(2027, 1, 1)).none { it.topic == ReminderTopic.REVIEWS })
        spend(bank, LocalDate.of(2026, 12, 16), 300_00)
        assertTrue(reminders.compute(LocalDate.of(2027, 1, 1)).any { it.key.startsWith("quarter:") })
        // The week of 12-18 December: Saturday the 19th to Monday the 21st share one key.
        val keys = (19..22).map { d -> reminders.compute(LocalDate.of(2026, 12, d)).firstOrNull { it.key.startsWith("week:") }?.key }
        assertEquals(listOf("week:2026-12-12", "week:2026-12-12", "week:2026-12-12", null), keys)
    }

    @Test fun planningFeaturesRemind() = runTest {
        val h = household()
        val bank = repo.observeSnapshot().first()!!.accounts.single().id
        val today = LocalDate.of(2026, 12, 10)
        repo.saveGoal(h, null, null, "School fees", 5_000_00, null, today.plusDays(20), icon = YearlyCostKind.SCHOOL.key)
        repo.saveGoal(h, null, null, "Car", 5_000_00, null, today.plusDays(90), icon = YearlyCostKind.CAR_INSURANCE.key)
        spend(bank, today, 100_00)
        val s = repo.observeSnapshot().first()!!
        repo.saveTransaction(
            TransactionInput(type = TransactionType.INCOME, amount = Money(50_00), accountId = bank, destinationAccountId = null,
                categoryId = s.categories.first { it.systemKey == "salary" }.id, paidByUserId = s.members.first().id, ownership = Ownership.SHARED,
                personalOwnerUserId = null, occurredAt = today.atTime(9, 0).atZone(CAIRO).toInstant().toEpochMilli(), note = "",
                originalTransactionId = null, actorUserId = s.members.first().id),
        )
        val prefs = Settings(zakatDay = ZakatDay.of(today.plusDays(7)))
        val planning = reminders.compute(today, prefs).filter { it.topic == ReminderTopic.PLANNING }
        assertEquals(1, planning.count { it.key.startsWith("yearly:") })
        assertTrue(planning.single { it.key.startsWith("yearly:") }.title.contains("School fees"))
        assertEquals("salary-day", planning.single { it.key.startsWith("salary:") }.route)
        assertEquals("forecast", planning.single { it.key.startsWith("short:") }.route)
        assertTrue(planning.single { it.key.startsWith("zakat:") }.key.endsWith(":7"))
        // The account stays short, but that is said once per salary.
        val short = planning.single { it.key.startsWith("short:") }.key
        assertEquals(short, reminders.compute(today.plusDays(1), prefs).single { it.key.startsWith("short:") }.key)
    }

    @Test fun budgetAlertsIgnoreSpendingFromSavings() = runTest {
        val h = household()
        val savings = repo.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 5_000_00, true, null)
        val groceries = repo.observeSnapshot().first()!!.categories.first { it.systemKey == "groceries" }.id
        val budget = repo.createMonthlyBudget(h, YearMonth.of(2026, 12), copyPrevious = false)
        repo.saveAllocation(budget, null, null, AllocationType.CATEGORY_LIMIT, groceries, 1_000_00, null)
        spend(savings, LocalDate.of(2026, 12, 5), 2_000_00)
        assertTrue(reminders.compute(LocalDate.of(2026, 12, 9)).none { it.topic == ReminderTopic.BUDGETS })
    }
}
