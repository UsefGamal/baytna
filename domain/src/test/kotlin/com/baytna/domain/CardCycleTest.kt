package com.baytna.domain

import com.baytna.domain.finance.CardCycle
import com.baytna.domain.model.TransactionType.EXPENSE
import com.baytna.domain.model.TransactionType.REFUND
import com.baytna.domain.model.TransactionType.TRANSFER
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Frequency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CardCycleTest {
    private val utc = ZoneOffset.UTC
    private fun at(d: String) = LocalDate.parse(d).atTime(12, 0).toInstant(utc).toEpochMilli()

    // Statement on the 11th, payment due on the 25th (an ADIB card).
    private val entries = listOf(
        entry(EXPENSE, 3_000_00, account = "card", at = at("2026-11-20")),
        entry(EXPENSE, 5_000_00, account = "card", at = at("2026-12-05")),
        entry(EXPENSE, 2_000_00, account = "card", at = at("2026-12-13")),
    )

    @Test fun dueDatesRollToNextMonthAfterTheDueDay() {
        assertEquals(LocalDate.parse("2026-12-25"), CardCycle.dueOnOrAfter(LocalDate.parse("2026-12-15"), 25))
        assertEquals(LocalDate.parse("2026-12-25"), CardCycle.dueOnOrAfter(LocalDate.parse("2026-12-25"), 25))
        assertEquals(LocalDate.parse("2027-01-25"), CardCycle.dueOnOrAfter(LocalDate.parse("2026-12-26"), 25))
        assertEquals(LocalDate.parse("2026-12-11"), CardCycle.statementFor(LocalDate.parse("2026-12-25"), 11))
        // Statement after the due day in the month: the due date pays last month's statement.
        assertEquals(LocalDate.parse("2026-11-25"), CardCycle.statementFor(LocalDate.parse("2026-12-20"), 25))
    }

    @Test fun splitsStatementFromNewChargesAndCountsDown() {
        val s = CardCycle.status("card", Money.ZERO, entries, LocalDate.parse("2026-12-15"), utc, dueDay = 25, statementDay = 11,
            minFloor = Money(100_00))
        assertEquals(Money(10_000_00), s.owed)
        assertEquals(LocalDate.parse("2026-12-25"), s.nextDue)
        assertEquals(10, s.daysLeft)
        assertEquals(LocalDate.parse("2026-12-11"), s.statementDate)
        assertTrue(s.statementIssued)
        assertEquals(Money(8_000_00), s.statementDue)
        assertEquals(Money(2_000_00), s.newCharges)
        assertEquals(Money(400_00), s.minimum)
        assertFalse(s.isOverdue)
    }

    @Test fun paymentsAndRefundsReduceTheStatement() {
        val paid = entries + entry(TRANSFER, 6_000_00, account = "bank", destination = "card", at = at("2026-12-14")) +
            entry(REFUND, 500_00, account = "card", at = at("2026-12-14"))
        val s = CardCycle.status("card", Money.ZERO, paid, LocalDate.parse("2026-12-15"), utc, dueDay = 25, statementDay = 11)
        assertEquals(Money(1_500_00), s.statementDue)
        assertEquals(Money(2_000_00), s.newCharges)
        // 5% of 1,500 is 75; no floor set.
        assertEquals(Money(75_00), s.minimum)
    }

    @Test fun minimumUsesTheFloorButNeverExceedsTheStatement() {
        val small = listOf(entry(EXPENSE, 50_00, account = "card", at = at("2026-12-01")))
        val s = CardCycle.status("card", Money.ZERO, small, LocalDate.parse("2026-12-15"), utc, dueDay = 25, statementDay = 11,
            minFloor = Money(100_00))
        assertEquals(Money(50_00), s.minimum)
    }

    @Test fun nothingBilledBetweenDueDateAndNextStatement() {
        // Statement on the 25th, due on the 20th: on 22 Dec the next statement has not closed yet.
        val s = CardCycle.status("card", Money.ZERO, entries, LocalDate.parse("2026-12-22"), utc, dueDay = 20, statementDay = 25)
        assertEquals(LocalDate.parse("2027-01-20"), s.nextDue)
        assertFalse(s.statementIssued)
        assertEquals(Money.ZERO, s.statementDue)
        assertEquals(s.owed, s.newCharges)
        assertEquals(Money.ZERO, s.minimum)
    }

    @Test fun unpaidStatementAfterItsDueDateIsOverdue() {
        val s = CardCycle.status("card", Money.ZERO, entries, LocalDate.parse("2026-12-27"), utc, dueDay = 25, statementDay = 11)
        assertEquals(Money(8_000_00), s.overdue)
        val paid = entries + entry(TRANSFER, 8_000_00, account = "bank", destination = "card", at = at("2026-12-24"))
        val ok = CardCycle.status("card", Money.ZERO, paid, LocalDate.parse("2026-12-27"), utc, dueDay = 25, statementDay = 11)
        assertFalse(ok.isOverdue)
        // A card added after that statement is never called late for it.
        val fresh = CardCycle.status("card", Money.ZERO, entries, LocalDate.parse("2026-12-27"), utc, dueDay = 25, statementDay = 11,
            trackedSince = LocalDate.parse("2026-12-12"))
        assertFalse(fresh.isOverdue)
    }

    @Test fun withoutStatementDayEverythingOwedIsDue() {
        val s = CardCycle.status("card", Money(-1_000_00), entries, LocalDate.parse("2026-12-15"), utc, dueDay = 25)
        assertNull(s.statementDate)
        assertEquals(Money(11_000_00), s.statementDue)
        assertEquals(Money.ZERO, s.newCharges)
        assertEquals(Money.ZERO, s.overdue)
    }

    @Test fun installmentsLeftCountsRemainingPayments() {
        val start = LocalDate.parse("2026-07-10")
        val end = LocalDate.parse("2027-06-10") // 12 payments
        assertEquals(Money(7 * 1_250_00), CardCycle.installmentsLeft(start, Frequency.MONTHLY, 1, LocalDate.parse("2026-12-10"), end, Money(1_250_00)))
        assertEquals(Money.ZERO, CardCycle.installmentsLeft(start, Frequency.MONTHLY, 1, LocalDate.parse("2027-07-10"), end, Money(1_250_00)))
    }
}
