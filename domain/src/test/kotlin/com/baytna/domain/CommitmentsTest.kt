package com.baytna.domain

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.planning.CommitmentRule
import com.baytna.domain.planning.CommitmentStatus.DUE_TODAY
import com.baytna.domain.planning.CommitmentStatus.OVERDUE
import com.baytna.domain.planning.CommitmentStatus.PAID
import com.baytna.domain.planning.CommitmentStatus.SKIPPED
import com.baytna.domain.planning.CommitmentStatus.UPCOMING
import com.baytna.domain.planning.Commitments
import com.baytna.domain.planning.Frequency
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CommitmentsTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun rule(id: String, amount: Long, start: String, next: String, freq: Frequency = Frequency.MONTHLY, active: Boolean = true) =
        CommitmentRule(id, amount, freq, 1, d(start), d(next), active)

    // Budget month "December" with start day 25 runs 25 Nov to 24 Dec.
    private val december = Period.month(YearMonth.of(2026, 12), MonthStarts(25))

    @Test fun statusesFollowPostingsAndNextDue() {
        val rules = listOf(
            rule("rent", 800_000, "2026-01-26", "2026-12-26"), // paid on 26 Nov
            rule("net", 50_000, "2026-01-01", "2026-12-01"), // due today
            rule("gym", 30_000, "2026-01-10", "2026-12-10"), // upcoming
            rule("club", 20_000, "2026-01-27", "2026-12-27"), // skipped 27 Nov
        )
        val paid = mapOf(("rent" to d("2026-11-26")) to 820_000L)
        val s = Commitments.forPeriod(rules, december, d("2026-12-01")) { id, date -> paid[id to date] }
        assertEquals(listOf("rent" to PAID, "club" to SKIPPED, "net" to DUE_TODAY, "gym" to UPCOMING), s.occurrences.map { it.ruleId to it.status })
        assertEquals(820_000, s.paidMinor) // the posted amount, not the planned one
        assertEquals(80_000, s.remainingMinor)
        assertEquals(1, s.paidCount)
    }

    @Test fun openOccurrencesFromEarlierMonthsCarryInAsOverdue() {
        val rules = listOf(rule("water", 10_000, "2026-10-05", "2026-11-05"))
        val s = Commitments.forPeriod(rules, december, d("2026-12-02")) { _, _ -> null }
        assertEquals(listOf(d("2026-11-05") to OVERDUE, d("2026-12-05") to UPCOMING), s.occurrences.map { it.date to it.status })
        assertEquals(1, s.overdueCount)
        // A past month does not carry anything in.
        val past = Commitments.forPeriod(rules, Period.month(YearMonth.of(2027, 2), MonthStarts(25)), d("2026-12-02")) { _, _ -> null }
        assertEquals(1, past.occurrences.size)
    }

    @Test fun pausedRulesShowOnlySettledOccurrences() {
        val rules = listOf(rule("tv", 15_000, "2026-01-28", "2026-12-28", active = false))
        val s = Commitments.forPeriod(rules, december, d("2026-12-01")) { _, date -> if (date == d("2026-11-28")) 15_000 else null }
        assertEquals(listOf(PAID), s.occurrences.map { it.status })
        assertEquals(0, s.remainingMinor)
    }

    @Test fun weeklyBillsRepeatInsideTheMonthAndFutureStartsAreExcluded() {
        val rules = listOf(
            rule("maid", 40_000, "2026-11-25", "2026-11-25", Frequency.WEEKLY),
            rule("new", 99_000, "2027-01-01", "2027-01-01"),
        )
        val s = Commitments.forPeriod(rules, december, d("2026-11-25")) { _, _ -> null }
        assertEquals(5, s.occurrences.size) // 25 Nov, 2, 9, 16, 23 Dec
        assertTrue(s.occurrences.all { it.ruleId == "maid" })
        assertEquals(200_000, s.remainingMinor)
    }
}
