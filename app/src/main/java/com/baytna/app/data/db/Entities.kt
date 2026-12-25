package com.baytna.app.data.db

import com.baytna.domain.time.MonthStarts
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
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

/** Local sync state of a transaction row: PENDING until its outbox operations are acknowledged by the cloud. */
enum class SyncState { PENDING, SYNCED, CONFLICT }

enum class MemberStatus { ACTIVE, INVITED, REMOVED }

@Entity(tableName = "households")
data class HouseholdEntity(
    @PrimaryKey val id: String,
    val name: String,
    val currency: String,
    val locale: String,
    val timezone: String,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    /** Day a budget month starts (1 = calendar months). Shared by the household so both phones split months alike. */
    @ColumnInfo(defaultValue = "1") val monthStartDay: Int = 1,
    /** Months with a start date of their own, as [MonthStarts.encodeDates]. Read it through [monthStarts]. */
    val monthStartDates: String? = null,
    /** Savings plan: EGP piastres to move to savings each budget month (0 = no plan). Schema 15. */
    @ColumnInfo(defaultValue = "0") val monthlySavingsMinor: Long = 0,
    /** Savings plan: percent (0-100) of [monthlySavingsMinor] meant for investments. Schema 15. */
    @ColumnInfo(defaultValue = "0") val investPercent: Int = 0,
    /** Savings plan: encoded [com.baytna.domain.planning.InvestMix]; null = the suggested mix. Schema 15. */
    val investMix: String? = null,
) {
    val savingsPlan: com.baytna.domain.planning.SavingsPlan
        get() = com.baytna.domain.planning.SavingsPlan.of(monthlySavingsMinor, investPercent, investMix)
}

/** The budget month this budget is for; [BudgetEntity.startDate] is always the 1st of it. */
fun BudgetEntity.month(): java.time.YearMonth = java.time.YearMonth.from(java.time.LocalDate.parse(startDate))

fun HouseholdEntity.monthStarts() = MonthStarts.of(monthStartDay, monthStartDates)

/** Users and household membership, merged locally (auth credentials stay with the provider). */
@Entity(
    tableName = "household_members",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class MemberEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val displayName: String,
    val role: MemberRole,
    val status: MemberStatus,
    val joinedAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
)

@Entity(
    tableName = "accounts",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class AccountEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val name: String,
    val type: AccountType,
    val currency: String,
    val openingBalanceMinor: Long,
    val ownerUserId: String?,
    val isShared: Boolean,
    val isActive: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    /** Credit cards: the bank's limit, in minor units. Added in schema 6. */
    val creditLimitMinor: Long? = null,
    /** Credit cards: day of the month the payment is due (1-28). Added in schema 6. */
    val paymentDueDay: Int? = null,
    /** Credit cards: day of the month the bank closes the statement (1-28). Added in schema 9. */
    val statementDay: Int? = null,
    /** Credit cards: minimum payment as a percent of the statement; null = 5. Added in schema 9. */
    val minPaymentPercent: Int? = null,
    /** Credit cards: the smallest minimum payment the bank asks for, in minor units. Added in schema 9. */
    val minPaymentFloorMinor: Long? = null,
)

@Entity(
    tableName = "categories",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId"), Index("parentId")],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val parentId: String?,
    /** User-visible name for custom categories; system categories are localized via [systemKey]. */
    val name: String,
    val systemKey: String?,
    val icon: String,
    val color: Long,
    val type: CategoryType,
    val isSystem: Boolean,
    val isActive: Boolean,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"]),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"]),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["destinationAccountId"]),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"]),
    ],
    indices = [
        Index(value = ["householdId", "occurredAt"]),
        Index("accountId"),
        Index("destinationAccountId"),
        Index("categoryId"),
        Index("originalTransactionId"),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val accountId: String,
    val destinationAccountId: String?,
    val categoryId: String?,
    val type: TransactionType,
    /** Always positive, in minor units (piastres). */
    val amountMinor: Long,
    val currency: String,
    val paidByUserId: String,
    val ownership: Ownership,
    val personalOwnerUserId: String?,
    /** UTC epoch millis. */
    val occurredAt: Long,
    val note: String,
    val transferGroupId: String?,
    val originalTransactionId: String?,
    val createdBy: String,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    /** Per-category shares of a split expense or income, see [com.baytna.domain.model.Splits]. Empty = not split. Schema 6. */
    @ColumnInfo(defaultValue = "''") val splits: String = "",
    /** Free labels, see [com.baytna.domain.model.Tags]. Schema 6. */
    @ColumnInfo(defaultValue = "''") val tags: String = "",
    /**
     * Foreign-currency rows: what the amount was worth in EGP when it was entered, so past months keep their
     * totals when rates change. Null for EGP rows. Schema 8.
     */
    val baseAmountMinor: Long? = null,
    /** Transfers between accounts in different currencies: what reached the destination, in its currency. Schema 8. */
    val destinationAmountMinor: Long? = null,
)

