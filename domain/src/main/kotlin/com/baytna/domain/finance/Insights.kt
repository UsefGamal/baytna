package com.baytna.domain.finance

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.ZoneId

/**
 * Shared numbers for Home, Insights and Reports, so every screen shows the same figure for the same metric.
 * The UI formats these values; it does not recompute them.
 */
object Percent {
    /**
     * [part] as a whole percent of [total], rounded half-up from the raw minor units. Each share is rounded on its
     * own and never adjusted, so a list of shares can add up to 99 or 101. Null when [total] is not positive.
     */
    fun of(part: Long, total: Long): Int? {
        if (total <= 0) return null
        return BigDecimal.valueOf(part).multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(total), 0, RoundingMode.HALF_UP).toInt()
    }

    /** Change from [previous] to [current] in whole percent. Null when there is no positive previous value to compare with. */
    fun change(current: Long, previous: Long): Int? {
        if (previous <= 0) return null
        return BigDecimal.valueOf(current - previous).multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(previous), 0, RoundingMode.HALF_UP).toInt()
    }
}

/** (income - expenses) / income in tenths of a percent (954 = 95.4%), rounded half-up. Null without income. */
val CashFlowSummary.netCashFlowRateTenths: Long?
    get() = if (income.minor > 0) {
        BigDecimal.valueOf(net.minor).multiply(BigDecimal(1000))
            .divide(BigDecimal.valueOf(income.minor), 0, RoundingMode.HALF_UP).toLong()
    } else null

data class CategoryShare(val categoryId: String?, val amount: Money, val percent: Int, val count: Int)

data class PayerShare(val userId: String, val amount: Money, val percent: Int)

data class PersonalShare(val userId: String, val amount: Money, val percent: Int?)

/** Expenses split by classification: shared (household) or personal to one member. This is not who paid. */
data class OwnershipBreakdown(
    val shared: Money,
    val sharedPercent: Int?,
    /** One row per member, including members with no personal spending. */
    val personal: List<PersonalShare>,
) {
    val total: Money get() = Money(shared.minor + personal.sumOf { it.amount.minor })
}

/** Income and expense change against the previous budget month. Each value is null when that comparison is not valid. */
data class PeriodComparison(val incomeChangePercent: Int?, val expensesChangePercent: Int?) {
    val isEmpty: Boolean get() = incomeChangePercent == null && expensesChangePercent == null
}

data class PeriodInsights(
    val flow: CashFlowSummary,
    /** Categories with positive net spending, largest first. Percent is of [categoryTotal]. */
    val categories: List<CategoryShare>,
    val categoryTotal: Money,
    /** Members who paid for expenses, largest first. Percent is of [payerTotal]. */
    val payers: List<PayerShare>,
    val payerTotal: Money,
    val ownership: OwnershipBreakdown,
)

/**
 * One month of the trend chart. [hasData] is false for months before the household's first transaction or after
 * today, which are missing rather than empty. A month with data but no income or expenses is a zero-activity month.
 */
data class TrendMonth(val month: YearMonth, val flow: CashFlowSummary, val hasData: Boolean) {
    val isZeroActivity: Boolean get() = hasData && flow.income.minor == 0L && flow.expenses.minor == 0L
}

data class Trend(val months: List<TrendMonth>) {
    private val withData get() = months.filter { it.hasData }

    /** False when no month in the window has any income or expenses, so the chart has nothing to show. */
    val hasHistory: Boolean get() = months.any { it.hasData && !it.isZeroActivity }

    /** Average over the months that have data (zero-activity months count, missing months do not). */
    val averageIncome: Money? get() = withData.takeIf { it.isNotEmpty() }?.let { m -> Money(m.sumOf { it.flow.income.minor } / m.size) }
    val averageExpenses: Money? get() = withData.takeIf { it.isNotEmpty() }?.let { m -> Money(m.sumOf { it.flow.expenses.minor } / m.size) }
    val monthsWithData: Int get() = withData.size
}

object InsightsCalculator {
    private fun netSpend(e: LedgerEntry): Long? = when (e.type) {
        TransactionType.EXPENSE -> e.amount.minor
        TransactionType.REFUND -> -e.amount.minor
        else -> null
    }

    fun forPeriod(entries: List<LedgerEntry>, memberIds: List<String>): PeriodInsights {
        val live = entries.filter { !it.deleted }
        val flow = CashFlowCalculator.summarize(live)

        val catAmount = linkedMapOf<String?, Long>()
        val catCount = linkedMapOf<String?, Int>()
        val payer = linkedMapOf<String, Long>()
        var shared = 0L
        val personal = linkedMapOf<String, Long>()
        for (e in live) {
            val d = netSpend(e) ?: continue
            catAmount[e.categoryId] = (catAmount[e.categoryId] ?: 0L) + d
            if (e.type == TransactionType.EXPENSE) catCount[e.categoryId] = (catCount[e.categoryId] ?: 0) + 1
            payer[e.paidByUserId] = (payer[e.paidByUserId] ?: 0L) + d
            val owner = e.personalOwnerUserId
            if (e.ownership == Ownership.PERSONAL && owner != null) personal[owner] = (personal[owner] ?: 0L) + d else shared += d
        }

        val positiveCats = catAmount.filterValues { it > 0 }
        val catTotal = positiveCats.values.sum()
        val categories = positiveCats.entries.sortedByDescending { it.value }.map { (id, v) ->
            CategoryShare(id, Money(v), Percent.of(v, catTotal) ?: 0, catCount[id] ?: 0)
        }

        val positivePayers = payer.filterValues { it > 0 }
        val payerTotal = positivePayers.values.sum()
        val payers = positivePayers.entries.sortedByDescending { it.value }.map { (id, v) ->
            PayerShare(id, Money(v), Percent.of(v, payerTotal) ?: 0)
        }

        val ownershipTotal = shared + personal.values.sum()
        val ids = (memberIds + personal.keys).distinct()
        val ownership = OwnershipBreakdown(
            shared = Money(shared),
            sharedPercent = Percent.of(shared, ownershipTotal),
            personal = ids.map { id -> (personal[id] ?: 0L).let { PersonalShare(id, Money(it), Percent.of(it, ownershipTotal)) } },
        )
        return PeriodInsights(flow, categories, Money(catTotal), payers, Money(payerTotal), ownership)
    }

    /**
     * Compares [current] with [previous]. Income change needs previous income, expense change needs previous expenses,
     * so a month after an empty month shows no comparison instead of a meaningless percentage.
     */
    fun compare(current: CashFlowSummary, previous: CashFlowSummary) = PeriodComparison(
        incomeChangePercent = Percent.change(current.income.minor, previous.income.minor),
        expensesChangePercent = Percent.change(current.expenses.minor, previous.expenses.minor),
    )

    /** The [count] budget months ending with [endMonth], oldest first. */
    fun trend(
        ledger: List<LedgerEntry>,
        endMonth: YearMonth,
        startDay: Int,
        nowEpochMs: Long,
        count: Int = 6,
        zone: ZoneId = CAIRO,
    ): Trend {
        val live = ledger.filter { !it.deleted }
        val first = live.minOfOrNull { it.occurredAtEpochMs }
        val months = (count - 1 downTo 0).map { back ->
            val m = endMonth.minusMonths(back.toLong())
            val p = Period.month(m, startDay, zone)
            val hasData = first != null && p.endEpochMsExclusive > first && p.startEpochMs <= nowEpochMs
            TrendMonth(m, CashFlowCalculator.summarize(live.filter { p.contains(it.occurredAtEpochMs) }), hasData)
        }
        return Trend(months)
    }
}
