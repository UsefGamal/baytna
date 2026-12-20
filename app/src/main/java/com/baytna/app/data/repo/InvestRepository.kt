package com.baytna.app.data.repo

import androidx.room.withTransaction
import com.baytna.app.data.db.AssetPriceEntity
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.HoldingEntity
import com.baytna.app.data.db.PortfolioHistoryEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.db.SyncOutboxEntity
import com.baytna.app.data.sync.Records
import com.baytna.domain.finance.ValidationError
import com.baytna.domain.invest.AutoPrice
import com.baytna.domain.invest.CertificateSchedule
import com.baytna.domain.invest.EgxSymbols
import com.baytna.domain.invest.FillSide
import com.baytna.domain.invest.Fills
import com.baytna.domain.invest.HoldingPrice
import com.baytna.domain.invest.StockPricing
import com.baytna.domain.invest.CertificateTerms
import com.baytna.domain.invest.HoldingInput
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.PortfolioPoint
import com.baytna.domain.invest.PayoutFrequency
import com.baytna.domain.invest.RateType
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Frequency
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** The certificate part of a [HoldingDraft]. */
data class CertificateDraft(
    val bank: String,
    val rateBps: Int,
    val rateType: RateType,
    val start: LocalDate,
    val termMonths: Int,
    val payout: PayoutFrequency,
    val payoutAccountId: String,
)

/**
 * A holding to create or edit. Which amount fields matter depends on [kind]:
 * CERTIFICATE uses [principal] and [certificate]; GOLD and FOREIGN_CURRENCY use [currency] and [amountMinor];
 * MONEY_MARKET, FUND and STOCK use [unitsMicro] and optionally [priceMicro]. [cost] is what was paid, in EGP.
 */
data class HoldingDraft(
    val id: String? = null,
    val expectedVersion: Int? = null,
    val kind: HoldingKind,
    val name: String,
    val accountId: String,
    val currency: String = CurrencyCode.EGP.name,
    val cost: Money = Money.ZERO,
    val principal: Money = Money.ZERO,
    val amountMinor: Long = 0,
    val unitsMicro: Long = 0,
    val priceMicro: Long? = null,
    val ownerUserId: String? = null,
    val note: String = "",
    val certificate: CertificateDraft? = null,
    /** STOCK only: the EGX ticker, for automatic prices. */
    val symbol: String? = null,
)

fun HoldingEntity.kindOrNull(): HoldingKind? = HoldingKind.of(kind)

fun HoldingEntity.terms(): CertificateTerms? {
    if (kindOrNull() != HoldingKind.CERTIFICATE) return null
    val start = startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val payout = PayoutFrequency.of(payoutFrequency) ?: return null
    return CertificateTerms(Money(principalMinor), rateBps ?: 0, start, termMonths ?: 0, payout)
}

/** The household's automatic share prices, by EGX ticker, from the synced `asset_price` rows (price × 1,000,000). */
fun stockPrices(rows: List<AssetPriceEntity>): Map<String, AutoPrice> = rows.mapNotNull { r ->
    EgxSymbols.symbolOf(r.currency)?.let { it to r.toAuto() }
}.toMap()

/**
 * The price per unit a fund or stock is valued at: for a stock with a ticker, the newer of the typed price and the
 * automatic one (see [StockPricing]); otherwise the typed price.
 */
fun HoldingEntity.price(stockPrices: Map<String, AutoPrice>): HoldingPrice {
    val auto = symbol?.takeIf { kindOrNull() == HoldingKind.STOCK }?.let { stockPrices[it] }
    return StockPricing.choose(priceMicro, priceUpdatedAt, auto?.rateMinor, auto?.fetchedAt)
}

/** The portfolio maths' view of a holding; null for a kind this version does not know. */
fun HoldingEntity.toInput(stockPrices: Map<String, AutoPrice> = emptyMap()): HoldingInput? {
    val k = kindOrNull() ?: return null
    val p = if (k.isPriced) price(stockPrices).priceMicro else priceMicro
    return HoldingInput(id, k, currency, Money(costMinor), Money(principalMinor), amountMinor, unitsMicro, p)
}

