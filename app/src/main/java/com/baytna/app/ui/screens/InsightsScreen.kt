package com.baytna.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.baytna.domain.finance.CategoryTrendRow
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.ui.Fmt
import com.baytna.domain.finance.AdvancedInsights
import com.baytna.domain.finance.CategoryTrendSort
import com.baytna.domain.finance.CategoryTrends
import com.baytna.domain.finance.ChangeDirection
import com.baytna.domain.finance.Observation
import java.time.YearMonth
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

/**
 * Insights, laid out as the redesign pack asks: header and period, financial overview, what stands out, trend,
 * one category section, household breakdown, largest expenses, then budget and savings goals only when they exist.
 * Every number here comes from the domain layer, so Home and Insights never disagree on the same metric.
 */
@Composable
fun InsightsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budgetState by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val startDay = state.settings.monthStartDay
    val memberIds = remember(snapshot) { snapshot.members.map { it.id } }
    val all = remember(snapshot, month, startDay, memberIds) {
        AdvancedInsightsCalculator.build(
            snapshot.spendableLedger, month, startDay, System.currentTimeMillis(), memberIds,
            savingsAccountIds = snapshot.savingsAccountIds,
        )
    }
    val moved = remember(snapshot, month, startDay) {
        CashFlowCalculator.movedToSavings(snapshot.ledgerIn(Period.month(month, startDay)), snapshot.savingsAccountIds)
    }
    // Budget insights only exist once the month has a budget with limits; until then they stay hidden.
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
    val hasBudget = report != null && BudgetInsights.hasActiveBudget(report)
    val hasPlan = report != null && BudgetInsights.hasPlan(report)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Observations jump to an InsightSection; the header chips jump to a JumpTarget.
    val sectionIndex = remember { mutableMapOf<Any, Int>() }
    val scrollTo: (Any) -> Unit = { key -> sectionIndex[key]?.let { scope.launch { listState.animateScrollToItem(it) } } }
    val openFilter: (HistoryFilter) -> Unit = { nav.navigate(Routes.history(it)) }
    val openCategory: (String?) -> Unit = { id -> openFilter(HistoryFilter.spendingIn(id)) }
    val openBudget = { nav.navigateTabRoute("budgets") }
    val onObservation: (ObservationTarget) -> Unit = { t ->
        when (t) {
            is ObservationTarget.Category -> openCategory(t.categoryId)
            is ObservationTarget.Transaction -> nav.navigate(Routes.editTransaction(id = t.entryId))
            is ObservationTarget.Section -> scrollTo(t.section)
        }
    }
    val jumps = listOfNotNull(JumpTarget.OVERVIEW, JumpTarget.CATEGORIES, JumpTarget.HOUSEHOLD,
        JumpTarget.BUDGET.takeIf { hasBudget || hasPlan })

    // The jump chip for the section at the top of the screen is highlighted.
    val currentJump by remember(jumps) {
        derivedStateOf {
            jumps.lastOrNull { (sectionIndex[it] ?: Int.MAX_VALUE) <= listState.firstVisibleItemIndex } ?: JumpTarget.OVERVIEW
        }
    }

    LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var index = 0
        fun section(vararg keys: Any, content: @Composable () -> Unit) {
            keys.forEach { sectionIndex[it] = index }
            index++
            item { content() }
        }
        section {
            InsightsHeader(month, vm::setMonth, startDay, all.previous != null, jumps, currentJump) { scrollTo(it) }
        }
        section(JumpTarget.OVERVIEW, InsightSection.INCOME_VS_EXPENSES) { OverviewCard(all, moved) }
        if (all.observations.isNotEmpty()) section { StandsOutCard(all.observations, snapshot, onObservation) }
        section(InsightSection.TREND) { TrendCard(all.trend) }
        section(JumpTarget.CATEGORIES, InsightSection.CATEGORIES, InsightSection.CATEGORY_TRENDS) {
            CategoryCard(all.categoryTrends, snapshot, openCategory)
        }
        section(JumpTarget.HOUSEHOLD, InsightSection.PAYER_OWNERSHIP) {
            HouseholdCard(all, name, openFilter)
        }
        section(InsightSection.LARGEST_EXPENSES) {
            LargestExpensesCard(all.largestExpenses, snapshot) { nav.navigate(Routes.editTransaction(id = it)) }
        }
        if (hasBudget) section(JumpTarget.BUDGET) { BudgetPerformanceCard(report!!, pace, snapshot, openBudget) }
        if (hasPlan) {
            if (hasBudget) section { AllocationCard(report!!, openBudget) }
            else section(JumpTarget.BUDGET) { AllocationCard(report!!, openBudget) }
        }
        goalInsights?.let { gi ->
            section { SavingsGoalsCard(gi, planning.goals.associate { it.id to it.name }) { id -> nav.navigate("goal/$id") } }
        }
    }
}

