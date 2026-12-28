package com.baytna.app.ui

import com.baytna.app.data.db.monthStarts
import com.baytna.domain.time.MonthStarts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baytna.app.AppContainer
import com.baytna.app.data.db.ActivityEntity
import com.baytna.app.data.db.BudgetAllocationEntity
import com.baytna.app.data.db.GoalContributionEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.db.SavingsGoalEntity
import com.baytna.app.data.repo.toMovement
import com.baytna.domain.money.Money
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.planning.GoalInput
import com.baytna.domain.planning.GoalMovement
import com.baytna.domain.planning.GoalProgress
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.LinkedGoalMath
import com.baytna.domain.planning.YearlyCostInput
import com.baytna.domain.planning.YearlyCostKind
import com.baytna.domain.planning.YearlyCostPlan
import com.baytna.domain.planning.YearlyCostPlanner
import com.baytna.domain.planning.SavingsMath
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate
import com.baytna.app.data.db.BudgetEntity
import com.baytna.app.data.db.MemberEntity
import com.baytna.app.data.prefs.Settings
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.HouseholdSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import com.baytna.domain.time.clampStartDay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

sealed interface AppState {
    data object Loading : AppState
    data object NeedsOnboarding : AppState
    data class Ready(
        val snapshot: HouseholdSnapshot,
        val settings: Settings,
        val me: MemberEntity,
        val pendingSync: Int,
    ) : AppState {
        /** When each budget month starts, shared by the household. */
        val monthStarts: MonthStarts = snapshot.household.monthStarts()
    }
}

fun SavingsGoalEntity.targetDate(): LocalDate? = targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Set when this goal is a yearly cost; see [YearlyCostKind.key]. */
fun SavingsGoalEntity.yearlyKind(): YearlyCostKind? = YearlyCostKind.fromKey(icon)

data class PlanningState(
    /** Every goal row. Yearly costs are stored as goals; screens use [goals] or [yearlyCosts]. */
    val allGoals: List<SavingsGoalEntity> = emptyList(),
    val contributions: List<GoalContributionEntity> = emptyList(),
    val rules: List<RecurringRuleEntity> = emptyList(),
    val activity: List<ActivityEntity> = emptyList(),
) {
    /** Savings goals, without the yearly costs. */
    val goals: List<SavingsGoalEntity> by lazy { allGoals.filter { it.yearlyKind() == null } }
    val yearlyCosts: List<SavingsGoalEntity> by lazy { allGoals.filter { it.yearlyKind() != null && it.targetDate() != null } }

    val contributionsByGoal: Map<String, List<GoalContributionEntity>> by lazy { contributions.groupBy { it.goalId } }

    /** A linked goal follows transfers into its account; any other goal follows its manual entries. Never both. */
    fun movements(goal: SavingsGoalEntity, ledger: List<LedgerEntry>): List<GoalMovement> =
        goal.linkedAccountId?.let { LinkedGoalMath.movements(ledger, it, goal.createdAt) }
            ?: contributionsByGoal[goal.id].orEmpty().map { it.toMovement() }

    /**
     * [gains]: gain of the investments in each Savings account (see accountGains), so a goal that follows an account
     * holding investments shows their market value, with what was put in kept as [GoalProgress.saved].
     */
    fun progress(
        goal: SavingsGoalEntity, today: LocalDate, ledger: List<LedgerEntry>, gains: Map<String, Money>, starts: MonthStarts,
    ): GoalProgress =
        SavingsMath.progress(
            Money(goal.targetMinor),
            movements(goal, ledger),
            today,
            goal.targetDate(),
            marketGain = goal.linkedAccountId?.let { gains[it] },
            starts = starts,
        )

    fun goalInputs(ledger: List<LedgerEntry>, gains: Map<String, Money>): List<GoalInput> = goals.map { g ->
        GoalInput(g.id, Money(g.targetMinor), g.targetDate(), movements(g, ledger), g.linkedAccountId?.let { gains[it] })
    }

    fun yearlyPlan(today: LocalDate, starts: MonthStarts): YearlyCostPlan = YearlyCostPlanner.build(
        yearlyCosts.map { g ->
            YearlyCostInput(g.id, g.yearlyKind()!!, Money(g.targetMinor), g.targetDate()!!, contributionsByGoal[g.id].orEmpty().map { it.toMovement() })
        },
        today, starts,
    )

    /** Active bills that come once a year and have no yearly cost with the same name yet. */
    fun yearlyBillsWithoutPlan(): List<RecurringRuleEntity> = rules.filter { r ->
        val yearly = (r.frequency == Frequency.YEARLY && r.interval <= 1) || (r.frequency == Frequency.MONTHLY && r.interval == 12)
        yearly && r.isActive && r.deletedAt == null && r.type == com.baytna.domain.model.TransactionType.EXPENSE &&
            (r.endDate == null || r.nextDueDate <= r.endDate) && yearlyCosts.none { it.name.equals(r.name.trim(), ignoreCase = true) }
    }

    /** Active rules with an open occurrence on or before [until]. */
    fun dueBy(until: LocalDate): List<RecurringRuleEntity> =
        rules.filter { it.isActive && !LocalDate.parse(it.nextDueDate).isAfter(until) }

    /** Recurring bills (expense rules) for [period], with paid status read from the transactions they posted. */
    fun bills(snapshot: HouseholdSnapshot, period: com.baytna.domain.time.Period, today: LocalDate): com.baytna.domain.planning.CommitmentsSummary {
        val bills = rules.filter { it.type == com.baytna.domain.model.TransactionType.EXPENSE && it.deletedAt == null }
        if (bills.isEmpty()) return com.baytna.domain.planning.CommitmentsSummary(emptyList())
        val posted = snapshot.active.filter { it.id.startsWith("rec_") }.associate { it.id to it.amountMinor }
        return com.baytna.domain.planning.Commitments.forPeriod(
            bills.map {
                com.baytna.domain.planning.CommitmentRule(
                    it.id, it.amountMinor, it.frequency, it.interval, LocalDate.parse(it.startDate), LocalDate.parse(it.nextDueDate), it.isActive,
                    it.endDate?.let(LocalDate::parse),
                )
            },
            period, today,
        ) { id, date -> posted[com.baytna.app.data.repo.recurringTransactionId(id, date)] }
    }
}

