package com.baytna.app.ui.screens

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.IconButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.ui.unit.sp
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.IconBadge
import com.baytna.app.ui.LinkButton
import com.baytna.app.ui.MiniFigure
import com.baytna.app.ui.SectionTitle
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import com.baytna.app.ui.shortAmount
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.baytna.domain.finance.CategoryTrendRow
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.SegmentedButton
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
import com.baytna.app.ui.animatedFraction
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
 * Insights in four tabs: how the month went, where the money went, who paid, and how the plans are doing.
 * Every number here comes from the domain layer, so Home and Insights never disagree on the same metric.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InsightsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budgetState by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val starts = state.monthStarts
    // Week, Month, Quarter, Year: the month view is the full Insights page; the others are shorter summaries.
    var mode by rememberSaveable { mutableStateOf(InsightsMode.MONTH) }
    if (mode != InsightsMode.MONTH) {
        OtherPeriodInsights(vm, state, nav, mode, month, onMode = { mode = it })
        return
    }
    val memberIds = remember(snapshot) { snapshot.members.map { it.id } }
    val all = remember(snapshot, month, starts, memberIds) {
        AdvancedInsightsCalculator.build(
            snapshot.spendableLedger, month, starts, System.currentTimeMillis(), memberIds,
            savingsAccountIds = snapshot.savingsAccountIds,
        )
    }
    // One selected month shared by the income-vs-expenses chart, the net cash-flow bars and the savings chart.
    var trendSelected by rememberSaveable(month.toString()) { mutableStateOf(all.trend.months.lastIndex) }
    // Budget insights only exist once the month has a budget with limits; until then they stay hidden.
    val period = remember(month, starts) { Period.month(month, starts) }
    val report = remember(budgetState, snapshot, period) {
        budgetState?.let { b ->
            BudgetMath.report(
                Money(b.budget.planningIncomeMinor), b.allocations.map { it.toAllocation() },
                CashFlowCalculator.spendingByCategory(snapshot.spendableLedgerIn(period)),
            )
        }
    }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val goalInsights = remember(planning, snapshot, period, holdings) {
        if (planning.goals.isEmpty()) null
        else SavingsGoalInsightsCalculator.build(
            planning.goalInputs(snapshot.ledger, accountGains(holdings, snapshot.rates, com.baytna.app.data.repo.stockPrices(snapshot.autoPriceRows))),
            period.startDate, period.endDateInclusive, java.time.LocalDate.now(com.baytna.domain.time.CAIRO), starts,
        )
    }
    val portfolio = remember(holdings, snapshot.rates, snapshot.autoPriceRows) {
        summarize(holdings, snapshot.rates, com.baytna.app.data.repo.stockPrices(snapshot.autoPriceRows)).takeIf { it.holdings.isNotEmpty() }
    }
    val fi = rememberFiStatus(vm, state)
    val pace = remember(report, period) { BudgetInsights.pace(report, period, System.currentTimeMillis()) }
    val name: (String) -> String = { id -> snapshot.membersById[id]?.displayName ?: "?" }
    val hasBudget = report != null && BudgetInsights.hasActiveBudget(report)
    val hasPlan = report != null && BudgetInsights.hasPlan(report)

    var tabName by rememberSaveable { mutableStateOf(InsightsTab.OVERVIEW.name) }
    val tab = InsightsTab.valueOf(tabName)
    var overviewDetails by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // The tabs stay pinned, so a new tab always starts at its first card, right under them.
    val showTab: (InsightsTab) -> Unit = { t ->
        tabName = t.name
        if (listState.firstVisibleItemIndex > 0) scope.launch { listState.scrollToItem(1) }
    }
    val openFilter: (HistoryFilter) -> Unit = { nav.navigate(Routes.history(it)) }
    val openCategory: (String?) -> Unit = { id -> openFilter(HistoryFilter.spendingIn(id)) }
    val openBudget = { nav.navigateTabRoute("budgets") }
    val onObservation: (ObservationTarget) -> Unit = { t ->
        when (t) {
            is ObservationTarget.Category -> openCategory(t.categoryId)
            is ObservationTarget.Transaction -> nav.navigate(Routes.editTransaction(id = t.entryId))
            is ObservationTarget.Section -> when (t.section) {
                InsightSection.INCOME_VS_EXPENSES, InsightSection.TREND -> overviewDetails = true
                InsightSection.CATEGORY_TRENDS, InsightSection.CATEGORIES, InsightSection.LARGEST_EXPENSES -> showTab(InsightsTab.CATEGORIES)
                InsightSection.PAYER_OWNERSHIP -> showTab(InsightsTab.HOUSEHOLD)
            }
        }
    }

    LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "header") {
            Column {
                InsightsTitle(onReview = if (all.summary.expenses.isPositive || all.summary.income.isPositive) {
                    { nav.navigate(Routes.review(month)) }
                } else null)
                PeriodSwitcher(mode) { mode = it }
                Spacer(Modifier.height(8.dp))
                MonthSelector(month, vm::setMonth, starts = starts)
            }
        }
        stickyHeader(key = "tabs") { InsightsTabs(tab, showTab) }
        when (tab) {
            InsightsTab.OVERVIEW -> {
                item { OverviewCard(all, overviewDetails) { overviewDetails = it } }
                if (all.observations.isNotEmpty()) item { StandsOutCard(all.observations, snapshot, onObservation) }
                item { TrendCard(all.trend, trendSelected) { trendSelected = it } }
            }
            InsightsTab.CATEGORIES -> {
                item { CategoryCard(all.categoryTrends, snapshot, openCategory) }
                item {
                    LargestExpensesCard(all.largestExpenses, all.topExpensesTotal, all.topExpensesPercent, snapshot) {
                        nav.navigate(Routes.editTransaction(id = it))
                    }
                }
            }
            InsightsTab.HOUSEHOLD -> {
                item { PaidByCard(all, name, openFilter) }
                item { SharedPersonalCard(all, name, openFilter) }
                item {
                    PayerOwnershipCard(all.payerOwnership, name) { payer, own ->
                        openFilter(HistoryFilter.spending(payerId = payer, ownership = own))
                    }
                }
            }
            InsightsTab.PLANS -> {
                if (!hasBudget && !hasPlan) item { NoBudgetCard(openBudget) }
                if (report != null && hasBudget) item { BudgetPerformanceCard(report, pace, snapshot, openBudget) }
                if (report != null && hasPlan) item { AllocationCard(report, openBudget) }
                item { SavingsMovementsCard(all.trend, trendSelected) { trendSelected = it } }
                goalInsights?.let { gi ->
                    item { SavingsGoalsCard(gi, planning.goals.associate { it.id to it.name }) { id -> nav.navigate("goal/$id") } }
                }
                portfolio?.let { p -> item { PortfolioTotalsCard(p) { nav.navigate("investments") } } }
                fi?.let { f -> item { FiCard(f, state.settings.fiSettings) { nav.navigate("freedom") } } }
            }
        }
    }
}

