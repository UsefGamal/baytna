package com.baytna.domain.invest

import java.math.BigDecimal

/** One line of text read from a screenshot, with its box in pixels. */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** A fund or stock read from a screenshot. Any number may be missing; the person checks every row before it is saved. */
data class ReadHolding(
    val name: String,
    /** An EGX ticker when the screenshot shows one. */
    val symbol: String?,
    val unitsMicro: Long?,
    val priceMicro: Long?,
    /** Market value in EGP piastres. */
    val valueMinor: Long?,
)

/**
 * Reads a broker or bank portfolio screenshot (Thndr, Banque Misr, NBE and similar) into holdings. Works on what these
 * screens share rather than one exact layout: a name line, then numbers labelled units/shares, price/NAV and value,
 * either beside their label or under it. Profit, return and average-cost figures are skipped. Pure text in.
 */
object ScreenshotParser {
    private enum class Label { UNITS, PRICE, VALUE, COST, CHANGE, TOTAL }

    private data class Num(val value: BigDecimal, val start: Int, val end: Int, val hasCurrency: Boolean, val unitWord: Boolean)

    private class Entry(var name: String, var symbol: String? = null) {
        var units: BigDecimal? = null
        var price: BigDecimal? = null
        var value: BigDecimal? = null
        val hasNumbers get() = units != null || price != null || value != null
    }

    private val LABELS: List<Pair<Label, List<String>>> = listOf(
        Label.TOTAL to listOf("total", "إجمالي", "اجمالي", "الإجمالي", "الاجمالي", "buying power", "cash balance", "القوة الشرائية"),
        Label.COST to listOf("avg", "average", "cost", "invested", "purchase price", "buy price", "متوسط", "تكلفة", "التكلفة", "سعر الشراء"),
        Label.CHANGE to listOf("return", "profit", "gain", "loss", "p&l", "p/l", "change", "today", "ربح", "أرباح", "ارباح", "خسارة", "عائد", "التغير"),
        Label.PRICE to listOf("nav", "price", "last", "سعر", "السعر", "قيمة الوثيقة", "قيمة الوحدة"),
        Label.UNITS to listOf("units", "unit", "shares", "share", "qty", "quantity", "الكمية", "وحدات", "وحدة", "الوحدات", "أسهم", "اسهم", "سهم", "وثائق", "عدد"),
        Label.VALUE to listOf("value", "market val", "balance", "worth", "القيمة", "الرصيد", "القيمة السوقية"),
    )
    private val NOISE = listOf("portfolio", "holdings", "my funds", "محفظة", "المحفظة", "استثماراتي", "orders", "watchlist", "home", "market", "invest")
    private val CURRENCY = Regex("(?i)(EGP|L\\.?E\\.?|جنيه|ج\\.م\\.?)")
    private val NUMBER = Regex("(?<![\\w.:/])([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?)(?![\\w:/%])")
    private val UNIT_AFTER = Regex("^\\s*(units?|shares?|سهم|أسهم|اسهم|وحدة|وحدات|وثيقة|وثائق)", RegexOption.IGNORE_CASE)
    private val TICKER_LINE = Regex("^[A-Z][A-Z0-9]{2,7}(\\.CA)?$")

    fun parse(lines: List<OcrLine>): List<ReadHolding> {
        val rows = rows(lines)
        val out = mutableListOf<Entry>()
        var current: Entry? = null
        var pending: List<Label> = emptyList()

        for (raw in rows) {
            val row = latin(raw)
            val lower = row.lowercase()
            val labels = labelsIn(lower)
            val nums = numbers(row)
            if (Label.TOTAL in labels) { pending = emptyList(); current = null; continue }

            val letters = textOnly(row)
            val isTicker = TICKER_LINE.matches(row.trim())
            val looksLikeName = labels.isEmpty() && letters.count { it.isLetter() } >= 3 && NOISE.none { lower.trim() == it }

            if (looksLikeName || isTicker) {
                val c = current
                if (c != null && !c.hasNumbers) {
                    // A ticker line and a name line, one under the other, are the same holding.
                    if (isTicker && c.symbol == null) c.symbol = EgxSymbols.normalize(row.trim())
                    else if (!isTicker) c.name = if (c.name.isBlank() || TICKER_LINE.matches(c.name)) letters else c.name
                } else {
                    current = Entry(if (isTicker) "" else letters, if (isTicker) EgxSymbols.normalize(row.trim()) else null).also { out += it }
                }
                pending = emptyList()
                // "Azimut Money Market   EGP 12,345.67": a number on the name line is its value.
                nums.forEach { n -> assign(current!!, if (n.unitWord) Label.UNITS else Label.VALUE, n.value) }
                continue
            }
            val c = current ?: continue
            when {
                // Labels in a row of their own name the numbers in the row under them, in order.
                nums.isEmpty() -> pending = labelPositions(lower).map { it.second }
                labels.isEmpty() -> {
                    nums.forEachIndexed { i, n ->
                        val label = when {
                            n.unitWord -> Label.UNITS
                            i < pending.size -> pending[i]
                            n.hasCurrency -> Label.VALUE
                            else -> null
                        }
                        if (label != null) assign(c, label, n.value)
                    }
                    pending = emptyList()
                }
                else -> {
                    // Labels and numbers on one row pair up in order ("Units 120 · NAV 14.25").
                    val ordered = labelPositions(lower)
                    nums.forEachIndexed { i, n ->
                        val near = ordered.lastOrNull { it.first <= n.start }?.second ?: ordered.getOrNull(i)?.second
                        val label = when {
                            n.unitWord -> Label.UNITS
                            // "100 Shares   EGP 8,250.00": the amount in pounds is the value, not more units.
                            n.hasCurrency && near == Label.UNITS -> Label.VALUE
                            else -> near
                        }
                        if (label != null) assign(c, label, n.value)
                    }
                    pending = emptyList()
                }
            }
        }
        return out.mapNotNull(::finish).take(MAX_ROWS)
    }

