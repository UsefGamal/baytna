package com.baytna.domain

import com.baytna.domain.money.Money
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.GoalMovement
import com.baytna.domain.planning.SavingsPlan
import com.baytna.domain.planning.YearlyCostDates
import com.baytna.domain.planning.YearlyCostInput
import com.baytna.domain.planning.YearlyCostKind
import com.baytna.domain.planning.YearlyCostPlanner
import com.baytna.domain.time.MonthStarts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class YearlyCostsTest {
    private val today = LocalDate.of(2026, 12, 23)
    private fun d(s: String) = LocalDate.parse(s)
    private fun add(amount: Long, date: String) = GoalMovement(ContributionType.CONTRIBUTION, Money(amount), d(date))
    private fun take(amount: Long, date: String) = GoalMovement(ContributionType.WITHDRAWAL, Money(amount), d(date))
    private fun cost(amount: Long, due: String, vararg m: GoalMovement, kind: YearlyCostKind = YearlyCostKind.OTHER, id: String = "a") =
        YearlyCostInput(id, kind, Money(amount), d(due), m.toList())

    @Test fun `ramadan and eid move with the hijri year`() {
        fun next(k: YearlyCostKind, after: String) = YearlyCostDates.nextHijri(k.hijri!!, d(after)).toString()
        assertEquals("2026-02-18", next(YearlyCostKind.RAMADAN, "2026-01-01"))
        assertEquals("2027-02-08", next(YearlyCostKind.RAMADAN, "2026-12-23"))
        assertEquals("2027-03-09", next(YearlyCostKind.EID_FITR, "2026-12-23"))
        assertEquals("2027-05-16", next(YearlyCostKind.EID_ADHA, "2026-12-23"))
        // 2030 has two Ramadans.
        assertEquals("2030-01-05", next(YearlyCostKind.RAMADAN, "2029-12-31"))
        assertEquals("2030-12-26", next(YearlyCostKind.RAMADAN, "2030-01-05"))
    }

    @Test fun `after payment the next date is always ahead`() {
        // Paid early, on time, and more than a year late.
        assertEquals(d("2028-03-10"), YearlyCostDates.nextAfterPayment(YearlyCostKind.CAR_INSURANCE, d("2027-03-10"), d("2027-02-20")))
        assertEquals(d("2028-03-10"), YearlyCostDates.nextAfterPayment(YearlyCostKind.CAR_INSURANCE, d("2027-03-10"), d("2027-03-10")))
        assertEquals(d("2029-03-10"), YearlyCostDates.nextAfterPayment(YearlyCostKind.CAR_INSURANCE, d("2027-03-10"), d("2028-04-01")))
        assertEquals(d("2028-01-28"), YearlyCostDates.nextAfterPayment(YearlyCostKind.RAMADAN, d("2027-02-08"), d("2027-01-30")))
    }

    @Test fun `cost is spread over the months before it`() {
        val c = YearlyCostPlanner.build(listOf(cost(3_000_00, "2027-03-01")), today).costs.single()
        // Dec, Jan and Feb: a month that starts on the due date is too late.
        assertEquals(3, c.monthsLeft)
        assertEquals(Money(1_000_00), c.monthShare)
        assertEquals(4, YearlyCostPlanner.build(listOf(cost(1, "2027-03-02")), today).costs.single().monthsLeft)
    }

    @Test fun `budget months that start on salary day are counted by their own start`() {
        val starts = MonthStarts(25)
        // 23 Dec is still December's budget month; January starts 25 Dec, February 25 Jan, March 25 Feb.
        assertEquals(4, YearlyCostPlanner.build(listOf(cost(1, "2027-03-01")), today, starts).costs.single().monthsLeft)
        assertEquals(3, YearlyCostPlanner.build(listOf(cost(1, "2027-02-25")), today, starts).costs.single().monthsLeft)
    }

    @Test fun `share stays the same while money is added during the month`() {
        val c = YearlyCostPlanner.build(listOf(cost(3_000_00, "2027-03-01", add(400_00, "2026-12-05"))), today).costs.single()
        assertEquals(Money(1_000_00), c.monthShare)
        assertEquals(Money(600_00), c.leftThisMonth)
        val done = YearlyCostPlanner.build(listOf(cost(3_000_00, "2027-03-01", add(1_500_00, "2026-12-05"))), today).costs.single()
        assertEquals(Money.ZERO, done.leftThisMonth)
    }

    @Test fun `a missed month raises the later shares`() {
        val c = YearlyCostPlanner.build(listOf(cost(3_000_00, "2027-03-01", add(500_00, "2026-12-05"))), d("2027-01-10")).costs.single()
        assertEquals(Money(1_250_00), c.monthShare)
    }

    @Test fun `paying starts the next year from zero`() {
        val c = YearlyCostPlanner.build(
            listOf(cost(1_200_00, "2027-12-10", add(900_00, "2026-11-05"), add(300_00, "2026-12-02"), take(1_200_00, "2026-12-10"))), today,
        ).costs.single()
        assertEquals(Money.ZERO, c.saved)
        assertEquals(Money.ZERO, c.addedThisMonth)
        assertEquals(13, c.monthsLeft)
        assertEquals(Money(92_31), c.monthShare)
    }

    @Test fun `a cost whose day has come asks for all that is missing`() {
        val c = YearlyCostPlanner.build(listOf(cost(1_000_00, "2026-12-01", add(400_00, "2026-11-05"))), today).costs.single()
        assertTrue(c.isDue)
        assertEquals(1, c.monthsLeft)
        assertEquals(Money(600_00), c.leftThisMonth)
        assertFalse(c.ready)
    }

    @Test fun `year ahead sets aside each cost before it is due and then starts again`() {
        val plan = YearlyCostPlanner.build(
            listOf(cost(3_000_00, "2027-03-01", add(1_000_00, "2026-12-05"), id = "car"),
                cost(1_200_00, "2027-12-01", id = "school")), today,
        )
        assertEquals(12, plan.months.size)
        assertEquals(YearMonth.of(2026, 12), plan.months.first().month)
        assertEquals(listOf(1_100_00L, 1_100_00L, 1_100_00L), plan.months.take(3).map { it.setAside.minor })
        // March: the car is paid, and next year's car (12 months) starts.
        assertEquals(listOf("car"), plan.months[3].dueIds)
        assertEquals(Money(3_000_00), plan.months[3].dueTotal)
        assertEquals(350_00L, plan.months[3].setAside.minor)
        assertEquals(1, plan.months.sumOf { it.dueIds.size })
        assertEquals(Money(4_200_00), plan.yearTotal)
    }

    @Test fun `a hijri cost can fall twice in the year ahead`() {
        val plan = YearlyCostPlanner.build(listOf(cost(1_100_00, "2027-02-08", kind = YearlyCostKind.RAMADAN)), d("2027-02-01"))
        assertEquals(listOf(YearMonth.of(2027, 2), YearMonth.of(2028, 1)), plan.months.filter { it.dueIds.isNotEmpty() }.map { it.month })
        // March to January: 11 months for the next Ramadan.
        assertEquals(100_00L, plan.months[1].setAside.minor)
    }

    @Test fun `an unpaid late cost shows in the current month`() {
        val plan = YearlyCostPlanner.build(listOf(cost(1_000_00, "2026-10-01")), today)
        assertEquals(listOf("a"), plan.months.first().dueIds)
        assertEquals(1_000_00L, plan.months.first().setAside.minor)
    }

    @Test fun `kinds are stored in the goal icon`() {
        YearlyCostKind.entries.forEach { assertEquals(it, YearlyCostKind.fromKey(it.key)) }
        assertNull(YearlyCostKind.fromKey("savings"))
        assertEquals(YearlyCostKind.OTHER, YearlyCostKind.fromKey("yearly_wedding"))
    }

    @Test fun `the month's share is held until transfers beyond the savings plan cover it`() {
        val plan = YearlyCostPlanner.build(listOf(cost(1_000_00, "2026-10-01")), today)
        val savings = SavingsPlan(Money(500_00), 0)
        assertEquals(Money(1_000_00), plan.toHold(savings, Money.ZERO))
        assertEquals(Money(1_000_00), plan.toHold(savings, Money(500_00)))
        assertEquals(Money(700_00), plan.toHold(savings, Money(800_00)))
        assertEquals(Money.ZERO, plan.toHold(savings, Money(9_000_00)))
        // Money taken back out of savings does not raise the share.
        assertEquals(Money(1_000_00), plan.toHold(savings, Money(-300_00)))
        assertEquals(Money.ZERO, plan.toHold(savings, Money.ZERO, billedIds = setOf("a")))
    }
}