@Entity(
    tableName = "budgets",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index(value = ["householdId", "periodType", "startDate"], unique = true)],
)
data class BudgetEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val name: String,
    /** Always HYBRID for now: category limits plus zero-based allocation. */
    val mode: String,
    val periodType: BudgetPeriodType,
    /** ISO local date (Africa/Cairo calendar). */
    val startDate: String,
    val endDate: String,
    val rolloverEnabled: Boolean,
    /** [STATUS_ACTIVE] or [STATUS_DELETED]. A deleted budget keeps its row, without lines, so the deletion syncs as an edit. */
    val status: String,
    val planningIncomeMinor: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
) {
    companion object {
        const val STATUS_ACTIVE = "ACTIVE"
        const val STATUS_DELETED = "DELETED"
    }
}

@Entity(
    tableName = "budget_allocations",
    foreignKeys = [
        ForeignKey(entity = BudgetEntity::class, parentColumns = ["id"], childColumns = ["budgetId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"]),
    ],
    indices = [Index("budgetId"), Index("categoryId")],
)
data class BudgetAllocationEntity(
    @PrimaryKey val id: String,
    val budgetId: String,
    val categoryId: String?,
    val allocationType: AllocationType,
    val allocatedMinor: Long,
    val rolloverMinor: Long,
    val label: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    /** Category limits only: the account whose spending counts. Null = all accounts. Schema 16. */
    val accountId: String? = null,
)

/** A savings goal. Progress comes from its contributions; goals never touch account balances. */
@Entity(
    tableName = "savings_goals",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class SavingsGoalEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val name: String,
    val targetMinor: Long,
    val currency: String,
    /** Null for a shared goal. */
    val ownerUserId: String?,
    /** ISO local date, optional. */
    val targetDate: String?,
    val icon: String,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
    /**
     * Savings-type account whose transfers drive this goal (schema 4). When set, transfers into the account are
     * contributions, transfers out are withdrawals, and manual entries are not counted.
     */
    val linkedAccountId: String? = null,
)

/** Money put into or taken out of a goal. A planning record, not a transaction (not counted as an expense). */
@Entity(
    tableName = "goal_contributions",
    foreignKeys = [ForeignKey(entity = SavingsGoalEntity::class, parentColumns = ["id"], childColumns = ["goalId"])],
    indices = [Index("goalId")],
)
data class GoalContributionEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val goalId: String,
    val type: ContributionType,
    val amountMinor: Long,
    val memberId: String,
    val note: String,
    /** UTC epoch millis. */
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
)

/** A repeating income, expense or transfer between accounts (rent, salary, bills, savings). Each occurrence is posted only when someone confirms it. */
@Entity(
    tableName = "recurring_rules",
    foreignKeys = [
        ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"]),
        ForeignKey(entity = AccountEntity::class, parentColumns = ["id"], childColumns = ["accountId"]),
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"]),
    ],
    indices = [Index("householdId"), Index("accountId"), Index("categoryId")],
)
data class RecurringRuleEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val name: String,
    /** INCOME, EXPENSE or TRANSFER. */
    val type: TransactionType,
    val amountMinor: Long,
    /** The account money comes from (expense, transfer) or goes into (income). */
    val accountId: String,
    val categoryId: String?,
    val paidByUserId: String,
    val ownership: Ownership,
    val personalOwnerUserId: String?,
    val frequency: Frequency,
    val interval: Int,
    /** ISO local date of the first occurrence; later occurrences are computed from it. */
    val startDate: String,
    /** ISO local date of the oldest occurrence not yet confirmed or skipped. */
    val nextDueDate: String,
    val isActive: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
    /** The account a TRANSFER goes into; null for income and expenses. Added in schema 3. */
    val destinationAccountId: String? = null,
    /** ISO date of the last occurrence, for installment plans with a set number of payments; null = no end. Schema 6. */
    val endDate: String? = null,
)

/** Money lent to or borrowed from someone outside the household (schema 7). A planning record: balances are not touched. */
@Entity(
    tableName = "debts",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class DebtEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    /** Who the money is with: a friend, relative or shop. */
    val personName: String,
    val direction: DebtDirection,
    val amountMinor: Long,
    val currency: String,
    /** Member who lent or borrowed; null = the household. */
    val ownerUserId: String?,
    val note: String,
    /** ISO local dates. */
    val startDate: String,
    val dueDate: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
)

/** A repayment against a debt, in either direction (schema 7). */
@Entity(
    tableName = "debt_payments",
    foreignKeys = [ForeignKey(entity = DebtEntity::class, parentColumns = ["id"], childColumns = ["debtId"])],
    indices = [Index("debtId")],
)
data class DebtPaymentEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val debtId: String,
    val amountMinor: Long,
    val memberId: String,
    val note: String,
    /** UTC epoch millis. */
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
)

