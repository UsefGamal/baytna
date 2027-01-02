package com.baytna.app.data.repo

import com.baytna.app.data.db.month
import com.baytna.app.data.db.monthStarts
import com.baytna.domain.time.MonthStarts
import androidx.room.withTransaction
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.ActivityEntity
import com.baytna.app.data.db.GoalContributionEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.db.SavingsGoalEntity
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.BudgetAllocationEntity
import com.baytna.app.data.db.BudgetEntity
import com.baytna.app.data.db.CategoryEntity
import com.baytna.app.data.db.HouseholdEntity
import com.baytna.app.data.db.MemberEntity
import com.baytna.app.data.db.MemberStatus
import com.baytna.app.data.db.SyncOutboxEntity
import com.baytna.app.data.db.SyncState
import com.baytna.app.data.db.TransactionEntity
import com.baytna.domain.finance.Allocation
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.TransactionDraft
import com.baytna.domain.finance.TransactionRules
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.BudgetPeriodType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.MemberRole
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.GoalMovement
import com.baytna.domain.planning.YearlyCostDates
import com.baytna.domain.planning.YearlyCostKind
import com.baytna.domain.planning.Recurrence
import com.baytna.domain.planning.SavingsMath
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import com.baytna.app.data.sync.Records
import com.baytna.app.data.sync.Records.ACTIVITY
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.json.JSONObject
import java.time.YearMonth
import java.util.UUID

/**
 * The transaction in its account's own currency, for balances and refund checks. A transfer between currencies
 * carries what reached the destination in [LedgerEntry.destinationAmount].
 */
fun TransactionEntity.toLedger() = LedgerEntry(
    id = id,
    type = type,
    amount = Money(amountMinor),
    destinationAmount = destinationAmountMinor?.let(::Money),
    accountId = accountId,
    destinationAccountId = destinationAccountId,
    categoryId = categoryId,
    paidByUserId = paidByUserId,
    ownership = ownership,
    personalOwnerUserId = personalOwnerUserId,
    occurredAtEpochMs = occurredAt,
    originalTransactionId = originalTransactionId,
    deleted = deletedAt != null,
)

/**
 * Ledger rows for category figures: a split transaction becomes one row per category share, all with the
 * transaction's id, so balances and totals stay the same while spending lands in each category.
 */
fun TransactionEntity.toLedgerEntries(): List<LedgerEntry> {
    val lines = com.baytna.domain.model.Splits.decode(splits)
    if (!com.baytna.domain.model.Splits.isValid(Money(amountMinor), lines)) return listOf(toLedger())
    val whole = toLedger()
    return lines.map { whole.copy(amount = it.amount, categoryId = it.categoryId) }
}

/** EGP value of the row: its value when entered for foreign currencies, the amount itself for EGP. */
val TransactionEntity.baseMinor: Long get() = baseAmountMinor ?: amountMinor

/**
 * The same rows in EGP, for every household figure (income, spending, budgets, insights, goals). Foreign-currency
 * rows use their EGP value from when they were entered, so past months do not move when rates change. Split shares
 * are scaled to the EGP value, with any rounding left on the last share.
 */
fun TransactionEntity.toBaseLedgerEntries(): List<LedgerEntry> {
    val native = toLedgerEntries().map { it.copy(destinationAmount = null) }
    if (baseAmountMinor == null || baseAmountMinor == amountMinor) return native
    if (native.size == 1) return listOf(native[0].copy(amount = Money(baseAmountMinor)))
    var left = baseAmountMinor
    return native.mapIndexed { i, e ->
        val share = if (i == native.lastIndex) left else
            java.math.BigDecimal.valueOf(e.amount.minor).multiply(java.math.BigDecimal.valueOf(baseAmountMinor))
                .divide(java.math.BigDecimal.valueOf(amountMinor), 0, java.math.RoundingMode.HALF_EVEN).toLong()
        left -= share
        e.copy(amount = Money(share))
    }
}

fun BudgetAllocationEntity.toAllocation() = Allocation(
    id = id,
    type = allocationType,
    categoryId = categoryId,
    allocated = Money(allocatedMinor),
    rollover = Money(rolloverMinor),
    label = label,
    accountId = accountId,
)

internal fun manualRates(rows: List<com.baytna.app.data.db.ExchangeRateEntity>) =
    rows.associate { it.currency to com.baytna.domain.invest.ManualRate(it.rateMinor, it.updatedAt, it.useAuto) }

internal fun autoPrices(rows: List<com.baytna.app.data.db.AssetPriceEntity>) =
    rows.associate { it.currency to com.baytna.domain.invest.AutoPrice(it.rateMinor, it.source, it.fetchedAt, it.estimate, it.heldRateMinor) }

/** The rates money is valued at: a typed rate wins, otherwise the automatic price. Used by screens and by saving alike. */
internal fun resolvedRates(
    manual: List<com.baytna.app.data.db.ExchangeRateEntity>,
    auto: List<com.baytna.app.data.db.AssetPriceEntity>,
    now: Long,
) = com.baytna.domain.money.Rates(com.baytna.domain.invest.PriceResolver.rateMap(manualRates(manual), autoPrices(auto), now))

/** Everything the screens need, read from Room (the local source of truth). */
data class HouseholdSnapshot(
    val household: HouseholdEntity,
    val members: List<MemberEntity>,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    /** All transactions, including soft-deleted ones, newest first. */
    val transactions: List<TransactionEntity>,
    /** The household's own exchange rates, by currency code (EGP piastres per unit). */
    val rateRows: List<com.baytna.app.data.db.ExchangeRateEntity> = emptyList(),
    /** Prices fetched automatically, by currency code. A typed rate in [rateRows] wins over them. */
    val autoPriceRows: List<com.baytna.app.data.db.AssetPriceEntity> = emptyList(),
    /** When the snapshot was read, for price ages. */
    val readAt: Long = System.currentTimeMillis(),
) {
    val active: List<TransactionEntity> by lazy { transactions.filter { it.deletedAt == null } }
    /** Household figures, all in EGP (see [toBaseLedgerEntries]). */
    val ledger: List<LedgerEntry> by lazy { active.flatMap { it.toBaseLedgerEntries() } }
    /** Each account's own currency, for balances and account cards. */
    val nativeLedger: List<LedgerEntry> by lazy { active.flatMap { it.toLedgerEntries() } }
    /** Each currency's price in use: typed, or automatic (see [com.baytna.domain.invest.PriceResolver]). */
    val prices: List<com.baytna.domain.invest.ResolvedPrice> by lazy {
        com.baytna.domain.invest.PriceResolver.resolveAll(manualRates(rateRows), autoPrices(autoPriceRows), readAt)
    }
    val rates: com.baytna.domain.money.Rates by lazy { resolvedRates(rateRows, autoPriceRows, readAt) }
    val hasForeignAccounts: Boolean by lazy { accounts.any { it.currency != household.currency } }
    val accountsById by lazy { accounts.associateBy { it.id } }
    val categoriesById by lazy { categories.associateBy { it.id } }
    val membersById by lazy { members.associateBy { it.id } }

    /** Each account's balance in its own currency. */
    val balances: Map<String, Money> by lazy {
        com.baytna.domain.finance.BalanceCalculator.balances(
            accounts.associate { it.id to Money(it.openingBalanceMinor) }, nativeLedger,
        )
    }

    /** An account's balance in EGP at the household's current rate; null when the rate is not set. */
    fun balanceInBase(accountId: String): Money? {
        val a = accountsById[accountId] ?: return null
        val native = balances[accountId] ?: Money.ZERO
        return rates.toBase(native.minor, a.currency)?.let(::Money)
    }

    /** Household balance across active accounts, in EGP (accounts without a rate are left out). */
    val totalBalance: Money by lazy {
        Money(accounts.filter { it.isActive }.sumOf { balanceInBase(it.id)?.minor ?: 0L })
    }

    fun ledgerIn(period: Period) = ledger.filter { period.contains(it.occurredAtEpochMs) }
    fun nativeLedgerIn(period: Period) = nativeLedger.filter { period.contains(it.occurredAtEpochMs) }

    /** Savings accounts are kept out of income, expense and budget figures (see CashFlowCalculator.spendable). */
    val savingsAccountIds: Set<String> by lazy { accounts.filter { it.type == AccountType.SAVINGS }.map { it.id }.toSet() }
    val spendableLedger: List<LedgerEntry> by lazy {
        com.baytna.domain.finance.CashFlowCalculator.spendable(ledger, savingsAccountIds)
    }
    fun spendableLedgerIn(period: Period) = spendableLedger.filter { period.contains(it.occurredAtEpochMs) }
}

