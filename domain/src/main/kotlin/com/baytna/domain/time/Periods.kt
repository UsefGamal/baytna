package com.baytna.domain.time

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

val CAIRO: ZoneId = ZoneId.of("Africa/Cairo")

/** Half-open UTC instant range [startMs, endMs) for a local calendar period. */
data class Period(val startDate: LocalDate, val endDateInclusive: LocalDate, val zone: ZoneId = CAIRO) {
    val startEpochMs: Long get() = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val endEpochMsExclusive: Long get() = endDateInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun contains(epochMs: Long) = epochMs >= startEpochMs && epochMs < endEpochMsExclusive

    companion object {
        /** The budget month named [ym]: from its own start to the day before the next month starts. See [MonthStarts]. */
        fun month(ym: YearMonth, starts: MonthStarts = MonthStarts.CALENDAR, zone: ZoneId = CAIRO) =
            Period(starts.startOf(ym), starts.startOf(ym.plusMonths(1)).minusDays(1), zone)

        /** The budget year: from the start of its January to the end of its December. */
        fun year(year: Int, starts: MonthStarts = MonthStarts.CALENDAR, zone: ZoneId = CAIRO) = Period(
            month(YearMonth.of(year, 1), starts, zone).startDate,
            month(YearMonth.of(year, 12), starts, zone).endDateInclusive,
            zone,
        )
    }
}

/** Month start days allowed in settings; capped at 28 so every month has the day. */
const val MAX_MONTH_START_DAY = 28

fun clampStartDay(day: Int) = day.coerceIn(1, MAX_MONTH_START_DAY)

/** The budget month that [date] falls in. */
fun budgetMonthOf(date: LocalDate, starts: MonthStarts = MonthStarts.CALENDAR): YearMonth {
    val ym = YearMonth.from(date)
    return when {
        !date.isBefore(starts.startOf(ym.plusMonths(1))) -> ym.plusMonths(1)
        !date.isBefore(starts.startOf(ym)) -> ym
        else -> ym.minusMonths(1)
    }
}