/** The four parts of the month view. Each answers one question, so no tab needs a long scroll. */
internal enum class InsightsTab { OVERVIEW, CATEGORIES, HOUSEHOLD, PLANS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InsightsTabs(tab: InsightsTab, onTab: (InsightsTab) -> Unit) {
    SecondaryTabRow(tab.ordinal, containerColor = MaterialTheme.colorScheme.background) {
        InsightsTab.entries.forEach { t ->
            Tab(
                selected = t == tab, onClick = { onTab(t) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    stringResource(when (t) {
                        InsightsTab.OVERVIEW -> R.string.insights_jump_overview
                        InsightsTab.CATEGORIES -> R.string.categories
                        InsightsTab.HOUSEHOLD -> R.string.household
                        InsightsTab.PLANS -> R.string.insights_tab_plans
                    }),
                    Modifier.padding(horizontal = 4.dp, vertical = 14.dp), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp),
                )
            }
        }
    }
}

@Composable
private fun InsightsTitle(onReview: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tab_insights), Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (onReview != null) LinkButton(stringResource(R.string.review_open), onReview)
    }
}

/** The Plans tab before a budget exists: one line and one button. */
@Composable
private fun NoBudgetCard(onOpen: () -> Unit) {
    SectionCard(title = stringResource(R.string.budget_performance), icon = Icons.Filled.TrackChanges,
        action = stringResource(R.string.create_budget), onAction = onOpen) {
        Text(stringResource(R.string.budget_empty_short), style = MaterialTheme.typography.bodyMedium)
    }
}

