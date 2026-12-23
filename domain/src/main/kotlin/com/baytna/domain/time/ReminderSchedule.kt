package com.baytna.domain.time

import java.time.LocalDate
import java.time.ZonedDateTime

/** When the daily reminder check runs. */
object ReminderSchedule {
    /** 9 AM Cairo: bills and budgets are known, and there is still a day to act on them. */
    const val HOUR = 9

    /**
     * The next run: today's when it is still ahead, right away when today's was missed (phone off at 9 AM),
     * otherwise tomorrow's. Working from the clock each time keeps the hour from drifting later day after day.
     */
    fun nextRun(now: ZonedDateTime, lastRun: LocalDate?, hour: Int = HOUR): ZonedDateTime {
        val today = now.toLocalDate().atTime(hour, 0).atZone(now.zone)
        return when {
            now.isBefore(today) -> today
            lastRun != now.toLocalDate() -> now
            else -> now.toLocalDate().plusDays(1).atTime(hour, 0).atZone(now.zone)
        }
    }
}
