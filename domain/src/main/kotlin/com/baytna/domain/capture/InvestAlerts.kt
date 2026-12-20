package com.baytna.domain.capture

import com.baytna.domain.invest.EgxSymbols
import com.baytna.domain.invest.FillSide
import com.baytna.domain.invest.StockPricing
import com.baytna.domain.money.MoneyParser
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.math.abs

/** A broker's "order filled" notice: what was bought or sold, how many, and at what price. */
data class BrokerFill(
    val side: FillSide,
    /** Units filled × 1,000,000. */
    val unitsMicro: Long,
    /** EGP per unit × 1,000,000, when the notice shows it. */
    val priceMicro: Long?,
    /** EGX ticker, when the notice shows one. */
    val symbol: String?,
)

/**
 * Investment alerts: certificate interest paid into an account (bank SMS) and filled orders (Thndr notifications).
 * Like [AlertParser], text in and a suggestion out; drafts still need a tap.
 */
object InvestAlerts {

    // ---- certificate interest ----

    private val CERT_WORDS = listOf("certificate", "certif", "شهادة", "شهادات", "الشهادة", "time deposit", "وديعة", "الوديعة", "ودائع")
    private val INTEREST_WORDS = listOf("interest", "coupon", "return", "profit", "yield", "عائد", "عوائد", "فائدة", "فوائد", "أرباح", "ارباح")

    /** True when an alert reads as certificate or time-deposit interest (e.g. "عائد شهادة", "certificate interest credited"). */
    fun isCertificatePayout(text: String): Boolean {
        val t = text.lowercase()
        return CERT_WORDS.any { it in t } && INTEREST_WORDS.any { it in t }
    }

    /** A certificate whose payout an alert could be. */
    data class PayoutCandidate(val holdingId: String, val payoutMinor: Long, val nextDue: LocalDate?)

    /**
     * The certificate an interest alert most likely belongs to: payout within 1% (or EGP 1) of [amountMinor], then the
     * one whose next payout date is closest to [received]. Null when no certificate pays about that much.
     */
    fun matchPayout(amountMinor: Long, received: LocalDate, candidates: List<PayoutCandidate>): String? =
        candidates.filter { c -> c.payoutMinor > 0 && abs(c.payoutMinor - amountMinor) <= maxOf(c.payoutMinor / 100, 100L) }
            .minWithOrNull(
                compareBy<PayoutCandidate> { abs(it.payoutMinor - amountMinor) }
                    .thenBy { c -> c.nextDue?.let { abs(it.toEpochDay() - received.toEpochDay()) } ?: Long.MAX_VALUE },
            )?.holdingId

    // ---- broker fills ----

    private val FILL_WORDS = listOf("filled", "executed", "تم تنفيذ", "تنفيذ", "نفذ", "تم شراء", "تم بيع")
    private val NOT_FILLED = listOf(
        "cancel", "reject", "expired", "not filled", "unfilled", "placed", "received your order", "failed",
        "إلغاء", "الغاء", "ألغي", "رفض", "مرفوض", "انتهت صلاحية", "لم يتم",
    )
    private val BUY_WORDS = listOf("buy", "bought", "purchase", "شراء")
    private val SELL_WORDS = listOf("sell", "sold", "بيع")