private enum class JumpTarget { OVERVIEW, CATEGORIES, HOUSEHOLD, BUDGET }

/** Title, the budget month with its dates, what it is compared with, and chips that jump to each part of the page. */
@Composable
private fun InsightsHeader(
    month: YearMonth,
    onMonth: (YearMonth) -> Unit,
    startDay: Int,
    hasPrevious: Boolean,
    jumps: List<JumpTarget>,
    current: JumpTarget,
    onJump: (JumpTarget) -> Unit,
) {
    val locale = currentLocale()
    Column {
        Text(stringResource(R.string.tab_insights), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        MonthSelector(month, onMonth, startDay = startDay)
        if (hasPrevious) {
            Text(stringResource(R.string.insights_compared_with, Fmt.monthTitle(month.minusMonths(1), locale)),
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            jumps.forEach { j ->
                FilterChip(
                    selected = j == current, onClick = { onJump(j) }, shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    label = {
                    Text(stringResource(when (j) {
                        JumpTarget.OVERVIEW -> R.string.insights_jump_overview
                        JumpTarget.CATEGORIES -> R.string.categories
                        JumpTarget.HOUSEHOLD -> R.string.household
                        JumpTarget.BUDGET -> R.string.insights_jump_budget
                    }))
                })
            }
        }
    }
}

/** "How did we do?": income and expenses side by side, net cash flow as the result, then the comparison. */
@Composable
private fun OverviewCard(all: AdvancedInsights, moved: Money) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val flow = all.period.flow
    SectionCard(title = stringResource(R.string.financial_overview), icon = Icons.Filled.BarChart) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigFigure(stringResource(R.string.income), money(flow.income), finance.income, Modifier.weight(1f))
            BigFigure(stringResource(R.string.expenses), money(flow.expenses), finance.expense, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
              if (flow.net.isNegative) Icons.AutoMirrored.Filled.TrendingDown else Icons.AutoMirrored.Filled.TrendingUp, null,
              Modifier.size(28.dp), tint = netColor(flow.net),
          )
          Spacer(Modifier.width(12.dp))
          Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.net_cash_flow), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(money(flow.net, signed = true), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = netColor(flow.net))
            // The rate is a secondary line and is never labelled as savings.
            val rate = flow.netCashFlowRateTenths
            Text(
                if (rate != null) stringResource(R.string.cash_flow_rate) + " · " + tenthsPercent(rate, locale)
                else stringResource(R.string.net_rate_undefined),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        if (moved.minor != 0L) {
            Spacer(Modifier.height(6.dp))
            StatLine(stringResource(R.string.moved_to_savings), money(Money(-moved.minor), signed = true), finance.transfer)
            val available = flow.net - moved
            StatLine(stringResource(R.string.available_to_spend), money(available, signed = true), netColor(available), bold = true)
        }
        val comparison = all.comparison
        val previous = all.previous
        if (comparison != null && previous != null) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ChangeLine(stringResource(R.string.vs_previous_income), comparison.incomeChangePercent, comparison.incomeDifference,
                flow.income, previous.flow.income, stringResource(R.string.income_lower), locale)
            ChangeLine(stringResource(R.string.vs_previous_expenses), comparison.expensesChangePercent, comparison.expensesDifference,
                flow.expenses, previous.flow.expenses, stringResource(R.string.expenses_lower), locale)
            if (all.inProgress) Caption(stringResource(R.string.compare_in_progress))
        } else {
            Caption(stringResource(R.string.compare_no_previous))
        }
    }
}