    private const val MAX_ROWS = 30

    private fun assign(e: Entry, label: Label, v: BigDecimal) {
        if (v.signum() <= 0) return
        when (label) {
            Label.UNITS -> if (e.units == null) e.units = v
            Label.PRICE -> if (e.price == null) e.price = v
            Label.VALUE -> if (e.value == null) e.value = v
            else -> Unit
        }
    }

    private fun finish(e: Entry): ReadHolding? {
        val name = e.name.trim().ifBlank { e.symbol ?: return null }
        val units = e.units?.let { StockPricing.micro(it) }
        var price = e.price?.let { StockPricing.micro(it) }
        var value = e.value?.let { v -> v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_EVEN).toLong().takeIf { it > 0 } }
        if (price == null && units != null && value != null) price = StockPricing.priceFromValue(value, units)
        if (value == null && units != null && price != null) value = StockPricing.valueMinor(units, price)
        if (price == null && value == null) return null
        return ReadHolding(name.take(60), e.symbol, units, price, value)
    }

    /** Joins lines whose vertical centres line up into rows, top to bottom, each read left to right. */
    private fun rows(lines: List<OcrLine>): List<String> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { (it.top + it.bottom) / 2 }
        val rows = mutableListOf<MutableList<OcrLine>>()
        for (l in sorted) {
            val mid = (l.top + l.bottom) / 2
            val row = rows.lastOrNull()
            val ref = row?.first()
            if (ref != null && kotlin.math.abs(mid - (ref.top + ref.bottom) / 2) <= maxOf(4, (ref.bottom - ref.top) / 2)) row.add(l)
            else rows += mutableListOf(l)
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString("   ") { it.text.trim() } }
    }

    private fun labelsIn(lower: String): Set<Label> = labelPositions(lower).map { it.second }.toSet()

    private fun labelPositions(lower: String): List<Pair<Int, Label>> = LABELS.flatMap { (label, words) ->
        words.mapNotNull { w -> wordIndex(lower, w)?.let { it to label } }
    }.sortedBy { it.first }.distinctBy { it.first }
        // "عدد الوثائق" is one label, not two.
        .fold(mutableListOf<Pair<Int, Label>>()) { acc, p -> if (acc.lastOrNull()?.second != p.second) acc += p; acc }

    /** Index of [w] in [s] as a whole word (Latin), or anywhere (Arabic). */
    private fun wordIndex(s: String, w: String): Int? {
        var from = 0
        while (true) {
            val i = s.indexOf(w, from)
            if (i < 0) return null
            val before = s.getOrNull(i - 1)
            val after = s.getOrNull(i + w.length)
            val latin = w.first() in 'a'..'z'
            if (!latin || ((before == null || !before.isLetter()) && (after == null || !after.isLetter()))) return i
            from = i + 1
        }
    }

    private fun numbers(row: String): List<Num> = NUMBER.findAll(row).mapNotNull { m ->
        val before = row.substring(0, m.range.first).trimEnd()
        if (before.endsWith("+") || before.endsWith("-") || before.endsWith("−") || before.endsWith("(")) return@mapNotNull null
        val v = m.groupValues[1].replace(",", "").toBigDecimalOrNull() ?: return@mapNotNull null
        val after = row.substring(m.range.last + 1)
        val near = row.substring((m.range.first - 6).coerceAtLeast(0), m.range.first) + after.take(6)
        Num(v, m.range.first, m.range.last, CURRENCY.containsMatchIn(near), UNIT_AFTER.containsMatchIn(after))
    }.toList()

    private fun textOnly(row: String): String =
        row.replace(NUMBER, " ").replace(CURRENCY, " ").replace(Regex("[+\\-−%(),:·•|]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun latin(s: String) = s.map {
        when (it) {
            in '٠'..'٩' -> '0' + (it - '٠')
            '٫' -> '.'
            '٬' -> ','
            ' ' -> ' '
            else -> it
        }
    }.joinToString("")
}

/** Finds which holding a name read from a screenshot or alert is. */
object HoldingMatcher {
    data class Candidate(val id: String, val name: String, val symbol: String?)

    private val STOP = setOf("fund", "funds", "the", "of", "egypt", "egyptian", "bank", "صندوق", "بنك", "مصر", "شركة", "co", "sae", "s.a.e")

    /** The best match with a score of at least 0.34, or null. A matching ticker always wins. */
    fun best(readName: String, readSymbol: String?, candidates: List<Candidate>): String? {
        readSymbol?.let { s -> candidates.firstOrNull { it.symbol == s }?.let { return it.id } }
        val read = tokens(readName)
        if (read.isEmpty()) return null
        return candidates.map { c ->
            val t = tokens(c.name) + listOfNotNull(c.symbol?.lowercase())
            val score = if (t.isEmpty()) 0.0 else read.intersect(t).size.toDouble() / read.union(t).size
            c.id to score
        }.filter { it.second >= 0.34 }.maxByOrNull { it.second }?.first
    }

    private fun tokens(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 && it !in STOP }.toSet()
}
