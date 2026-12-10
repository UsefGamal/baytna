package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.Routes
import com.baytna.app.ui.navigateTabRoute
import com.baytna.domain.finance.AdvancedInsightsCalculator
import com.baytna.domain.finance.BudgetInsights
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.HistoryFilter
import com.baytna.domain.finance.InsightSection
import com.baytna.domain.finance.ObservationTarget
import com.baytna.domain.finance.Trend
import com.baytna.domain.model.Ownership
import com.baytna.domain.planning.SavingsGoalInsightsCalculator
import kotlinx.coroutines.launch
import com.baytna.app.R
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.netColor
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.TrendMonth
import com.baytna.domain.finance.netCashFlowRateTenths
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every number here comes from the domain layer, so Home and Insights never disagree on the same metric. */
@Composable
fun InsightsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budgetState by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val startDay = state.settings.monthStartDay
    val memberIds = remember(snapshot) { snapshot.members.map { it.id } }
    val all = remember(snapshot, month, startDay, memberIds) {
        AdvancedInsightsCalculator.build(
            snapshot.spendableLedger, month, startDay, System.currentTimeMillis(), memberIds,
            savingsAccountIds = snapshot.savingsAccountIds,
        )
    }
    val insights = all.period
    val flow = insights.flow
    val moved = remember(snapshot, month, startDay) {
        CashFlowCalculator.movedToSavings(snapshot.ledgerIn(Period.month(month, startDay)), snapshot.savingsAccountIds)
    }
    val trend = all.trend
    val comparison = all.comparison
    // Budget insights only exist once the month has a budget with limits; during the pilot they stay hidden.
    val period = remember(month, startDay) { Period.month(month, startDay) }
    val report = remember(budgetState, snapshot, period) {
        budgetState?.let { b ->
            BudgetMath.report(
                Money(b.budget.planningIncomeMinor), b.allocations.map { it.toAllocation() },
                CashFlowCalculator.spendingByCategory(snapshot.spendableLedgerIn(period)),
            )
        }
    }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val goalInsights = remember(planning, snapshot, period) {
        if (planning.goals.isEmpty()) null
        else SavingsGoalInsightsCalculator.build(planning.goalInputs(snapshot.ledger), period.startDate, period.endDateInclusive,
            java.time.LocalDate.now(com.baytna.domain.time.CAIRO))
    }
    val pace = remember(report, period) { BudgetInsights.pace(report, period, System.currentTimeMillis()) }
    val name: (String) -> String = { id -> snapshot.membersById[id]?.displayName ?: "?" }
    val palette = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, finance.transfer, MaterialTheme.colorScheme.secondary)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sectionIndex = remember { mutableMapOf<InsightSection, Int>() }
    val openFilter: (HistoryFilter) -> Unit = { nav.navigate(Routes.history(it)) }
    val openCategory: (String?) -> Unit = { id -> openFilter(HistoryFilter.spendingIn(id)) }
    val openBudget = { nav.navigateTabRoute("budgets") }
    val onObservation: (ObservationTarget) -> Unit = { t ->
        when (t) {
            is ObservationTarget.Category -> openCategory(t.categoryId)
            is ObservationTarget.Transaction -> nav.navigate(Routes.editTransaction(id = t.entryId))
            is ObservationTarget.Section -> sectionIndex[t.section]?.let { scope.launch { listState.animateScrollToItem(it) } }
        }
    }

    LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var index = 0
        fun section(s: InsightSection? = null, content: @Composable () -> Unit) {
            if (s != null) sectionIndex[s] = index
            index++
            item { content() }
        }
        section { MonthSelector(month, vm::setMonth, startDay = startDay) }
        if (all.observations.isNotEmpty()) section { ObservationsCard(all.observations, snapshot, onObservation) }
        if (report != null && BudgetInsights.hasActiveBudget(report)) section { BudgetPerformanceCard(report, pace, snapshot, openBudget) }
        if (report != null && BudgetInsights.hasPlan(report)) section { AllocationCard(report, openBudget) }
        section(InsightSection.INCOME_VS_EXPENSES) {
            SectionCard(title = stringResource(R.string.income_vs_expenses)) {
                // Net cash flow leads; the rate is a secondary line, never labelled as savings.
                Text(stringResource(R.string.net_cash_flow), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(money(flow.net, signed = true), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    color = netColor(flow.net))
                val rate = flow.netCashFlowRateTenths
                Text(
                    if (rate != null) stringResource(R.string.net_rate_retained, tenthsPercent(rate, locale))
                    else stringResource(R.string.net_rate_undefined),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                StatLine(stringResource(R.string.income), money(flow.income), finance.income)
                StatLine(stringResource(R.string.expenses), money(flow.expenses), finance.expense)
                if (moved.minor != 0L) {
                    StatLine(stringResource(R.string.moved_to_savings), money(Money(-moved.minor), signed = true), finance.transfer)
                    val available = flow.net - moved
                    StatLine(stringResource(R.string.available_to_spend), money(available, signed = true), netColor(available), bold = true)
                }
                if (comparison != null && !comparison.isEmpty) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    comparison.incomeChangePercent?.let {
                        CompareLine(stringResource(R.string.vs_previous_income), it, money(comparison.incomeDifference, signed = true), locale)
                    }
                    comparison.expensesChangePercent?.let {
                        CompareLine(stringResource(R.string.vs_previous_expenses), it, money(comparison.expensesDifference, signed = true), locale)
                    }
                    if (all.inProgress) Caption(stringResource(R.string.compare_in_progress))
                } else if (all.previous == null) {
                    Caption(stringResource(R.string.compare_no_previous))
                }
            }
        }
        section(InsightSection.TREND) { TrendCard(trend) }
        section(InsightSection.CATEGORY_TRENDS) { CategoryTrendsCard(all.categoryTrends, snapshot, openCategory) }
        section(InsightSection.CATEGORIES) {
            SectionCard(title = stringResource(R.string.spending_by_category)) {
                var showAll by rememberSaveable { mutableStateOf(false) }
                val rows = insights.categories
                if (rows.isEmpty()) Text(stringResource(R.string.no_spending_yet))
                (if (showAll) rows else rows.take(CATEGORY_PREVIEW)).forEach { row ->
                    val cat = row.categoryId?.let { snapshot.categoriesById[it] }
                    Column(Modifier.clickable(role = Role.Button) { openCategory(row.categoryId) }.padding(vertical = 4.dp)) {
                        AmountShareRow(cat?.displayName() ?: stringResource(R.string.uncategorized), money(row.amount), row.percent, locale)
                        Bar(row.percent / 100f, cat?.colorValue() ?: MaterialTheme.colorScheme.primary)
                    }
                }
                if (rows.size > CATEGORY_PREVIEW) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(if (showAll) stringResource(R.string.show_fewer) else stringResource(R.string.show_all_count, rows.size))
                    }
                }
            }
        }
        section(InsightSection.LARGEST_EXPENSES) {
            LargestExpensesCard(all.largestExpenses, snapshot) { nav.navigate(Routes.editTransaction(id = it)) }
        }
        section {
            SectionCard(title = stringResource(R.string.by_payer)) {
                // Who paid, not who the expense belongs to: that split is the next card.
                if (insights.payers.isEmpty()) {
                    Text(stringResource(R.string.no_spending_yet))
                } else {
                    SegmentedBar(insights.payers.mapIndexed { i, p -> p.amount.minor to palette[i % palette.size] })
                    Spacer(Modifier.height(8.dp))
                    insights.payers.forEachIndexed { i, p ->
                        Box(Modifier.clickable(role = Role.Button) { openFilter(HistoryFilter.spending(payerId = p.userId)) }) {
                            AmountShareRow(name(p.userId), money(p.amount), p.percent, locale, dot = palette[i % palette.size])
                        }
                    }
                    Caption(stringResource(R.string.payer_caption, money(insights.payerTotal)))
                }
            }
        }
        section {
            SectionCard(title = stringResource(R.string.shared_vs_personal)) {
                val o = insights.ownership
                val segments = listOf(o.shared.minor to palette[0]) +
                    o.personal.mapIndexed { i, p -> p.amount.minor to palette[(i + 1) % palette.size] }
                if (o.total.isPositive) {
                    SegmentedBar(segments)
                    Spacer(Modifier.height(8.dp))
                }
                Box(Modifier.clickable(role = Role.Button) { openFilter(HistoryFilter.spending(ownership = Ownership.SHARED)) }) {
                    AmountShareRow(stringResource(R.string.shared), money(o.shared), o.sharedPercent, locale, dot = palette[0])
                }
                o.personal.forEachIndexed { i, p ->
                    AmountShareRow(stringResource(R.string.personal_of_member, name(p.userId)), money(p.amount), p.percent, locale,
                        dot = palette[(i + 1) % palette.size])
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.ownership_total, money(o.total)), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold)
                Caption(stringResource(R.string.personal_visible_note))
            }
        }
        section(InsightSection.PAYER_OWNERSHIP) {
            PayerOwnershipCard(all.payerOwnership, name) { payer, own -> openFilter(HistoryFilter.spending(payerId = payer, ownership = own)) }
        }
        goalInsights?.let { gi ->
            section { SavingsGoalsCard(gi, planning.goals.associate { it.id to it.name }) { id -> nav.navigate("goal/$id") } }
        }
    }
}

