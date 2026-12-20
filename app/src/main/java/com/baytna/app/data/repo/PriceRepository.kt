package com.baytna.app.data.repo

import androidx.room.withTransaction
import com.baytna.app.data.db.AssetPriceEntity
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.PriceHistoryEntity
import com.baytna.app.data.db.SyncOutboxEntity
import com.baytna.app.data.prices.FetchResult
import com.baytna.app.data.prices.PriceDays
import com.baytna.app.data.prices.PriceFetcher
import com.baytna.app.data.prices.PriceSources
import com.baytna.app.data.prices.StockFetcher
import com.baytna.app.data.sync.Records
import com.baytna.domain.invest.AutoPrice
import com.baytna.domain.invest.EgxSymbols
import com.baytna.domain.invest.PriceDecision
import com.baytna.domain.invest.PriceMath
import com.baytna.domain.invest.PriceSchedule
import kotlinx.coroutines.flow.Flow

fun AssetPriceEntity.toAuto() = AutoPrice(rateMinor, source, fetchedAt, estimate, heldRateMinor)

enum class RefreshOutcome { UPDATED, FRESH, FAILED, NO_HOUSEHOLD }

/** [updated] prices stored, [held] big moves waiting for confirmation, [failed] sources that did not answer. */
data class RefreshResult(val outcome: RefreshOutcome, val updated: Int = 0, val held: Int = 0, val failed: List<String> = emptyList())

/**
 * Automatic prices: fetches them once a day, stores them as synced `asset_price` rows (so the other phone does not
 * have to fetch), keeps big moves for a person to confirm, and records each day's price on this phone.
 */
class PriceRepository(
    private val db: BaytnaDatabase,
    private val repo: BaytnaRepository,
    /** EGX share prices (Yahoo Finance), for [tickers]. */
    private val stocks: StockFetcher = StockFetcher { FetchResult(emptyMap(), emptyList()) },
    /** The household's stock tickers that need a daily price. */
    private val tickers: suspend (householdId: String) -> List<String> = { emptyList() },
    private val fetcher: PriceFetcher,
) {
    private val dao = db.currencyDao()

    fun observePrices(householdId: String): Flow<List<AssetPriceEntity>> = dao.observeAssetPrices(householdId)

    /** Daily prices since [fromDay] (yyyy-MM-dd), oldest first. */
    fun observeHistory(fromDay: String): Flow<List<PriceHistoryEntity>> = dao.observePriceHistory(fromDay)

    /**
     * Fetches and stores today's prices. Without [force], does nothing while every price is under 20 hours old,
     * which is what lets one phone fetch for the household.
     */
    suspend fun refresh(force: Boolean): RefreshResult {
        val h = db.householdDao().getHousehold() ?: return RefreshResult(RefreshOutcome.NO_HOUSEHOLD)
        val stored = dao.assetPriceList(h.id).associate { it.currency to it.toAuto() }
        val needBase = force || PriceSchedule.needsFetch(stored, PriceSources.ALL, repo.now())
        // The EGX30 comes along whenever the household holds a stock, as a market reference.
        val symbols = tickers(h.id).let { if (it.isEmpty()) it else it + EgxSymbols.EGX30 }
        val needStocks = symbols.isNotEmpty() && (force || PriceSchedule.needsFetch(stored, symbols.map(EgxSymbols::key), repo.now()))
        if (!needBase && !needStocks) return RefreshResult(RefreshOutcome.FRESH)
        val base = if (needBase) fetcher.fetch() else FetchResult(emptyMap(), emptyList())
        val shares = if (needStocks) stocks.fetch(symbols) else FetchResult(emptyMap(), emptyList())
        val result = FetchResult(base.quotes + shares.quotes, base.failed + shares.failed)
        if (result.quotes.isEmpty()) return RefreshResult(RefreshOutcome.FAILED, failed = result.failed)
        var updated = 0
        var held = 0
        db.withTransaction {
            val actor = repo.actingMember(h.id)
            val t = repo.now()
            for (q in result.quotes.values) {
                val existing = dao.getAssetPrice(q.currency)
                if (existing == null) {
                    val row = AssetPriceEntity(q.currency, h.id, q.currency, q.rateMinor, q.source, q.estimate, t, null, null, actor, t, t)
                    dao.insertAssetPrice(row)
                    repo.enqueue(h.id, Records.PRICE, row.id, SyncOutboxEntity.OP_CREATE, Payloads.of(row), null, log = false)
                    dao.upsertPriceHistory(PriceHistoryEntity(row.currency, PriceDays.of(t), row.rateMinor))
                    updated++
                    continue
                }
                val u = when (PriceMath.decide(existing.toAuto(), q.rateMinor)) {
                    PriceDecision.APPLY -> existing.copy(rateMinor = q.rateMinor, source = q.source, estimate = q.estimate, heldRateMinor = null, heldSource = null)
                    PriceDecision.HOLD -> existing.copy(heldRateMinor = q.rateMinor, heldSource = q.source)
                }.copy(fetchedAt = t, updatedBy = actor, updatedAt = t, version = existing.version + 1)
                dao.updateAssetPrice(u)
                repo.enqueue(h.id, Records.PRICE, u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), existing.version, log = false)
                if (u.heldRateMinor == null) {
                    dao.upsertPriceHistory(PriceHistoryEntity(u.currency, PriceDays.of(t), u.rateMinor))
                    updated++
                } else {
                    held++
                }
            }
            dao.prunePriceHistory(PriceDays.of(t - HISTORY_DAYS * DAY_MS))
        }
        return RefreshResult(RefreshOutcome.UPDATED, updated, held, result.failed)
    }

    /** Accepts a held price (a move of more than 25%) as the new automatic price. */
    suspend fun acceptHeld(currency: String) = resolveHeld(currency, accept = true)

    /** Keeps the current automatic price and drops the held one. The next fetch asks again if the move is still there. */
    suspend fun dismissHeld(currency: String) = resolveHeld(currency, accept = false)

    private suspend fun resolveHeld(currency: String, accept: Boolean) = db.withTransaction {
        val p = dao.getAssetPrice(currency) ?: return@withTransaction
        val heldRate = p.heldRateMinor ?: return@withTransaction
        val t = repo.now()
        val base = if (accept) p.copy(rateMinor = heldRate, source = p.heldSource ?: p.source) else p
        val u = base.copy(heldRateMinor = null, heldSource = null, updatedBy = repo.actingMember(p.householdId), updatedAt = t, version = p.version + 1)
        dao.updateAssetPrice(u)
        repo.enqueue(p.householdId, Records.PRICE, u.id, SyncOutboxEntity.OP_UPDATE, Payloads.of(u), p.version, log = false)
        if (accept) dao.upsertPriceHistory(PriceHistoryEntity(u.currency, PriceDays.of(t), u.rateMinor))
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
        const val HISTORY_DAYS = 90L
    }
}