internal enum class InsightsMode { WEEK, MONTH, QUARTER, YEAR }

@Composable
internal fun PeriodSwitcher(mode: InsightsMode, onMode: (InsightsMode) -> Unit) {
    val labels = listOf(R.string.period_week, R.string.period_month, R.string.period_quarter, R.string.period_year)
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        InsightsMode.entries.forEachIndexed { i, m ->
            SegmentedButton(
                selected = m == mode, onClick = { onMode(m) },
                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, InsightsMode.entries.size),
                icon = {},
            ) { Text(stringResource(labels[i]), maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp)) }
        }
    }
}

/** Week, Quarter and Year views. Quarter and year follow the month selected below, so moving months moves them too. */
@Composable
private fun OtherPeriodInsights(vm: MainViewModel, state: AppState.Ready, nav: NavController, mode: InsightsMode, month: YearMonth, onMode: (InsightsMode) -> Unit) {
    val snapshot = state.snapshot
    val today = java.time.LocalDate.now(com.baytna.domain.time.CAIRO)
    val span = when (mode) {
        InsightsMode.QUARTER -> com.baytna.domain.finance.ReviewSpan.quarterOf(month)
        InsightsMode.YEAR -> com.baytna.domain.finance.ReviewSpan.year(month.year)
        else -> null
    }
    val cards = span?.let { rememberPeriodReviewCards(vm, state, it, nav) } ?: emptyList()
    val thisWeek = remember(snapshot, today) { com.baytna.domain.finance.WeekCalculator.summarize(snapshot.spendableLedger, com.baytna.domain.finance.Weeks.of(today)) }
    val lastWeek = remember(snapshot, today) { com.baytna.domain.finance.WeekCalculator.summarize(snapshot.spendableLedger, com.baytna.domain.finance.Weeks.lastComplete(today)) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column {
                InsightsTitle(onReview = null)
                PeriodSwitcher(mode, onMode)
                if (span != null) {
                    Spacer(Modifier.height(8.dp))
                    MonthSelector(month, vm::setMonth, starts = state.monthStarts)
                    Text(spanTitle(span), Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
            }
        }
        if (mode == InsightsMode.WEEK) {
            item { WeekCheckInCard(thisWeek, partial = true) }
            item { WeekCheckInCard(lastWeek) }
        }
        cards.forEach { card -> item { card() } }
    }
}

/**
 * "How did we do?": what is left over, the three figures behind it, and how they moved. The full working, the ratios
 * and the comparison are one tap away. Every figure comes from [AdvancedInsights.summary]; nothing is computed here.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun OverviewCard(all: AdvancedInsights, details: Boolean, onDetails: (Boolean) -> Unit) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val s = all.summary
    // Without a Savings account there are no savings movements, so what is left is simply net cash flow.
    val result = if (all.savingsTracked) s.remainingAfterSavings else s.netCashFlow
    val title = stringResource(if (all.savingsTracked) R.string.remaining_after_savings else R.string.net_cash_flow)
    val how = stringResource(R.string.how_worked_out)
    SectionCard(Modifier.clickable(onClickLabel = how) { onDetails(true) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, Icons.Filled.BarChart, modifier = Modifier.weight(1f))
            if (all.inProgress) StatusTag(stringResource(R.string.month_in_progress), Tone.NEUTRAL, icon = Icons.Filled.Schedule)
            IconButton(onClick = { onDetails(true) }) {
                Icon(Icons.Outlined.Info, how, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HeroAmount(money(result, signed = true), color = netColor(result))
        // The income bar split into spent, saved and left. Only when the parts really add up to the income.
        if (s.income.isPositive && !result.isNegative && !s.netSavingsMovement.isNegative && !s.expenses.isNegative) {
            Spacer(Modifier.height(8.dp))
            SegmentedBar(listOf(
                s.expenses.minor to finance.expense,
                (if (all.savingsTracked) s.netSavingsMovement.minor else 0L) to finance.transfer,
                result.minor to finance.income,
            ))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniFigure(Icons.Filled.ArrowDownward, stringResource(R.string.income), shortAmount(s.income), finance.income, Modifier.weight(1f))
            MiniFigure(Icons.Filled.ArrowUpward, stringResource(R.string.expenses), shortAmount(s.expenses), finance.expense, Modifier.weight(1f))
            if (all.savingsTracked) {
                MiniFigure(Icons.Filled.Savings, stringResource(R.string.review_saved), shortAmount(s.netSavingsMovement), finance.transfer, Modifier.weight(1f))
            }
        }
        val comparison = all.comparison
        val previous = all.previous
        val changes = listOfNotNull(
            comparison?.incomeChangePercent?.let { stringResource(R.string.income) to it },
            comparison?.expensesChangePercent?.let { stringResource(R.string.expenses) to it },
        )
        if (previous != null && changes.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            // Neutral on purpose: more or less is not good or bad by itself.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                changes.forEach { (label, percent) ->
                    StatusTag(label + " " + signedPercent(percent, locale), Tone.NEUTRAL, icon = when {
                        percent > 0 -> Icons.AutoMirrored.Filled.TrendingUp
                        percent < 0 -> Icons.AutoMirrored.Filled.TrendingDown
                        else -> Icons.AutoMirrored.Filled.TrendingFlat
                    })
                }
            }
            Caption(stringResource(R.string.insights_compared_with, Fmt.monthTitle(previous.month, locale)))
        }
    }
    if (details) DetailsSheet(how, onDismiss = { onDetails(false) }) { OverviewDetails(all) }
}

/** Every step from income to what is left, then the ratios, then this month against the one before. */
@Composable
internal fun OverviewDetails(all: AdvancedInsights) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val s = all.summary
    StatLine(stringResource(R.string.income), money(s.income, signed = true), finance.income)
    StatLine(stringResource(R.string.expenses), money(-s.expenses, signed = true), finance.expense)
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    StatLine(stringResource(R.string.net_cash_flow), money(s.netCashFlow, signed = true), netColor(s.netCashFlow), bold = true)
    Caption(stringResource(R.string.net_cash_flow_def))
    if (all.savingsTracked) {
        Spacer(Modifier.height(8.dp))
        StatLine(stringResource(R.string.moved_into_savings), money(-s.savings.movedIn, signed = true), finance.transfer)
        if (s.savings.takenOut.isPositive) {
            StatLine(stringResource(R.string.taken_from_savings), money(s.savings.takenOut, signed = true), finance.transfer)
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        StatLine(stringResource(R.string.remaining_after_savings), money(s.remainingAfterSavings, signed = true),
            netColor(s.remainingAfterSavings), bold = true)
        Caption(stringResource(R.string.remaining_explainer))
    }
    Spacer(Modifier.height(12.dp))
    val expenseRatio = s.expenseRatioTenths
    if (expenseRatio != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RatioFigure(stringResource(R.string.expense_ratio), tenthsPercent(expenseRatio, locale), Modifier.weight(1f))
            val transferRate = s.savingsTransferRateTenths
            if (all.savingsTracked && transferRate != null) {
                RatioFigure(stringResource(R.string.savings_transfer_rate), tenthsPercent(transferRate, locale), Modifier.weight(1f))
            } else Spacer(Modifier.weight(1f))
        }
        Caption(stringResource(if (all.savingsTracked) R.string.ratio_defs else R.string.ratio_defs_expense))
    } else {
        Caption(stringResource(R.string.ratios_need_income))
    }
    Spacer(Modifier.height(12.dp))
    val comparison = all.comparison
    val previous = all.previous
    if (comparison != null && previous != null) {
        ChangeLine(stringResource(R.string.vs_previous_income), comparison.incomeChangePercent, comparison.incomeDifference,
            s.income, previous.flow.income, stringResource(R.string.income_lower), locale)
        ChangeLine(stringResource(R.string.vs_previous_expenses), comparison.expensesChangePercent, comparison.expensesDifference,
            s.expenses, previous.flow.expenses, stringResource(R.string.expenses_lower), locale)
        if (all.inProgress) Caption(stringResource(R.string.compare_in_progress))
    } else {
        Caption(stringResource(R.string.compare_no_previous))
    }
}

