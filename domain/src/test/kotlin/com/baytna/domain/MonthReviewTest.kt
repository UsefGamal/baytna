package com.baytna.domain

import com.baytna.domain.finance.CashFlowSummary
import com.baytna.domain.finance.MonthReviewCalculator
import com.baytna.domain.finance.Trend
import com.baytna.domain.finance.TrendMonth
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class MonthReviewTest {
    private var n = 0
    private fun e(date: LocalDate, minor: Long, type: TransactionType = TransactionType.EXPENSE) = LedgerEntry(
        id = "t${n++}", type = type, amount = Money(minor), accountId = "cash", paidByUserId = "u",
        occurredAtEpochMs = date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli(),
    )
    private val period = Period(LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 24))

    @Test fun daysStopAtTodayAndCountNoSpendDays() {
        val entries = listOf(e(LocalDate.of(2026, 11, 25), 100_00), e(LocalDate.of(2026, 11, 26), 50_00),
            e(LocalDate.of(2026, 11, 26), 50_00, TransactionType.REFUND))
        val d = MonthReviewCalculator.days(entries, period, LocalDate.of(2026, 11, 28))
        assertEquals(4, d.days.size)
        assertEquals(3, d.noSpendDays)
        assertEquals(Money(100_00), d.days[0].spent)
        assertEquals(DayOfWeek.WEDNESDAY, d.costliestWeekday)
    }

    @Test fun pastMonthCoversEveryDayAndLevelsRiseWithSpend() {
        val entries = (0 until 30).map { e(period.startDate.plusDays(it.toLong()), (it + 1) * 10_00L) }
        val d = MonthReviewCalculator.days(entries, period, LocalDate.of(2027, 1, 10))
        assertEquals(30, d.days.size)
        assertEquals(0, d.noSpendDays)
        assertEquals(1, d.days.first().level)
        assertEquals(4, d.days.last().level)
    }

    @Test fun averagesSkipMissingMonths() {
        fun m(ym: String, inc: Long, exp: Long, data: Boolean = true) =
            TrendMonth(YearMonth.parse(ym), CashFlowSummary(Money(inc), Money(exp), Money.ZERO), hasData = data)
        val trend = Trend(listOf(m("2026-08", 0, 0, data = false), m("2026-09", 300, 100), m("2026-10", 600, 200),
            m("2026-11", 900, 300), m("2026-12", 1, 1)))
        val avg = MonthReviewCalculator.averages(trend, YearMonth.of(2026, 12))!!
        assertEquals(3, avg.months)
        assertEquals(Money(600), avg.income)
        assertEquals(Money(200), avg.expenses)
        assertNull(MonthReviewCalculator.averages(trend, YearMonth.of(2026, 9)))
    }

    @Test fun changePercentNeedsABase() {
        assertEquals(-8, MonthReviewCalculator.changePercent(Money(92), Money(100)))
        assertNull(MonthReviewCalculator.changePercent(Money(5), Money.ZERO))
    }
}