@Composable
private fun BigFigure(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/**
 * One comparison line. A percentage only when last period had a positive value; from zero it says "New" with the
 * amount, and with nothing either side it says there was no previous activity. Neutral colour: more or less is not
 * good or bad by itself.
 */
@Composable
private fun ChangeLine(label: String, percent: Int?, difference: Money, current: Money, previous: Money, noun: String, locale: Locale) {
    val value = when {
        percent != null -> arrow(percent) + signedPercent(percent, locale) + " (" + money(difference, signed = true) + ")"
        current.isPositive && !previous.isPositive -> stringResource(R.string.change_new_activity, noun) + " (" + money(current) + ")"
        else -> stringResource(R.string.change_no_previous_activity)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

private fun arrow(change: Int): String = when {
    change > 0 -> "↑ "
    change < 0 -> "↓ "
    else -> ""
}

/** At most three observations up front, the rest behind "Show N more". They arrive ranked from the domain. */
@Composable
private fun StandsOutCard(observations: List<Observation>, snapshot: HouseholdSnapshot, onTap: (ObservationTarget) -> Unit) {
    SectionCard(title = stringResource(R.string.what_stands_out), icon = Icons.Filled.AutoAwesome) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        ObservationList(if (expanded) observations else observations.take(OBSERVATION_PREVIEW), snapshot, onTap)
        if (observations.size > OBSERVATION_PREVIEW) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) stringResource(R.string.show_fewer)
                    else stringResource(R.string.show_more_count, observations.size - OBSERVATION_PREVIEW))
            }
        }
        Caption(stringResource(R.string.observations_caption))
    }
}

private const val OBSERVATION_PREVIEW = 3

/**
 * The one category section: amount, share of this month's spending (adds up to 100%), and change against the
 * previous budget month. Replaces the separate "Category trends" and "Spending by category" cards.
 */
@Composable
private fun CategoryCard(trends: CategoryTrends, snapshot: HouseholdSnapshot, onCategory: (String?) -> Unit) {
    val locale = currentLocale()
    SectionCard(title = stringResource(R.string.spending_by_category), icon = Icons.Filled.DonutLarge) {
        val spending = trends.rows.filter { it.current.isPositive }
        if (spending.isEmpty()) {
            Text(stringResource(R.string.no_spending_yet))
            if (!trends.hasPreviousData) return@SectionCard
        }
        val fallback = MaterialTheme.colorScheme.primary
        if (spending.isNotEmpty()) CategoryDonut(trends.sorted(CategoryTrendSort.AMOUNT).filter { it.current.isPositive }, snapshot)
        var sortName by rememberSaveable { mutableStateOf(CategoryTrendSort.AMOUNT.name) }
        val sort = CategoryTrendSort.valueOf(sortName)
        if (trends.hasPreviousData) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryTrendSort.entries.forEach { s ->
                    FilterChip(sort == s, { sortName = s.name }, label = {
                        Text(stringResource(when (s) {
                            CategoryTrendSort.AMOUNT -> R.string.sort_amount
                            CategoryTrendSort.LARGEST_INCREASE -> R.string.sort_increase
                            CategoryTrendSort.LARGEST_DECREASE -> R.string.sort_decrease
                        }))
                    })
                }
            }
        } else {
            Caption(stringResource(R.string.category_trends_no_previous))
        }
        var showAll by rememberSaveable { mutableStateOf(false) }
        val rows = trends.sorted(sort)
        (if (showAll) rows else rows.take(CATEGORY_PREVIEW)).forEach { row ->
            val cat = row.categoryId?.let { snapshot.categoriesById[it] }
            val color = cat?.colorValue() ?: fallback
            val change = when (row.direction) {
                ChangeDirection.NEW -> stringResource(R.string.trend_new)
                ChangeDirection.STOPPED -> stringResource(R.string.trend_stopped)
                else -> row.changePercent?.let { signedPercent(it, locale) } ?: ""
            }
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onCategory(row.categoryId) }.padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(color, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(cat?.displayName() ?: stringResource(R.string.uncategorized), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Text(money(row.current), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(row.share?.let { percentText(it, locale) } ?: "", Modifier.width(48.dp),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (trends.hasPreviousData) {
                    // Neutral colour on purpose: a rise or a fall is not good or bad without context.
                    Text(stringResource(R.string.trend_was, money(row.previous), money(row.difference, signed = true)) +
                        if (change.isNotEmpty()) " · $change" else "",
                        Modifier.padding(start = 18.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (row.share != null) Bar(row.share!! / 100f, color, Modifier.padding(start = 18.dp, top = 4.dp))
            }
        }
        if (rows.size > CATEGORY_PREVIEW) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) stringResource(R.string.show_fewer) else stringResource(R.string.show_all_count, rows.size))
            }
        }
        Caption(stringResource(R.string.category_share_caption))
    }
}

private const val CATEGORY_PREVIEW = 5

private enum class HouseholdTab { PAID_BY, SHARED_PERSONAL, PAYER_OWNERSHIP }

/**
 * Who paid, how spending is classified, and the two crossed, as three tabs of one section. Payer and
 * classification stay separate dimensions, and nothing here is a balance between members.
 */
