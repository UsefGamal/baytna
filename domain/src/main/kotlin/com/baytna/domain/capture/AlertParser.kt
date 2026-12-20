package com.baytna.domain.capture

import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser

/** Where a captured bank or wallet alert came from. */
enum class CaptureSource { CIB, NBE, BANQUE_MISR, QNB, INSTAPAY, VODAFONE_CASH, OTHER, THNDR }

/** Money left the account (DEBIT) or came in (CREDIT). */
enum class AlertDirection { DEBIT, CREDIT }

/** What a bank or wallet alert says. A suggestion only: it becomes a transaction when the user confirms it. */
data class ParsedAlert(
    val source: CaptureSource,
    val direction: AlertDirection,
    val amount: Money,
    /** ISO code as written in the alert; EGP when the alert says EGP, LE, جنيه or ج.م. */
    val currency: String,
    /** Merchant, person, phone number or wallet address, when the alert names one. */
    val counterparty: String?,
    /** Last four digits of the card or account, when the alert shows them. */
    val last4: String?,
    /** Balance or available limit after the transaction, when the alert shows it. */
    val balance: Money?,
)

/**
 * Reads transaction alerts from CIB, NBE, Banque Misr, QNB, InstaPay and Vodafone Cash, in Arabic or English.
 * Works on wording common to these alerts (amount with a currency, debit or credit words, "at"/"لدى" merchant),
 * so a reworded alert still parses as long as it keeps those parts. Codes, promotions and declined payments are
 * ignored. Pure text in, suggestion out: nothing here stores or sends the message.
 */
object AlertParser {

    /** The source for an SMS sender id or an app's package name, or null when it is not a supported bank or wallet. */
    fun sourceFor(sender: String?, packageName: String? = null): CaptureSource? {
        sender?.let { s ->
            val key = s.uppercase().filter { it.isLetterOrDigit() }
            SENDERS.firstOrNull { (_, ids) -> ids.any { key == it || key.startsWith(it) } }?.let { return it.first }
        }
        packageName?.let { p ->
            val key = p.lowercase()
            PACKAGES.firstOrNull { (_, parts) -> parts.any { key.contains(it) } }?.let { return it.first }
        }
        return null
    }

    /** Guesses the source from the text itself, for alerts pasted or shared into the app. */
    fun sourceFromText(text: String): CaptureSource {
        val t = text.lowercase()
        return when {
            "instapay" in t || "انستاباي" in t || "إنستاباي" in t -> CaptureSource.INSTAPAY
            "vodafone cash" in t || "فودافون كاش" in t || "رصيدك الحالي" in t -> CaptureSource.VODAFONE_CASH
            "qnb" in t -> CaptureSource.QNB
            "cib" in t -> CaptureSource.CIB
            "banque misr" in t || "بنك مصر" in t -> CaptureSource.BANQUE_MISR
            "nbe" in t || "البنك الأهلي" in t || "البنك الاهلي" in t -> CaptureSource.NBE
            else -> CaptureSource.OTHER
        }
    }

    /**
     * Parses one alert. [source] is known for SMS and notifications; for pasted text it is guessed. Returns null for
     * anything that is not a completed money movement.
     */
    fun parse(text: String, source: CaptureSource = sourceFromText(text)): ParsedAlert? {
        val body = text.replace(' ', ' ').trim()
        if (body.isEmpty() || body.length > 1000) return null
        val lower = body.lowercase()
        if (IGNORE.any { it in lower }) return null

        val amounts = findAmounts(body)
        val main = amounts.firstOrNull { !it.isBalance } ?: return null
        if (!main.money.isPositive) return null
        val direction = direction(lower) ?: return null
        return ParsedAlert(
            source = source,
            direction = direction,
            amount = main.money,
            currency = main.currency,
            counterparty = counterparty(body),
            last4 = LAST4.find(body)?.groupValues?.get(1)?.let(::latinDigits),
            balance = amounts.firstOrNull { it.isBalance }?.money,
        )
    }

    // ---- amounts ----

    private data class Found(val start: Int, val money: Money, val currency: String, val isBalance: Boolean)