data class AccountSetup(val name: String, val type: AccountType, val openingMinor: Long)

data class HouseholdSetup(
    val householdName: String,
    val myName: String,
    val partnerName: String,
    val accounts: List<AccountSetup>,
    val localeTag: String,
)

data class TransactionInput(
    val id: String? = null,
    val expectedVersion: Int? = null,
    val type: TransactionType,
    val amount: Money,
    val accountId: String?,
    val destinationAccountId: String?,
    val categoryId: String?,
    val paidByUserId: String,
    val ownership: Ownership,
    val personalOwnerUserId: String?,
    val occurredAt: Long,
    val note: String,
    val originalTransactionId: String?,
    val actorUserId: String,
    /** Id for a new row when it must be the same on every phone (a confirmed recurring occurrence). */
    val fixedId: String? = null,
    /** Category shares of an expense or income; empty = one category. The first line's category becomes [categoryId]. */
    val splits: List<com.baytna.domain.model.SplitLine> = emptyList(),
    val tags: List<String> = emptyList(),
    /** Foreign-currency accounts: the EGP value the user confirmed. Null = convert at the household's current rate. */
    val baseAmount: Money? = null,
    /** Transfers between currencies: what reached the destination. Null = convert at the household's current rates. */
    val destinationAmount: Money? = null,
)

data class RecurringInput(
    val id: String? = null,
    val expectedVersion: Int? = null,
    val name: String,
    /** INCOME, EXPENSE or TRANSFER. */
    val type: TransactionType,
    val amount: Money,
    val accountId: String,
    /** Required for TRANSFER (must differ from [accountId]); ignored otherwise. */
    val destinationAccountId: String? = null,
    val categoryId: String?,
    val paidByUserId: String,
    val ownership: Ownership,
    val personalOwnerUserId: String?,
    val frequency: Frequency,
    val interval: Int,
    val startDate: LocalDate,
    /** Installment plans: how many payments in total; null = repeats until stopped. */
    val paymentCount: Int? = null,
)

fun GoalContributionEntity.toMovement() = GoalMovement(type, Money(amountMinor), Instant.ofEpochMilli(occurredAt).atZone(CAIRO).toLocalDate())

/** Noon in Cairo on [date]: the time used for entries dated by day only. */
fun noonCairo(date: LocalDate): Long = date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli()

/** Transaction id of a confirmed recurring occurrence. Deterministic, so two phones confirming it cannot double-post. */
fun recurringTransactionId(ruleId: String, due: LocalDate) = "rec_${ruleId}_$due"

/** True for a payment recorded from a recurring item, see [recurringTransactionId]. */
fun isRecurringTransactionId(id: String) = id.startsWith("rec_")