@Composable
private fun HouseholdCard(all: AdvancedInsights, name: (String) -> String, openFilter: (HistoryFilter) -> Unit) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val insights = all.period
    val palette = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, finance.transfer,
        MaterialTheme.colorScheme.secondary)
    SectionCard(title = stringResource(R.string.household_breakdown), icon = Icons.Filled.Groups) {
        var tabName by rememberSaveable { mutableStateOf(HouseholdTab.PAID_BY.name) }
        val tab = HouseholdTab.valueOf(tabName)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HouseholdTab.entries.forEach { t ->
                FilterChip(tab == t, { tabName = t.name }, label = {
                    Text(stringResource(when (t) {
                        HouseholdTab.PAID_BY -> R.string.tab_paid_by
                        HouseholdTab.SHARED_PERSONAL -> R.string.shared_vs_personal
                        HouseholdTab.PAYER_OWNERSHIP -> R.string.tab_payer_ownership
                    }))
                })
            }
        }
        when (tab) {
            HouseholdTab.PAID_BY -> {
                // Who paid, not who the expense belongs to.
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
            HouseholdTab.SHARED_PERSONAL -> {
                val o = insights.ownership
                if (!o.total.isPositive) {
                    Text(stringResource(R.string.no_spending_yet))
                } else {
                    SegmentedBar(listOf(o.shared.minor to palette[0]) +
                        o.personal.mapIndexed { i, p -> p.amount.minor to palette[(i + 1) % palette.size] })
                    Spacer(Modifier.height(8.dp))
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
                }
                Caption(stringResource(R.string.personal_visible_note))
            }
            HouseholdTab.PAYER_OWNERSHIP -> PayerOwnershipTable(all.payerOwnership, name) { payer, own ->
                openFilter(HistoryFilter.spending(payerId = payer, ownership = own))
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TrendCard(trend: Trend) {
    val months = trend.months
    val hasHistory = trend.hasHistory
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val fmt = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
    SectionCard(title = stringResource(R.string.six_month_trend), icon = Icons.Filled.Timeline) {
        if (!hasHistory) {
            Caption(stringResource(R.string.trend_empty))
            return@SectionCard
        }
        Caption(stringResource(R.string.trend_subtitle))
        Spacer(Modifier.height(8.dp))
        // Selection is by position so it follows the month selector; the newest month is selected by default.
        var selected by rememberSaveable(months.lastOrNull()?.month?.toString()) { mutableStateOf(months.lastIndex) }
        // Three bars per month on one scale: income, expenses and net saving (moved to savings minus taken back).
        // A month that took more out of savings than it put in draws its saving bar below the baseline.
        val max = months.maxOf { maxOf(it.flow.income.minor, it.flow.expenses.minor, it.toSavings.minor) }.coerceAtLeast(1)
        val anyFromSavings = months.any { it.hasData && it.fromSavings.isPositive }
        val fromSavingsColor = finance.warning
        val grid = MaterialTheme.colorScheme.outlineVariant
        val barArea = 120.dp
        val belowArea = if (anyFromSavings) 20.dp else 0.dp
        Box(Modifier.fillMaxWidth()) {
            // Faint gridlines at the top and middle of the bar area, with the scale written on the top one.
            Column(Modifier.fillMaxWidth().padding(top = 18.dp).height(barArea), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(2) { Box(Modifier.fillMaxWidth().height(1.dp).background(grid.copy(alpha = 0.5f))) }
            }
            Text(money(Money(max)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                months.forEachIndexed { i, m ->
                    val isSel = i == selected
                    val spoken = if (m.hasData) {
                        stringResource(R.string.chart_month_desc, m.month.format(fmt), money(m.flow.income), money(m.flow.expenses)) +
                            savingsSpoken(m)
                    } else m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { selected = i }
                            .clearAndSetSemantics { contentDescription = spoken; role = Role.Tab; this.selected = isSel },
                    ) {
                        Row(Modifier.padding(top = 18.dp).height(barArea), verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            when {
                                !m.hasData -> Unit
                                m.isZeroActivity -> Box(Modifier.width(34.dp).height(2.dp).background(grid))
                                else -> {
                                    VBar(m.flow.income.minor, max, finance.income)
                                    VBar(m.flow.expenses.minor, max, finance.expense)
                                    VBar(m.toSavings.minor, max, finance.transfer)
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(grid))
                        if (anyFromSavings) {
                            // Same scale as above, capped to the strip under the baseline.
                            Row(Modifier.height(belowArea), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Spacer(Modifier.width(22.dp))
                                if (m.hasData && m.fromSavings.isPositive) {
                                    val h = (barArea * (m.fromSavings.minor.toFloat() / max)).coerceIn(3.dp, belowArea)
                                    Box(Modifier.width(10.dp).height(h)
                                        .background(fromSavingsColor, RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)))
                                } else Spacer(Modifier.width(10.dp))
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
            Legend(stringResource(R.string.income), finance.income)
            Legend(stringResource(R.string.expenses), finance.expense)
            Legend(stringResource(R.string.saving), finance.transfer)
            if (anyFromSavings) Legend(stringResource(R.string.taken_from_savings), fromSavingsColor)
        }
        months.getOrNull(selected)?.let { m ->
            Spacer(Modifier.height(8.dp))
            Text(
                m.month.format(fmt) + when {
                    !m.hasData -> ": " + stringResource(R.string.trend_no_data)
                    m.isZeroActivity -> ": " + stringResource(R.string.trend_zero)
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            )
            if (m.hasData && !m.isZeroActivity) {
                val moved = m.movedToSavings
                StatLine(stringResource(R.string.income), money(m.flow.income, signed = true), finance.income)
                StatLine(stringResource(R.string.expenses), money(Money(-m.flow.expenses.minor), signed = true), finance.expense)
                StatLine(
                    stringResource(if (moved.minor >= 0) R.string.moved_to_savings else R.string.taken_from_savings),
                    money(Money(kotlin.math.abs(moved.minor))), if (moved.minor >= 0) finance.transfer else fromSavingsColor,
                )
                StatLine(stringResource(R.string.left_over), money(m.availableToSpend, signed = true),
                    netColor(m.availableToSpend), bold = true)
                val income = m.flow.income.minor
                if (income > 0) {
                    val spentPct = (m.flow.expenses.minor * 100 / income).toInt()
                    val savedPct = (moved.minor * 100 / income).toInt()
                    Caption(if (savedPct > 0) stringResource(R.string.trend_shares, spentPct, savedPct)
                        else stringResource(R.string.trend_spent_share, spentPct))
                }
                if (m.fromSavings.isPositive && m.flow.expenses.minor > m.flow.income.minor) {
                    Caption(stringResource(R.string.trend_covered_by_savings))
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
    m.toSavings.isPositive -> ", " + stringResource(R.string.saving) + " " + money(m.toSavings)
    m.fromSavings.isPositive -> ", " + stringResource(R.string.taken_from_savings) + " " + money(m.fromSavings)
    else -> ""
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

/**
 * Spending by category as a donut with this month's total in the middle and a legend of the four largest
 * categories plus "Others". Shares come from the domain, so they add up to 100%. Screen readers get one
 * sentence with every share instead of the drawing.
 */
@Composable
private fun CategoryDonut(rows: List<CategoryTrendRow>, snapshot: HouseholdSnapshot) {
    val locale = currentLocale()
    val fallback = MaterialTheme.colorScheme.primary
    val othersColor = MaterialTheme.colorScheme.outline
    val total = Money(rows.sumOf { it.current.minor })
    val top = rows.take(DONUT_TOP)
    val rest = rows.drop(DONUT_TOP)
    val othersLabel = stringResource(R.string.category_others)
    data class Slice(val label: String, val amount: Long, val share: Int?, val color: Color)
    val slices = top.map { r ->
        val cat = r.categoryId?.let { snapshot.categoriesById[it] }
        Slice(cat?.displayName() ?: stringResource(R.string.uncategorized), r.current.minor, r.share, cat?.colorValue() ?: fallback)
    } + if (rest.isEmpty()) emptyList() else listOf(
        Slice(othersLabel, rest.sumOf { it.current.minor }, rest.mapNotNull { it.share }.sum(), othersColor),
    )
    val spoken = slices.joinToString(", ") { it.label + " " + (it.share?.let { s -> percentText(s, locale) } ?: "") }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
                val stroke = 18.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val sum = slices.sumOf { it.amount }.toFloat().coerceAtLeast(1f)
                val gap = if (slices.size > 1) 2f else 0f
                var start = -90f
                slices.forEach { sl ->
                    val sweep = sl.amount / sum * 360f
                    drawArc(sl.color, start + gap / 2, (sweep - gap).coerceAtLeast(0.5f), useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clearAndSetSemantics { }) {
                Text(money(total), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(horizontal = 22.dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            slices.forEach { sl ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(sl.color, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(sl.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text(sl.share?.let { percentText(it, locale) } ?: "", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private const val DONUT_TOP = 4