private const val CATEGORY_PREVIEW = 6

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TrendCard(trend: Trend) {
    val months = trend.months
    val hasHistory = trend.hasHistory
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val fmt = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
    SectionCard(title = stringResource(R.string.six_month_trend)) {
        if (!hasHistory) {
            Caption(stringResource(R.string.trend_empty))
            return@SectionCard
        }
        Caption(stringResource(R.string.trend_subtitle))
        Spacer(Modifier.height(8.dp))
        // Selection is by position so it follows the month selector; the newest month is selected by default.
        var selected by rememberSaveable(months.lastOrNull()?.month?.toString()) { mutableStateOf(months.lastIndex) }
        // The income column is income plus anything pulled back from savings, so it shows the money there was to spend.
        val max = months.maxOf { maxOf(it.flow.income.minor + it.fromSavings.minor, it.flow.expenses.minor) }.coerceAtLeast(1)
        val anyToSavings = months.any { it.hasData && it.toSavings.isPositive }
        val anyFromSavings = months.any { it.hasData && it.fromSavings.isPositive }
        val fromSavingsColor = finance.warning
        val grid = MaterialTheme.colorScheme.outlineVariant
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            // Three faint gridlines (top, middle, base) with the scale written on the top one.
            Column(Modifier.fillMaxSize().padding(top = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(3) { Box(Modifier.fillMaxWidth().height(1.dp).background(grid.copy(alpha = if (it == 2) 1f else 0.5f))) }
            }
            Text(money(Money(max)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                months.forEachIndexed { i, m ->
                    val isSel = i == selected
                    val spoken = if (m.hasData) {
                        stringResource(R.string.chart_month_desc, m.month.format(fmt), money(m.flow.income), money(m.flow.expenses)) +
                            savingsSpoken(m)
                    } else m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { selected = i }
                            .clearAndSetSemantics { contentDescription = spoken; role = Role.Tab; this.selected = isSel },
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Row(Modifier.weight(1f).padding(top = 18.dp), verticalAlignment = Alignment.Bottom) {
                            when {
                                !m.hasData -> Unit
                                m.isZeroActivity -> Box(Modifier.width(23.dp).height(2.dp).background(grid))
                                else -> {
                                    // Bottom to top: income left after savings, then what went to savings or came back from it.
                                    StackedVBar(
                                        listOf(
                                            m.remainingIncome.minor to finance.income,
                                            m.toSavings.minor.coerceAtMost(m.flow.income.minor) to finance.transfer,
                                            m.fromSavings.minor to fromSavingsColor,
                                        ),
                                        max,
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    VBar(m.flow.expenses.minor, max, finance.expense)
                                }
                            }
                        }
                        Text(
                            m.month.format(fmt), style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (m.hasData) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.height(20.dp).padding(top = 4.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // Up to four entries, so the legend wraps on narrow phones.
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Legend(stringResource(if (anyToSavings) R.string.income_after_savings else R.string.income), finance.income)
            if (anyToSavings) Legend(stringResource(R.string.to_savings), finance.transfer)
            if (anyFromSavings) Legend(stringResource(R.string.from_savings), fromSavingsColor)
            Legend(stringResource(R.string.expenses), finance.expense)
        }
        months.getOrNull(selected)?.let { m ->
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    !m.hasData -> m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                    m.isZeroActivity -> m.month.format(fmt) + ": " + stringResource(R.string.trend_zero)
                    m.toSavings.isPositive -> stringResource(
                        R.string.trend_selected_to_savings, m.month.format(fmt), money(m.flow.income), money(m.toSavings),
                        money(m.remainingIncome), money(m.flow.expenses),
                    )
                    m.fromSavings.isPositive -> stringResource(
                        R.string.trend_selected_from_savings, m.month.format(fmt), money(m.flow.income), money(m.fromSavings),
                        money(m.flow.expenses),
                    )
                    else -> stringResource(R.string.trend_selected, m.month.format(fmt), money(m.flow.income), money(m.flow.expenses))
                },
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            )
            if (m.hasData && !m.isZeroActivity) {
                val moved = m.movedToSavings
                StatLine(stringResource(R.string.net_cash_flow), money(m.flow.net, signed = true), netColor(m.flow.net), bold = moved.minor == 0L)
                if (moved.minor != 0L) {
                    StatLine(
                        stringResource(if (moved.minor > 0) R.string.moved_to_savings else R.string.taken_from_savings),
                        money(Money(-moved.minor), signed = true), if (moved.minor > 0) finance.transfer else fromSavingsColor,
                    )
                    StatLine(stringResource(R.string.left_after_savings), money(m.availableToSpend, signed = true),
                        netColor(m.availableToSpend), bold = true)
                    if (m.fromSavings.isPositive && m.flow.expenses.minor > m.flow.income.minor) {
                        Caption(stringResource(R.string.trend_covered_by_savings))
                    }
                }
            }
            if (m.inProgress) Caption(stringResource(R.string.trend_in_progress))
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.net_trend), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NetChart(months, selected) { selected = it }
        HistorySummary(trend, fmt)
    }
}

/** Net cash flow per month as bars above (positive) or below (negative) a baseline. Missing months stay empty. */
@Composable
private fun NetChart(months: List<TrendMonth>, selected: Int, onSelect: (Int) -> Unit) {
    val finance = LocalFinanceColors.current
    val max = months.filter { it.hasData }.maxOfOrNull { kotlin.math.abs(it.flow.net.minor) }?.coerceAtLeast(1) ?: 1
    val grid = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().height(64.dp).padding(top = 4.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceEvenly) {
        months.forEachIndexed { i, m ->
            val net = m.flow.net.minor
            val frac = (kotlin.math.abs(net).toFloat() / max).coerceIn(0f, 1f)
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                    .background(if (i == selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (m.hasData && net > 0) {
                        Box(Modifier.width(12.dp).heightIn(min = 2.dp).fillMaxHeight(frac)
                            .background(finance.income, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(grid))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    if (m.hasData && net < 0) {
                        Box(Modifier.width(12.dp).heightIn(min = 2.dp).fillMaxHeight(frac)
                            .background(finance.expense, RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)))
                    }
                }
            }
        }
    }
}

/** Averages and best/worst months. Complete months only; the month in progress is never averaged. */
@Composable
private fun HistorySummary(trend: Trend, fmt: DateTimeFormatter) {
    val finance = LocalFinanceColors.current
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    val avgIncome = trend.averageIncome
    val avgExpenses = trend.averageExpenses
    val avgNet = trend.averageNet
    if (avgIncome == null || avgExpenses == null || avgNet == null) {
        Caption(stringResource(R.string.history_needs_complete_month))
        return
    }
    Text(stringResource(R.string.history_average_of, trend.completeMonths), style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    StatLine(stringResource(R.string.avg_income), money(avgIncome), finance.income)
    StatLine(stringResource(R.string.avg_expenses), money(avgExpenses), finance.expense)
    StatLine(stringResource(R.string.avg_net), money(avgNet, signed = true), netColor(avgNet))
    val hi = trend.highestIncomeMonth
    val he = trend.highestExpenseMonth
    val best = trend.bestNetMonth
    val worst = trend.worstNetMonth
    if (hi != null || he != null || best != null) Spacer(Modifier.height(6.dp))
    hi?.let { StatLine(stringResource(R.string.highest_income_month, it.month.format(fmt)), money(it.flow.income), finance.income) }
    he?.let { StatLine(stringResource(R.string.highest_expense_month, it.month.format(fmt)), money(it.flow.expenses), finance.expense) }
    best?.let { StatLine(stringResource(R.string.best_net_month, it.month.format(fmt)), money(it.flow.net, signed = true), netColor(it.flow.net)) }
    worst?.let { StatLine(stringResource(R.string.worst_net_month, it.month.format(fmt)), money(it.flow.net, signed = true), netColor(it.flow.net)) }
    Caption(stringResource(R.string.history_caption))
}

/** Spoken extra for a month's savings movement, empty when there was none. */
@Composable
private fun savingsSpoken(m: TrendMonth): String = when {
    m.toSavings.isPositive -> ", " + stringResource(R.string.to_savings) + " " + money(m.toSavings)
    m.fromSavings.isPositive -> ", " + stringResource(R.string.from_savings) + " " + money(m.fromSavings)
    else -> ""
}

/** A column of segments stacked bottom to top; zero segments take no space and only the top one is rounded. */
@Composable
private fun StackedVBar(segments: List<Pair<Long, Color>>, max: Long) {
    val parts = segments.filter { it.first > 0 }
    val total = parts.sumOf { it.first }
    if (total <= 0) {
        Spacer(Modifier.width(10.dp))
        return
    }
    Column(
        Modifier.width(10.dp).heightIn(min = 3.dp).fillMaxHeight((total.toFloat() / max).coerceIn(0f, 1f))
            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
    ) {
        // Column lays out top to bottom, so the list is reversed to keep the first segment at the base.
        parts.asReversed().forEach { (value, color) ->
            Box(Modifier.fillMaxWidth().weight(value.toFloat()).background(color))
        }
    }
}

/** A bar that is never drawn for zero and never thinner than 3dp for a small but real amount. */
@Composable
private fun VBar(value: Long, max: Long, color: Color) {
    if (value <= 0) {
        Spacer(Modifier.width(10.dp))
        return
    }
    Box(
        Modifier.width(10.dp).heightIn(min = 3.dp).fillMaxHeight((value.toFloat() / max).coerceIn(0f, 1f))
            .background(color, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
    )
}

/** One horizontal bar split into proportional segments; zero segments take no space. */
@Composable
private fun SegmentedBar(segments: List<Pair<Long, Color>>) {
    val parts = segments.filter { it.first > 0 }
    if (parts.isEmpty()) return
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).clearAndSetSemantics { }) {
        parts.forEachIndexed { i, (v, c) ->
            Box(Modifier.weight(v.toFloat()).fillMaxHeight().background(c))
            if (i < parts.lastIndex) Spacer(Modifier.width(2.dp))
        }
    }
}

/** Name on the start side; amount and share in fixed columns so they line up row to row. */
@Composable
private fun AmountShareRow(label: String, amount: String, percent: Int?, locale: Locale, dot: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            percent?.let { NumberFormat.getPercentInstance(locale).format(it / 100.0) } ?: "",
            Modifier.width(48.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CompareLine(label: String, change: Int, difference: String, locale: Locale) {
    val value = signedPercent(change, locale) + " (" + difference + ")"
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun Caption(text: String) {
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun tenthsPercent(tenths: Long, locale: Locale): String = NumberFormat.getPercentInstance(locale).apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(tenths / 1000.0)

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
