package com.baytna.app.data.repo

import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.db.CaptureDraftEntity
import com.baytna.app.data.db.DraftStatus
import com.baytna.domain.capture.AlertParser
import com.baytna.domain.capture.CaptureSource
import kotlinx.coroutines.flow.Flow

/** How an alert reached the app. */
enum class CaptureChannel { SMS, NOTIFICATION, SHARE }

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
        val draft = CaptureDraftEntity(
            id = newId(), householdId = household.id, source = alert.source.name, channel = channel.name,
            direction = alert.direction.name, amountMinor = alert.amount.minor, currency = alert.currency,
            counterparty = alert.counterparty, last4 = alert.last4, rawText = text.take(MAX_TEXT),
            receivedAt = receivedAt, status = DraftStatus.PENDING, createdAt = t,
        )
        dao.insert(draft)
        dao.pruneResolved(t - KEEP_RESOLVED_MS)
        return draft.id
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
            else -> "—"
        }
    }
}
