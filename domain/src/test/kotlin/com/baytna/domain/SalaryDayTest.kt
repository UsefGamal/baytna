package com.baytna.domain

import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.INCOME
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SalaryArrival
import com.baytna.domain.planning.SalaryDay
import com.baytna.domain.planning.SalaryStep
import com.baytna.domain.planning.SavingsPlan
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.MonthStarts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SalaryDayTest {
    private val january = YearMonth.of(2027, 1)
    private val dec28 = LocalDate.of(2026, 12, 28)
    private val starts25 = MonthStarts(25)
    private val plan = SavingsPlan.of(10_000_00, 60)
    private val arrival = SalaryArrival(january, dec28, Money(40_000_00), "bank")

    private fun at(date: LocalDate) = date.atTime(12, 0).atZone(CAIRO).toInstant().toEpochMilli()
    private fun salary(date: LocalDate, minor: Long = 40_000_00, account: String = "bank") =
        entry(INCOME, minor, account = account, category = "salary", at = at(date))
    private fun latest(vararg entries: com.baytna.domain.model.LedgerEntry, starts: MonthStarts = starts25, today: LocalDate = dec28) =
        SalaryDay.latest(entries.toList(), setOf("salary"), starts, today)

    @Test fun salaryPaysForTheMonthWithTheNearestStart() {
        assertEquals(january, SalaryDay.monthPaidFor(dec28, starts25))
        assertEquals(january, SalaryDay.monthPaidFor(LocalDate.of(2026, 12, 20), starts25))
        assertEquals(january, SalaryDay.monthPaidFor(dec28, MonthStarts.CALENDAR))
        assertEquals(january, SalaryDay.monthPaidFor(LocalDate.of(2027, 1, 3), MonthStarts.CALENDAR))
        // A date already chosen for a month wins over the nearest usual start.
        val late = LocalDate.of(2027, 1, 10)
        assertEquals(january, SalaryDay.monthPaidFor(late, starts25.with(january, late)))
    }

    @Test fun onlySalaryIncomeUpToTodayCounts() {
        assertNull(latest(entry(INCOME, 500_00, category = "gift", at = at(dec28)), entry(EXPENSE, 500_00, category = "salary", at = at(dec28))))
        assertNull(latest(salary(dec28.plusDays(1))))
        assertNull(latest(salary(dec28.minusDays(60))))
        assertEquals(arrival, latest(salary(dec28), salary(LocalDate.of(2026, 11, 26))))
    }

    @Test fun twoSalariesForOneMonthShareAChecklist() {
        val a = latest(salary(LocalDate.of(2027, 1, 2), 50_000_00, "wallet"), salary(dec28), today = LocalDate.of(2027, 1, 2))
        assertEquals(SalaryArrival(january, dec28, Money(90_000_00), "wallet"), a)
    }

    @Test fun startIsOfferedOnlyWhenItWouldChange() {
        assertEquals(dec28, SalaryDay.newStart(arrival, starts25))
        assertNull(SalaryDay.newStart(arrival, MonthStarts(28)))
        assertNull(SalaryDay.newStart(arrival, starts25.with(january, dec28)))
        assertNull(SalaryDay.newStart(arrival, starts25.with(january, dec28.minusDays(1))))
        // A salary before the month's own date would count in the month before, so its date is offered again.
        assertEquals(dec28, SalaryDay.newStart(arrival, starts25.with(january, dec28.plusDays(2))))
        // Too late in the month to start it.
        assertNull(SalaryDay.newStart(arrival.copy(date = LocalDate.of(2027, 1, 14)), MonthStarts.CALENDAR))
    }

    @Test fun savingsCountFromTheSalaryOrTheMonthStartWhicheverIsFirst() {
        assertEquals(dec28, SalaryDay.period(arrival, MonthStarts.CALENDAR).startDate)
        assertEquals(LocalDate.of(2026, 12, 25), SalaryDay.period(arrival, starts25).startDate)
        assertEquals(LocalDate.of(2027, 1, 24), SalaryDay.period(arrival, starts25).endDateInclusive)
    }

    @Test fun stepsFollowTheRecords() {
        val fresh = SalaryDay.checklist(arrival, starts25, plan, Money.ZERO, null, emptySet())
        assertEquals(SalaryStep.entries, fresh.steps.map { it.step })
        assertEquals(0, fresh.doneCount)
        val started = starts25.with(january, dec28)
        val moved = SalaryDay.checklist(arrival, started, plan, Money(10_000_00), Money(5_999_99), emptySet())
        assertEquals(SalaryStep.INVEST, moved.next)
        assertTrue(SalaryDay.checklist(arrival, started, plan, Money(10_000_00), Money(6_000_00), emptySet()).allDone)
    }

    @Test fun stepsCanBeMarkedByHand() {
        val c = SalaryDay.checklist(arrival, starts25, plan, Money(10_000_00), null, SalaryStep.entries.toSet())
        assertTrue(c.allDone)
        assertEquals(listOf(true, false, true), c.steps.map { it.marked })
        assertFalse(c.isCurrent(dec28))
    }

    @Test fun investingIsLeftOutWhenThePlanHasNone() {
        val steps = { p: SavingsPlan -> SalaryDay.checklist(arrival, starts25, p, Money.ZERO, null, emptySet()).steps }
        assertEquals(2, steps(SavingsPlan.of(10_000_00, 0)).size)
        val noPlan = steps(SavingsPlan.of(0, 60))
        assertEquals(2, noPlan.size)
        assertFalse(noPlan.any { it.done })
    }

    @Test fun homeShowsItForTwoWeeks() {
        val c = SalaryDay.checklist(arrival, starts25, plan, Money.ZERO, null, emptySet())
        assertTrue(c.isCurrent(dec28))
        assertTrue(c.isCurrent(dec28.plusDays(14)))
        assertFalse(c.isCurrent(dec28.plusDays(15)))
    }
}