/** Debts, gam'eyas and captured drafts waiting for review. */
data class ExtrasState(
    val debts: List<com.baytna.app.data.db.DebtEntity> = emptyList(),
    val payments: List<com.baytna.app.data.db.DebtPaymentEntity> = emptyList(),
    val gameyas: List<com.baytna.app.data.db.GameyaEntity> = emptyList(),
    val drafts: List<com.baytna.app.data.db.CaptureDraftEntity> = emptyList(),
) {
    val paymentsByDebt by lazy { payments.groupBy { it.debtId } }

    fun debtStatus(d: com.baytna.app.data.db.DebtEntity, today: LocalDate) = com.baytna.domain.planning.Debts.status(
        Money(d.amountMinor), paymentsByDebt[d.id].orEmpty().map { Money(it.amountMinor) },
        d.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, today,
    )
}

data class BudgetState(val budget: BudgetEntity, val allocations: List<BudgetAllocationEntity>)

/** Activity-scoped view model: every screen reads the same Room-backed snapshot. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(val container: AppContainer) : ViewModel() {
    val repo: BaytnaRepository = container.repository
    val month: StateFlow<YearMonth> = container.selectedMonth

    private val errorChannel = Channel<Throwable>(Channel.BUFFERED)
    val errors = errorChannel.receiveAsFlow()

    val state: StateFlow<AppState> = combine(
        repo.observeSnapshot(),
        container.settings.settings,
        repo.observePendingSyncCount(),
    ) { snapshot, settings, pending ->
        if (snapshot == null) {
            AppState.NeedsOnboarding
        } else {
            val me = snapshot.members.firstOrNull { it.id == settings.currentMemberId } ?: snapshot.members.firstOrNull()
            if (me == null) AppState.NeedsOnboarding
            else AppState.Ready(snapshot, settings.copy(monthStartDay = clampStartDay(snapshot.household.monthStartDay)), me, pending)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppState.Loading)

    val budget: StateFlow<BudgetState?> = combine(repo.observeSnapshot(), month) { s, m -> s?.household?.id to m }
        // A new snapshot (an entry, a month's start date) can change what last month carries over, so it reads again.
        .flatMapLatest { (householdId, m) ->
            if (householdId == null) flowOf(null)
            else repo.observeMonthlyBudget(householdId, m).flatMapLatest { b ->
                if (b == null) flowOf(null)
                else repo.observeAllocations(b.id).map { repo.budgetWithAllocations(householdId, m)?.let { (budget, lines) -> BudgetState(budget, lines) } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** True when the month before the one on screen has a budget with something in it to import. */
    val canImportBudget: StateFlow<Boolean> = combine(repo.observeHousehold(), month) { h, m -> h?.id to m.minusMonths(1) }
        .flatMapLatest { (householdId, m) ->
            if (householdId == null) flowOf(false)
            else repo.observeMonthlyBudget(householdId, m).flatMapLatest { b ->
                if (b == null) flowOf(false) else repo.observeAllocations(b.id).map { it.isNotEmpty() || b.planningIncomeMinor > 0 }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val planning: StateFlow<PlanningState> = repo.observeHousehold()
        .flatMapLatest { h ->
            if (h == null) flowOf(PlanningState())
            else combine(
                repo.observeGoals(h.id),
                repo.observeContributions(h.id),
                repo.observeRecurring(h.id),
                repo.observeActivity(h.id),
            ) { g, c, r, a -> PlanningState(g, c, r, a) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlanningState())

    val extras: StateFlow<ExtrasState> = repo.observeHousehold()
        .flatMapLatest { h ->
            if (h == null) flowOf(ExtrasState())
            else combine(
                container.debts.observeDebts(h.id),
                container.debts.observePayments(h.id),
                container.debts.observeGameyas(h.id),
                container.capture.observePending(h.id),
            ) { d, p, g, c -> ExtrasState(d, p, g, c) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ExtrasState())

    /** The household's investments, including cashed-in ones (deleted ones are left out). */
    val holdings: StateFlow<List<com.baytna.app.data.db.HoldingEntity>> = repo.observeHousehold()
        .flatMapLatest { h -> if (h == null) flowOf(emptyList()) else container.invest.observeHoldings(h.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** This phone's daily portfolio value and cost, for the net-worth waterfall in quarter and year reviews. */
    val portfolioHistory: StateFlow<List<com.baytna.domain.invest.PortfolioPoint>> = repo.observeHousehold()
        .flatMapLatest { h -> if (h == null) flowOf(emptyList()) else container.invest.observePortfolioHistory(h.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Automatic prices over the last 8 days, for each currency's week change on the prices screen. */
    val priceHistory: StateFlow<List<com.baytna.app.data.db.PriceHistoryEntity>> =
        container.prices.observeHistory(com.baytna.app.data.prices.PriceDays.of(System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val fetchingPricesState = MutableStateFlow(false)
    val fetchingPrices: StateFlow<Boolean> = fetchingPricesState

    /** "Fetch prices now": fetches even if today's prices are already stored. */
    fun fetchPrices(onDone: (com.baytna.app.data.repo.RefreshResult) -> Unit) {
        if (fetchingPricesState.value) return
        fetchingPricesState.value = true
        viewModelScope.launch {
            try {
                onDone(container.prices.refresh(force = true))
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                errorChannel.send(t)
            } finally {
                fetchingPricesState.value = false
            }
        }
    }

    /** After a stock gets a ticker: fetches what is missing (its price) now rather than at the next daily run. */
    fun fetchStockPricesSoon() = viewModelScope.launch {
        if (!container.settings.settings.first().autoPrices) return@launch
        runCatching { container.prices.refresh(force = false) }
    }

    fun acceptHeldPrice(currency: String) = viewModelScope.launch { runCatching { container.prices.acceptHeld(currency) }.onFailure { errorChannel.trySend(it) } }
    fun dismissHeldPrice(currency: String) = viewModelScope.launch { runCatching { container.prices.dismissHeld(currency) }.onFailure { errorChannel.trySend(it) } }

    fun setAutoPrices(on: Boolean) = viewModelScope.launch {
        container.settings.setAutoPrices(on)
        val s = container.settings.settings.first()
        com.baytna.app.data.prices.PriceScheduler.schedule(container.appContext, s.autoPrices, s.pricesWifiOnly)
    }

    fun setFiSettings(multiplier: Int, realReturnBps: Int, savingsRateTarget: Int) = viewModelScope.launch {
        container.settings.setFiSettings(multiplier, realReturnBps, savingsRateTarget)
    }

    fun setZakatCounted(id: String, counted: Boolean) = viewModelScope.launch { container.settings.setZakatCounted(id, counted) }

    fun setZakatCertificateInterest(on: Boolean) = viewModelScope.launch { container.settings.setZakatCertificateInterest(on) }

    fun setZakatDay(day: com.baytna.domain.zakat.ZakatDay) = viewModelScope.launch { container.settings.setZakatDay(day) }

    fun setPricesWifiOnly(on: Boolean) = viewModelScope.launch {
        container.settings.setPricesWifiOnly(on)
        val s = container.settings.settings.first()
        com.baytna.app.data.prices.PriceScheduler.schedule(container.appContext, s.autoPrices, s.pricesWifiOnly)
    }

    fun dismissReminderOffer() = viewModelScope.launch { container.settings.dismissReminderOffer() }

    /** Turns daily reminders on or off; when turning on, shows anything already due right away. */
    fun setReminders(enabled: Boolean) = viewModelScope.launch {
        container.settings.setRemindersEnabled(enabled)
        if (enabled) runCatching { container.reminders.run() }
        container.reminders.schedule(enabled)
    }

    init {
        // Open on the budget month that contains today, and jump back to it when the month starts change.
        viewModelScope.launch {
            repo.observeHousehold().map { it?.monthStarts() ?: MonthStarts.CALENDAR }.distinctUntilChanged().collect { starts ->
                container.selectedMonth.value = budgetMonthOf(LocalDate.now(CAIRO), starts)
            }
        }
        viewModelScope.launch { runCatching { runOneTimeSteps() } }
    }

    private suspend fun runOneTimeSteps() {
        val prefs = container.settings
        repo.currentHousehold() ?: return
        // The start day used to be per phone: copy this phone's choice to the household once, unless it already has one.
        if (!prefs.isStepDone(STEP_SHARED_MONTH_START)) {
            val local = prefs.settings.first().monthStartDay
            if (local != 1 && repo.currentHousehold()?.monthStartDay == 1) repo.setMonthStartDay(local)
            prefs.markStepDone(STEP_SHARED_MONTH_START)
        }
        // "Savings & planning" overlapped with transfers to a Savings account; it is archived, not deleted.
        if (!prefs.isStepDone(STEP_ARCHIVE_SAVINGS_CATEGORY)) {
            repo.archiveSystemCategory("savings_planning")
            prefs.markStepDone(STEP_ARCHIVE_SAVINGS_CATEGORY)
        }
    }

    fun setHideAmounts(hide: Boolean) = viewModelScope.launch { container.settings.setHideAmounts(hide) }

    fun setCatQuestions(on: Boolean) = viewModelScope.launch { container.settings.setCatQuestions(on) }

    fun setAppLock(on: Boolean) = viewModelScope.launch { container.settings.setAppLock(on) }

    fun setForecastAccount(id: String) = viewModelScope.launch { container.settings.setForecastAccount(id) }

    fun setTourSeen() = viewModelScope.launch { container.settings.setTourSeen() }

    fun setMonthStartDay(day: Int) = launch { this.setMonthStartDay(day) }

    /** Gives one budget month its own start date; null returns it to the usual day. */
    fun setMonthStart(month: YearMonth, date: LocalDate?) = launch { this.setMonthStart(month, date) }

    fun markSalaryStep(month: YearMonth, step: com.baytna.domain.planning.SalaryStep, done: Boolean) =
        viewModelScope.launch { container.settings.markSalaryStep(month, step, done) }

    fun setMonth(m: YearMonth) {
        container.selectedMonth.value = m
    }

    /** Runs a repository command; failures are surfaced as a snackbar, success calls [onSuccess] on the main thread. */
    fun launch(onSuccess: () -> Unit = {}, onFailure: () -> Unit = {}, block: suspend BaytnaRepository.() -> Unit) {
        viewModelScope.launch {
            try {
                repo.block()
                onSuccess()
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                onFailure()
                errorChannel.send(t)
            }
        }
    }

    fun setCurrentMember(id: String) = viewModelScope.launch { container.settings.setCurrentMember(id) }

    fun setTheme(mode: com.baytna.app.data.prefs.ThemeMode) = viewModelScope.launch { container.settings.setThemeMode(mode) }
    fun setPalette(palette: com.baytna.app.data.prefs.AppPalette) = viewModelScope.launch { container.settings.setPalette(palette) }
}

private const val STEP_SHARED_MONTH_START = "shared_month_start"
private const val STEP_ARCHIVE_SAVINGS_CATEGORY = "archive_savings_planning"