/** A gam'eya (rotating savings circle), see [com.baytna.domain.planning.Gameyas] (schema 7). */
@Entity(
    tableName = "gameyas",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class GameyaEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val name: String,
    /** What we pay each round, in minor units. */
    val contributionMinor: Long,
    val currency: String,
    /** Number of people, which is also the number of rounds. */
    val members: Int,
    /** Our round (1-based), when we take the pot. */
    val myTurn: Int,
    val frequency: Frequency,
    /** ISO local date of round 1. */
    val startDate: String,
    /** Rounds we have paid, "1,2,3". */
    val paidRounds: String,
    val payoutReceived: Boolean,
    /** Member taking part; null = the household. */
    val ownerUserId: String?,
    val note: String,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
)

/**
 * A rate the household set by hand: [rateMinor] EGP piastres for one unit of [currency] (one dollar, one gram of gold).
 * One row per currency, synced, so both phones convert alike. Schema 8.
 */
@Entity(
    tableName = "exchange_rates",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class ExchangeRateEntity(
    /** The currency code, so each currency has one row per household. */
    @PrimaryKey val id: String,
    val householdId: String,
    val currency: String,
    val rateMinor: Long,
    val updatedBy: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    /** "Use automatic price": the typed rate steps aside while an automatic price exists. Schema 11. */
    @ColumnInfo(defaultValue = "0") val useAuto: Boolean = false,
)

/**
 * A price fetched automatically for one currency: [rateMinor] EGP piastres for one unit (one dollar, one gram of 21K
 * gold). One row per currency, synced, so only one phone has to fetch each day. A typed [ExchangeRateEntity] wins over
 * it (see `PriceResolver`). [heldRateMinor] is a newer price that moved more than 25% at once and waits for a person to
 * confirm it. Schema 11.
 */
@Entity(
    tableName = "asset_prices",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class AssetPriceEntity(
    /**
     * The currency code, so each currency has one row per household. Schema 12 adds EGX share prices keyed
     * "EGX:<ticker>" ([com.baytna.domain.invest.EgxSymbols]), whose [rateMinor] is EGP per share × 1,000,000.
     */
    @PrimaryKey val id: String,
    val householdId: String,
    val currency: String,
    val rateMinor: Long,
    /** Which feed it came from, for example "currency-api" or "goldprice.dev". */
    val source: String,
    /** Worked out from the world gold price rather than quoted for this karat. */
    val estimate: Boolean,
    val fetchedAt: Long,
    val heldRateMinor: Long?,
    val heldSource: String?,
    val updatedBy: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
)

/** Local-only: the automatic price of a currency on each day (the last one stored that day), for the week's change. Schema 11. */
@Entity(tableName = "price_history", primaryKeys = ["currency", "day"])
data class PriceHistoryEntity(val currency: String, val day: String, val rateMinor: Long)

/**
 * Local-only (never synced or backed up): the portfolio's EGP market value and cost on each day this phone saw it
 * (the last reading that day), for the quarter and year net-worth waterfall. Schema 13.
 */
@Entity(tableName = "portfolio_history", primaryKeys = ["householdId", "day"])
data class PortfolioHistoryEntity(val householdId: String, val day: String, val valueMinor: Long, val costMinor: Long)

/**
 * Local-only (never synced or backed up): a receipt photo kept in the app's private storage on this phone.
 * [fileName] is relative to the receipts folder. Schema 8.
 */
@Entity(tableName = "receipts", indices = [Index("transactionId")])
data class ReceiptEntity(
    @PrimaryKey val id: String,
    val transactionId: String,
    val fileName: String,
    val createdAt: Long,
)

enum class DraftStatus { PENDING, CONFIRMED, DISMISSED }

/**
 * Local-only (never synced): a transaction suggested by a bank or wallet alert, waiting for the user to confirm or
 * dismiss it. The alert text is kept only while the draft is pending and is erased once it is resolved.
 */
@Entity(tableName = "capture_drafts", indices = [Index(value = ["householdId", "status"])])
data class CaptureDraftEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    /** [com.baytna.domain.capture.CaptureSource] name. */
    val source: String,
    /** How it arrived: SMS, NOTIFICATION or SHARE. */
    val channel: String,
    /** [com.baytna.domain.capture.AlertDirection] name. */
    val direction: String,
    val amountMinor: Long,
    val currency: String,
    val counterparty: String?,
    val last4: String?,
    val rawText: String?,
    val receivedAt: Long,
    val status: DraftStatus,
    /** The transaction it became, once confirmed. */
    val transactionId: String? = null,
    val createdAt: Long,
    /** [com.baytna.app.data.repo.DraftKind] name: an ordinary transaction, a certificate payout or a broker fill. Schema 12. */
    @ColumnInfo(defaultValue = "TRANSACTION") val kind: String = "TRANSACTION",
    /** The certificate a payout belongs to, or the stock holding a fill matches. */
    val holdingId: String? = null,
    /** Broker fills: units filled × 1,000,000. */
    val unitsMicro: Long? = null,
    /** Broker fills: price per unit × 1,000,000. */
    val priceMicro: Long? = null,
    /** Broker fills: the EGX ticker. */
    val symbol: String? = null,
)

/** Who changed what. Written with every local change and synced, never edited. */
@Entity(
    tableName = "activity_logs",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index(value = ["householdId", "createdAt"])],
)
data class ActivityEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    val actorMemberId: String?,
    val entityType: String,
    val entityId: String,
    /** CREATE, UPDATE or DELETE. */
    val action: String,
    /** Sub-kind of the row, e.g. EXPENSE for a transaction or WITHDRAWAL for a goal movement. */
    val detail: String?,
    val amountMinor: Long?,
    /** Name or note of the row at the time of the change. */
    val label: String?,
    val createdAt: Long,
    val version: Int = 1,
)

