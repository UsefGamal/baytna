package com.baytna.domain

import com.baytna.domain.finance.Allocation
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.SafeToSpendCalculator
import com.baytna.domain.finance.WeekCalculator
import com.baytna.domain.finance.Weeks
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class WeekTest {
    private var n = 0
    private fun e(date: LocalDate, minor: Long, type: TransactionType = TransactionType.EXPENSE) = LedgerEntry(
        id = "t${n++}", type = type, amount = Money(minor), accountId = "cash", paidByUserId = "u",
        occurredAtEpochMs = date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli(),
    )

    // Saturday 19 Dec 2026 starts a week; Friday 25 Dec ends it.
    private val sat = LocalDate.of(2026, 12, 19)

    @Test fun weeksRunSaturdayToFriday() {
        val w = Weeks.of(LocalDate.of(2026, 12, 23))
        assertEquals(sat, w.startDate)
        assertEquals(LocalDate.of(2026, 12, 25), w.endDateInclusive)
    }

    @Test fun lastCompleteWeekOnSaturdayIsTheWeekEndingYesterday() {
        val w = Weeks.lastComplete(LocalDate.of(2026, 12, 26))
        assertEquals(sat, w.startDate)
        assertEquals(Weeks.lastComplete(LocalDate.of(2026, 12, 31)), w)
    }

    @Test fun checkInDaysAreSaturdayToMonday() {
        assertTrue(Weeks.isCheckInDay(sat))
        assertTrue(Weeks.isCheckInDay(sat.plusDays(2)))
        assertFalse(Weeks.isCheckInDay(sat.plusDays(3)))
    }

    @Test fun dailyNetOfRefundsAndIgnoresTransfersAndIncome() {
        val entries = listOf(
            e(sat, 100_00), e(sat, 20_00, TransactionType.REFUND),
            e(sat.plusDays(3), 300_00), e(sat.plusDays(3), 5_000_00, TransactionType.INCOME),
            e(sat.plusDays(4), 900_00, TransactionType.TRANSFER),
        )
        val s = WeekCalculator.summarize(entries, Weeks.of(sat))
        assertEquals(Money(380_00), s.spent)
        assertEquals(Money(80_00), s.daily[0])
        assertEquals(Money(300_00), s.daily[3])
        assertEquals(3, s.loggedDays)
        assertEquals(3, s.peakDay)
    }

    @Test fun usualWeekIsMedianOfWeeksWithDataOnly() {
        val entries = listOf(
            e(sat.minusWeeks(1), 1_000_00),
            e(sat.minusWeeks(2), 3_000_00),
            // week 3 back has no entries: missing, not zero
            e(sat.minusWeeks(4), 2_000_00),
            e(sat, 1_500_00),
        )
        val s = WeekCalculator.summarize(entries, Weeks.of(sat))
        assertEquals(Money(2_000_00), s.usualWeek)
        assertEquals(Money(500_00), s.underUsual)
    }

    @Test fun noUsualWeekWithTooLittleHistory() {
        val s = WeekCalculator.summarize(listOf(e(sat.minusWeeks(1), 1_000_00), e(sat, 10_00)), Weeks.of(sat))
        assertNull(s.usualWeek)
        assertNull(s.underUsual)
    }

    @Test fun emptyWeekSaysSo() {
        val s = WeekCalculator.summarize(emptyList(), Weeks.of(sat))
        assertFalse(s.hasEntries)
        assertNull(s.peakDay)
    }

    @Test fun safeToSpendSpreadsRemainingOverDaysLeftIncludingToday() {
        val report = BudgetMath.report(Money.ZERO,
            listOf(Allocation("a", AllocationType.CATEGORY_LIMIT, "food", Money(10_000_00))), listOf(entry(com.baytna.domain.model.TransactionType.EXPENSE, Money(6_000_00).minor, category = "food")))
        val period = Period(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 24))
        val safe = SafeToSpendCalculator.of(report, period, LocalDate.of(2026, 12, 20))!!
        assertEquals(5, safe.daysLeft)
        assertEquals(Money(800_00), safe.perDay)
        assertNull(SafeToSpendCalculator.of(report, period, LocalDate.of(2026, 12, 25)))
    }

    @Test fun safeToSpendNeverNegative() {
        val report = BudgetMath.report(Money.ZERO,
            listOf(Allocation("a", AllocationType.CATEGORY_LIMIT, "food", Money(1_000_00))), listOf(entry(com.baytna.domain.model.TransactionType.EXPENSE, Money(2_000_00).minor, category = "food")))
        val period = Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
        assertEquals(Money.ZERO, SafeToSpendCalculator.of(report, period, LocalDate.of(2026, 12, 20))!!.perDay)
    }
}
