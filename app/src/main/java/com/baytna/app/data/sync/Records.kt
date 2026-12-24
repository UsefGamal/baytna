package com.baytna.app.data.sync

import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.ActivityEntity
import com.baytna.app.data.db.DebtEntity
import com.baytna.app.data.db.HoldingEntity
import com.baytna.app.data.db.DebtPaymentEntity
import com.baytna.app.data.db.ExchangeRateEntity
import com.baytna.app.data.db.AssetPriceEntity
import com.baytna.app.data.db.GameyaEntity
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
import com.baytna.app.data.db.SyncState
import com.baytna.app.data.db.TransactionEntity
import com.baytna.app.data.repo.Payloads
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.BudgetPeriodType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.MemberRole
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.Frequency
import org.json.JSONObject

/** Parses outbox/cloud payloads (written by [Payloads]) back into Room rows. */
internal object Records {
    const val HOUSEHOLD = "household"
    const val MEMBER = "member"
    const val ACCOUNT = "account"
    const val CATEGORY = "category"
    const val TRANSACTION = "transaction"
    const val BUDGET = "budget"
    const val ALLOCATION = "budget_allocation"
    const val GOAL = "savings_goal"
    const val CONTRIBUTION = "goal_contribution"
    const val RULE = "recurring_rule"
    const val ACTIVITY = "activity"
    const val DEBT = "debt"
    const val DEBT_PAYMENT = "debt_payment"
    const val GAMEYA = "gameya"
    const val RATE = "exchange_rate"
    const val HOLDING = "holding"
    const val PRICE = "asset_price"

    /** Parents before children, so foreign keys hold when a batch is applied. */
    val APPLY_ORDER = listOf(HOUSEHOLD, MEMBER, ACCOUNT, CATEGORY, BUDGET, TRANSACTION, ALLOCATION, GOAL, CONTRIBUTION, RULE, DEBT, DEBT_PAYMENT, GAMEYA, RATE, PRICE, HOLDING, ACTIVITY)

    private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else getString(k)
    private fun JSONObject.long(k: String, fallback: Long): Long = if (!has(k) || isNull(k)) fallback else getLong(k)
    private fun JSONObject.longOrNull(k: String): Long? = if (!has(k) || isNull(k)) null else getLong(k)

    fun household(j: JSONObject) = HouseholdEntity(
        id = j.getString("id"), name = j.getString("name"), currency = j.getString("currency"), locale = j.getString("locale"),
        timezone = j.getString("timezone"), createdAt = j.long("createdAt", j.getLong("updatedAt")),
        updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        // Older payloads have no start day: they keep calendar months.
        monthStartDay = com.baytna.domain.time.clampStartDay(j.optInt("monthStartDay", 1)),
        monthStartDates = j.str("monthStartDates"),
        monthlySavingsMinor = j.long("monthlySavingsMinor", 0).coerceAtLeast(0),
        investPercent = j.optInt("investPercent", 0).coerceIn(0, 100),
        investMix = j.str("investMix"),
    )