@Composable
private fun RatioFigure(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(10.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
    SectionCard(title = stringResource(R.string.what_stands_out), icon = Icons.Filled.AutoAwesome,
        info = { Text(stringResource(R.string.observations_caption)) }) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        ObservationList(if (expanded) observations else observations.take(OBSERVATION_PREVIEW), snapshot, onTap)
        if (observations.size > OBSERVATION_PREVIEW) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) stringResource(R.string.show_fewer)
                    else stringResource(R.string.show_more_count, observations.size - OBSERVATION_PREVIEW))
            }
        }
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
    SectionCard(title = stringResource(R.string.spending_by_category), icon = Icons.Filled.DonutLarge, info = {
        Text(stringResource(R.string.category_share_caption))
        if (!trends.hasPreviousData) Caption(stringResource(R.string.category_trends_no_previous))
    }) {
        val spending = trends.rows.filter { it.current.isPositive }
        if (spending.isEmpty()) {
            Text(stringResource(R.string.no_spending_yet))
            if (!trends.hasPreviousData) return@SectionCard
        }
        val fallback = MaterialTheme.colorScheme.primary
        if (spending.isNotEmpty()) CategoryShareBar(trends.sorted(CategoryTrendSort.AMOUNT).filter { it.current.isPositive }, snapshot)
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
        }
        var showAll by rememberSaveable { mutableStateOf(false) }
        val rows = trends.sorted(sort)
        (if (showAll) rows else rows.take(CATEGORY_PREVIEW)).forEach { row ->
            val cat = row.categoryId?.let { snapshot.categoriesById[it] }
            val color = cat?.colorValue() ?: fallback
            val change = when (row.direction) {
                ChangeDirection.NEW -> stringResource(R.string.trend_new)
                ChangeDirection.STOPPED -> stringResource(R.string.trend_stopped)
                else -> row.changePercent?.takeIf { it != 0 }?.let { arrow(it) + signedPercent(it, locale) } ?: ""
            }
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onCategory(row.categoryId) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconBadge(CategoryIcons.of(cat?.icon ?: "other"), color, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cat?.displayName() ?: stringResource(R.string.uncategorized), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        Text(money(row.current), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (row.share != null) Bar(row.share!! / 100f, color, Modifier.padding(vertical = 2.dp))
                    // Neutral colour on purpose: a rise or a fall is not good or bad without context.
                    val shown = if (sort == CategoryTrendSort.AMOUNT) change
                        else stringResource(R.string.trend_was, money(row.previous), money(row.difference, signed = true))
                    Row {
                        Text(if (trends.hasPreviousData) shown else "", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(row.share?.let { percentText(it, locale) } ?: "", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (rows.size > CATEGORY_PREVIEW) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) stringResource(R.string.show_fewer) else stringResource(R.string.show_all_count, rows.size))
            }
        }
    }
}

