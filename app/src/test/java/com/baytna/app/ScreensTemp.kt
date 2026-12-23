package com.baytna.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.baytna.app.data.repo.*
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.screens.*
import com.baytna.app.ui.theme.BaytnaTheme
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.YearlyCostKind
import com.baytna.domain.time.CAIRO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34])
class ScreensTemp {
    @get:Rule val rule = createComposeRule()

    @Test @Config(qualifiers = "en-w360dp-h1700dp-xhdpi") fun english() = shoot("en", false, budget = true)
    @Test @Config(qualifiers = "ar-ldrtl-w360dp-h1700dp-night-xhdpi") fun arabicDark() = shoot("ar", true, budget = true)

    @Test @Config(qualifiers = "en-w360dp-h1700dp-xhdpi", fontScale = 1.3f) fun big() = shoot("big", false, budget = true)

    private suspend fun seed(c: AppContainer) {
        val today = LocalDate.now(CAIRO)
        val me = c.repository.createHousehold(HouseholdSetup("Home", "Omar", "Laila", listOf(AccountSetup("Bank", AccountType.BANK, 12_000_00), AccountSetup("Cash", AccountType.CASH, 1_500_00)), "en"))
        c.settings.setCurrentMember(me)
        val s = c.repository.observeSnapshot().first()!!
        val h = s.household.id
        val bank = s.accounts.first { it.name == "Bank" }.id
        val savings = c.repository.saveAccount(h, null, null, "Savings", AccountType.SAVINGS, 90_000_00, true, null)
        fun cat(k: String) = s.categories.first { it.systemKey == k }.id
        suspend fun tx(type: TransactionType, minor: Long, cat: String?, day: LocalDate, to: String? = null) = c.repository.saveTransaction(
            TransactionInput(type = type, amount = Money(minor), accountId = bank, destinationAccountId = to, categoryId = cat, paidByUserId = me,
                ownership = Ownership.SHARED, personalOwnerUserId = null, occurredAt = noonCairo(day), note = "", originalTransactionId = null, actorUserId = me))
        for (i in 1L..3L) {
            tx(TransactionType.INCOME, 40_000_00, cat("salary"), today.minusMonths(i))
            tx(TransactionType.EXPENSE, 21_000_00, cat("groceries"), today.minusMonths(i))
        }
        tx(TransactionType.INCOME, 40_000_00, cat("salary"), today)
        tx(TransactionType.EXPENSE, 2_350_00, cat("groceries"), today)
        val other = s.members.first { it.id != me }.id
        val extra = s.categories.filter { it.systemKey != "salary" && it.systemKey != "groceries" }.take(6)
        extra.forEachIndexed { i, c2 -> for (m in 0L..1L) c.repository.saveTransaction(
            TransactionInput(type = TransactionType.EXPENSE, amount = Money(3_120_50L - i * 410_00L + m * 230_00L * (i % 3)), accountId = bank, destinationAccountId = null, categoryId = c2.id,
                paidByUserId = if (i % 2 == 0) other else me, ownership = if (i == 1) Ownership.PERSONAL else Ownership.SHARED, personalOwnerUserId = if (i == 1) me else null,
                occurredAt = noonCairo(today.minusMonths(m)), note = "", originalTransactionId = null, actorUserId = me)) }
        tx(TransactionType.TRANSFER, 3_000_00, null, today, savings)
        c.repository.setSavingsPlan(8_000_00, 60)
        val card = c.repository.saveAccount(h, null, null, "Visa", AccountType.CREDIT_CARD, 0, true, null, creditLimitMinor = 50_000_00,
            paymentDueDay = today.plusDays(4).dayOfMonth.coerceAtMost(28), statementDay = today.minusDays(10).dayOfMonth.coerceAtMost(28), minPaymentPercent = 5)
        suspend fun full(minor: Long, day: LocalDate, k: String, note: String, tags: List<String> = emptyList(), personal: Boolean = false, splits: List<com.baytna.domain.model.SplitLine> = emptyList()) =
            c.repository.saveTransaction(TransactionInput(type = TransactionType.EXPENSE, amount = Money(minor), accountId = card, destinationAccountId = null, categoryId = cat(k), paidByUserId = me,
                ownership = if (personal) Ownership.PERSONAL else Ownership.SHARED, personalOwnerUserId = if (personal) me else null, occurredAt = noonCairo(day), note = note,
                originalTransactionId = null, actorUserId = me, tags = tags, splits = splits))
        full(4_200_00, today.minusDays(15), "groceries", "Carrefour", listOf("Trip"))
        full(1_250_50, today.minusDays(1), "groceries", "Weekly shop", listOf("Ramadan"), personal = true)
        full(900_00, today.minusDays(1), "groceries", "Mall", splits = listOf(com.baytna.domain.model.SplitLine(cat("groceries"), Money(500_00)), com.baytna.domain.model.SplitLine(extra.first().id, Money(400_00))))
        suspend fun rule(name: String, minor: Long, start: LocalDate, acct: String = bank, count: Int? = null) = c.repository.saveRecurring(RecurringInput(name = name, type = TransactionType.EXPENSE, amount = Money(minor), accountId = acct,
            categoryId = cat("groceries"), paidByUserId = me, ownership = Ownership.SHARED, personalOwnerUserId = null, frequency = Frequency.MONTHLY, interval = 1, startDate = start, paymentCount = count))
        rule("Internet", 650_00, today.minusDays(3)); rule("Netflix", 240_00, today, card); rule("Fridge", 1_500_00, today.plusDays(5), card, 12)
        c.repository.saveRecurring(RecurringInput(name = "Rent", type = TransactionType.EXPENSE, amount = Money(9_000_00), accountId = bank,
            categoryId = cat("groceries"), paidByUserId = me, ownership = Ownership.SHARED, personalOwnerUserId = null, frequency = Frequency.MONTHLY, interval = 1,
            startDate = today.plusDays(2)))
        val school = c.repository.saveGoal(h, null, null, "School fees", 60_000_00, null, today.plusMonths(8), icon = YearlyCostKind.SCHOOL.key)
        c.repository.addGoalMovement(school, ContributionType.CONTRIBUTION, Money(2_000_00), me, "", noonCairo(today))
        c.repository.saveGoal(h, null, null, "Ramadan", 9_000_00, null, today.plusMonths(2), icon = YearlyCostKind.RAMADAN.key)
        c.repository.saveGoal(h, null, null, "Emergency fund", 60_000_00, null, null)
        c.invest.save(h, HoldingDraft(kind = HoldingKind.FUND, name = "Index fund", accountId = savings, cost = Money(30_000_00), unitsMicro = 1_000_000_000, priceMicro = 33_000_000))
        c.invest.save(h, HoldingDraft(kind = HoldingKind.MONEY_MARKET, name = "Cash fund", accountId = savings, cost = Money(20_000_00), unitsMicro = 1_000_000_000, priceMicro = 21_000_000))
        c.invest.save(h, HoldingDraft(kind = HoldingKind.CERTIFICATE, name = "NBE Platinum", accountId = savings, principal = Money(100_000_00),
            certificate = CertificateDraft("NBE", 2700, com.baytna.domain.invest.RateType.FIXED, today.minusMonths(5), 12, com.baytna.domain.invest.PayoutFrequency.MONTHLY, bank)))
        val done = c.repository.saveGoal(h, null, null, "New phone", 10_000_00, null, null)
        c.repository.addGoalMovement(done, ContributionType.CONTRIBUTION, Money(10_000_00), me, "", noonCairo(today))
        c.debts.saveDebt(h, null, null, "Karim", com.baytna.domain.planning.DebtDirection.LENT, Money(5_000_00), null, "", today.minusDays(40), today.minusDays(3))
        c.debts.saveDebt(h, null, null, "Mona", com.baytna.domain.planning.DebtDirection.BORROWED, Money(2_000_00), null, "", today.minusDays(4), today.plusDays(20))
        c.debts.saveGameya(h, null, null, "Family circle", Money(2_000_00), 10, 6, Frequency.MONTHLY, today.minusMonths(1), null, "")
        c.capture.capture("Your credit card ending with 1234 was charged for EGP 2,350.00 at CARREFOUR MAADI", com.baytna.app.data.repo.CaptureChannel.SMS, sender = "CIB")
        val old = c.repository.saveAccount(h, null, null, "Old wallet", AccountType.DIGITAL_WALLET, 0, false, me)
        c.repository.setAccountActive(old, false, 1)
        val now = System.currentTimeMillis()
        listOf(Triple("USD", 4850L, 0), Triple("EUR", 5320L, 5), Triple("GOLD21", 612500L, 0)).forEach { (cur, r, d) ->
            c.database.currencyDao().insertAssetPrice(com.baytna.app.data.db.AssetPriceEntity(cur, h, cur, r, "currency-api", cur == "GOLD21", now - d * 86_400_000L, null, null, me, now, now)) }
        c.repository.setExchangeRate(h, "SAR", 1295)
    }

