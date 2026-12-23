package com.baytna.domain

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class MonthStartDayTest {
    private val dec = YearMonth.of(2026, 12)

    @Test fun defaultIsCalendarMonth() {
        val p = Period.month(dec)
        assertEquals(LocalDate.of(2026, 12, 1), p.startDate)
        assertEquals(LocalDate.of(2026, 12, 31), p.endDateInclusive)
    }

    @Test fun startDay25MakesDecemberStartInNovember() {
        val p = Period.month(dec, starts = MonthStarts(25))
        assertEquals(LocalDate.of(2026, 11, 25), p.startDate)
        assertEquals(LocalDate.of(2026, 12, 24), p.endDateInclusive)
        val salary = LocalDate.of(2026, 11, 27).atTime(10, 0).atZone(p.zone).toInstant().toEpochMilli()
        assertTrue(p.contains(salary))
        assertFalse(Period.month(YearMonth.of(2026, 11), starts = MonthStarts(25)).contains(salary))
    }

    @Test fun consecutiveMonthsLeaveNoGap() {
        val nov = Period.month(YearMonth.of(2026, 11), starts = MonthStarts(25))
        val d = Period.month(dec, starts = MonthStarts(25))
        assertEquals(nov.endEpochMsExclusive, d.startEpochMs)
    }

    @Test fun startDayIsCappedAt28() {
        val p = Period.month(YearMonth.of(2027, 3), starts = MonthStarts(31))
        assertEquals(LocalDate.of(2027, 2, 28), p.startDate)
        assertEquals(LocalDate.of(2027, 3, 27), p.endDateInclusive)
    }

    @Test fun budgetMonthOfToday() {
        assertEquals(dec, budgetMonthOf(LocalDate.of(2026, 11, 27), MonthStarts(25)))
        assertEquals(YearMonth.of(2026, 11), budgetMonthOf(LocalDate.of(2026, 11, 24), MonthStarts(25)))
        assertEquals(YearMonth.of(2026, 11), budgetMonthOf(LocalDate.of(2026, 11, 27), MonthStarts(1)))
        assertEquals(YearMonth.of(2027, 1), budgetMonthOf(LocalDate.of(2026, 12, 26), MonthStarts(25)))
    }

    @Test fun yearFollowsStartDay() {
        val y = Period.year(2027, starts = MonthStarts(25))
        assertEquals(LocalDate.of(2026, 12, 25), y.startDate)
        assertEquals(LocalDate.of(2027, 12, 24), y.endDateInclusive)
    }

    private val jan = YearMonth.of(2027, 1)
    private val ownDates = MonthStarts(25).with(dec, LocalDate.of(2026, 11, 27)).with(jan, LocalDate.of(2026, 12, 23))

    @Test fun aMonthWithItsOwnStartEndsTheMonthBefore() {
        assertEquals(LocalDate.of(2026, 11, 26), Period.month(YearMonth.of(2026, 11), ownDates).endDateInclusive)
        assertEquals(Period(LocalDate.of(2026, 11, 27), LocalDate.of(2026, 12, 22)), Period.month(dec, ownDates))
        // February has no date of its own, so it keeps the usual day.
        assertEquals(Period(LocalDate.of(2026, 12, 23), LocalDate.of(2027, 1, 24)), Period.month(jan, ownDates))
        assertEquals(ownDates.with(dec, null).startOf(dec), LocalDate.of(2026, 11, 25))
    }

    @Test fun ownStartsRoundTripAndSkipUnreadableEntries() {
        assertEquals("2026-12=2026-11-27,2027-01=2026-12-23", ownDates.encodeDates())
        assertEquals(ownDates, MonthStarts.of(25, ownDates.encodeDates()))
        assertEquals(null, MonthStarts(25).encodeDates())
        assertEquals(MonthStarts(25), MonthStarts.of(25, "junk,2026-13=x,"))
    }

    /** Whatever is stored, every day belongs to exactly one month, and budgetMonthOf agrees with Period.month. */
    @Test fun everyDayFallsInExactlyOneMonth() {
        val random = kotlin.random.Random(7)
        repeat(300) {
            val dates = (0L..14L).filter { random.nextBoolean() }.associate { i ->
                val ym = YearMonth.of(2026, 6).plusMonths(i)
                ym to ym.atDay(1).plusDays(random.nextLong(-45, 25))
            }
            val starts = MonthStarts(random.nextInt(1, 29), dates)
            for (i in 0L..14L) {
                val ym = YearMonth.of(2026, 6).plusMonths(i)
                val p = Period.month(ym, starts)
                assertEquals(p.endDateInclusive.plusDays(1), Period.month(ym.plusMonths(1), starts).startDate)
                assertTrue(!p.endDateInclusive.isBefore(p.startDate), "$ym $starts")
                assertEquals(ym, budgetMonthOf(p.startDate, starts))
                assertEquals(ym, budgetMonthOf(p.endDateInclusive, starts))
                // Any date the picker offers is used as is and leaves the neighbours' starts alone.
                val allowed = starts.allowedStarts(ym)
                assertTrue(starts.startOf(ym) in allowed)
                for (pick in listOf(allowed.start, allowed.endInclusive)) {
                    val picked = starts.with(ym, pick)
                    assertEquals(pick, picked.startOf(ym))
                    assertEquals(starts.startOf(ym.minusMonths(1)), picked.startOf(ym.minusMonths(1)))
                    assertEquals(starts.startOf(ym.plusMonths(1)), picked.startOf(ym.plusMonths(1)))
                }
            }
        }
    }
}
