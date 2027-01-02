package com.baytna.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.monthStarts
import com.baytna.app.data.prefs.SettingsStore
import com.baytna.app.data.repo.AccountSetup
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.HouseholdSetup
import com.baytna.app.data.repo.RecurringInput
import com.baytna.app.data.repo.TransactionInput
import com.baytna.app.data.repo.ValidationException
import com.baytna.app.data.repo.noonCairo
import com.baytna.app.data.repo.recurringTransactionId
import com.baytna.app.notify.Reminders
import com.baytna.app.notify.ReminderTopic
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.YearlyCostKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class PlanningRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: BaytnaDatabase
    private lateinit var repo: BaytnaRepository
    private var actorId: String? = null

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, BaytnaDatabase::class.java).allowMainThreadQueries().build()
        repo = BaytnaRepository(db, actor = { actorId })
    }

    @After fun tearDown() = db.close()

    private data class Ids(val household: String, val me: String, val partner: String, val cash: String, val groceries: String, val salary: String)

    private suspend fun setup(): Ids {
        val me = repo.createHousehold(
            HouseholdSetup("Home", "Yusuf", "Mariam", listOf(AccountSetup("Cash", AccountType.CASH, 10_000_00)), "en"),
        )
        val s = repo.observeSnapshot().first()!!
        return Ids(s.household.id, me, s.members.first { it.id != me }.id, s.accounts.first().id,
            s.categories.first { it.systemKey == "groceries" }.id, s.categories.first { it.systemKey == "salary" }.id)
    }

    private fun rule(ids: Ids, start: LocalDate, type: TransactionType = TransactionType.EXPENSE, category: String = ids.groceries) =
        RecurringInput(name = "Rent", type = type, amount = Money(8_000_00), accountId = ids.cash, categoryId = category,
            paidByUserId = ids.me, ownership = Ownership.SHARED, personalOwnerUserId = null, frequency = Frequency.MONTHLY,
            interval = 1, startDate = start)

    // ------------------------------------------------------------------ savings

    @Test fun goalMovementsNeverTouchBalancesOrCashFlow() = runTest {
        val ids = setup()
        val goal = repo.saveGoal(ids.household, null, null, "Emergency fund", 50_000_00, null, null)
        repo.addGoalMovement(goal, ContributionType.CONTRIBUTION, Money(3_000_00), ids.me, "", noonCairo(LocalDate.of(2026, 11, 5)))
        val s = repo.observeSnapshot().first()!!
        assertEquals(Money(10_000_00), s.totalBalance)
        assertTrue(s.transactions.isEmpty())
        assertEquals(Money.ZERO, CashFlowCalculator.summarize(s.ledger).expenses)
        assertEquals(1, db.planningDao().activeContributions(goal).size)
    }

    @Test fun withdrawalCannotExceedSavedAndContributionRemovalIsGuarded() = runTest {
        val ids = setup()
        val goal = repo.saveGoal(ids.household, null, null, "Trip", 10_000_00, null, null)
        val c = repo.addGoalMovement(goal, ContributionType.CONTRIBUTION, Money(1_000_00), ids.me, "", 1L)
        try {
            repo.addGoalMovement(goal, ContributionType.WITHDRAWAL, Money(1_000_01), ids.me, "", 2L)
            fail("expected WITHDRAWAL_EXCEEDS_SAVED")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.WITHDRAWAL_EXCEEDS_SAVED in e.errors)
        }
        repo.addGoalMovement(goal, ContributionType.WITHDRAWAL, Money(600_00), ids.partner, "", 3L)
        try {
            repo.deleteGoalMovement(c, 1)
            fail("removing the contribution would leave the goal negative")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.WITHDRAWAL_EXCEEDS_SAVED in e.errors)
        }
    }

    @Test fun linkedGoalFollowsTransfersIntoItsSavingsAccountOnly() = runTest {
        repo.createHousehold(HouseholdSetup("Home", "Yusuf", "Mariam",
            listOf(AccountSetup("Cash", AccountType.CASH, 10_000_00), AccountSetup("Savings", AccountType.SAVINGS, 0)), "en"))
        val s0 = repo.observeSnapshot().first()!!
        val h = s0.household.id
        val me = s0.members.first().id
        val cash = s0.accounts.first { it.type == AccountType.CASH }.id
        val savings = s0.accounts.first { it.type == AccountType.SAVINGS }.id
        suspend fun expectError(error: ValidationError, block: suspend () -> Unit) {
            try { block(); fail("expected $error") } catch (e: ValidationException) { assertTrue(error in e.errors) }
        }
        expectError(ValidationError.GOAL_ACCOUNT_INVALID) { repo.saveGoal(h, null, null, "Car", 1_000_00, null, null, linkedAccountId = cash) }
        val goal = repo.saveGoal(h, null, null, "Car", 10_000_00, null, null, linkedAccountId = savings)
        expectError(ValidationError.GOAL_ACCOUNT_INVALID) { repo.saveGoal(h, null, null, "Trip", 1_000_00, null, null, linkedAccountId = savings) }
        expectError(ValidationError.GOAL_FOLLOWS_ACCOUNT) {
            repo.addGoalMovement(goal, ContributionType.CONTRIBUTION, Money(1_00), me, "", System.currentTimeMillis())
        }
        repo.saveTransaction(TransactionInput(type = TransactionType.TRANSFER, amount = Money(2_000_00), accountId = cash,
            destinationAccountId = savings, categoryId = null, paidByUserId = me, ownership = Ownership.SHARED, personalOwnerUserId = null,
            occurredAt = System.currentTimeMillis() + 1_000, note = "", originalTransactionId = null, actorUserId = me))
        val s = repo.observeSnapshot().first()!!
        val planning = com.baytna.app.ui.PlanningState(allGoals = repo.observeGoals(h).first())
        val g = planning.goals.single()
        assertEquals(savings, g.linkedAccountId)
        assertEquals(Money(2_000_00), planning.progress(g, LocalDate.now(com.baytna.domain.time.CAIRO), s.ledger, emptyMap(), s.household.monthStarts()).saved)
        assertEquals(Money.ZERO, CashFlowCalculator.summarize(s.spendableLedger).expenses)
    }

    @Test fun yearlyCostIsPaidAndStartsAgain() = runTest {
        val ids = setup()
        val due = LocalDate.now(com.baytna.domain.time.CAIRO).plusMonths(2)
        suspend fun state() = com.baytna.app.ui.PlanningState(repo.observeGoals(ids.household).first(), repo.observeContributions(ids.household).first())
        repo.saveGoal(ids.household, null, null, "Trip", 1_000_00, null, null)
        val id = repo.saveGoal(ids.household, null, null, "Car insurance", 6_000_00, null, due, icon = YearlyCostKind.CAR_INSURANCE.key)
        repo.addGoalMovement(id, ContributionType.CONTRIBUTION, Money(2_000_00), ids.me, "", System.currentTimeMillis())
        // Kept apart from the savings goals.
        assertEquals("Trip", state().goals.single().name)
        assertEquals("Car insurance", state().yearlyCosts.single().name)

        repo.markYearlyCostPaid(id, state().yearlyCosts.single().version, 7_000_00, ids.me)
        val after = state()
        val g = after.yearlyCosts.single()
        assertEquals(due.plusYears(1).toString(), g.targetDate)
        assertEquals(7_000_00L, g.targetMinor)
        assertEquals(Money.ZERO, after.yearlyPlan(LocalDate.now(com.baytna.domain.time.CAIRO), com.baytna.domain.time.MonthStarts.CALENDAR).costs.single().saved)
        // Planning only: the account balance is untouched.
        assertEquals(0, repo.observeSnapshot().first()!!.active.size)
    }

    @Test fun goalNeedsNameAndPositiveTarget() = runTest {
        val ids = setup()
        try {
            repo.saveGoal(ids.household, null, null, " ", 0, null, null)
            fail("expected validation error")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.NAME_REQUIRED in e.errors)
            assertTrue(ValidationError.AMOUNT_NOT_POSITIVE in e.errors)
        }
    }

    // ------------------------------------------------------------------ recurring

    @Test fun confirmPostsOnTheDueDateAndAdvances() = runTest {
        val ids = setup()
        val id = repo.saveRecurring(rule(ids, LocalDate.of(2026, 1, 31)))
        val txId = repo.confirmRecurring(id, 1, Money(8_250_00), ids.me)
        assertEquals(recurringTransactionId(id, LocalDate.of(2026, 1, 31)), txId)
        val tx = repo.getTransaction(txId)!!
        assertEquals(8_250_00, tx.amountMinor)
        assertEquals(noonCairo(LocalDate.of(2026, 1, 31)), tx.occurredAt)
        assertEquals("Rent", tx.note)
        assertEquals("2026-02-28", db.planningDao().getRule(id)!!.nextDueDate)
        repo.confirmRecurring(id, 2, null, ids.me)
        assertEquals("2026-03-31", db.planningDao().getRule(id)!!.nextDueDate)
        assertEquals(2, repo.observeSnapshot().first()!!.active.size)
    }

    @Test fun skipAdvancesWithoutPosting() = runTest {
        val ids = setup()
        val id = repo.saveRecurring(rule(ids, LocalDate.of(2026, 11, 1)))
        repo.skipRecurring(id, 1)
        assertEquals("2026-12-01", db.planningDao().getRule(id)!!.nextDueDate)
        assertTrue(repo.observeSnapshot().first()!!.transactions.isEmpty())
        val feed = repo.observeActivity(ids.household).first()
        assertEquals(1, feed.count { it.action == BaytnaRepository.ACTION_SKIP && it.entityId == id })
    }

    @Test fun categoryMustMatchTheType() = runTest {
        val ids = setup()
        try {
            repo.saveRecurring(rule(ids, LocalDate.of(2026, 11, 1), type = TransactionType.INCOME, category = ids.groceries))
            fail("expected CATEGORY_TYPE_MISMATCH")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.CATEGORY_TYPE_MISMATCH in e.errors)
        }
        assertNotNull(repo.saveRecurring(rule(ids, LocalDate.of(2026, 11, 1), type = TransactionType.INCOME, category = ids.salary)))
    }

    @Test fun recurringTransferMovesMoneyBetweenAccountsWithoutCashFlow() = runTest {
        val ids = setup()
        val savings = repo.saveAccount(ids.household, null, null, "Savings", AccountType.SAVINGS, 0, true, null)
        val id = repo.saveRecurring(
            rule(ids, LocalDate.of(2026, 11, 1), type = TransactionType.TRANSFER).copy(
                name = "To savings", amount = Money(2_000_00), destinationAccountId = savings, ownership = Ownership.PERSONAL,
                personalOwnerUserId = ids.me,
            ),
        )
        val saved = db.planningDao().getRule(id)!!
        assertEquals(savings, saved.destinationAccountId)
        assertEquals(null, saved.categoryId)
        assertEquals(Ownership.SHARED, saved.ownership)

        val tx = repo.getTransaction(repo.confirmRecurring(id, 1, null, ids.me))!!
        assertEquals(TransactionType.TRANSFER, tx.type)
        assertEquals(savings, tx.destinationAccountId)
        val s = repo.observeSnapshot().first()!!
        assertEquals(Money(8_000_00), s.balances[ids.cash])
        assertEquals(Money(2_000_00), s.balances[savings])
        assertEquals(Money(10_000_00), s.totalBalance)
        assertEquals(Money.ZERO, CashFlowCalculator.summarize(s.ledger).expenses)
        assertEquals("2026-12-01", db.planningDao().getRule(id)!!.nextDueDate)
    }

    @Test fun recurringTransferNeedsADifferentDestination() = runTest {
        val ids = setup()
        val transfer = rule(ids, LocalDate.of(2026, 11, 1), type = TransactionType.TRANSFER)
        try {
            repo.saveRecurring(transfer)
            fail("expected DESTINATION_REQUIRED")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.DESTINATION_REQUIRED in e.errors)
        }
        try {
            repo.saveRecurring(transfer.copy(destinationAccountId = ids.cash))
            fail("expected SAME_SOURCE_AND_DESTINATION")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.SAME_SOURCE_AND_DESTINATION in e.errors)
        }
    }

    @Test fun changingTheScheduleDoesNotReopenHandledOccurrences() = runTest {
        val ids = setup()
        val id = repo.saveRecurring(rule(ids, LocalDate.of(2026, 9, 1)))
        repo.skipRecurring(id, 1)
        repo.skipRecurring(id, 2) // next due 2026-11-01
        repo.saveRecurring(rule(ids, LocalDate.of(2026, 9, 5)).copy(id = id, expectedVersion = 3))
        assertEquals("2026-11-05", db.planningDao().getRule(id)!!.nextDueDate)
    }

    // ------------------------------------------------------------------ activity

    @Test fun activityRecordsWhoChangedWhat() = runTest {
        val ids = setup()
        actorId = ids.partner
        repo.saveTransaction(
            TransactionInput(type = TransactionType.EXPENSE, amount = Money(250_00), accountId = ids.cash, destinationAccountId = null,
                categoryId = ids.groceries, paidByUserId = ids.partner, ownership = Ownership.SHARED, personalOwnerUserId = null,
                occurredAt = 1L, note = "Vegetables", originalTransactionId = null, actorUserId = ids.partner),
        )
        val latest = repo.observeActivity(ids.household).first().single { it.entityType == "transaction" }
        assertEquals(ids.partner, latest.actorMemberId)
        assertEquals("transaction", latest.entityType)
        assertEquals("CREATE", latest.action)
        assertEquals("EXPENSE", latest.detail)
        assertEquals(250_00L, latest.amountMinor)
        assertEquals("Vegetables", latest.label)
    }

    @Test fun confirmingLogsTheTransactionOnly() = runTest {
        val ids = setup()
        val id = repo.saveRecurring(rule(ids, LocalDate.of(2026, 11, 1)))
        val before = repo.observeActivity(ids.household).first().map { it.id }.toSet()
        repo.confirmRecurring(id, 1, null, ids.me)
        val added = repo.observeActivity(ids.household).first().filter { it.id !in before }
        assertEquals(listOf("transaction"), added.map { it.entityType })
    }

    // ------------------------------------------------------------------ phase 2: splits, tags, cards, installments

    @Test fun splitExpenseLandsInEachCategoryAndKeepsTheBalance() = runTest {
        val ids = setup()
        val household = repo.observeSnapshot().first()!!.categories.first { it.systemKey == "shopping" }.id
        fun input(lines: List<com.baytna.domain.model.SplitLine>) = TransactionInput(type = TransactionType.EXPENSE,
            amount = Money(1_000_00), accountId = ids.cash, destinationAccountId = null, categoryId = null, paidByUserId = ids.me,
            ownership = Ownership.SHARED, personalOwnerUserId = null, occurredAt = noonCairo(LocalDate.of(2026, 11, 5)), note = "",
            originalTransactionId = null, actorUserId = ids.me, splits = lines, tags = listOf("Ramadan", " #ramadan", "Trip"))
        try {
            repo.saveTransaction(input(listOf(com.baytna.domain.model.SplitLine(ids.groceries, Money(600_00)),
                com.baytna.domain.model.SplitLine(household, Money(300_00)))))
            fail("expected INVALID_SPLIT")
        } catch (e: ValidationException) {
            assertTrue(ValidationError.INVALID_SPLIT in e.errors)
        }
        val id = repo.saveTransaction(input(listOf(com.baytna.domain.model.SplitLine(ids.groceries, Money(700_00)),
            com.baytna.domain.model.SplitLine(household, Money(300_00)))))
        val s = repo.observeSnapshot().first()!!
        val tx = s.transactions.single { it.id == id }
        assertEquals(ids.groceries, tx.categoryId)
        assertEquals("Ramadan\nTrip", tx.tags)
        assertEquals(Money(9_000_00), s.totalBalance)
        val byCategory = CashFlowCalculator.spendingByCategory(s.ledger)
        assertEquals(Money(700_00), byCategory[ids.groceries])
        assertEquals(Money(300_00), byCategory[household])
    }

    @Test fun installmentPlanStopsAfterItsLastPayment() = runTest {
        val ids = setup()
        val start = LocalDate.of(2026, 1, 10)
        val id = repo.saveRecurring(rule(ids, start).copy(paymentCount = 2))
        assertEquals("2026-02-10", db.planningDao().getRule(id)!!.endDate)
        repo.confirmRecurring(id, db.planningDao().getRule(id)!!.version, null, ids.me)
        assertTrue(db.planningDao().getRule(id)!!.isActive)
        repo.confirmRecurring(id, db.planningDao().getRule(id)!!.version, null, ids.me)
        val done = db.planningDao().getRule(id)!!
        assertEquals(false, done.isActive)
        assertEquals("2026-03-10", done.nextDueDate)
    }

    @Test fun creditCardKeepsLimitAndDueDayOnlyForCards() = runTest {
        val ids = setup()
        val card = repo.saveAccount(ids.household, null, null, "CIB Visa", AccountType.CREDIT_CARD, -2_500_00, true, null,
            creditLimitMinor = 20_000_00, paymentDueDay = 31, statementDay = 11, minPaymentPercent = 5, minPaymentFloorMinor = 100_00)
        val a = repo.observeSnapshot().first()!!.accounts.single { it.id == card }
        assertEquals(20_000_00L, a.creditLimitMinor)
        assertEquals(28, a.paymentDueDay)
        assertEquals(11, a.statementDay)
        assertEquals(5, a.minPaymentPercent)
        assertEquals(100_00L, a.minPaymentFloorMinor)
        repo.saveAccount(ids.household, card, a.version, "CIB", AccountType.BANK, 0, true, null, creditLimitMinor = 1, paymentDueDay = 5,
            statementDay = 3, minPaymentPercent = 5)
        val bank = repo.observeSnapshot().first()!!.accounts.single { it.id == card }
        assertEquals(null, bank.creditLimitMinor)
        assertEquals(null, bank.paymentDueDay)
        assertEquals(null, bank.statementDay)
        assertEquals(null, bank.minPaymentPercent)
    }

    // ------------------------------------------------------------------ reminders

    @Test fun monthlyRecapComparesTheMonthThatEnded() = runTest {
        val ids = setup()
        fun expense(day: LocalDate, minor: Long) = TransactionInput(type = TransactionType.EXPENSE, amount = Money(minor),
            accountId = ids.cash, destinationAccountId = null, categoryId = ids.groceries, paidByUserId = ids.me,
            ownership = Ownership.SHARED, personalOwnerUserId = null, occurredAt = noonCairo(day), note = "",
            originalTransactionId = null, actorUserId = ids.me)
        repo.saveTransaction(expense(LocalDate.of(2026, 1, 10), 800_00))
        repo.saveTransaction(expense(LocalDate.of(2026, 2, 10), 1_000_00))
        val reminders = Reminders(context, repo, SettingsStore(context))

        val recap = reminders.compute(LocalDate.of(2026, 3, 2)).single { it.key.startsWith("recap:") }
        assertEquals("recap:2026-02", recap.key)
        assertTrue(recap.text, recap.text.contains("25% more"))
        // Only offered on the first three days of the new month.
        assertTrue(reminders.compute(LocalDate.of(2026, 3, 4)).none { it.key.startsWith("recap:") })
    }

    @Test fun remindersCoverDueItemsAndBudgetsNearTheLimit() = runTest {
        val ids = setup()
        val today = LocalDate.now(com.baytna.domain.time.CAIRO)
        repo.saveRecurring(rule(ids, today))
        repo.saveRecurring(rule(ids, today.plusDays(10)).copy(name = "Later"))
        val month = YearMonth.from(today)
        val budget = repo.createMonthlyBudget(ids.household, month, copyPrevious = false)
        repo.saveAllocation(budget, null, null, AllocationType.CATEGORY_LIMIT, ids.groceries, 1_000_00, null)
        repo.saveTransaction(
            TransactionInput(type = TransactionType.EXPENSE, amount = Money(950_00), accountId = ids.cash, destinationAccountId = null,
                categoryId = ids.groceries, paidByUserId = ids.me, ownership = Ownership.SHARED, personalOwnerUserId = null,
                occurredAt = noonCairo(today), note = "", originalTransactionId = null, actorUserId = ids.me),
        )
        // Early in a month both bills fall before the next one, so the forecast warns as well.
        val reminders = Reminders(context, repo, SettingsStore(context)).compute(today).filter { it.topic != ReminderTopic.PLANNING }
        assertEquals(2, reminders.size)
        assertTrue(reminders.any { it.key.startsWith("rec:") && it.title.contains("Rent") })
        assertTrue(reminders.any { it.key.startsWith("bud:") && it.key.endsWith(":90") })
    }
}