/**
 * Investments kept in Savings accounts. They never change an account balance and never count as spending: they say
 * how money already moved to savings is invested. A certificate's interest is a recurring income rule into the
 * payout account, so it shows in Upcoming and is posted when a member confirms it, like any other income.
 */
class InvestRepository(private val db: BaytnaDatabase, private val repo: BaytnaRepository) {
    private val dao = db.investDao()
    private val planning = db.planningDao()
    private val accounts = db.accountDao()
    private val categories = db.categoryDao()
    private val members = db.memberDao()

    fun observeHoldings(householdId: String): Flow<List<HoldingEntity>> = dao.observeHoldings(householdId)

    fun observePortfolioHistory(householdId: String): Flow<List<PortfolioPoint>> =
        dao.observePortfolioHistory(householdId).map { rows ->
            rows.map { PortfolioPoint(LocalDate.parse(it.day), Money(it.valueMinor), Money(it.costMinor)) }
        }

    /**
     * Stores today's portfolio value and cost on this phone (the last reading of the day wins). Runs whenever data or
     * prices change, so a day the app or the price worker ran has a point. A household with no holdings ever is skipped;
     * after everything is sold, zero is still recorded so the money taken out shows.
     */
    suspend fun recordToday(snapshot: HouseholdSnapshot, today: LocalDate) {
        val householdId = snapshot.household.id
        val active = dao.activeHoldings(householdId).filter { it.kindOrNull() != null }
        if (active.isEmpty() && !dao.hasPortfolioHistory(householdId)) return
        val summary = com.baytna.domain.invest.Portfolio.summarize(
            active.mapNotNull { it.toInput(stockPrices(snapshot.autoPriceRows)) }, snapshot.rates,
        )
        dao.upsertPortfolioDay(PortfolioHistoryEntity(householdId, today.toString(), summary.total.minor, summary.costOfValued.minor))
    }

    suspend fun save(householdId: String, d: HoldingDraft): String = db.withTransaction {
        val existing = d.id?.let { dao.get(it) }
        if (d.id != null) {
            if (existing == null || existing.householdId != householdId || existing.deletedAt != null) {
                throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            }
            repo.checkVersion(Records.HOLDING, existing.id, existing.version, d.expectedVersion)
            if (existing.kind != d.kind.name) throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        }
        val errors = validate(householdId, d, existing)
        if (errors.isNotEmpty()) throw ValidationException(errors.distinct())

        val t = repo.now()
        val cert = d.certificate.takeIf { d.kind == HoldingKind.CERTIFICATE }
        val currency = if (d.kind.isForeignAmount) d.currency else CurrencyCode.EGP.name
        val cost = if (d.kind == HoldingKind.CERTIFICATE) d.principal.minor else d.cost.minor
        val priceChanged = d.kind.isPriced && d.priceMicro != existing?.priceMicro
        val base = (existing ?: HoldingEntity(
            id = repo.newId(), householdId = householdId, accountId = d.accountId, kind = d.kind.name, name = "", currency = currency,
            costMinor = 0, principalMinor = 0, amountMinor = 0, unitsMicro = 0, priceMicro = null, priceUpdatedAt = null,
            ownerUserId = null, note = "", bank = null, rateBps = null, rateType = null, startDate = null, termMonths = null,
            payoutFrequency = null, payoutAccountId = null, recurringRuleId = null, closedAt = null, createdAt = t, updatedAt = t,
        ))
        var h = base.copy(
            accountId = d.accountId, name = d.name.trim(), currency = currency, costMinor = cost,
            principalMinor = if (cert != null) d.principal.minor else 0,
            amountMinor = if (d.kind.isForeignAmount) d.amountMinor else 0,
            unitsMicro = if (d.kind.isPriced) d.unitsMicro else 0,
            priceMicro = if (d.kind.isPriced) d.priceMicro else null,
            priceUpdatedAt = if (!d.kind.isPriced) null else if (priceChanged) t else existing?.priceUpdatedAt,
            ownerUserId = d.ownerUserId, note = d.note.trim(),
            symbol = if (d.kind == HoldingKind.STOCK) EgxSymbols.normalize(d.symbol)?.takeIf { it != EgxSymbols.EGX30 } else null,
            bank = cert?.bank?.trim(), rateBps = cert?.rateBps, rateType = cert?.rateType?.name, startDate = cert?.start?.toString(),
            termMonths = cert?.termMonths, payoutFrequency = cert?.payout?.name, payoutAccountId = cert?.payoutAccountId,
        )
        h = h.copy(recurringRuleId = syncPayoutRule(h, existing?.recurringRuleId))
        if (existing == null) {
            dao.insert(h)
            repo.enqueue(householdId, Records.HOLDING, h.id, SyncOutboxEntity.OP_CREATE, Payloads.of(h), null)
        } else {
            h = h.copy(updatedAt = t, version = existing.version + 1)
            dao.update(h)
            repo.enqueue(householdId, Records.HOLDING, h.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(h), existing.version)
        }
        h.id
    }