    fun member(j: JSONObject) = MemberEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), displayName = j.getString("displayName"),
        role = MemberRole.valueOf(j.getString("role")), status = MemberStatus.valueOf(j.getString("status")),
        joinedAt = j.getLong("joinedAt"), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
    )

    fun account(j: JSONObject) = AccountEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), name = j.getString("name"),
        // An account type from a newer app version shows as Other instead of stopping sync.
        type = runCatching { AccountType.valueOf(j.getString("type")) }.getOrDefault(AccountType.OTHER), currency = j.getString("currency"),
        openingBalanceMinor = j.getLong("openingBalanceMinor"), ownerUserId = j.str("ownerUserId"),
        isShared = j.getBoolean("isShared"), isActive = j.getBoolean("isActive"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        creditLimitMinor = j.longOrNull("creditLimitMinor"), paymentDueDay = j.intOrNull("paymentDueDay"),
        statementDay = j.intOrNull("statementDay"), minPaymentPercent = j.intOrNull("minPaymentPercent"),
        minPaymentFloorMinor = j.longOrNull("minPaymentFloorMinor"),
    )

    fun category(j: JSONObject) = CategoryEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), parentId = j.str("parentId"), name = j.getString("name"),
        systemKey = j.str("systemKey"), icon = j.getString("icon"), color = j.getLong("color"),
        type = CategoryType.valueOf(j.getString("type")), isSystem = j.getBoolean("isSystem"), isActive = j.getBoolean("isActive"),
        sortOrder = if (j.has("sortOrder")) j.getInt("sortOrder") else 0,
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
    )

    fun transaction(j: JSONObject) = TransactionEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), accountId = j.getString("accountId"),
        destinationAccountId = j.str("destinationAccountId"), categoryId = j.str("categoryId"),
        type = TransactionType.valueOf(j.getString("type")), amountMinor = j.getLong("amountMinor"), currency = j.getString("currency"),
        paidByUserId = j.getString("paidByUserId"), ownership = Ownership.valueOf(j.getString("ownership")),
        personalOwnerUserId = j.str("personalOwnerUserId"), occurredAt = j.getLong("occurredAt"), note = j.optString("note", ""),
        transferGroupId = j.str("transferGroupId"), originalTransactionId = j.str("originalTransactionId"),
        createdBy = j.getString("createdBy"), createdAt = j.getLong("createdAt"), updatedAt = j.getLong("updatedAt"),
        version = j.getInt("version"), deletedAt = j.longOrNull("deletedAt"), syncState = SyncState.SYNCED,
        splits = j.optString("splits", ""), tags = j.optString("tags", ""),
        baseAmountMinor = j.longOrNull("baseAmountMinor"), destinationAmountMinor = j.longOrNull("destinationAmountMinor"),
    )

    fun budget(j: JSONObject) = BudgetEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), name = j.getString("name"), mode = j.getString("mode"),
        periodType = BudgetPeriodType.valueOf(j.getString("periodType")), startDate = j.getString("startDate"),
        endDate = j.getString("endDate"), rolloverEnabled = j.getBoolean("rolloverEnabled"), status = j.getString("status"),
        planningIncomeMinor = j.getLong("planningIncomeMinor"), createdAt = j.long("createdAt", j.getLong("updatedAt")),
        updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
    )

    fun allocation(j: JSONObject) = BudgetAllocationEntity(
        id = j.getString("id"), budgetId = j.getString("budgetId"), categoryId = j.str("categoryId"), accountId = j.str("accountId"),
        allocationType = AllocationType.valueOf(j.getString("allocationType")), allocatedMinor = j.getLong("allocatedMinor"),
        rolloverMinor = j.getLong("rolloverMinor"), label = j.str("label"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
    )

    private fun JSONObject.intOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else getInt(k)

    fun goal(j: JSONObject) = SavingsGoalEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), name = j.getString("name"),
        targetMinor = j.getLong("targetMinor"), currency = j.getString("currency"), ownerUserId = j.str("ownerUserId"),
        targetDate = j.str("targetDate"), icon = j.optString("icon", "savings"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        deletedAt = j.longOrNull("deletedAt"), linkedAccountId = j.str("linkedAccountId"),
    )

    fun contribution(j: JSONObject) = GoalContributionEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), goalId = j.getString("goalId"),
        type = ContributionType.valueOf(j.getString("type")), amountMinor = j.getLong("amountMinor"),
        memberId = j.getString("memberId"), note = j.optString("note", ""), occurredAt = j.getLong("occurredAt"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        deletedAt = j.longOrNull("deletedAt"),
    )

    fun rule(j: JSONObject) = RecurringRuleEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), name = j.getString("name"),
        type = TransactionType.valueOf(j.getString("type")), amountMinor = j.getLong("amountMinor"),
        accountId = j.getString("accountId"), categoryId = j.str("categoryId"), paidByUserId = j.getString("paidByUserId"),
        ownership = Ownership.valueOf(j.getString("ownership")), personalOwnerUserId = j.str("personalOwnerUserId"),
        frequency = Frequency.valueOf(j.getString("frequency")), interval = j.intOrNull("interval") ?: 1,
        startDate = j.getString("startDate"), nextDueDate = j.getString("nextDueDate"), isActive = j.getBoolean("isActive"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        deletedAt = j.longOrNull("deletedAt"), destinationAccountId = j.str("destinationAccountId"),
        endDate = j.str("endDate"),
    )

    fun activity(j: JSONObject) = ActivityEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), actorMemberId = j.str("actorMemberId"),
        entityType = j.getString("entityType"), entityId = j.getString("entityId"), action = j.getString("action"),
        detail = j.str("detail"), amountMinor = j.longOrNull("amountMinor"), label = j.str("label"),
        createdAt = j.getLong("createdAt"), version = j.getInt("version"),
    )

    fun debt(j: JSONObject) = DebtEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), personName = j.getString("personName"),
        direction = DebtDirection.valueOf(j.getString("direction")), amountMinor = j.getLong("amountMinor"),
        currency = j.optString("currency", "EGP"), ownerUserId = j.str("ownerUserId"), note = j.optString("note", ""),
        startDate = j.getString("startDate"), dueDate = j.str("dueDate"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        deletedAt = j.longOrNull("deletedAt"),
    )

    fun debtPayment(j: JSONObject) = DebtPaymentEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), debtId = j.getString("debtId"),
        amountMinor = j.getLong("amountMinor"), memberId = j.getString("memberId"), note = j.optString("note", ""),
        occurredAt = j.getLong("occurredAt"), createdAt = j.long("createdAt", j.getLong("updatedAt")),
        updatedAt = j.getLong("updatedAt"), version = j.getInt("version"), deletedAt = j.longOrNull("deletedAt"),
    )

    fun gameya(j: JSONObject) = GameyaEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), name = j.getString("name"),
        contributionMinor = j.getLong("contributionMinor"), currency = j.optString("currency", "EGP"),
        members = j.getInt("members"), myTurn = j.getInt("myTurn"), frequency = Frequency.valueOf(j.getString("frequency")),
        startDate = j.getString("startDate"), paidRounds = j.optString("paidRounds", ""),
        payoutReceived = j.optBoolean("payoutReceived", false), ownerUserId = j.str("ownerUserId"), note = j.optString("note", ""),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        deletedAt = j.longOrNull("deletedAt"),
    )

    fun holding(j: JSONObject): HoldingEntity {
        // A kind added by a newer app version is skipped (IllegalArgumentException), never stored half-understood.
        require(com.baytna.domain.invest.HoldingKind.of(j.getString("kind")) != null) { "unknown holding kind" }
        return HoldingEntity(
            id = j.getString("id"), householdId = j.getString("householdId"), accountId = j.getString("accountId"),
            kind = j.getString("kind"), name = j.getString("name"), currency = j.optString("currency", "EGP"),
            costMinor = j.long("costMinor", 0), principalMinor = j.long("principalMinor", 0), amountMinor = j.long("amountMinor", 0),
            unitsMicro = j.long("unitsMicro", 0), priceMicro = j.longOrNull("priceMicro"), priceUpdatedAt = j.longOrNull("priceUpdatedAt"),
            ownerUserId = j.str("ownerUserId"), note = j.optString("note", ""), bank = j.str("bank"),
            rateBps = j.intOrNull("rateBps"), rateType = j.str("rateType"), startDate = j.str("startDate"),
            termMonths = j.intOrNull("termMonths"), payoutFrequency = j.str("payoutFrequency"),
            payoutAccountId = j.str("payoutAccountId"), recurringRuleId = j.str("recurringRuleId"), closedAt = j.longOrNull("closedAt"),
            createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
            deletedAt = j.longOrNull("deletedAt"), symbol = j.str("symbol"),
        )
    }

    fun rate(j: JSONObject) = ExchangeRateEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), currency = j.getString("currency"),
        rateMinor = j.getLong("rateMinor"), updatedBy = j.str("updatedBy"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
        useAuto = j.optBoolean("useAuto", false),
    )

    fun assetPrice(j: JSONObject) = AssetPriceEntity(
        id = j.getString("id"), householdId = j.getString("householdId"), currency = j.getString("currency"),
        rateMinor = j.getLong("rateMinor").also { require(it > 0) }, source = j.getString("source"),
        estimate = j.optBoolean("estimate", false), fetchedAt = j.getLong("fetchedAt"),
        heldRateMinor = j.longOrNull("heldRateMinor"), heldSource = j.str("heldSource"), updatedBy = j.str("updatedBy"),
        createdAt = j.long("createdAt", j.getLong("updatedAt")), updatedAt = j.getLong("updatedAt"), version = j.getInt("version"),
    )

    /** The current local row as a payload, or null if it does not exist (for example a deleted allocation). */
    suspend fun currentPayload(db: BaytnaDatabase, type: String, id: String): String? = when (type) {
        HOUSEHOLD -> db.syncDao().household(id)?.let(Payloads::of)
        MEMBER -> db.memberDao().get(id)?.let(Payloads::of)
        ACCOUNT -> db.accountDao().get(id)?.let(Payloads::of)
        CATEGORY -> db.categoryDao().get(id)?.let(Payloads::of)
        TRANSACTION -> db.transactionDao().get(id)?.let(Payloads::of)
        BUDGET -> db.budgetDao().get(id)?.let(Payloads::of)
        ALLOCATION -> db.budgetDao().getAllocation(id)?.let(Payloads::of)
        GOAL -> db.planningDao().getGoal(id)?.let(Payloads::of)
        CONTRIBUTION -> db.planningDao().getContribution(id)?.let(Payloads::of)
        RULE -> db.planningDao().getRule(id)?.let(Payloads::of)
        ACTIVITY -> db.planningDao().getActivity(id)?.let(Payloads::of)
        DEBT -> db.debtDao().getDebt(id)?.let(Payloads::of)
        DEBT_PAYMENT -> db.debtDao().getPayment(id)?.let(Payloads::of)
        GAMEYA -> db.debtDao().getGameya(id)?.let(Payloads::of)
        RATE -> db.currencyDao().getRate(id)?.let(Payloads::of)
        PRICE -> db.currencyDao().getAssetPrice(id)?.let(Payloads::of)
        else -> null
    }

    suspend fun localVersion(db: BaytnaDatabase, type: String, id: String): Int? {
        val dao = db.syncDao()
        return when (type) {
            HOUSEHOLD -> dao.householdVersion(id)
            MEMBER -> dao.memberVersion(id)
            ACCOUNT -> dao.accountVersion(id)
            CATEGORY -> dao.categoryVersion(id)
            TRANSACTION -> dao.transactionVersion(id)
            BUDGET -> dao.budgetVersion(id)
            ALLOCATION -> dao.allocationVersion(id)
            GOAL -> dao.goalVersion(id)
            CONTRIBUTION -> dao.contributionVersion(id)
            RULE -> dao.ruleVersion(id)
            ACTIVITY -> dao.activityVersion(id)
            DEBT -> dao.debtVersion(id)
            DEBT_PAYMENT -> dao.debtPaymentVersion(id)
            GAMEYA -> dao.gameyaVersion(id)
            RATE -> dao.rateVersion(id)
            HOLDING -> dao.holdingVersion(id)
            PRICE -> dao.assetPriceVersion(id)
            else -> null
        }
    }
}
