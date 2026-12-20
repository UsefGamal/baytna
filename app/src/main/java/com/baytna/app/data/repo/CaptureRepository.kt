package com.baytna.app.data.repo

import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.CaptureDraftEntity
import com.baytna.app.data.db.DraftStatus
import com.baytna.domain.capture.AlertDirection
import com.baytna.domain.capture.AlertParser
import com.baytna.domain.capture.BrokerFill
import com.baytna.domain.capture.CaptureSource
import com.baytna.domain.capture.InvestAlerts
import com.baytna.domain.invest.CertificateSchedule
import com.baytna.domain.invest.StockPricing
import kotlinx.coroutines.flow.Flow

/** How an alert reached the app. */
enum class CaptureChannel { SMS, NOTIFICATION, SHARE }

/**
 * What a draft becomes: an ordinary transaction, a certificate's interest payout (confirms the certificate's payout
 * so it is not counted twice), or a filled broker order (changes a stock holding's units).
 */
enum class DraftKind {
    TRANSACTION, CERTIFICATE_PAYOUT, BROKER_FILL;

    companion object {
        fun of(name: String?): DraftKind = entries.firstOrNull { it.name == name } ?: TRANSACTION
    }
}

/** Per-phone memory of which account and category the user picked for an alert, so the next draft is filled in. */
interface CaptureHints {
    fun account(source: String, last4: String?): String?
    fun category(counterparty: String?): String?
    fun remember(source: String, last4: String?, accountId: String, counterparty: String?, categoryId: String?)
}

/**
 * Turns bank and wallet alerts into drafts. Drafts live only on this phone: the alert text never syncs, and it is
 * erased as soon as the draft is confirmed or dismissed. Only the transaction the user saves syncs (encrypted).
 */