    /** Sets the price per unit of a fund or stock (EGP × 1,000,000). */
    suspend fun setPrice(id: String, priceMicro: Long, expectedVersion: Int) = db.withTransaction {
        val h = dao.get(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.HOLDING, id, h.version, expectedVersion)
        if (h.kindOrNull()?.isPriced != true || priceMicro <= 0) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        val t = repo.now()
        val u = h.copy(priceMicro = priceMicro, priceUpdatedAt = t, updatedAt = t, version = h.version + 1)
        dao.update(u)
        repo.enqueue(h.householdId, Records.HOLDING, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version, action = "price")
    }

    /**
     * Saves what a portfolio screenshot showed for a fund or stock: its price per unit and, when read, the units held.
     * The price counts as typed (it wins over an automatic one until a newer automatic price arrives).
     */
    suspend fun applySnapshot(id: String, unitsMicro: Long?, priceMicro: Long, expectedVersion: Int) = db.withTransaction {
        val h = dao.get(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.HOLDING, id, h.version, expectedVersion)
        if (h.kindOrNull()?.isPriced != true || priceMicro <= 0 || (unitsMicro != null && unitsMicro <= 0)) {
            throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        }
        val t = repo.now()
        val u = h.copy(unitsMicro = unitsMicro ?: h.unitsMicro, priceMicro = priceMicro, priceUpdatedAt = t, updatedAt = t, version = h.version + 1)
        dao.update(u)
        repo.enqueue(h.householdId, Records.HOLDING, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version, action = "price")
    }

    /**
     * Adds a filled buy to a fund or stock, or takes a filled sale out of it (at average cost). The fill price becomes
     * the latest price. Balances do not change: moving money to or from the broker is an ordinary transfer.
     */
    suspend fun applyFill(id: String, side: FillSide, unitsMicro: Long, priceMicro: Long?, expectedVersion: Int) = db.withTransaction {
        val h = dao.get(id)?.takeIf { it.deletedAt == null && it.closedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.HOLDING, id, h.version, expectedVersion)
        if (h.kindOrNull()?.isPriced != true || unitsMicro <= 0) throw ValidationException(listOf(ValidationError.AMOUNT_NOT_POSITIVE))
        val r = Fills.apply(h.unitsMicro, h.costMinor, side, unitsMicro, priceMicro)
        val t = repo.now()
        val price = priceMicro?.takeIf { it > 0 }
        val u = h.copy(
            unitsMicro = r.unitsMicro, costMinor = r.costMinor,
            priceMicro = price ?: h.priceMicro, priceUpdatedAt = if (price != null) t else h.priceUpdatedAt,
            updatedAt = t, version = h.version + 1,
        )
        dao.update(u)
        repo.enqueue(h.householdId, Records.HOLDING, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version, action = "fill")
    }

    /** Starts a stock holding from a filled buy that matched no holding. Returns its id. */
    suspend fun createFromFill(householdId: String, accountId: String, name: String, symbol: String?, unitsMicro: Long, priceMicro: Long?): String =
        save(
            householdId,
            HoldingDraft(
                kind = HoldingKind.STOCK, name = name, accountId = accountId, unitsMicro = unitsMicro, priceMicro = priceMicro,
                cost = Money(priceMicro?.let { StockPricing.valueMinor(unitsMicro, it) } ?: 0), symbol = symbol,
            ),
        )

    /** Active stocks with a ticker, for the daily price fetch. */
    suspend fun tickers(householdId: String): List<String> =
        dao.activeHoldings(householdId).filter { it.kindOrNull() == HoldingKind.STOCK }.mapNotNull { it.symbol }.distinct()

