package com.baytna.domain.invest

import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import java.time.LocalDate

/** The portfolio on one day, as this phone saw it: market value and what was put in (cost), both in EGP. */
data class PortfolioPoint(val day: LocalDate, val value: Money, val cost: Money)

/**
 * How the portfolio got from [start] to [end] over a period: money put in, money taken out, and the market change
 * that is left over. [start] + [putIn] − [takenOut] + [marketChange] = [end], exactly.
 */
data class PortfolioWaterfall(
    val from: LocalDate,
    val to: LocalDate,
    val start: Money,
    val putIn: Money,
    val takenOut: Money,
    val marketChange: Money,
    val end: Money,
    /** True when history starts inside the period, so [from] is later than the period's first day. */
    val partial: Boolean,
)

object PortfolioHistory {
    /**
     * Null with fewer than two days of history in reach. The start is the last day recorded before the period
     * (else the first one inside it); the end is the last day recorded inside it. Put in and taken out add up each
     * day's change in cost, so buying and selling in the same period both show.
     */
    fun waterfall(points: List<PortfolioPoint>, period: Period): PortfolioWaterfall? {
        val sorted = points.filter { !it.day.isAfter(period.endDateInclusive) }.sortedBy { it.day }
        val before = sorted.lastOrNull { it.day.isBefore(period.startDate) }
        val inside = sorted.filter { !it.day.isBefore(period.startDate) }
        val start = before ?: inside.firstOrNull() ?: return null
        val end = inside.lastOrNull() ?: return null
        if (end.day == start.day) return null
        var putIn = 0L
        var takenOut = 0L
        var prev = start
        for (p in inside) {
            if (!p.day.isAfter(prev.day)) continue
            val d = p.cost.minor - prev.cost.minor
            if (d > 0) putIn += d else takenOut -= d
            prev = p
        }
        val market = end.value.minor - start.value.minor - putIn + takenOut
        return PortfolioWaterfall(
            from = start.day, to = end.day, start = start.value, putIn = Money(putIn), takenOut = Money(takenOut),
            marketChange = Money(market), end = end.value, partial = before == null,
        )
    }
}
