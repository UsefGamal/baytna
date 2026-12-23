package com.baytna.domain

import com.baytna.domain.time.MonthStarts
import com.baytna.domain.finance.PeriodReviewCalculator
import com.baytna.domain.finance.ReviewSpan
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class PeriodReviewTest {
    private var n = 0
    private fun e(date: LocalDate, minor: Long, type: TransactionType = TransactionType.EXPENSE, account: String = "cash",
                  to: String? = null, category: String? = "food") = LedgerEntry(
        id = "t${n++}", type = type, amount = Money(minor), accountId = account, destinationAccountId = to,
        categoryId = if (type == TransactionType.TRANSFER) null else category, paidByUserId = "u",
        occurredAtEpochMs = date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli(),
    )

    @Test fun quartersFollowBudgetMonths() {
        val q4 = ReviewSpan.quarter(2026, 4)
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12)), q4.months)
        val p = q4.period(MonthStarts(25))
        assertEquals(LocalDate.of(2026, 9, 25), p.startDate)
        assertEquals(LocalDate.of(2026, 12, 24), p.endDateInclusive)
        assertEquals(ReviewSpan.quarter(2026, 3), q4.previous())
        assertEquals(ReviewSpan.quarter(2025, 4), ReviewSpan.quarter(2026, 1).previous())
    }

    @Test fun lastCompleteQuarterUsesStartDay() {
        assertEquals(ReviewSpan.quarter(2026, 3), ReviewSpan.lastCompleteQuarter(LocalDate.of(2026, 12, 20), MonthStarts(25)))
        assertEquals(ReviewSpan.quarter(2026, 4), ReviewSpan.lastCompleteQuarter(LocalDate.of(2026, 12, 26), MonthStarts(25)))
    }

    @Test fun parseIds() {
        assertEquals(ReviewSpan.quarter(2026, 4), ReviewSpan.parse("2026-Q4"))
        assertEquals(ReviewSpan.year(2026), ReviewSpan.parse("2026"))
        assertNull(ReviewSpan.parse("2026-Q5"))
        assertEquals("2026-Q4", ReviewSpan.quarter(2026, 4).id)
    }

    @Test fun figuresSavingsRateAndDrift() {
        val entries = listOf(
            // Q3 2026 (calendar months, start day 1): food 300 in one month only
            e(LocalDate.of(2026, 8, 10), 300_00),
            // Q4: income 10,000 a month in Oct and Nov, food 200 + 400, 2,000 moved to savings in Oct
            e(LocalDate.of(2026, 10, 1), 10_000_00, TransactionType.INCOME, category = null),
            e(LocalDate.of(2026, 11, 1), 10_000_00, TransactionType.INCOME, category = null),
            e(LocalDate.of(2026, 10, 5), 200_00),
            e(LocalDate.of(2026, 11, 5), 400_00),
            e(LocalDate.of(2026, 10, 6), 2_000_00, TransactionType.TRANSFER, to = "save"),
        )
        val r = PeriodReviewCalculator.build(entries, ReviewSpan.quarter(2026, 4), MonthStarts.CALENDAR, setOf("save"))
        assertEquals(Money(20_000_00), r.income)
        assertEquals(Money(600_00), r.expenses)
        assertEquals(Money(2_000_00), r.savedNet)
        assertEquals(100L, r.savingsRateTenths)
        assertEquals(false, r.months[2].hasData)
        assertEquals(200L, r.months[0].savingsRateTenths)
        val food = r.drift.single { it.categoryId == "food" }
        assertEquals(Money(300_00), food.before) // one month with data
        assertEquals(Money(300_00), food.now) // 600 over two months with data
        assertEquals(Money(300_00), r.previousExpenses)
    }
}