    private fun pump(ready: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!ready()) {
            check(System.currentTimeMillis() < end) { "data not ready: ${ready}" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun shoot(tag: String, dark: Boolean, budget: Boolean = false) {
        val c = AppContainer(ApplicationProvider.getApplicationContext())
        runBlocking { seed(c) }
        val vm = MainViewModel(c)
        if (budget) runBlocking {
            val s = c.repository.observeSnapshot().first()!!
            val b = c.repository.createMonthlyBudget(s.household.id, vm.month.value, false)
            c.repository.updateBudget(b, 1, 40_000_00, true)
            c.repository.saveAllocation(b, null, null, com.baytna.domain.model.AllocationType.CATEGORY_LIMIT, s.categories.first { it.systemKey == "groceries" }.id, 5_000_00, null)
            s.categories.filter { it.systemKey != "salary" && it.systemKey != "groceries" }.take(6).take(3).forEachIndexed { i, x ->
                c.repository.saveAllocation(b, null, null, com.baytna.domain.model.AllocationType.CATEGORY_LIMIT, x.id, listOf(3_500_00L, 12_000_00L, 2_000_00L)[i], null) }
            c.repository.saveAllocation(b, null, null, com.baytna.domain.model.AllocationType.SAVINGS, null, 8_000_00, null)
        }
        pump { vm.state.value is AppState.Ready && vm.planning.value.yearlyCosts.size == 2 && vm.holdings.value.size == 3 && vm.extras.value.debts.size == 2 && vm.extras.value.gameyas.size == 1 && vm.extras.value.drafts.size == 1 }
        pump { (vm.state.value as AppState.Ready).snapshot.accounts.size == 5 }
        if (budget) {
            @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
            kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Default) { vm.budget.collect { } }
            pump { vm.budget.value?.allocations?.size == 5 }
        }
        val screens: List<Pair<String, @Composable (AppState.Ready, NavController) -> Unit>> = listOf(
            "01more" to { s, n -> MoreScreen(vm, s, n) },
            "02settings" to { s, n -> SettingsScreen(vm, s, n) },
            "03month" to { s, _ -> com.baytna.app.ui.DetailsSheetBody("Budget month", {}) { BudgetMonthSetting(vm, s) } },
            "04rates" to { s, n -> RatesScreen(vm, s, n) },
            "05capture" to { s, n -> CapturedScreen(vm, s, n) },
            "06tour" to { _, _ -> TourScreen({}, {}) },
            "07goals" to { s, n -> SavingsScreen(vm, s, n) },
            "08debts" to { s, n -> DebtsScreen(vm, s, n) },
            "09gameya" to { s, n -> GameyasScreen(vm, s, n) },
            "10accounts" to { s, n -> AccountsScreen(vm, s, n) },
            "11members" to { s, n -> MembersScreen(vm, s, n) },
            "12fund" to { s, n -> HoldingDetailScreen(vm, s, vm.holdings.value.first { it.name == "Index fund" }.id, n) },
            "13cert" to { s, n -> HoldingDetailScreen(vm, s, vm.holdings.value.first { it.name == "NBE Platinum" }.id, n) },
            "14data" to { s, n -> DataScreen(vm, s, n) },
            "15log" to { s, n -> ActivityScreen(vm, s, n) },
        )
        val tabs = emptyMap<String, Int>()
        var index by mutableStateOf(0)
        val ready = vm.state.value as AppState.Ready
        rule.setContent {
            BaytnaTheme(dark) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        val nav = rememberNavController()
                        androidx.compose.runtime.key(index) { screens[index].second(ready, nav) }
                    }
                }
            }
        }
        val dir = File("build/reports/tests/screens").apply { mkdirs() }
        screens.forEachIndexed { i, (name, _) ->
            index = i
            rule.waitForIdle()
            tabs[name]?.let { res ->
                rule.onAllNodesWithText(ApplicationProvider.getApplicationContext<android.content.Context>().getString(res)).onFirst().performClick()
                rule.waitForIdle()
            }
            if (name == "7rule") {
                rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.add_recurring))).onFirst().performClick()
                rule.waitForIdle()
            }
            val roots = rule.onAllNodes(androidx.compose.ui.test.isRoot())
            val shot = runCatching { roots[roots.fetchSemanticsNodes().size - 1].captureToImage() }
            if (shot.isFailure) println("SHOT FAILED $name " + shot.exceptionOrNull())
            shot.getOrNull()?.also { require(it.width > 0) }?.asAndroidBitmap()?.compress(Bitmap.CompressFormat.JPEG, 70, File(dir, "$tag-$name.jpg").outputStream())
        }
    }
}