private const val CATEGORY_PREVIEW = 5

/** One colour per member or class, in the same order on every household card. */
@Composable
private fun householdPalette(): List<Color> = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
    LocalFinanceColors.current.transfer, MaterialTheme.colorScheme.secondary)

/** Who paid, not who the expense belongs to. */
@Composable
private fun PaidByCard(all: AdvancedInsights, name: (String) -> String, openFilter: (HistoryFilter) -> Unit) {
    val locale = currentLocale()
    val insights = all.period
    val palette = householdPalette()
    SectionCard(title = stringResource(R.string.by_payer), icon = Icons.Filled.Groups,
        info = { Text(stringResource(R.string.payer_caption, money(insights.payerTotal))) }) {
        if (insights.payers.isEmpty()) {
            Text(stringResource(R.string.no_spending_yet))
        } else {
            SegmentedBar(insights.payers.mapIndexed { i, p -> p.amount.minor to palette[i % palette.size] })
            Spacer(Modifier.height(8.dp))
            insights.payers.forEachIndexed { i, p ->
                Box(Modifier.clickable(role = Role.Button) { openFilter(HistoryFilter.spending(payerId = p.userId)) }.padding(vertical = 8.dp)) {
                    AmountShareRow(name(p.userId), money(p.amount), p.percent, locale, dot = palette[i % palette.size])
                }
            }
        }
    }
}

