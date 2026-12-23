package com.baytna.domain.time

import java.time.LocalDate
import java.time.YearMonth

/**
 * When each budget month starts: the household's usual day, plus a date of its own for any month in [dates].
 *
 * With a usual day after the 1st, a month starts on that day of the previous calendar month: day 25 makes "December"
 * start on 25 Nov, so a salary paid late in November counts toward the December it pays for. A month always ends the
 * day before the next one starts, so months never overlap or leave a gap, whatever [dates] holds.
 */
data class MonthStarts(val usualDay: Int = 1, val dates: Map<YearMonth, LocalDate> = emptyMap()) {

    fun startOf(ym: YearMonth): LocalDate =
        // A date on or after the next month's start (possible when the usual day changes later) stops just before it.
        minOf(chosenStart(ym), chosenStart(ym.plusMonths(1)).minusDays(1))

    /**
     * The start dates [ym] can have between the starts of the months around it, which stay where they are. The one
     * exception is a month before it that was stopped short (see [startOf]): it returns to its own date if there is room.
     */
    fun allowedStarts(ym: YearMonth): ClosedRange<LocalDate> =
        maxOf(earliest(ym), startOf(ym.minusMonths(1)).plusDays(1))..minOf(latest(ym), chosenStart(ym.plusMonths(1)).minusDays(1))

    /** Gives [ym] its own start [date], or returns it to the usual day when [date] is null. */
    fun with(ym: YearMonth, date: LocalDate?): MonthStarts =
        copy(dates = if (date == null) dates - ym else dates + (ym to date))

    /** [dates] as stored and synced: "2026-12=2026-11-25,2027-01=2026-12-28". Null when no month has its own date. */
    fun encodeDates(): String? =
        dates.toSortedMap().entries.joinToString(",") { "${it.key}=${it.value}" }.ifEmpty { null }

    private fun chosenStart(ym: YearMonth): LocalDate {
        dates[ym]?.takeIf { it in earliest(ym)..latest(ym) }?.let { return it }
        val day = clampStartDay(usualDay)
        return if (day == 1) ym.atDay(1) else ym.minusMonths(1).atDay(day)
    }

    // These limits keep starts in month order: the latest start of a month is before the earliest of the month after next.
    private fun earliest(ym: YearMonth) = ym.minusMonths(1).atDay(2)
    private fun latest(ym: YearMonth) = ym.atDay(LATEST_START_DAY)

    companion object {
        /** A salary that comes late can start its month up to this day of the month itself. */
        const val LATEST_START_DAY = 10

        val CALENDAR = MonthStarts()

        /** Reads [encodeDates]; entries that cannot be read are skipped, so those months use the usual day. */
        fun of(usualDay: Int, encodedDates: String?) = MonthStarts(
            clampStartDay(usualDay),
            encodedDates.orEmpty().split(",").mapNotNull { entry ->
                runCatching {
                    val (month, date) = entry.split("=")
                    YearMonth.parse(month) to LocalDate.parse(date)
                }.getOrNull()
            }.toMap(),
        )
    }
}