    private const val NUM = "([0-9][0-9,]*(?:\\.[0-9]+)?)"
    private const val UNIT_WORDS = "(?:shares?|units?|stocks?|سهم|أسهم|اسهم|سهما|سهمًا|وحدة|وحدات)"
    private val PARTIAL = Regex("$NUM\\s*(?:$UNIT_WORDS\\s*)?(?:of|out of|من أصل|من)\\s*$NUM", RegexOption.IGNORE_CASE)
    private val QTY_BEFORE = Regex("$NUM\\s*$UNIT_WORDS", RegexOption.IGNORE_CASE)
    private val QTY_AFTER = Regex("(?:quantity|qty|الكمية|عدد)\\s*:?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val QTY_SYMBOL_UNIT = Regex("$NUM\\s+([A-Z][A-Z0-9]{1,7})(?:\\.CA)?\\s+$UNIT_WORDS")
    private val QTY_SYMBOL = Regex("(?:buy|bought|sell|sold|شراء|بيع)\\s+$NUM\\s+(?:of\\s+)?([A-Z][A-Z0-9]{1,7})\\b", RegexOption.IGNORE_CASE)
    private val PRICE = Regex(
        "(?:\\bat\\b|@|price|بسعر|سعر|بمتوسط سعر)\\s*(?:of\\s*)?:?\\s*(?:EGP|LE|L\\.E\\.?|جنيه|ج\\.م\\.?)?\\s*$NUM",
        RegexOption.IGNORE_CASE,
    )
    private val SYMBOL_PAREN = Regex("\\(\\s*([A-Za-z][A-Za-z0-9]{1,7})(?:\\.CA)?\\s*\\)")
    private val SYMBOL_WORD = Regex("(?<![A-Za-z0-9])([A-Z][A-Z0-9]{2,7})(?:\\.CA)?(?![A-Za-z0-9])")
    private val NOT_SYMBOLS = setOf("EGP", "USD", "EUR", "SAR", "EGX", "THNDR", "ORDER", "BUY", "SELL", "LIMIT", "MARKET", "THE", "YOUR", "AND", "FOR", "HAS", "WAS", "AT")

    /** True when the text came from a broker app we read fills from. */
    fun isBroker(packageName: String?, text: String): Boolean =
        packageName?.lowercase()?.contains("thndr") == true || "thndr" in text.lowercase()

    /** Parses a filled-order notice, or null when it is not one (orders placed, cancelled or rejected are ignored). */
    fun parseFill(raw: String): BrokerFill? {
        val text = latinDigits(raw).replace(' ', ' ').trim()
        if (text.isEmpty() || text.length > 600) return null
        val lower = text.lowercase()
        if (FILL_WORDS.none { it in lower }) return null
        if (NOT_FILLED.any { it in lower }) return null

        val buy = BUY_WORDS.mapNotNull { w -> lower.indexOf(w).takeIf { it >= 0 } }.minOrNull()
        val sell = SELL_WORDS.mapNotNull { w -> lower.indexOf(w).takeIf { it >= 0 } }.minOrNull()
        val side = when {
            buy == null && sell == null -> return null
            sell == null -> FillSide.BUY
            buy == null -> FillSide.SELL
            buy < sell -> FillSide.BUY
            else -> FillSide.SELL
        }

        val qtySymbol = QTY_SYMBOL_UNIT.find(text) ?: QTY_SYMBOL.find(text)
        val qtyText = (if ("partial" in lower || "جزئي" in lower) PARTIAL.find(text)?.groupValues?.get(1) else null)
            ?: QTY_BEFORE.find(text)?.groupValues?.get(1)
            ?: qtySymbol?.groupValues?.get(1)
            ?: QTY_AFTER.find(text)?.groupValues?.get(1)
            ?: return null
        val units = MoneyParser.parseScaled(qtyText.replace(",", ""), 6)?.takeIf { it > 0 } ?: return null
        val price = PRICE.findAll(text).mapNotNull { m -> number(m.groupValues[1])?.let(StockPricing::micro) }.firstOrNull()

        val symbol = SYMBOL_PAREN.find(text)?.groupValues?.get(1)?.let(EgxSymbols::normalize)
            ?: qtySymbol?.groupValues?.get(2)?.takeIf { it.uppercase() !in NOT_SYMBOLS && it == it.uppercase() }?.let(EgxSymbols::normalize)
            ?: SYMBOL_WORD.findAll(text).map { it.groupValues[1] }.firstOrNull { it !in NOT_SYMBOLS }?.let(EgxSymbols::normalize)
        return BrokerFill(side, units, price, symbol)
    }

    private fun number(s: String): BigDecimal? = s.replace(",", "").trimEnd('.').toBigDecimalOrNull()

    private fun latinDigits(s: String) = s.map {
        when (it) {
            in '٠'..'٩' -> '0' + (it - '٠')
            '٫' -> '.'
            '٬' -> ','
            else -> it
        }
    }.joinToString("")
}
