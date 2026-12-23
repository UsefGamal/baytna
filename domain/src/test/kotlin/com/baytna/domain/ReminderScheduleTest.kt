package com.baytna.domain

import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.ReminderSchedule
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime

class ReminderScheduleTest {
    private val day = LocalDate.of(2026, 12, 23)
    private fun at(date: LocalDate, hour: Int, minute: Int = 0): ZonedDateTime = LocalDateTime.of(date.year, date.monthValue, date.dayOfMonth, hour, minute).atZone(CAIRO)

    @Test fun waitsForNineInTheMorning() =
        assertEquals(at(day, 9), ReminderSchedule.nextRun(at(day, 7, 30), day.minusDays(1)))

    @Test fun aMissedMorningRunsRightAway() {
        assertEquals(at(day, 13), ReminderSchedule.nextRun(at(day, 13), day.minusDays(1)))
        assertEquals(at(day, 13), ReminderSchedule.nextRun(at(day, 13), null))
    }

    @Test fun aLateRunDoesNotMoveTheNextDay() =
        assertEquals(at(day.plusDays(1), 9), ReminderSchedule.nextRun(at(day, 9, 50), day))

    @Test fun staysAtNineWhenTheClocksChange() {
        // Egypt moves its clocks forward on the last Friday of April.
        val before = LocalDate.of(2027, 4, 29)
        val next = ReminderSchedule.nextRun(at(before, 9, 5), before)
        assertEquals(9, next.hour)
        assertEquals(before.plusDays(1), next.toLocalDate())
    }
}