    /** Active certificates, for matching an interest alert to one. */
    suspend fun activeCertificates(householdId: String): List<HoldingEntity> =
        dao.activeHoldings(householdId).filter { it.kindOrNull() == HoldingKind.CERTIFICATE }

    /** Active funds and stocks, for matching fills and screenshots. */
    suspend fun activePriced(householdId: String): List<HoldingEntity> =
        dao.activeHoldings(householdId).filter { it.kindOrNull()?.isPriced == true }

    /**
     * Marks a holding as cashed in (a certificate broken early or matured, a fund sold). It leaves the portfolio and
     * its future payouts stop; payouts already posted stay. Moving the money back is an ordinary transfer.
     */
    suspend fun close(id: String, expectedVersion: Int) = db.withTransaction {
        val h = dao.get(id)?.takeIf { it.deletedAt == null } ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.HOLDING, id, h.version, expectedVersion)
        if (h.closedAt != null) return@withTransaction
        stopRule(h.recurringRuleId, delete = false)
        val t = repo.now()
        val u = h.copy(closedAt = t, updatedAt = t, version = h.version + 1)
        dao.update(u)
        repo.enqueue(h.householdId, Records.HOLDING, id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), h.version, action = "close")
    }

    /** Removes a holding and its future payouts. Transactions already posted from its payouts stay. */
    suspend fun delete(id: String, expectedVersion: Int) = db.withTransaction {
        val h = dao.get(id) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
        repo.checkVersion(Records.HOLDING, id, h.version, expectedVersion)
        if (h.deletedAt != null) return@withTransaction
        stopRule(h.recurringRuleId, delete = true)
        val t = repo.now()
        val u = h.copy(deletedAt = t, updatedAt = t, version = h.version + 1)
        dao.update(u)
        repo.enqueue(h.householdId, Records.HOLDING, id, SyncOutboxEntity.OP_DELETE, Payloads.of(u), h.version)
    }

    private suspend fun validate(householdId: String, d: HoldingDraft, existing: HoldingEntity?): List<ValidationError> = buildList {
        if (d.name.isBlank()) add(ValidationError.NAME_REQUIRED)
        val account = accounts.get(d.accountId)
        if (account == null || account.householdId != householdId || account.type != AccountType.SAVINGS ||
            (!account.isActive && existing?.accountId != d.accountId)
        ) add(ValidationError.ACCOUNT_REQUIRED)
        if (d.ownerUserId != null && members.get(d.ownerUserId)?.householdId != householdId) add(ValidationError.PERSONAL_OWNER_REQUIRED)
        if (d.cost.isNegative) add(ValidationError.AMOUNT_NOT_POSITIVE)
        when (d.kind) {
            HoldingKind.CERTIFICATE -> {
                val c = d.certificate
                if (c == null || !d.principal.isPositive || c.rateBps !in 1..10_000 || c.termMonths !in 1..360) {
                    add(ValidationError.AMOUNT_NOT_POSITIVE)
                }
                val payTo = c?.payoutAccountId?.let { accounts.get(it) }
                if (payTo == null || payTo.householdId != householdId ||
                    (!payTo.isActive && existing?.payoutAccountId != c.payoutAccountId)
                ) add(ValidationError.DESTINATION_REQUIRED)
            }
            HoldingKind.GOLD -> {
                if (CurrencyCode.of(d.currency)?.isGold != true) add(ValidationError.INVALID_REFERENCE)
                if (d.amountMinor <= 0) add(ValidationError.AMOUNT_NOT_POSITIVE)
            }
            HoldingKind.FOREIGN_CURRENCY -> {
                val c = CurrencyCode.of(d.currency)
                if (c == null || c.isGold || c == CurrencyCode.EGP) add(ValidationError.INVALID_REFERENCE)
                if (d.amountMinor <= 0) add(ValidationError.AMOUNT_NOT_POSITIVE)
            }
            HoldingKind.MONEY_MARKET, HoldingKind.FUND, HoldingKind.STOCK -> {
                if (d.unitsMicro <= 0) add(ValidationError.AMOUNT_NOT_POSITIVE)
                if (d.priceMicro != null && d.priceMicro <= 0) add(ValidationError.AMOUNT_NOT_POSITIVE)
            }
        }
    }

    /**
     * Keeps a certificate's payout rule in step with its terms and returns the rule's id (null when there is none:
     * not a certificate, payout at maturity, or closed). The rule starts on the certificate's start date with its
     * first due date one period later, so payouts stay anchored to the start date.
     */
    private suspend fun syncPayoutRule(h: HoldingEntity, ruleId: String?): String? {
        val terms = h.terms()
        val existing = ruleId?.let { planning.getRule(it) }?.takeIf { it.deletedAt == null }
        val wantsRule = terms != null && terms.payout != PayoutFrequency.AT_MATURITY && h.closedAt == null &&
            CertificateSchedule.payoutCount(terms) > 0
        if (!wantsRule) {
            stopRule(existing?.id, delete = true)
            return null
        }
        terms!!
        val dates = CertificateSchedule.payoutDates(terms)
        val amount = CertificateSchedule.payoutAmount(terms)
        val (frequency, interval) = if (terms.payout == PayoutFrequency.ANNUAL) Frequency.YEARLY to 1
        else Frequency.MONTHLY to terms.payout.monthsPerPeriod
        val payTo = h.payoutAccountId!!
        val t = repo.now()
        if (existing == null) {
            val category = categories.bySystemKey(h.householdId, "other_income")?.takeIf { it.isActive && it.type == CategoryType.INCOME }
                ?: categories.bySystemKey(h.householdId, "salary")?.takeIf { it.type == CategoryType.INCOME }
                ?: throw ValidationException(listOf(ValidationError.CATEGORY_REQUIRED))
            val payer = repo.actingMember(h.householdId) ?: throw ValidationException(listOf(ValidationError.INVALID_REFERENCE))
            val r = RecurringRuleEntity(
                id = repo.newId(), householdId = h.householdId, name = h.name, type = TransactionType.INCOME, amountMinor = amount.minor,
                accountId = payTo, categoryId = category.id, paidByUserId = payer, ownership = Ownership.SHARED, personalOwnerUserId = null,
                frequency = frequency, interval = interval, startDate = terms.start.toString(), nextDueDate = dates.first().toString(),
                isActive = true, createdAt = t, updatedAt = t, endDate = dates.last().toString(),
            )
            planning.insertRule(r)
            repo.enqueue(h.householdId, Records.RULE, r.id, SyncOutboxEntity.OP_CREATE, Payloads.of(r), null)
            return r.id
        }
        val scheduleChanged = existing.startDate != terms.start.toString() || existing.frequency != frequency || existing.interval != interval
        // A new schedule continues from the first payout not yet handled; nothing already posted comes back.
        val nextDue = if (scheduleChanged) {
            val handled = LocalDate.parse(existing.nextDueDate)
            (dates.firstOrNull { !it.isBefore(handled) } ?: dates.last()).toString()
        } else existing.nextDueDate
        val u = existing.copy(
            name = h.name, amountMinor = amount.minor, accountId = payTo, frequency = frequency, interval = interval,
            startDate = terms.start.toString(), nextDueDate = nextDue, endDate = dates.last().toString(),
            isActive = !LocalDate.parse(nextDue).isAfter(dates.last()), updatedAt = t, version = existing.version + 1,
        )
        if (u != existing.copy(updatedAt = t, version = existing.version + 1)) {
            planning.updateRule(u)
            repo.enqueue(h.householdId, Records.RULE, u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), existing.version)
        }
        return existing.id
    }

    private suspend fun stopRule(ruleId: String?, delete: Boolean) {
        val r = ruleId?.let { planning.getRule(it) } ?: return
        if (r.deletedAt != null || (!delete && !r.isActive)) return
        val t = repo.now()
        val u = if (delete) r.copy(deletedAt = t, isActive = false, updatedAt = t, version = r.version + 1)
        else r.copy(isActive = false, updatedAt = t, version = r.version + 1)
        planning.updateRule(u)
        repo.enqueue(r.householdId, Records.RULE, r.id, if (delete) SyncOutboxEntity.OP_DELETE else SyncOutboxEntity.OP_UPDATE,
            Payloads.of(u), r.version)
    }
}
