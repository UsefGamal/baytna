package com.baytna.domain

import com.baytna.domain.money.Money
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.Debts
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.GameyaPlan
import com.baytna.domain.planning.Gameyas
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtsAndGameyaTest {
    private val today = LocalDate.of(2026, 12, 2)

    @Test fun debtRemainingAndOverdue() {
        val s = Debts.status(Money(100_000), listOf(Money(30_000), Money(20_000)), today.minusDays(1), today)
        assertEquals(Money(50_000), s.remaining)
        assertTrue(s.overdue)
        assertTrue(Debts.needsReminder(s))
        val settled = Debts.status(Money(100_000), listOf(Money(120_000)), today.minusDays(1), today)
        assertEquals(Money(0), settled.remaining)
        assertTrue(settled.settled)
        assertFalse(settled.overdue)
        assertFalse(Debts.needsReminder(settled))
        val later = Debts.status(Money(100_000), emptyList(), today.plusDays(10), today)
        assertFalse(Debts.needsReminder(later))
        assertNull(Debts.status(Money(1), emptyList(), null, today).daysToDue)
    }

    @Test fun debtTotals() {
        val t = Debts.totals(listOf(DebtDirection.LENT to Money(5), DebtDirection.BORROWED to Money(3), DebtDirection.LENT to Money(2)))
        assertEquals(Money(7), t.owedToUs)
        assertEquals(Money(3), t.weOwe)
    }

    @Test fun gameyaRounds() {
        val plan = GameyaPlan(LocalDate.of(2026, 10, 1), Frequency.MONTHLY, members = 10, contribution = Money(100_000), myTurn = 4)
        assertTrue(Gameyas.isValid(plan))
        val s = Gameyas.status(plan, setOf(1, 2), payoutReceived = false, today = today)
        assertEquals(3, s.currentRound)
        assertEquals(listOf(3), s.unpaidDue)
        assertEquals(4, s.nextRound)
        assertEquals(LocalDate.of(2027, 1, 1), s.myTurnDate)
        assertEquals(Money(1_000_000), s.payout)
        assertEquals(Money(200_000), s.paidSoFar)
        assertEquals(Money(800_000), s.leftToPay)
        assertFalse(s.finished)
        assertEquals(setOf(1, 2, 5), Gameyas.decodeRounds(Gameyas.encodeRounds(setOf(5, 1, 2))))
        assertFalse(Gameyas.isValid(plan.copy(myTurn = 11)))
        val before = Gameyas.status(plan, emptySet(), false, LocalDate.of(2026, 9, 1))
        assertEquals(0, before.currentRound)
        assertEquals(1, before.nextRound)
    }
}