/** Local-only: operations waiting to upload. Written in the same Room transaction as the change; deleted once acknowledged. */
@Entity(tableName = "sync_outbox", indices = [Index("status")])
data class SyncOutboxEntity(
    @PrimaryKey val operationId: String,
    val householdId: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payload: String,
    val expectedVersion: Int?,
    val createdAt: Long,
    val attempts: Int = 0,
    val status: String = STATUS_PENDING,
    val lastError: String? = null,
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        /** The cloud copy changed since this edit was made; the user picks which version to keep. */
        const val STATUS_CONFLICT = "CONFLICT"
        /** The backend refused the operation (for example a security rule); shown with the conflicts. */
        const val STATUS_FAILED = "FAILED"
        const val OP_CREATE = "CREATE"
        const val OP_UPDATE = "UPDATE"
        const val OP_DELETE = "DELETE"
    }
}

/** Local-only: last pulled remote change cursor per household/provider. */
@Entity(tableName = "sync_cursors", primaryKeys = ["householdId", "provider"])
data class SyncCursorEntity(
    val householdId: String,
    val provider: String,
    val cursor: String,
    val updatedAt: Long,
)

/**
 * Something the household has invested in (schema 10): a certificate, a fund, a stock, gold or foreign cash. It is kept
 * in one of the household's Savings accounts, so it never counts as spending, and it never changes an account balance:
 * it describes how money already moved to savings is invested. [kind] is a [com.baytna.domain.invest.HoldingKind] name,
 * kept as text so a kind added by a newer app version is skipped instead of crashing.
 */
@Entity(
    tableName = "holdings",
    foreignKeys = [ForeignKey(entity = HouseholdEntity::class, parentColumns = ["id"], childColumns = ["householdId"])],
    indices = [Index("householdId")],
)
data class HoldingEntity(
    @PrimaryKey val id: String,
    val householdId: String,
    /** The Savings account it is kept in. */
    val accountId: String,
    val kind: String,
    val name: String,
    /** EGP for certificates, funds and stocks; the gold karat or foreign currency for GOLD and FOREIGN_CURRENCY. */
    val currency: String,
    /** What was paid, in EGP piastres. */
    val costMinor: Long,
    /** Certificates: the amount deposited, in EGP piastres. */
    val principalMinor: Long,
    /** GOLD and FOREIGN_CURRENCY: the amount held, in [currency] minor units (hundredths of a gram, cents). */
    val amountMinor: Long,
    /** Funds and stocks: units held × 1,000,000. */
    val unitsMicro: Long,
    /** Funds and stocks: EGP per unit × 1,000,000, typed by a member; null until set. */
    val priceMicro: Long?,
    val priceUpdatedAt: Long?,
    /** Member who owns it; null = the household. */
    val ownerUserId: String?,
    val note: String,
    /** Certificates only. */
    val bank: String?,
    /** Yearly rate in basis points (17.75% = 1775). */
    val rateBps: Int?,
    /** [com.baytna.domain.invest.RateType] name. */
    val rateType: String?,
    /** ISO local date. */
    val startDate: String?,
    val termMonths: Int?,
    /** [com.baytna.domain.invest.PayoutFrequency] name. */
    val payoutFrequency: String?,
    /** The account payouts are paid into. */
    val payoutAccountId: String?,
    /** The recurring income rule that carries the payouts; null for payouts at maturity. */
    val recurringRuleId: String?,
    /** When it was broken early or cashed in; it then no longer counts in the portfolio. */
    val closedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val version: Int = 1,
    val deletedAt: Long? = null,
    /** Stocks: the EGX ticker ("COMI"), for automatic prices; null when not set. Schema 12. */
    val symbol: String? = null,
)