    private const val NUM = "([0-9٠-٩][0-9٠-٩,٬]*(?:[.٫][0-9٠-٩]{1,2})?)"
    private const val CUR = "(EGP|E\\.G\\.P|L\\.E\\.?|LE|USD|EUR|SAR|AED|GBP|\\$|جنيها|جنيهاً|جنيه|ج\\.م\\.?|جم)"
    private val CUR_THEN_NUM = Regex("(?<![A-Za-z])$CUR\\s*$NUM", RegexOption.IGNORE_CASE)
    private val NUM_THEN_CUR = Regex("$NUM\\s*$CUR(?![A-Za-z])", RegexOption.IGNORE_CASE)
    private val WORD_THEN_NUM = Regex("(?:مبلغ|amount of|amount)\\s*:?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val BALANCE_WORDS = listOf("balance", "available", "limit", "رصيد", "المتاح", "الحد")

    private fun findAmounts(body: String): List<Found> {
        val out = mutableListOf<Found>()
        fun add(start: Int, numStart: Int, num: String, cur: String?) {
            if (out.any { it.start == numStart }) return
            val money = MoneyParser.parse(num.trimEnd(',', '٬', '.', '٫')) ?: return
            val before = body.substring((start - 30).coerceAtLeast(0), start).lowercase()
            out += Found(numStart, money, currencyCode(cur), BALANCE_WORDS.any { it in before })
        }
        CUR_THEN_NUM.findAll(body).forEach { m -> add(m.range.first, m.groups[2]!!.range.first, m.groupValues[2], m.groupValues[1]) }
        NUM_THEN_CUR.findAll(body).forEach { m -> add(m.range.first, m.range.first, m.groupValues[1], m.groupValues[2]) }
        if (out.none { !it.isBalance }) {
            WORD_THEN_NUM.findAll(body).forEach { m -> add(m.range.first, m.groups[1]!!.range.first, m.groupValues[1], null) }
        }
        return out.sortedBy { it.start }
    }

    private fun currencyCode(raw: String?): String = when (raw?.uppercase()?.replace(".", "")) {
        null, "EGP", "LE", "جنيه", "جنيها", "جنيهاً", "جم" -> "EGP"
        "$", "USD" -> "USD"
        "EUR" -> "EUR"
        "SAR" -> "SAR"
        "AED" -> "AED"
        "GBP" -> "GBP"
        else -> "EGP"
    }

    // ---- direction ----

    private val DEBIT = listOf(
        "debited", "charged", "purchase", "withdrawal", "withdrawn", "spent", "you have sent", "sent", "transferred",
        "deducted", "paid", "payment of", "transaction of", "pos ", "atm",
        "خصم", "شراء", "سحب", "تحويل مبلغ", "تم تحويل", "حولت", "دفع", "سداد", "مدين",
    )
    private val CREDIT = listOf(
        "credited", "received", "deposit", "refund", "reversal", "reversed", "salary", "added to",
        "إيداع", "ايداع", "استلام", "استلمت", "إضافة", "اضافة", "استرداد", "وارد", "دائن",
    )

    /** The earliest debit or credit word decides, since alerts lead with what happened. */
    private fun direction(lower: String): AlertDirection? {
        val d = DEBIT.mapNotNull { w -> lower.indexOf(w).takeIf { it >= 0 } }.minOrNull()
        val c = CREDIT.mapNotNull { w -> lower.indexOf(w).takeIf { it >= 0 } }.minOrNull()
        return when {
            d == null && c == null -> null
            d == null -> AlertDirection.CREDIT
            c == null -> AlertDirection.DEBIT
            c < d -> AlertDirection.CREDIT
            else -> AlertDirection.DEBIT
        }
    }

    // ---- counterparty and card ----

    private val PARTY = Regex(
        "(?:^|\\s)(?:at|from|to|لدى|لدي|عند|من رقم|إلى رقم|الى رقم|لرقم|من|إلى|الى)\\s+" +
            "(.+?)(?=\\s+(?:on|via|ref|using|with|successfully|at|from|to|بتاريخ|يوم|في|بنجاح|عبر|لدى|لدي|عند|من|إلى|الى)(?:\\s|$|[.:])" +
            "|[.,؛;!\\n]|\\s+[0-9٠-٩]{1,2}[/-]|$)",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_A_PARTY = listOf("your", "you", "account", "card", "حساب", "بطاقة", "كارت", "رصيد", "المحفظة", "محفظتك", "egp", "جنيه")

    private fun counterparty(body: String): String? = PARTY.findAll(body)
        .map { it.groupValues[1].trim().trim('*', '-', ':') }
        .firstOrNull { p -> p.isNotBlank() && NOT_A_PARTY.none { p.lowercase().startsWith(it) } && p.any { it.isLetterOrDigit() } }
        ?.take(40)

    private val LAST4 = Regex(
        "(?:card|account|acc|a/c|ending|بطاقة|حساب|حسابكم|حسابك|كارت|المنتهي|المنتهية)[^0-9٠-٩\\n]{0,20}?[*xX#]*([0-9٠-٩]{4})(?![0-9٠-٩])",
        RegexOption.IGNORE_CASE,
    )

    private fun latinDigits(s: String) = s.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")

    // ---- sources ----

    private val IGNORE = listOf(
        "otp", "one time password", "one-time", "verification code", "passcode", "password", "pin code", "do not share",
        "declined", "rejected", "failed", "unsuccessful", "insufficient", "not completed",
        "كود", "رمز", "كلمة السر", "كلمة المرور", "لا تشارك", "مرفوضة", "رفض", "فشل", "لم تتم", "غير ناجحة", "غير كاف",
    )

    private val SENDERS: List<Pair<CaptureSource, List<String>>> = listOf(
        CaptureSource.QNB to listOf("QNB"),
        CaptureSource.CIB to listOf("CIB"),
        CaptureSource.NBE to listOf("NBE", "ALAHLY", "AHLY", "NATIONALBANK"),
        CaptureSource.BANQUE_MISR to listOf("BANQUEMISR", "BANKMISR", "BM", "BMISR"),
        CaptureSource.INSTAPAY to listOf("INSTAPAY", "IPN"),
        CaptureSource.VODAFONE_CASH to listOf("VFCASH", "VODAFONECASH", "VODAFONE", "VFCASHEG"),
    )

    private val PACKAGES: List<Pair<CaptureSource, List<String>>> = listOf(
        CaptureSource.INSTAPAY to listOf("instapay"),
        CaptureSource.QNB to listOf("qnb"),
        CaptureSource.CIB to listOf(".cib", "cibeg", "cibmobile"),
        CaptureSource.NBE to listOf("nbe", "alahly", ".ahly"),
        CaptureSource.BANQUE_MISR to listOf("banquemisr", "bankmisr", ".bm.", "bmonline"),
        CaptureSource.VODAFONE_CASH to listOf("vodafone", "vfcash", "emeint"),
    )
}
