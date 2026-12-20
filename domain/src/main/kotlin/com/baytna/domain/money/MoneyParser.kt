package com.baytna.domain.money

/**
 * Parses user-typed amounts into minor units without floating point.
 * Accepts Latin and Arabic-Indic digits, "." or "٫" or "," as decimal separator,
 * and ignores grouping spaces / "٬". A "," is read as a thousands separator when the amount also has a
 * "." or "٫", when there is more than one ",", or when it is followed by exactly three digits
 * ("1,250" and "1,250.50" are 1250 and 1250.50). Returns null when the input is not a valid
 * non-negative amount for the currency.
 */
object MoneyParser {
    private const val MAX_MAJOR_DIGITS = 13
    private val GROUPED = Regex("""^[\s ]*[0-9٠-٩۰-۹]{1,3}(,[0-9٠-٩۰-۹]{3})+$""")

    fun parse(input: String, currency: CurrencyCode = CurrencyCode.EGP): Money? = parseScaled(input, currency.minorDigits)?.let(::Money)

    /**
     * Parses a non-negative decimal with up to [digits] decimals into an integer scaled by 10^[digits], with the same
     * rules as [parse]: "2,912.5" with 6 digits is 2_912_500_000. For fund units and prices per unit.
     */
    fun parseScaled(input: String, digits: Int): Long? {
        val trimmed = input.trim()
        val commaIsGrouping = commaIsGrouping(trimmed, digits)
        if (commaIsGrouping && !GROUPED.matches(trimmed.substringBefore('.').substringBefore('٫'))) return null
        val normalized = buildString {
            for (ch in trimmed) {
                when (ch) {
                    in '0'..'9' -> append(ch)
                    in '٠'..'٩' -> append('0' + (ch - '٠'))
                    in '۰'..'۹' -> append('0' + (ch - '۰'))
                    '.', '٫' -> append('.')
                    ',' -> if (!commaIsGrouping) append('.')
                    ' ', '٬', ' ' -> Unit
                    else -> return null
                }
            }
        }
        if (normalized.isEmpty() || normalized.count { it == '.' } > 1) return null
        val parts = normalized.split('.')
        val major = parts[0].ifEmpty { "0" }
        val fraction = parts.getOrElse(1) { "" }
        if (major.length > MAX_MAJOR_DIGITS) return null
        if (fraction.length > digits) return null
        if (parts.size == 2 && parts[0].isEmpty() && fraction.isEmpty()) return null
        if (major.length + digits > 18) return null
        val fractionPadded = fraction.padEnd(digits, '0')
        val majorValue = major.toLong()
        val minorValue = if (digits == 0) 0L else fractionPadded.toLong()
        return majorValue * pow10(digits) + minorValue
    }

    private fun commaIsGrouping(text: String, digits: Int): Boolean {
        val commas = text.count { it == ',' }
        if (commas == 0) return false
        if (text.any { it == '.' || it == '٫' } || commas > 1) return true
        val digitsAfter = text.substringAfter(',').count { it.isDigit() }
        return digitsAfter == 3 && digitsAfter > digits
    }

    /** Plain editable representation, e.g. 1250 -> "12.50", 1200 -> "12". */
    fun toEditable(money: Money, currency: CurrencyCode = CurrencyCode.EGP): String = toEditableScaled(money.minor, currency.minorDigits, trim = false)

    /**
     * Plain editable form of a value scaled by 10^[digits]; with [trim], trailing zeros go: 2_912_500_000 (6) -> "2912.5".
     */
    fun toEditableScaled(value: Long, digits: Int, trim: Boolean = true): String {
        val per = pow10(digits)
        val abs = kotlin.math.abs(value)
        val sign = if (value < 0) "-" else ""
        val major = abs / per
        val minor = abs % per
        if (minor == 0L) return "$sign$major"
        val fraction = minor.toString().padStart(digits, '0')
        return "$sign$major." + if (trim) fraction.trimEnd('0') else fraction
    }
}