class CaptureRepository(
    private val db: BaytnaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { java.util.UUID.randomUUID().toString() },
) {
    private val dao = db.captureDao()

    fun observePending(householdId: String): Flow<List<CaptureDraftEntity>> = dao.observePending(householdId)

    suspend fun get(id: String): CaptureDraftEntity? = dao.get(id)

    /**
     * Reads one alert. SMS and notifications must come from a supported bank or wallet; shared or pasted text may
     * come from anywhere. Returns the new draft's id, or null when the text is not a transaction, there is no
     * household yet, or the same alert was already captured.
     */
    suspend fun capture(text: String, channel: CaptureChannel, sender: String? = null, packageName: String? = null, receivedAt: Long = now()): String? {
        val household = db.householdDao().getHousehold() ?: return null
        // Broker notices (Thndr) only ever become fill drafts; a shared or pasted notice is tried as a fill first.
        val broker = channel == CaptureChannel.NOTIFICATION && InvestAlerts.isBroker(packageName, "")
        if (broker || channel == CaptureChannel.SHARE) {
            val fill = InvestAlerts.parseFill(text)
            if (fill != null) return captureFill(household.id, fill, text, channel, receivedAt)
            if (broker) return null
        }
        val known = AlertParser.sourceFor(sender, packageName)
        val source = when {
            known != null -> known
            channel == CaptureChannel.SHARE -> AlertParser.sourceFromText(text)
            else -> return null
        }
        val alert = AlertParser.parse(text, source) ?: return null
        val window = DUPLICATE_WINDOW_MS
        val seen = dao.similar(household.id, alert.source.name, alert.direction.name, alert.amount.minor, receivedAt - window, receivedAt + window)
        if (seen > 0) return null
        val t = now()
        val payout = alert.direction == AlertDirection.CREDIT && alert.currency == "EGP" && InvestAlerts.isCertificatePayout(text)
        val draft = CaptureDraftEntity(
            id = newId(), householdId = household.id, source = alert.source.name, channel = channel.name,
            direction = alert.direction.name, amountMinor = alert.amount.minor, currency = alert.currency,
            counterparty = alert.counterparty, last4 = alert.last4, rawText = text.take(MAX_TEXT),
            receivedAt = receivedAt, status = DraftStatus.PENDING, createdAt = t,
            kind = if (payout) DraftKind.CERTIFICATE_PAYOUT.name else DraftKind.TRANSACTION.name,
            holdingId = if (payout) matchCertificate(household.id, alert.amount.minor, receivedAt) else null,
        )
        dao.insert(draft)
        dao.pruneResolved(t - KEEP_RESOLVED_MS)
        return draft.id
    }

    private suspend fun captureFill(householdId: String, fill: BrokerFill, text: String, channel: CaptureChannel, receivedAt: Long): String? {
        val window = DUPLICATE_WINDOW_MS
        if (dao.similarFill(householdId, fill.side.name, fill.unitsMicro, receivedAt - window, receivedAt + window) > 0) return null
        val holdings = db.investDao().activeHoldings(householdId).filter { it.kindOrNull()?.isPriced == true }
        val match = fill.symbol?.let { s -> holdings.firstOrNull { it.symbol == s }?.id }
        val t = now()
        val draft = CaptureDraftEntity(
            id = newId(), householdId = householdId, source = CaptureSource.THNDR.name, channel = channel.name,
            direction = fill.side.name, amountMinor = fill.priceMicro?.let { StockPricing.valueMinor(fill.unitsMicro, it) } ?: 0,
            currency = "EGP", counterparty = fill.symbol, last4 = null, rawText = text.take(MAX_TEXT),
            receivedAt = receivedAt, status = DraftStatus.PENDING, createdAt = t,
            kind = DraftKind.BROKER_FILL.name, holdingId = match, unitsMicro = fill.unitsMicro, priceMicro = fill.priceMicro, symbol = fill.symbol,
        )
        dao.insert(draft)
        dao.pruneResolved(t - KEEP_RESOLVED_MS)
        return draft.id
    }

    /** The certificate an interest alert most likely belongs to (payout amount, then the nearest payout date). */
    private suspend fun matchCertificate(householdId: String, amountMinor: Long, receivedAt: Long): String? {
        val received = java.time.Instant.ofEpochMilli(receivedAt).atZone(com.baytna.domain.time.CAIRO).toLocalDate()
        val candidates = db.investDao().activeHoldings(householdId).mapNotNull { h ->
            val terms = h.terms() ?: return@mapNotNull null
            val next = h.recurringRuleId?.let { db.planningDao().getRule(it) }?.nextDueDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            InvestAlerts.PayoutCandidate(h.id, CertificateSchedule.payoutAmount(terms).minor, next)
        }
        return InvestAlerts.matchPayout(amountMinor, received, candidates)
    }

    /** Called after a fill draft was applied to a holding. */
    suspend fun confirmApplied(id: String) {
        val d = dao.get(id) ?: return
        dao.update(d.copy(status = DraftStatus.CONFIRMED, rawText = null))
    }

    suspend fun dismiss(id: String) {
        val d = dao.get(id) ?: return
        dao.update(d.copy(status = DraftStatus.DISMISSED, rawText = null))
    }

    /** Called after the user saved the transaction made from this draft. */
    suspend fun confirm(id: String, transactionId: String) {
        val d = dao.get(id) ?: return
        dao.update(d.copy(status = DraftStatus.CONFIRMED, rawText = null, transactionId = transactionId))
    }

    companion object {
        /** The same alert can arrive as an SMS and as a notification, or be shared again. */
        const val DUPLICATE_WINDOW_MS = 15 * 60_000L
        const val KEEP_RESOLVED_MS = 30L * 24 * 60 * 60_000
        const val MAX_TEXT = 1000

        fun sourceLabel(source: String): String = when (runCatching { CaptureSource.valueOf(source) }.getOrNull()) {
            CaptureSource.CIB -> "CIB"
            CaptureSource.NBE -> "NBE"
            CaptureSource.BANQUE_MISR -> "Banque Misr"
            CaptureSource.QNB -> "QNB"
            CaptureSource.INSTAPAY -> "InstaPay"
            CaptureSource.VODAFONE_CASH -> "Vodafone Cash"
            CaptureSource.THNDR -> "Thndr"
            else -> "—"
        }
    }
}
