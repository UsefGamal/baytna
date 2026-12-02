package com.baytna.domain.model

import com.baytna.domain.money.Money

/** One category's share of a split transaction. */
data class SplitLine(val categoryId: String, val amount: Money)

/**
 * A split transaction keeps its total on the transaction and the per-category shares in one text field,
 * `categoryId=minor;categoryId=minor`, so the synced record stays a single row. Empty text = not split.
 */
object Splits {
    fun encode(lines: List<SplitLine>): String =
        if (lines.isEmpty()) "" else lines.joinToString(";") { "${it.categoryId}=${it.amount.minor}" }

    fun decode(text: String?): List<SplitLine> = text.orEmpty().split(';').mapNotNull { part ->
        val i = part.lastIndexOf('=')
        if (i <= 0) null else part.substring(i + 1).toLongOrNull()?.let { SplitLine(part.substring(0, i), Money(it)) }
    }

    /** At least two lines, each positive, each in a different category, adding up to [total]. */
    fun isValid(total: Money, lines: List<SplitLine>): Boolean =
        lines.size >= 2 && lines.all { it.amount.isPositive } &&
            lines.map { it.categoryId }.distinct().size == lines.size &&
            lines.sumOf { it.amount.minor } == total.minor
}

/** Free labels on a transaction ("Ramadan", "Trip"), kept as one newline-separated text field. */
object Tags {
    const val MAX = 10
    const val MAX_LENGTH = 30

    /** Trims, drops a leading #, removes blanks and case-insensitive duplicates, keeps the first [MAX]. */
    fun normalize(tags: Iterable<String>): List<String> = tags
        .map { it.trim().removePrefix("#").trim().take(MAX_LENGTH) }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .take(MAX)

    fun encode(tags: Iterable<String>): String = normalize(tags).joinToString("\n")

    fun decode(text: String?): List<String> = text.orEmpty().split('\n').filter { it.isNotBlank() }

    /** Splits what someone typed ("ramadan, eid #trip") into tags. */
    fun parse(input: String): List<String> = normalize(input.split(',', '#', '\n'))
}