/** How spending is classified. A reporting label only: both members see everything. */
@Composable
private fun SharedPersonalCard(all: AdvancedInsights, name: (String) -> String, openFilter: (HistoryFilter) -> Unit) {
    val locale = currentLocale()
    val o = all.period.ownership
    val palette = householdPalette()
    SectionCard(title = stringResource(R.string.shared_vs_personal), icon = Icons.Filled.DonutLarge,
        info = { Text(stringResource(R.string.personal_visible_note)) }) {
        if (!o.total.isPositive) {
            Text(stringResource(R.string.no_spending_yet))
        } else {
            SegmentedBar(listOf(o.shared.minor to palette[0]) +
                o.personal.mapIndexed { i, p -> p.amount.minor to palette[(i + 1) % palette.size] })
            Spacer(Modifier.height(8.dp))
            Box(Modifier.clickable(role = Role.Button) { openFilter(HistoryFilter.spending(ownership = Ownership.SHARED)) }.padding(vertical = 8.dp)) {
                AmountShareRow(stringResource(R.string.shared), money(o.shared), o.sharedPercent, locale, dot = palette[0])
            }
            o.personal.forEachIndexed { i, p ->
                Box(Modifier.padding(vertical = 8.dp)) {
                    AmountShareRow(stringResource(R.string.personal_of_member, name(p.userId)), money(p.amount), p.percent, locale,
                        dot = palette[(i + 1) % palette.size])
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.ownership_total, money(o.total)), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * Chart A: income against expenses for six budget months on one scale. Savings transfers are not on this chart:
 * they move money between accounts and have their own chart. Missing months stay empty; a recorded month with no
 * activity shows a flat line on the baseline.
 */
@Composable
private fun TrendCard(trend: Trend, selected: Int, onSelect: (Int) -> Unit) {
    val months = trend.months
    val hasHistory = trend.hasHistory
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val fmt = remember(locale) { Fmt.dateFormat("MMM", locale) }
    SectionCard(title = stringResource(R.string.income_vs_expenses_trend), icon = Icons.Filled.Timeline,
        info = { Text(stringResource(R.string.trend_subtitle_ie)) }) {
        if (!hasHistory) {
            Caption(stringResource(R.string.trend_empty))
            return@SectionCard
        }
        val max = months.filter { it.hasData }.maxOfOrNull { maxOf(it.flow.income.minor, it.flow.expenses.minor) }?.coerceAtLeast(1) ?: 1
        val grid = MaterialTheme.colorScheme.outlineVariant
        val barArea = 120.dp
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
                    val spoken = when {
                        !m.hasData -> m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                        else -> stringResource(R.string.chart_month_desc, m.month.format(fmt), money(m.flow.income), money(m.flow.expenses)) +
                            ", " + stringResource(R.string.net_cash_flow) + " " + money(m.flow.net, signed = true)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { onSelect(i) }
                            .clearAndSetSemantics { contentDescription = spoken; role = Role.Tab; this.selected = isSel },
                    ) {
                        Row(Modifier.padding(top = 18.dp).height(barArea), verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            when {
                                !m.hasData -> Unit
                                m.isZeroActivity -> Box(Modifier.width(27.dp).height(2.dp).background(grid))
                                else -> {
                                    VBar(m.flow.income.minor, max, finance.income, 12.dp)
                                    VBar(m.flow.expenses.minor, max, finance.expense, 12.dp)
                                }
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(grid))
                        MonthLabel(m, isSel, fmt)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(stringResource(R.string.income), finance.income)
            Legend(stringResource(R.string.expenses), finance.expense)
        }
        Spacer(Modifier.height(8.dp))
        // Two rows, each opening its own sheet: the month that is selected, and how the months compare.
        var monthOpen by rememberSaveable { mutableStateOf(false) }
        var historyOpen by rememberSaveable { mutableStateOf(false) }
        val full = remember(locale) { Fmt.dateFormat("MMMM", locale) }
        val m = months.getOrNull(selected)
        if (m != null) {
            DetailRow(m.month.format(full), if (m.hasData) money(m.flow.net, signed = true) else stringResource(R.string.trend_no_data),
                if (m.hasData) netColor(m.flow.net) else MaterialTheme.colorScheme.onSurfaceVariant) { monthOpen = true }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        DetailRow(stringResource(R.string.history_row), "", MaterialTheme.colorScheme.onSurface) { historyOpen = true }
        if (monthOpen && m != null) {
            DetailsSheet(Fmt.monthTitle(m.month, locale), onDismiss = { monthOpen = false }) { SelectedMonthDetails(m, trend.savingsTracked) }
        }
        if (historyOpen) {
            DetailsSheet(stringResource(R.string.history_row), onDismiss = { historyOpen = false }) {
                Text(stringResource(R.string.net_trend), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NetChart(months, selected, onSelect)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    months.forEachIndexed { i, month ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { MonthLabel(month, i == selected, fmt) }
                    }
                }
                HistorySummary(trend, fmt)
            }
        }
    }
}

/** A row that opens more: label, an optional value, and a chevron. */
@Composable
private fun DetailRow(label: String, value: String, color: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MonthLabel(m: TrendMonth, selected: Boolean, fmt: DateTimeFormatter) {
    Text(
        m.month.format(fmt), style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        color = if (m.hasData) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
        modifier = Modifier.heightIn(min = 20.dp).padding(top = 4.dp),
    )
}

/**
 * The selected month in full: cash flow, savings movements, what remains and the ratios. Missing, empty and
 * in-progress months each say so instead of showing zeros.
 */
@Composable
internal fun SelectedMonthDetails(m: TrendMonth, savingsTracked: Boolean) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val s = m.summary
    when {
        !m.hasData -> Text(stringResource(R.string.trend_no_data))
        m.isZeroActivity && s.savings.isEmpty -> Text(stringResource(R.string.trend_zero))
    }
    if (m.hasData && !(m.isZeroActivity && s.savings.isEmpty)) {
        StatLine(stringResource(R.string.income), money(s.income, signed = true), finance.income)
        StatLine(stringResource(R.string.expenses), money(-s.expenses, signed = true), finance.expense)
        StatLine(stringResource(R.string.net_cash_flow), money(s.netCashFlow, signed = true), netColor(s.netCashFlow), bold = true)
        if (savingsTracked) {
            StatLine(stringResource(R.string.moved_into_savings), money(s.savings.movedIn), finance.transfer)
            StatLine(stringResource(R.string.taken_from_savings), money(s.savings.takenOut), finance.transfer)
            StatLine(stringResource(R.string.net_savings_movement), money(s.netSavingsMovement, signed = true), finance.transfer)
            StatLine(stringResource(R.string.remaining_after_savings), money(s.remainingAfterSavings, signed = true),
                netColor(s.remainingAfterSavings), bold = true)
        }
        val expense = s.expenseRatioTenths
        if (expense != null) {
            val parts = listOfNotNull(
                stringResource(R.string.expense_ratio) + " " + tenthsPercent(expense, locale),
                s.savingsTransferRateTenths?.takeIf { savingsTracked }?.let { stringResource(R.string.savings_transfer_rate) + " " + tenthsPercent(it, locale) },
                s.remainingRatioTenths?.takeIf { savingsTracked }?.let { stringResource(R.string.remaining_ratio) + " " + tenthsPercent(it, locale) },
            )
            Caption(parts.joinToString(" · "))
        } else {
            Caption(stringResource(R.string.ratios_need_income))
        }
        if (!s.savings.isEmpty) Caption(stringResource(R.string.savings_not_expenses_note))
    }
    if (m.inProgress) Caption(stringResource(R.string.trend_in_progress))
}

/**
 * Chart B: gross transfers into and out of Savings-type accounts per budget month. Moved in is a solid bar, taken
 * out an outlined bar, so the two read apart without colour. Never income or expenses. When no account is a
 * Savings account the movements cannot be identified, and the card says so instead of guessing.
 */
@Composable
private fun SavingsMovementsCard(trend: Trend, selected: Int, onSelect: (Int) -> Unit) {
    val months = trend.months
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val fmt = remember(locale) { Fmt.dateFormat("MMM", locale) }
    SectionCard(title = stringResource(R.string.savings_movements), icon = Icons.Filled.Savings, info = {
        Text(stringResource(R.string.savings_movements_helper))
        if (!trend.savingsTracked) Caption(stringResource(R.string.savings_untracked))
    }) {
        if (!trend.savingsTracked) {
            Text(stringResource(R.string.savings_untracked_short), style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }
        if (!trend.hasSavingsMovements) {
            Text(stringResource(R.string.savings_none_6m), style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }
        val max = months.filter { it.hasData }
            .maxOfOrNull { maxOf(it.savings.movedIn.minor, it.savings.takenOut.minor) }?.coerceAtLeast(1) ?: 1
        val grid = MaterialTheme.colorScheme.outlineVariant
        val color = finance.transfer
        val barArea = 90.dp
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(top = 18.dp).height(barArea), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(2) { Box(Modifier.fillMaxWidth().height(1.dp).background(grid.copy(alpha = 0.5f))) }
            }
            Text(money(Money(max)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                months.forEachIndexed { i, m ->
                    val isSel = i == selected
                    val spoken = if (m.hasData) {
                        stringResource(R.string.savings_month_desc, m.month.format(fmt), money(m.savings.movedIn), money(m.savings.takenOut))
                    } else m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { onSelect(i) }
                            .clearAndSetSemantics { contentDescription = spoken; role = Role.Tab; this.selected = isSel },
                    ) {
                        Row(Modifier.padding(top = 18.dp).height(barArea), verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (m.hasData) {
                                VBar(m.savings.movedIn.minor, max, color, 12.dp)
                                OutlinedVBar(m.savings.takenOut.minor, max, color, 12.dp)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(grid))
                        MonthLabel(m, isSel, fmt)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(stringResource(R.string.moved_into_savings), color)
            Legend(stringResource(R.string.taken_from_savings), color, outlined = true)
        }
        months.getOrNull(selected)?.let { m ->
            Spacer(Modifier.height(8.dp))
            Text(m.month.format(fmt) + if (!m.hasData) ": " + stringResource(R.string.trend_no_data) else "",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (m.hasData) {
                StatLine(stringResource(R.string.moved_into_savings), money(m.savings.movedIn), color)
                StatLine(stringResource(R.string.taken_from_savings), money(m.savings.takenOut), color)
                StatLine(stringResource(R.string.net_savings_movement), money(m.savings.net, signed = true), color, bold = true)
            }
        }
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

/** A bar that is never drawn for zero and never thinner than 3dp for a small but real amount. */
@Composable
private fun VBar(value: Long, max: Long, color: Color, width: androidx.compose.ui.unit.Dp = 10.dp) {
    if (value <= 0) {
        Spacer(Modifier.width(width))
        return
    }
    Box(
        Modifier.width(width).heightIn(min = 3.dp).fillMaxHeight(animatedFraction(value.toFloat() / max))
            .background(color, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
    )
}

/** Like [VBar], but drawn as an outline over a faint fill, so it reads apart from a solid bar without colour. */
@Composable
private fun OutlinedVBar(value: Long, max: Long, color: Color, width: androidx.compose.ui.unit.Dp = 10.dp) {
    if (value <= 0) {
        Spacer(Modifier.width(width))
        return
    }
    val shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
    Box(
        Modifier.width(width).heightIn(min = 3.dp).fillMaxHeight(animatedFraction(value.toFloat() / max))
            .background(color.copy(alpha = 0.18f), shape)
            .border(1.5.dp, color, shape),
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
internal fun Legend(label: String, color: Color, outlined: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val shape = RoundedCornerShape(2.dp)
        Box(
            if (outlined) Modifier.size(10.dp).background(color.copy(alpha = 0.18f), shape).border(1.5.dp, color, shape)
            else Modifier.size(10.dp).background(color, shape),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Spending by category as one 100% stacked bar in category colours. The ranked list under it carries the names,
 * amounts and shares, so there is no separate legend. Shares come from the domain and add up to 100%. Screen
 * readers get one sentence with every share instead of the drawing.
 */
@Composable
private fun CategoryShareBar(rows: List<CategoryTrendRow>, snapshot: HouseholdSnapshot) {
    val locale = currentLocale()
    val fallback = MaterialTheme.colorScheme.primary
    val uncategorized = stringResource(R.string.uncategorized)
    val parts = rows.map { r ->
        val cat = r.categoryId?.let { snapshot.categoriesById[it] }
        Triple(cat?.displayName() ?: uncategorized, r, cat?.colorValue() ?: fallback)
    }
    val spoken = parts.joinToString(", ") { (label, r, _) -> label + " " + (r.share?.let { percentText(it, locale) } ?: "") }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = spoken }) {
        Text(stringResource(R.string.category_total, money(Money(rows.sumOf { it.current.minor }))),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.clearAndSetSemantics { })
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).clearAndSetSemantics { }) {
            parts.filter { it.second.current.isPositive }.forEachIndexed { i, (_, r, c) ->
                if (i > 0) Spacer(Modifier.width(2.dp))
                Box(Modifier.weight(r.current.minor.toFloat()).fillMaxHeight().background(c))
            }
        }
    }
}