@OptIn(ExperimentalCoroutinesApi::class)
class BaytnaRepository(
    private val db: BaytnaDatabase,
    internal val now: () -> Long = System::currentTimeMillis,
    internal val newId: () -> String = { UUID.randomUUID().toString() },
    /** Member using this phone, recorded in the activity log. Falls back to the household's first member. */
    private val actor: suspend () -> String? = { null },
) {
    private val households = db.householdDao()
    private val members = db.memberDao()
    private val accounts = db.accountDao()
    private val categories = db.categoryDao()
    private val transactions = db.transactionDao()
    private val budgets = db.budgetDao()
    private val outbox = db.outboxDao()
    private val planning = db.planningDao()

    fun observeHousehold(): Flow<HouseholdEntity?> = households.observeHousehold()

    fun observePendingSyncCount(): Flow<Int> = outbox.observePendingCount()

    fun observeSnapshot(): Flow<HouseholdSnapshot?> = households.observeHousehold().flatMapLatest { h ->
        if (h == null) flowOf(null)
        else combine(
            members.observeMembers(h.id),
            accounts.observeAccounts(h.id),
            categories.observeCategories(h.id),
            transactions.observeAll(h.id),
            combine(db.currencyDao().observeRates(h.id), db.currencyDao().observeAssetPrices(h.id)) { r, p -> r to p },
        ) { m, a, c, t, rp -> HouseholdSnapshot(h, m, a, c, t, rp.first, rp.second, now()) }
    }

    fun observeMonthlyBudget(householdId: String, month: YearMonth): Flow<BudgetEntity?> =
        budgets.observeMonthly(householdId, month.atDay(1).toString())

    fun observeAllocations(budgetId: String): Flow<List<BudgetAllocationEntity>> = budgets.observeAllocations(budgetId)

    fun observeGoals(householdId: String): Flow<List<SavingsGoalEntity>> = planning.observeGoals(householdId)
    fun observeContributions(householdId: String): Flow<List<GoalContributionEntity>> = planning.observeContributions(householdId)
    fun observeRecurring(householdId: String): Flow<List<RecurringRuleEntity>> = planning.observeRules(householdId)
    fun observeActivity(householdId: String, limit: Int = 300): Flow<List<ActivityEntity>> = planning.observeActivity(householdId, limit)

    /**
     * Queues a change for upload. Unless [log] is false, also records who made it in the activity log (itself synced),
     * so the activity feed covers every write without each command having to remember it.
     */
    internal suspend fun enqueue(
        householdId: String,
        entityType: String,
        entityId: String,
        op: String,
        payload: String,
        expectedVersion: Int?,
        log: Boolean = true,
        action: String = op,
    ) {
        if (log && entityType != ACTIVITY) logActivity(householdId, entityType, entityId, action, payload)
        outbox.insert(
            SyncOutboxEntity(
                operationId = newId(),
                householdId = householdId,
                entityType = entityType,
                entityId = entityId,
                operation = op,
                payload = payload,
                expectedVersion = expectedVersion,
                createdAt = now(),
            ),
        )
    }

    private suspend fun logActivity(householdId: String, entityType: String, entityId: String, action: String, payload: String) {
        val j = runCatching { JSONObject(payload) }.getOrNull() ?: JSONObject()
        fun text(k: String) = if (j.has(k) && !j.isNull(k)) j.getString(k).trim().ifBlank { null } else null
        fun long(k: String) = if (j.has(k) && !j.isNull(k)) j.getLong(k) else null
        val actorId = actor()?.takeIf { members.get(it)?.householdId == householdId } ?: members.first(householdId)?.id
        val row = ActivityEntity(
            id = newId(),
            householdId = householdId,
            actorMemberId = actorId,
            entityType = entityType,
            entityId = entityId,
            action = action,
            detail = text("type") ?: text("allocationType") ?: text("direction"),
            amountMinor = long("amountMinor") ?: long("allocatedMinor") ?: long("targetMinor") ?: long("contributionMinor"),
            label = text("name") ?: text("personName") ?: text("displayName") ?: text("label") ?: text("note"),
            createdAt = now(),
        )
        planning.insertActivity(row)
        enqueue(householdId, ACTIVITY, row.id, SyncOutboxEntity.OP_CREATE, Payloads.of(row), null, log = false)
    }

    /** The member using this phone, or the household's first member: who a generated record is "paid by". */
    internal suspend fun actingMember(householdId: String): String? =
        actor()?.takeIf { members.get(it)?.householdId == householdId } ?: members.first(householdId)?.id

    internal fun checkVersion(entity: String, id: String, actual: Int, expected: Int?) {
        if (expected != null && actual != expected) throw VersionConflictException(entity, id)
    }

    // ---------------------------------------------------------------- household

    /** Creates the household, both members, starting accounts and default categories. Returns the creator's member id. */
    suspend fun createHousehold(setup: HouseholdSetup): String = db.withTransaction {
        require(households.getHousehold() == null) { "A household already exists on this phone" }
        val t = now()
        val h = HouseholdEntity(newId(), setup.householdName.trim(), CurrencyCode.EGP.name, setup.localeTag, CAIRO.id, t, t)
        households.insert(h)
        enqueue(h.id, "household", h.id, SyncOutboxEntity.OP_CREATE, Payloads.of(h), null, log = false)

        val me = MemberEntity(newId(), h.id, setup.myName.trim(), MemberRole.OWNER, MemberStatus.ACTIVE, t, t)
        members.insert(me)
        enqueue(h.id, "member", me.id, SyncOutboxEntity.OP_CREATE, Payloads.of(me), null, log = false)
        if (setup.partnerName.isNotBlank()) {
            val partner = MemberEntity(newId(), h.id, setup.partnerName.trim(), MemberRole.MEMBER, MemberStatus.ACTIVE, t + 1, t)
            members.insert(partner)
            enqueue(h.id, "member", partner.id, SyncOutboxEntity.OP_CREATE, Payloads.of(partner), null, log = false)
        }

        setup.accounts.filter { it.name.isNotBlank() }.forEachIndexed { i, a ->
            val acc = AccountEntity(newId(), h.id, a.name.trim(), a.type, h.currency, a.openingMinor, null, true, true, t + i, t)
            accounts.insert(acc)
            enqueue(h.id, "account", acc.id, SyncOutboxEntity.OP_CREATE, Payloads.of(acc), null, log = false)
        }

        Seed.categories.forEachIndexed { i, s ->
            val c = CategoryEntity(newId(), h.id, null, s.key, s.key, s.icon, s.color, s.type, true, true, i, t, t)
            categories.insert(c)
            enqueue(h.id, "category", c.id, SyncOutboxEntity.OP_CREATE, Payloads.of(c), null, log = false)
        }
        logActivity(h.id, "household", h.id, SyncOutboxEntity.OP_CREATE, Payloads.of(h))
        me.id
    }

    suspend fun renameMember(id: String, name: String, expectedVersion: Int) = db.withTransaction {
        val m = members.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion("member", id, m.version, expectedVersion)
        val updated = m.copy(displayName = name.trim(), updatedAt = now(), version = m.version + 1)
        members.update(updated)
        enqueue(m.householdId, "member", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(updated), m.version)
    }

    suspend fun addMember(householdId: String, name: String): String = db.withTransaction {
        val t = now()
        val m = MemberEntity(newId(), householdId, name.trim(), MemberRole.MEMBER, MemberStatus.ACTIVE, t, t)
        members.insert(m)
        enqueue(householdId, "member", m.id, SyncOutboxEntity.OP_CREATE, Payloads.of(m), null)
        m.id
    }

    // ---------------------------------------------------------------- accounts

    suspend fun saveAccount(
        householdId: String,
        id: String?,
        expectedVersion: Int?,
        name: String,
        type: AccountType,
        openingMinor: Long,
        isShared: Boolean,
        ownerUserId: String?,
        creditLimitMinor: Long? = null,
        paymentDueDay: Int? = null,
        statementDay: Int? = null,
        minPaymentPercent: Int? = null,
        minPaymentFloorMinor: Long? = null,
        /** Only used for a new account: an account keeps its currency for life, so its history stays consistent. */
        currency: String = CurrencyCode.EGP.name,
    ): String = db.withTransaction {
        if (name.isBlank()) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        if (CurrencyCode.of(currency) == null) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        val t = now()
        val isCard = type == AccountType.CREDIT_CARD
        val limit = creditLimitMinor?.takeIf { isCard && it > 0 }
        val dueDay = paymentDueDay?.takeIf { isCard }?.coerceIn(1, 28)
        val stmtDay = statementDay?.takeIf { isCard }?.coerceIn(1, 28)
        val minPct = minPaymentPercent?.takeIf { isCard }?.coerceIn(1, 100)
        val minFloor = minPaymentFloorMinor?.takeIf { isCard && it > 0 }
        if (id == null) {
            val a = AccountEntity(newId(), householdId, name.trim(), type, currency, openingMinor,
                if (isShared) null else ownerUserId, isShared, true, t, t, creditLimitMinor = limit, paymentDueDay = dueDay,
                statementDay = stmtDay, minPaymentPercent = minPct, minPaymentFloorMinor = minFloor)
            accounts.insert(a)
            enqueue(householdId, "account", a.id, SyncOutboxEntity.OP_CREATE, Payloads.of(a), null)
            a.id
        } else {
            val a = accounts.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            checkVersion("account", id, a.version, expectedVersion)
            val u = a.copy(name = name.trim(), type = type, openingBalanceMinor = openingMinor, isShared = isShared,
                ownerUserId = if (isShared) null else ownerUserId, updatedAt = t, version = a.version + 1,
                creditLimitMinor = limit, paymentDueDay = dueDay, statementDay = stmtDay, minPaymentPercent = minPct,
                minPaymentFloorMinor = minFloor)
            accounts.update(u)
            enqueue(householdId, "account", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), a.version)
            id
        }
    }

    /**
     * Sets the household's rate for [currency]: [rateMinor] EGP piastres for one unit (one dollar, one gram).
     * Only changes how balances are shown in EGP from now on; saved transactions keep their EGP value.
     */
    suspend fun setExchangeRate(householdId: String, currency: String, rateMinor: Long) = db.withTransaction {
        if (CurrencyCode.of(currency) == null || currency == CurrencyCode.EGP.name || rateMinor <= 0) {
            throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        }
        val dao = db.currencyDao()
        val t = now()
        val actor = runCatching { actor() }.getOrNull()
        val existing = dao.getRate(currency)
        if (existing == null) {
            val r = com.baytna.app.data.db.ExchangeRateEntity(currency, householdId, currency, rateMinor, actor, t, t)
            dao.insertRate(r)
            enqueue(householdId, "exchange_rate", r.id, SyncOutboxEntity.OP_CREATE, Payloads.of(r), null)
        } else if (existing.rateMinor != rateMinor || existing.useAuto) {
            // Typing a rate makes it win over the automatic price again.
            val u = existing.copy(rateMinor = rateMinor, useAuto = false, updatedBy = actor, updatedAt = t, version = existing.version + 1)
            dao.updateRate(u)
            enqueue(householdId, "exchange_rate", u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), existing.version)
        }
    }

    /** "Use automatic price": the typed rate for [currency] steps aside while an automatic price exists. */
    suspend fun useAutomaticPrice(currency: String) = db.withTransaction {
        val dao = db.currencyDao()
        val existing = dao.getRate(currency) ?: return@withTransaction
        if (existing.useAuto) return@withTransaction
        val u = existing.copy(useAuto = true, updatedBy = runCatching { actor() }.getOrNull(), updatedAt = now(), version = existing.version + 1)
        dao.updateRate(u)
        enqueue(existing.householdId, "exchange_rate", u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), existing.version)
    }

    suspend fun setAccountActive(id: String, active: Boolean, expectedVersion: Int) = db.withTransaction {
        val a = accounts.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion("account", id, a.version, expectedVersion)
        val u = a.copy(isActive = active, updatedAt = now(), version = a.version + 1)
        accounts.update(u)
        enqueue(a.householdId, "account", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), a.version)
    }

    // ---------------------------------------------------------------- categories

    suspend fun saveCategory(
        householdId: String,
        id: String?,
        expectedVersion: Int?,
        name: String,
        type: CategoryType,
        icon: String,
        color: Long,
    ): String = db.withTransaction {
        if (name.isBlank()) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        val t = now()
        if (id == null) {
            val c = CategoryEntity(newId(), householdId, null, name.trim(), null, icon, color, type, false, true,
                categories.maxSortOrder(householdId) + 1, t, t)
            categories.insert(c)
            enqueue(householdId, "category", c.id, SyncOutboxEntity.OP_CREATE, Payloads.of(c), null)
            c.id
        } else {
            val c = categories.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            checkVersion("category", id, c.version, expectedVersion)
            // Renaming a system category turns it into a custom name (systemKey dropped).
            val renamed = c.systemKey == null || name.trim() != c.name
            val u = c.copy(name = name.trim(), systemKey = if (renamed) null else c.systemKey, icon = icon, color = color,
                updatedAt = t, version = c.version + 1)
            categories.update(u)
            enqueue(householdId, "category", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), c.version)
            id
        }
    }

    /** Sets the household's budget month start day; it syncs, so both phones split months the same way. */
    suspend fun setMonthStartDay(day: Int) = db.withTransaction {
        val h = households.getHousehold() ?: return@withTransaction
        val d = com.baytna.domain.time.clampStartDay(day)
        if (h.monthStartDay == d) return@withTransaction
        val u = h.copy(monthStartDay = d, updatedAt = now(), version = h.version + 1)
        households.update(u)
        enqueue(h.id, "household", h.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version)
    }

    /** Gives one budget [month] its own start [date], or returns it to the usual day when null. Syncs like the usual day. */
    suspend fun setMonthStart(month: YearMonth, date: LocalDate?) = db.withTransaction {
        val h = households.getHousehold() ?: return@withTransaction
        val starts = h.monthStarts()
        require(date == null || date in starts.allowedStarts(month))
        val dates = starts.with(month, date).encodeDates()
        if (h.monthStartDates == dates) return@withTransaction
        val u = h.copy(monthStartDates = dates, updatedAt = now(), version = h.version + 1)
        households.update(u)
        enqueue(h.id, "household", h.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version)
    }

    /** Sets the household's monthly savings plan; it syncs. An amount of zero removes the plan. */
    suspend fun setSavingsPlan(monthlyMinor: Long, investPercent: Int) = db.withTransaction {
        val h = households.getHousehold() ?: return@withTransaction
        val plan = com.baytna.domain.planning.SavingsPlan.of(monthlyMinor, investPercent)
        if (h.monthlySavingsMinor == plan.monthly.minor && h.investPercent == plan.investPercent) return@withTransaction
        val u = h.copy(monthlySavingsMinor = plan.monthly.minor, investPercent = plan.investPercent, updatedAt = now(), version = h.version + 1)
        households.update(u)
        enqueue(h.id, "household", h.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version)
    }

    /** Sets the target investment mix of the savings plan; it syncs. The suggested mix is stored as null. */
    suspend fun setInvestMix(mix: com.baytna.domain.planning.InvestMix) = db.withTransaction {
        require(mix.isValid) { "Investment mix must add up to 100" }
        val h = households.getHousehold() ?: return@withTransaction
        val suggested = com.baytna.domain.planning.InvestMix.SUGGESTED.encode()
        val encoded = mix.encode().takeIf { it != suggested }
        if (h.investMix == encoded) return@withTransaction
        val u = h.copy(investMix = encoded, updatedAt = now(), version = h.version + 1)
        households.update(u)
        enqueue(h.id, "household", h.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version)
    }

    /** Archives a seeded category if it is still active. Its past transactions keep it; it can be restored in Categories. */
    suspend fun archiveSystemCategory(key: String) = db.withTransaction {
        val h = households.getHousehold() ?: return@withTransaction
        val c = categories.bySystemKey(h.id, key) ?: return@withTransaction
        if (!c.isActive) return@withTransaction
        val u = c.copy(isActive = false, updatedAt = now(), version = c.version + 1)
        categories.update(u)
        enqueue(c.householdId, "category", c.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), c.version)
    }

    suspend fun setCategoryActive(id: String, active: Boolean, expectedVersion: Int) = db.withTransaction {
        val c = categories.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion("category", id, c.version, expectedVersion)
        val u = c.copy(isActive = active, updatedAt = now(), version = c.version + 1)
        categories.update(u)
        enqueue(c.householdId, "category", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), c.version)
    }

    // ---------------------------------------------------------------- transactions

    suspend fun getTransaction(id: String): TransactionEntity? = transactions.get(id)

    /** Validates, then writes the transaction and its outbox row in one Room transaction. Returns the id. */
    suspend fun saveTransaction(input: TransactionInput): String = db.withTransaction {
        val household = households.getHousehold() ?: error("No household")
        val existing = input.id?.let { transactions.get(it) }
        if (input.id != null) {
            if (existing == null || existing.householdId != household.id) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            checkVersion("transaction", existing.id, existing.version, input.expectedVersion)
        }

        val errors = mutableListOf<ValidationError>()
        val isTransfer = input.type == TransactionType.TRANSFER
        val splitAllowed = input.type == TransactionType.EXPENSE || input.type == TransactionType.INCOME
        val splitLines = if (splitAllowed) input.splits else emptyList()
        if (splitLines.isNotEmpty()) {
            val wanted = if (input.type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            val previous = com.baytna.domain.model.Splits.decode(existing?.splits).map { it.categoryId }.toSet() + listOfNotNull(existing?.categoryId)
            val linesOk = com.baytna.domain.model.Splits.isValid(input.amount, splitLines) && splitLines.all { line ->
                val c = categories.get(line.categoryId)
                c != null && c.householdId == household.id && c.type == wanted && (c.isActive || line.categoryId in previous)
            }
            if (!linesOk) errors += ValidationError.INVALID_SPLIT
        }
        val categoryId = if (isTransfer) null else splitLines.firstOrNull()?.categoryId ?: input.categoryId
        val splitsText = com.baytna.domain.model.Splits.encode(splitLines)
        val tagsText = com.baytna.domain.model.Tags.encode(input.tags)
        val destinationId = if (isTransfer) input.destinationAccountId else null
        val ownership = if (isTransfer) Ownership.SHARED else input.ownership
        val personalOwner = if (ownership == Ownership.PERSONAL) input.personalOwnerUserId else null
        val originalId = if (input.type == TransactionType.REFUND) input.originalTransactionId else null

        // Same-household references (invariant 14). New entries need active accounts/categories.
        fun accountOk(a: AccountEntity?, unchanged: Boolean) = a != null && a.householdId == household.id && (a.isActive || unchanged)
        val account = input.accountId?.let { accounts.get(it) }
        if (input.accountId != null && !accountOk(account, existing?.accountId == input.accountId)) errors += ValidationError.INVALID_REFERENCE
        val destination = destinationId?.let { accounts.get(it) }
        if (destinationId != null && !accountOk(destination, existing?.destinationAccountId == destinationId)) errors += ValidationError.INVALID_REFERENCE
        val category = categoryId?.let { categories.get(it) }
        if (categoryId != null && (category == null || category.householdId != household.id ||
                (!category.isActive && existing?.categoryId != categoryId))) errors += ValidationError.INVALID_REFERENCE
        val payer = members.get(input.paidByUserId)
        if (payer == null || payer.householdId != household.id) errors += ValidationError.INVALID_REFERENCE
        if (personalOwner != null) {
            val owner = members.get(personalOwner)
            if (owner == null || owner.householdId != household.id) errors += ValidationError.INVALID_REFERENCE
        }

        val original = originalId?.let { transactions.get(it) }?.takeIf { it.householdId == household.id }
        val otherRefunds = if (originalId != null) transactions.activeRefundsOf(originalId).filter { it.id != input.id } else emptyList()

        errors += TransactionRules.validate(
            TransactionDraft(
                type = input.type,
                amount = input.amount,
                accountId = input.accountId,
                destinationAccountId = destinationId,
                categoryId = categoryId,
                categoryType = category?.type,
                ownership = ownership,
                personalOwnerUserId = personalOwner,
                originalTransactionId = originalId,
            ),
            original?.toLedger(),
            otherRefunds.map { it.toLedger() },
        )

        // An expense that has refunds must stay an expense and keep amount >= refunded total.
        if (existing != null && existing.type == TransactionType.EXPENSE) {
            val refunded = transactions.activeRefundsOf(existing.id).sumOf { it.amountMinor }
            if (refunded > 0 && (input.type != TransactionType.EXPENSE || input.amount.minor < refunded)) {
                errors += ValidationError.HAS_ACTIVE_REFUNDS
            }
        }
        // Multi-currency: the row is in its account's currency, with its EGP value (and, for transfers between
        // currencies, what reached the destination) fixed when it is saved.
        val rates = resolvedRates(db.currencyDao().rateList(household.id), db.currencyDao().assetPriceList(household.id), now())
        val currency = account?.currency ?: household.currency
        val baseMinor: Long? = if (currency == household.currency) null else
            input.baseAmount?.minor?.takeIf { it > 0 } ?: rates.toBase(input.amount.minor, currency)
        if (currency != household.currency && baseMinor == null) errors += ValidationError.MISSING_RATE
        val destinationMinor: Long? = if (destination == null || destination.currency == currency) null else
            input.destinationAmount?.minor?.takeIf { it > 0 } ?: rates.convert(input.amount.minor, currency, destination.currency)
        if (destination != null && destination.currency != currency && destinationMinor == null) errors += ValidationError.MISSING_RATE
        if (errors.isNotEmpty()) throw ValidationException(errors.distinct())

        val t = now()
        if (existing == null) {
            val id = input.fixedId ?: newId()
            val row = TransactionEntity(
                id = id,
                householdId = household.id,
                accountId = input.accountId!!,
                destinationAccountId = destinationId,
                categoryId = categoryId,
                type = input.type,
                amountMinor = input.amount.minor,
                currency = currency,
                paidByUserId = input.paidByUserId,
                ownership = ownership,
                personalOwnerUserId = personalOwner,
                occurredAt = input.occurredAt,
                note = input.note.trim(),
                transferGroupId = if (isTransfer) id else null,
                originalTransactionId = originalId,
                createdBy = input.actorUserId,
                createdAt = t,
                updatedAt = t,
                splits = splitsText,
                tags = tagsText,
                baseAmountMinor = baseMinor,
                destinationAmountMinor = destinationMinor,
            )
            transactions.insert(row)
            enqueue(household.id, "transaction", id, SyncOutboxEntity.OP_CREATE, Payloads.of(row), null)
            id
        } else {
            val row = existing.copy(
                accountId = input.accountId!!,
                destinationAccountId = destinationId,
                categoryId = categoryId,
                type = input.type,
                amountMinor = input.amount.minor,
                currency = currency,
                paidByUserId = input.paidByUserId,
                ownership = ownership,
                personalOwnerUserId = personalOwner,
                occurredAt = input.occurredAt,
                note = input.note.trim(),
                transferGroupId = if (isTransfer) existing.id else null,
                originalTransactionId = originalId,
                updatedAt = t,
                version = existing.version + 1,
                syncState = SyncState.PENDING,
                splits = splitsText,
                tags = tagsText,
                baseAmountMinor = baseMinor,
                destinationAmountMinor = destinationMinor,
            )
            transactions.update(row)
            enqueue(household.id, "transaction", row.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(row), existing.version)
            row.id
        }
    }

    /** Soft delete with a versioned tombstone. Expenses that still have refunds cannot be deleted. */
    suspend fun softDeleteTransaction(id: String, expectedVersion: Int) = db.withTransaction {
        val tx = transactions.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion("transaction", id, tx.version, expectedVersion)
        if (tx.deletedAt != null) return@withTransaction
        if (tx.type == TransactionType.EXPENSE && transactions.activeRefundsOf(id).isNotEmpty()) {
            throw ValidationException(listOf(ValidationError.HAS_ACTIVE_REFUNDS))
        }
        val t = now()
        val row = tx.copy(deletedAt = t, updatedAt = t, version = tx.version + 1, syncState = SyncState.PENDING)
        transactions.update(row)
        enqueue(tx.householdId, "transaction", id, SyncOutboxEntity.OP_DELETE, Payloads.of(row), tx.version)
    }

    suspend fun restoreTransaction(id: String, expectedVersion: Int) = db.withTransaction {
        val tx = transactions.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion("transaction", id, tx.version, expectedVersion)
        if (tx.deletedAt == null) return@withTransaction
        if (tx.type == TransactionType.REFUND && tx.originalTransactionId != null) {
            val original = transactions.get(tx.originalTransactionId)
            val errs = TransactionRules.validate(
                TransactionDraft(tx.type, Money(tx.amountMinor), tx.accountId, null, tx.categoryId, null, tx.ownership,
                    tx.personalOwnerUserId, tx.originalTransactionId),
                original?.toLedger(),
                transactions.activeRefundsOf(tx.originalTransactionId).map { it.toLedger() },
            )
            if (errs.isNotEmpty()) throw ValidationException(errs)
        }
        val row = tx.copy(deletedAt = null, updatedAt = now(), version = tx.version + 1, syncState = SyncState.PENDING)
        transactions.update(row)
        enqueue(tx.householdId, "transaction", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(row), tx.version)
    }

    // ---------------------------------------------------------------- budgets

    /**
     * Creates the monthly hybrid budget. When [copyPrevious] and last month has a budget, copies its
     * planning income and allocations; if rollover is enabled, each category limit carries last
     * month's remaining (or overspend) as rollover, measured over last month as set by [starts].
     * A budget that already exists is only replaced when its version is passed as [replaceVersion].
     */
    suspend fun createMonthlyBudget(
        householdId: String, month: YearMonth, copyPrevious: Boolean, starts: MonthStarts = MonthStarts.CALENDAR, replaceVersion: Int? = null,
    ): String = db.withTransaction {
        val previous = if (copyPrevious) budgets.getMonthly(householdId, month.minusMonths(1).atDay(1).toString()) else null
        // Replacing with a copy of nothing would only empty the budget.
        if (copyPrevious && previous == null && replaceVersion != null) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        val (b, started) = startBudget(householdId, month, previous?.planningIncomeMinor ?: 0L, previous?.rolloverEnabled ?: false, replaceVersion)
        if (started && previous != null) {
            val t = now()
            val prevAllocations = currentAllocations(previous, starts)
            val rollovers = rolloversFrom(previous, prevAllocations, starts)
            prevAllocations.forEachIndexed { i, a ->
                val copy = a.copy(
                    id = newId(),
                    budgetId = b.id,
                    rolloverMinor = a.categoryId?.let { rollovers[it to a.accountId]?.minor } ?: 0L,
                    createdAt = t + i,
                    updatedAt = t,
                    version = 1,
                )
                budgets.insertAllocation(copy)
                enqueue(householdId, "budget_allocation", copy.id, SyncOutboxEntity.OP_CREATE, Payloads.of(copy), null, log = false)
            }
        }
        b.id
    }

    /**
     * The month's budget without any lines, and true; or the budget that is already there, untouched, and false when
     * [replaceVersion] is null. The month's row is used again when there is one, so both phones keep the same budget id.
     * A null [rolloverEnabled] keeps the replaced budget's setting.
     */
    private suspend fun startBudget(
        householdId: String, month: YearMonth, planningIncomeMinor: Long, rolloverEnabled: Boolean?, replaceVersion: Int?,
    ): Pair<BudgetEntity, Boolean> {
        val t = now()
        val old = budgets.getMonthlyRow(householdId, month.atDay(1).toString())
        if (old == null) {
            val b = BudgetEntity(
                id = newId(),
                householdId = householdId,
                name = month.toString(),
                mode = "HYBRID",
                periodType = BudgetPeriodType.MONTHLY,
                startDate = month.atDay(1).toString(),
                endDate = month.atEndOfMonth().toString(),
                rolloverEnabled = rolloverEnabled ?: false,
                status = BudgetEntity.STATUS_ACTIVE,
                planningIncomeMinor = planningIncomeMinor,
                createdAt = t,
                updatedAt = t,
            )
            budgets.insert(b)
            enqueue(householdId, "budget", b.id, SyncOutboxEntity.OP_CREATE, Payloads.of(b), null)
            return b to true
        }
        val wasDeleted = old.status == BudgetEntity.STATUS_DELETED
        if (!wasDeleted) {
            if (replaceVersion == null) return old to false
            checkVersion("budget", old.id, old.version, replaceVersion)
        }
        clearAllocations(old)
        val u = old.copy(
            planningIncomeMinor = planningIncomeMinor, rolloverEnabled = rolloverEnabled ?: (!wasDeleted && old.rolloverEnabled),
            status = BudgetEntity.STATUS_ACTIVE, updatedAt = t, version = old.version + 1,
        )
        budgets.update(u)
        enqueue(householdId, "budget", u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), old.version,
            action = if (wasDeleted) SyncOutboxEntity.OP_CREATE else SyncOutboxEntity.OP_UPDATE)
        return u to true
    }

    private suspend fun clearAllocations(b: BudgetEntity) = budgets.getAllocations(b.id).forEach { a ->
        budgets.deleteAllocation(a.id)
        enqueue(b.householdId, "budget_allocation", a.id, SyncOutboxEntity.OP_DELETE, Payloads.of(a), a.version, log = false)
    }

    /** Deletes a month's plan: its lines go, and the row stays marked as deleted. Transactions are not touched. */
    suspend fun deleteBudget(budgetId: String, expectedVersion: Int) = db.withTransaction {
        val b = budgets.get(budgetId) ?: return@withTransaction
        if (b.status == BudgetEntity.STATUS_DELETED) return@withTransaction
        checkVersion("budget", budgetId, b.version, expectedVersion)
        clearAllocations(b)
        val u = b.copy(status = BudgetEntity.STATUS_DELETED, updatedAt = now(), version = b.version + 1)
        budgets.update(u)
        enqueue(b.householdId, "budget", b.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), b.version, action = SyncOutboxEntity.OP_DELETE)
    }

    /** What each limit of [budget], by category and account, carries into the next month: its remaining amount, or nothing when rollover is off. */
    private suspend fun rolloversFrom(budget: BudgetEntity, allocations: List<BudgetAllocationEntity>, starts: MonthStarts): Map<Pair<String, String?>, Money> {
        if (!budget.rolloverEnabled) return emptyMap()
        val period = Period.month(budget.month(), starts)
        // Same figures as the Budgets screen: EGP values, with Savings accounts left out.
        val savingsIds = accounts.getAll(budget.householdId).filter { it.type == AccountType.SAVINGS }.map { it.id }.toSet()
        val spending = CashFlowCalculator.spendable(
            transactions.getAll(budget.householdId).filter { it.deletedAt == null && period.contains(it.occurredAt) }
                .flatMap { it.toBaseLedgerEntries() },
            savingsIds,
        )
        return BudgetMath.report(Money(budget.planningIncomeMinor), allocations.map { it.toAllocation() }, spending)
            .lines.associate { (it.allocation.categoryId!! to it.allocation.accountId) to BudgetMath.rolloverFrom(it, true) }
    }

    /**
     * The allocations of [budget] with each carried amount worked out again from last month as it is now. The stored amount
     * is from the day the budget was created, so it goes stale when last month's entries, limits or start dates change.
     * Lines stored without a carried amount never get one, and nothing is written.
     */
    private suspend fun currentAllocations(budget: BudgetEntity, starts: MonthStarts): List<BudgetAllocationEntity> {
        val stored = budgets.getAllocations(budget.id)
        if (stored.none { it.rolloverMinor != 0L }) return stored
        val previous = budgets.getMonthly(budget.householdId, budget.month().minusMonths(1).atDay(1).toString()) ?: return stored
        val rollovers = rolloversFrom(previous, currentAllocations(previous, starts), starts)
        return stored.map { a ->
            if (a.rolloverMinor == 0L) a else a.copy(rolloverMinor = a.categoryId?.let { rollovers[it to a.accountId]?.minor } ?: 0L)
        }
    }

    /**
     * Creates the month's budget from amounts the user has reviewed (see [com.baytna.domain.finance.BudgetDraft]).
     * Zero amounts are skipped. A budget that already exists, for example synced from the other phone, is left as it is
     * unless its version is passed as [replaceVersion]; then these amounts take the place of all its lines.
     */
    suspend fun createBudgetWithLimits(
        householdId: String,
        month: YearMonth,
        planningIncomeMinor: Long,
        limits: List<com.baytna.domain.finance.DraftLimit>,
        savingsMinor: Long,
        replaceVersion: Int? = null,
    ): String = db.withTransaction {
        if (planningIncomeMinor < 0 || savingsMinor < 0) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        val (b, started) = startBudget(householdId, month, planningIncomeMinor, rolloverEnabled = null, replaceVersion)
        val id = b.id
        if (!started) return@withTransaction id
        val t = now()
        limits.filter { it.amount.minor != 0L }.forEachIndexed { i, l ->
            saveAllocation(id, null, null, AllocationType.CATEGORY_LIMIT, l.categoryId, l.amount.minor, null, log = false, createdAt = t + i,
                accountId = l.accountId)
        }
        if (savingsMinor > 0) saveAllocation(id, null, null, AllocationType.SAVINGS, null, savingsMinor, null, log = false)
        id
    }

    suspend fun updateBudget(budgetId: String, expectedVersion: Int, planningIncomeMinor: Long, rolloverEnabled: Boolean) = db.withTransaction {
        val b = budgets.get(budgetId) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion("budget", budgetId, b.version, expectedVersion)
        require(planningIncomeMinor >= 0)
        val u = b.copy(planningIncomeMinor = planningIncomeMinor, rolloverEnabled = rolloverEnabled, updatedAt = now(), version = b.version + 1)
        budgets.update(u)
        enqueue(b.householdId, "budget", b.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), b.version)
    }

    suspend fun saveAllocation(
        budgetId: String,
        id: String?,
        expectedVersion: Int?,
        type: AllocationType,
        categoryId: String?,
        allocatedMinor: Long,
        label: String?,
        /** False when the line is part of creating a budget, which has its own activity entry. */
        log: Boolean = true,
        /** Lines are listed in this order. */
        createdAt: Long = now(),
        /** Category limits only: the account the limit is for, or null for all accounts. */
        accountId: String? = null,
    ): String = db.withTransaction {
        val b = budgets.get(budgetId)?.takeIf { it.status != BudgetEntity.STATUS_DELETED }
            ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        if (allocatedMinor < 0) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        val catId = if (type == AllocationType.CATEGORY_LIMIT) categoryId else null
        val accId = if (type == AllocationType.CATEGORY_LIMIT) accountId else null
        if (type == AllocationType.CATEGORY_LIMIT) {
            val c = catId?.let { categories.get(it) }
            if (c == null || c.householdId != b.householdId || c.type != CategoryType.EXPENSE) {
                throw ValidationException(listOf(ValidationError.CATEGORY_REQUIRED))
            }
            if (accId != null && accounts.get(accId)?.takeIf { it.householdId == b.householdId && it.type != AccountType.SAVINGS } == null) {
                throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            }
            val dup = budgets.getAllocations(budgetId).any { it.categoryId == catId && it.accountId == accId && it.id != id }
            if (dup) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        }
        val t = now()
        if (id == null) {
            val a = BudgetAllocationEntity(newId(), budgetId, catId, type, allocatedMinor, 0L, label?.trim()?.ifBlank { null }, createdAt, t,
                accountId = accId)
            budgets.insertAllocation(a)
            enqueue(b.householdId, "budget_allocation", a.id, SyncOutboxEntity.OP_CREATE, Payloads.of(a), null, log = log)
            a.id
        } else {
            val a = budgets.getAllocation(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            checkVersion("budget_allocation", id, a.version, expectedVersion)
            val u = a.copy(allocationType = type, categoryId = catId, accountId = accId, allocatedMinor = allocatedMinor,
                label = label?.trim()?.ifBlank { null }, updatedAt = t, version = a.version + 1)
            budgets.updateAllocation(u)
            enqueue(b.householdId, "budget_allocation", id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), a.version)
            id
        }
    }

    /** Moves [amountMinor] of one category limit to another in the same budget, both or neither. The plan's total stays the same. */
    suspend fun moveLimit(fromId: String, fromVersion: Int, toId: String, toVersion: Int, amountMinor: Long) = db.withTransaction {
        val from = budgets.getAllocation(fromId)
        val to = budgets.getAllocation(toId)
        if (from == null || to == null || fromId == toId || from.budgetId != to.budgetId ||
            from.allocationType != AllocationType.CATEGORY_LIMIT || to.allocationType != AllocationType.CATEGORY_LIMIT) {
            throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        }
        if (amountMinor <= 0 || amountMinor > from.allocatedMinor) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        saveAllocation(from.budgetId, from.id, fromVersion, from.allocationType, from.categoryId, from.allocatedMinor - amountMinor, from.label, accountId = from.accountId)
        saveAllocation(to.budgetId, to.id, toVersion, to.allocationType, to.categoryId, to.allocatedMinor + amountMinor, to.label, accountId = to.accountId)
        Unit
    }

    suspend fun deleteAllocation(id: String, expectedVersion: Int) = db.withTransaction {
        val a = budgets.getAllocation(id) ?: return@withTransaction
        checkVersion("budget_allocation", id, a.version, expectedVersion)
        val b = budgets.get(a.budgetId) ?: return@withTransaction
        budgets.deleteAllocation(id)
        enqueue(b.householdId, "budget_allocation", id, SyncOutboxEntity.OP_DELETE, Payloads.of(a), a.version)
    }

    // ---------------------------------------------------------------- savings goals

    suspend fun saveGoal(
        householdId: String,
        id: String?,
        expectedVersion: Int?,
        name: String,
        targetMinor: Long,
        ownerUserId: String?,
        targetDate: LocalDate?,
        icon: String = "savings",
        linkedAccountId: String? = null,
    ): String = db.withTransaction {
        val errors = buildList<ValidationError> {
            if (name.isBlank()) add(ValidationError.NAME_REQUIRED)
            if (targetMinor <= 0) add(ValidationError.AMOUNT_NOT_POSITIVE)
            if (ownerUserId != null && members.get(ownerUserId)?.householdId != householdId) add(ValidationError.INVALID_REFERENCE)
            if (linkedAccountId != null) {
                val a = accounts.get(linkedAccountId)
                val taken = planning.goalsFollowing(linkedAccountId).any { it.id != id }
                if (a == null || a.householdId != householdId || !a.isActive || a.type != AccountType.SAVINGS || taken) {
                    add(ValidationError.GOAL_ACCOUNT_INVALID)
                }
            }
        }
        if (errors.isNotEmpty()) throw ValidationException(errors)
        val t = now()
        if (id == null) {
            val g = SavingsGoalEntity(newId(), householdId, name.trim(), targetMinor, CurrencyCode.EGP.name, ownerUserId,
                targetDate?.toString(), icon, t, t, linkedAccountId = linkedAccountId)
            planning.insertGoal(g)
            enqueue(householdId, Records.GOAL, g.id, SyncOutboxEntity.OP_CREATE, Payloads.of(g), null)
            g.id
        } else {
            val g = planning.getGoal(id)?.takeIf { it.householdId == householdId && it.deletedAt == null }
                ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            checkVersion(Records.GOAL, id, g.version, expectedVersion)
            val u = g.copy(name = name.trim(), targetMinor = targetMinor, ownerUserId = ownerUserId, targetDate = targetDate?.toString(),
                icon = icon, updatedAt = t, version = g.version + 1, linkedAccountId = linkedAccountId)
            planning.updateGoal(u)
            enqueue(householdId, Records.GOAL, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), g.version)
            id
        }
    }

    /** Soft-deletes a goal. Its movements stay as history; the money was never moved, so balances are unaffected. */
    suspend fun deleteGoal(id: String, expectedVersion: Int) = db.withTransaction {
        val g = planning.getGoal(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion(Records.GOAL, id, g.version, expectedVersion)
        if (g.deletedAt != null) return@withTransaction
        val t = now()
        val u = g.copy(deletedAt = t, updatedAt = t, version = g.version + 1)
        planning.updateGoal(u)
        enqueue(g.householdId, Records.GOAL, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), g.version)
    }

    /** Adds money to a goal, or takes some out. A withdrawal cannot exceed what is saved. */
    suspend fun addGoalMovement(
        goalId: String,
        type: ContributionType,
        amount: Money,
        memberId: String,
        note: String,
        occurredAt: Long,
    ): String = db.withTransaction {
        val g = planning.getGoal(goalId)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        if (!amount.isPositive) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        if (members.get(memberId)?.householdId != g.householdId) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        if (g.linkedAccountId != null) throw ValidationException(listOf(ValidationError.GOAL_FOLLOWS_ACCOUNT))
        if (type == ContributionType.WITHDRAWAL &&
            !SavingsMath.canWithdraw(planning.activeContributions(goalId).map { it.toMovement() }, amount)) {
            throw ValidationException(listOf(ValidationError.WITHDRAWAL_EXCEEDS_SAVED))
        }
        val t = now()
        val c = GoalContributionEntity(newId(), g.householdId, goalId, type, amount.minor, memberId, note.trim(), occurredAt, t, t)
        planning.insertContribution(c)
        enqueue(g.householdId, Records.CONTRIBUTION, c.id, SyncOutboxEntity.OP_CREATE, Payloads.of(c), null)
        c.id
    }

    /**
     * Closes this year of a yearly cost: what was saved for it is taken out, and the next year starts with
     * [nextCostMinor] and the next date. The payment itself is an ordinary transaction, recorded separately.
     */
    suspend fun markYearlyCostPaid(id: String, expectedVersion: Int, nextCostMinor: Long, memberId: String) = db.withTransaction {
        val g = planning.getGoal(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        val kind = YearlyCostKind.fromKey(g.icon)
        val due = g.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (kind == null || due == null) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        val saved = SavingsMath.saved(planning.activeContributions(id).map { it.toMovement() })
        val t = now()
        if (saved.isPositive) addGoalMovement(id, ContributionType.WITHDRAWAL, saved, memberId, "", t)
        val today = Instant.ofEpochMilli(t).atZone(CAIRO).toLocalDate()
        saveGoal(g.householdId, id, expectedVersion, g.name, nextCostMinor, g.ownerUserId,
            YearlyCostDates.nextAfterPayment(kind, due, today), g.icon)
    }

    suspend fun deleteGoalMovement(id: String, expectedVersion: Int) = db.withTransaction {
        val c = planning.getContribution(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion(Records.CONTRIBUTION, id, c.version, expectedVersion)
        if (c.deletedAt != null) return@withTransaction
        if (c.type == ContributionType.CONTRIBUTION) {
            val rest = planning.activeContributions(c.goalId).filter { it.id != id }.map { it.toMovement() }
            if (SavingsMath.saved(rest).isNegative) throw ValidationException(listOf(ValidationError.WITHDRAWAL_EXCEEDS_SAVED))
        }
        val t = now()
        val u = c.copy(deletedAt = t, updatedAt = t, version = c.version + 1)
        planning.updateContribution(u)
        enqueue(c.householdId, Records.CONTRIBUTION, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), c.version)
    }

    // ---------------------------------------------------------------- recurring

    suspend fun saveRecurring(input: RecurringInput): String = db.withTransaction {
        val household = households.getHousehold() ?: error("No household")
        val errors = mutableListOf<ValidationError>()
        if (input.name.isBlank()) errors += ValidationError.NAME_REQUIRED
        if (!input.amount.isPositive) errors += ValidationError.AMOUNT_NOT_POSITIVE
        if (input.type !in RECURRING_TYPES) errors += ValidationError.INVALID_REFERENCE
        val isTransfer = input.type == TransactionType.TRANSFER
        val existing = input.id?.let { planning.getRule(it) }
        if (input.id != null) {
            if (existing == null || existing.householdId != household.id || existing.deletedAt != null) {
                throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            }
            checkVersion(Records.RULE, existing.id, existing.version, input.expectedVersion)
        }
        val account = accounts.get(input.accountId)
        if (account == null || account.householdId != household.id || (!account.isActive && existing?.accountId != input.accountId)) {
            errors += ValidationError.ACCOUNT_REQUIRED
        }
        // Transfers move money between two of the household's accounts; they have no category and are always shared.
        val destinationId = if (isTransfer) input.destinationAccountId else null
        val categoryId = if (isTransfer) null else input.categoryId
        val ownership = if (isTransfer) Ownership.SHARED else input.ownership
        if (isTransfer) {
            val destination = destinationId?.let { accounts.get(it) }
            if (destination == null || destination.householdId != household.id ||
                (!destination.isActive && existing?.destinationAccountId != destinationId)) {
                errors += ValidationError.DESTINATION_REQUIRED
            } else if (destinationId == input.accountId) errors += ValidationError.SAME_SOURCE_AND_DESTINATION
        } else {
            val category = categoryId?.let { categories.get(it) }
            val wantedType = if (input.type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            if (category == null || category.householdId != household.id) errors += ValidationError.CATEGORY_REQUIRED
            else if (category.type != wantedType) errors += ValidationError.CATEGORY_TYPE_MISMATCH
        }
        if (members.get(input.paidByUserId)?.householdId != household.id) errors += ValidationError.INVALID_REFERENCE
        val personalOwner = if (ownership == Ownership.PERSONAL) input.personalOwnerUserId else null
        if (ownership == Ownership.PERSONAL && (personalOwner == null || members.get(personalOwner)?.householdId != household.id)) {
            errors += ValidationError.PERSONAL_OWNER_REQUIRED
        }
        if (errors.isNotEmpty()) throw ValidationException(errors.distinct())

        val interval = input.interval.coerceIn(1, 99)
        val endDate = input.paymentCount?.takeIf { it > 0 }?.coerceAtMost(360)
            ?.let { Recurrence.occurrence(input.startDate, input.frequency, interval, (it - 1).toLong()).toString() }
        val t = now()
        if (existing == null) {
            val r = RecurringRuleEntity(
                id = newId(), householdId = household.id, name = input.name.trim(), type = input.type, amountMinor = input.amount.minor,
                accountId = input.accountId, categoryId = categoryId, paidByUserId = input.paidByUserId,
                ownership = ownership, personalOwnerUserId = personalOwner, frequency = input.frequency, interval = interval,
                startDate = input.startDate.toString(), nextDueDate = input.startDate.toString(), isActive = true,
                createdAt = t, updatedAt = t, destinationAccountId = destinationId, endDate = endDate,
            )
            planning.insertRule(r)
            enqueue(household.id, Records.RULE, r.id, SyncOutboxEntity.OP_CREATE, Payloads.of(r), null)
            r.id
        } else {
            val scheduleChanged = existing.startDate != input.startDate.toString() || existing.frequency != input.frequency ||
                existing.interval != interval
            // A new schedule continues from the oldest open occurrence; nothing already handled comes back.
            val nextDue = if (scheduleChanged) {
                Recurrence.onOrAfter(input.startDate, input.frequency, interval, LocalDate.parse(existing.nextDueDate)).toString()
            } else existing.nextDueDate
            val u = existing.copy(
                name = input.name.trim(), type = input.type, amountMinor = input.amount.minor, accountId = input.accountId,
                categoryId = categoryId, paidByUserId = input.paidByUserId, ownership = ownership,
                personalOwnerUserId = personalOwner, frequency = input.frequency, interval = interval,
                startDate = input.startDate.toString(), nextDueDate = nextDue, updatedAt = t, version = existing.version + 1,
                destinationAccountId = destinationId, endDate = endDate,
                isActive = existing.isActive && (endDate == null || !LocalDate.parse(nextDue).isAfter(LocalDate.parse(endDate))),
            )
            planning.updateRule(u)
            enqueue(household.id, Records.RULE, u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), existing.version)
            u.id
        }
    }

    suspend fun setRecurringActive(id: String, active: Boolean, expectedVersion: Int) = db.withTransaction {
        val r = planning.getRule(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion(Records.RULE, id, r.version, expectedVersion)
        val u = r.copy(isActive = active, updatedAt = now(), version = r.version + 1)
        planning.updateRule(u)
        enqueue(r.householdId, Records.RULE, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), r.version)
    }

    /** Points recurring rules at another account, for example every subscription of a card that is being replaced. */
    suspend fun moveRecurring(ids: List<String>, toAccountId: String) = db.withTransaction {
        val target = accounts.get(toAccountId) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        for (id in ids) {
            val r = planning.getRule(id) ?: continue
            if (r.householdId != target.householdId || r.accountId == toAccountId || r.destinationAccountId == toAccountId) continue
            val u = r.copy(accountId = toAccountId, updatedAt = now(), version = r.version + 1)
            planning.updateRule(u)
            enqueue(r.householdId, Records.RULE, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), r.version)
        }
    }

    suspend fun deleteRecurring(id: String, expectedVersion: Int) = db.withTransaction {
        val r = planning.getRule(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion(Records.RULE, id, r.version, expectedVersion)
        if (r.deletedAt != null) return@withTransaction
        val t = now()
        val u = r.copy(deletedAt = t, isActive = false, updatedAt = t, version = r.version + 1)
        planning.updateRule(u)
        enqueue(r.householdId, Records.RULE, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), r.version)
    }

    /**
     * Posts the oldest open occurrence as a real transaction (optionally with a different amount, for bills that vary)
     * and moves the rule to its next date. The transaction id is derived from the rule and date, so if the partner
     * already confirmed it on their phone, nothing is posted twice. Returns the transaction id.
     */
    suspend fun confirmRecurring(id: String, expectedVersion: Int, amount: Money?, actorUserId: String): String = db.withTransaction {
        val r = planning.getRule(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion(Records.RULE, id, r.version, expectedVersion)
        val due = LocalDate.parse(r.nextDueDate)
        val txId = recurringTransactionId(r.id, due)
        if (transactions.get(txId) == null) {
            saveTransaction(
                TransactionInput(
                    type = r.type, amount = amount ?: Money(r.amountMinor), accountId = r.accountId,
                    destinationAccountId = r.destinationAccountId.takeIf { r.type == TransactionType.TRANSFER },
                    categoryId = r.categoryId, paidByUserId = r.paidByUserId, ownership = r.ownership,
                    personalOwnerUserId = r.personalOwnerUserId, occurredAt = noonCairo(due), note = r.name,
                    originalTransactionId = null, actorUserId = actorUserId, fixedId = txId,
                ),
            )
        }
        advance(r, log = false)
        txId
    }

    /** Skips the oldest open occurrence without posting anything. */
    suspend fun skipRecurring(id: String, expectedVersion: Int) = db.withTransaction {
        val r = planning.getRule(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        checkVersion(Records.RULE, id, r.version, expectedVersion)
        advance(r, log = true)
    }

    private suspend fun advance(r: RecurringRuleEntity, log: Boolean) {
        val next = Recurrence.nextAfter(LocalDate.parse(r.startDate), r.frequency, r.interval, LocalDate.parse(r.nextDueDate))
        // An installment plan stops by itself after its last payment.
        val finished = r.endDate?.let { next.isAfter(LocalDate.parse(it)) } == true
        val u = r.copy(nextDueDate = next.toString(), updatedAt = now(), version = r.version + 1, isActive = r.isActive && !finished)
        planning.updateRule(u)
        enqueue(r.householdId, Records.RULE, r.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), r.version, log = log, action = ACTION_SKIP)
    }

    /** Active rules with an occurrence on or before [until], for reminders. */
    suspend fun dueRecurring(householdId: String, until: LocalDate): List<RecurringRuleEntity> =
        planning.activeRules(householdId).filter { !LocalDate.parse(it.nextDueDate).isAfter(until) }

    suspend fun currentHousehold(): HouseholdEntity? = households.getHousehold()

    suspend fun categoriesById(householdId: String): Map<String, CategoryEntity> =
        categories.observeCategories(householdId).first().associateBy { it.id }

    suspend fun allTransactions(householdId: String): List<TransactionEntity> = transactions.getAll(householdId)

    /** The month's budget as every screen, the widget and reminders show it, with up-to-date carried amounts. */
    suspend fun budgetWithAllocations(householdId: String, month: YearMonth): Pair<BudgetEntity, List<BudgetAllocationEntity>>? {
        val b = budgets.getMonthly(householdId, month.atDay(1).toString()) ?: return null
        val starts = households.getHousehold()?.monthStarts() ?: MonthStarts.CALENDAR
        return b to currentAllocations(b, starts)
    }

    // ---------------------------------------------------------------- export

    /** CSV of every transaction (including deleted rows, flagged), amounts in pounds with 2 decimals. */
    suspend fun exportTransactionsCsv(categoryName: (CategoryEntity) -> String): String {
        val h = households.getHousehold() ?: return ""
        val accs = mutableMapOf<String, AccountEntity?>()
        val cats = mutableMapOf<String, CategoryEntity?>()
        val mems = mutableMapOf<String, MemberEntity?>()
        suspend fun acc(id: String?) = id?.let { accs.getOrPut(it) { accounts.get(it) }?.name } ?: ""
        suspend fun cat(id: String?) = id?.let { cats.getOrPut(it) { categories.get(it) }?.let(categoryName) } ?: ""
        suspend fun mem(id: String?) = id?.let { mems.getOrPut(it) { members.get(it) }?.displayName } ?: ""
        val sb = StringBuilder()
        sb.append("id,date,type,amount,currency,account,destination_account,category,paid_by,ownership,personal_owner,note,deleted\n")
        for (t in transactions.getAll(h.id)) {
            val date = java.time.Instant.ofEpochMilli(t.occurredAt).atZone(CAIRO).toLocalDate().toString()
            val cells = listOf(
                t.id, date, t.type.name, com.baytna.domain.money.MoneyParser.toEditable(Money(t.amountMinor)).let { amt ->
                    if ('.' in amt) amt else "$amt.00"
                }, t.currency, acc(t.accountId), acc(t.destinationAccountId), cat(t.categoryId), mem(t.paidByUserId),
                t.ownership.name, mem(t.personalOwnerUserId), t.note, if (t.deletedAt != null) "true" else "false",
            )
            sb.append(cells.joinToString(",") { csvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    private fun csvCell(s: String): String {
        // Neutralize spreadsheet formula injection and quote when needed.
        val safe = if (s.isNotEmpty() && s[0] in "=+-@" && s.toBigDecimalOrNull() == null) "'$s" else s
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    companion object {
        /** Activity action for a skipped recurring occurrence. */
        const val ACTION_SKIP = "SKIP"

        /** Transaction types a recurring item can post. */
        val RECURRING_TYPES = setOf(TransactionType.INCOME, TransactionType.EXPENSE, TransactionType.TRANSFER)
    }
}
