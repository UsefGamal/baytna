package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baytna.app.R
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.netColor
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.BudgetReport
import com.baytna.domain.finance.CategoryTrendSort
import com.baytna.domain.finance.CategoryTrends
import com.baytna.domain.finance.ChangeDirection
import com.baytna.domain.finance.LargeExpense
import com.baytna.domain.finance.Observation
import com.baytna.domain.finance.ObservationTarget
import com.baytna.domain.finance.PaceStatus
import com.baytna.domain.finance.PayerOwnershipBreakdown
import com.baytna.domain.finance.SpendingPace
import com.baytna.domain.planning.GoalMonthStatus
import com.baytna.domain.planning.SavingsGoalInsights
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.Ownership
import java.text.NumberFormat
import java.util.Locale

/*
 * The newer Insights sections. Every figure arrives from the domain layer (AdvancedInsightsCalculator,
 * BudgetMath, BudgetInsights); these composables only format and lay it out.
 */

internal fun percentText(value: Int, locale: Locale): String =
    NumberFormat.getPercentInstance(locale).format(kotlin.math.abs(value) / 100.0)

/** "+12%" / "−18%" with a real minus sign, for changes. */
internal fun signedPercent(change: Int, locale: Locale): String =
    (if (change > 0) "+" else if (change < 0) "−" else "") + percentText(change, locale)

@Composable
internal fun categoryLabel(id: String?, snapshot: HouseholdSnapshot): String =
    id?.let { snapshot.categoriesById[it] }?.displayName() ?: stringResource(R.string.uncategorized)

/** One localized sentence per observation, always with the figures behind it. */
@Composable
fun observationText(o: Observation, snapshot: HouseholdSnapshot): String {
    val locale = currentLocale()
    return when (o) {
        is Observation.ExpensesChanged -> stringResource(
            if (o.percent > 0) R.string.obs_expenses_up else R.string.obs_expenses_down,
            percentText(o.percent, locale), money(o.current), money(o.previous),
        )
        is Observation.IncomeChanged -> stringResource(
            if (o.percent > 0) R.string.obs_income_up else R.string.obs_income_down,
            percentText(o.percent, locale), money(o.current), money(o.previous),
        )
        is Observation.CategoryIncrease -> stringResource(
            R.string.obs_category_up, categoryLabel(o.categoryId, snapshot), percentText(o.percent, locale), money(o.current), money(o.previous),
        )
        is Observation.CategoryDecrease -> stringResource(
            R.string.obs_category_down, categoryLabel(o.categoryId, snapshot), percentText(o.percent, locale), money(o.current), money(o.previous),
        )
        is Observation.TopCategory -> stringResource(
            R.string.obs_top_category, categoryLabel(o.categoryId, snapshot), money(o.amount), percentText(o.percent, locale),
        )
        is Observation.LargeSingleExpense -> stringResource(
            R.string.obs_large_expense, categoryLabel(o.categoryId, snapshot), money(o.amount), percentText(o.percent, locale),
        )
        is Observation.MostlyShared -> stringResource(R.string.obs_mostly_shared, percentText(o.percent, locale), money(o.shared))
        is Observation.Concentrated -> stringResource(
            R.string.obs_concentrated, o.categoryCount, percentText(o.percent, locale), money(o.amount),
        )
    }
}

/** A tappable list of observations. Used by Insights (all) and Home (the first one or two). */
@Composable
fun ObservationList(observations: List<Observation>, snapshot: HouseholdSnapshot, onTap: (ObservationTarget) -> Unit) {
    observations.forEachIndexed { i, o ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { onTap(o.target) }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(observationText(o, snapshot), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ObservationsCard(observations: List<Observation>, snapshot: HouseholdSnapshot, onTap: (ObservationTarget) -> Unit) {
    SectionCard(title = stringResource(R.string.observations_title)) {
        ObservationList(observations, snapshot, onTap)
        Caption(stringResource(R.string.observations_caption))
    }
}

/** Shown only when the selected month has a budget with category limits. Never shows 0% for a missing budget. */
@Composable
internal fun BudgetPerformanceCard(
    report: BudgetReport,
    pace: SpendingPace?,
    snapshot: HouseholdSnapshot,
    onOpenBudget: () -> Unit,
) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    SectionCard(title = stringResource(R.string.budget_performance)) {
        StatLine(stringResource(R.string.budget_allocated), money(report.totalAvailable), MaterialTheme.colorScheme.onSurface)
        StatLine(stringResource(R.string.budget_spent), money(report.totalActual), finance.expense)
        StatLine(stringResource(R.string.budget_remaining), money(report.totalRemaining), netColor(report.totalRemaining), bold = true)
        StatLine(stringResource(R.string.budget_utilization), Fmt.percent(report.percentUsed, locale), MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        BudgetProgress(report.percentUsed, BudgetMath.warningFor(report.totalActual, report.totalAvailable))
        pace?.let { PaceLine(it) }
        val over = report.lines.filter { it.warning == BudgetWarning.OVER_100 }
        val left = report.lines.filter { it.remaining.isPositive }.sortedByDescending { it.remaining.minor }
        if (over.isNotEmpty()) {
            SubHeading(stringResource(R.string.budget_over_limit))
            over.forEach { line ->
                LinkRow(categoryLabel(line.allocation.categoryId, snapshot), stringResource(R.string.budget_over_by, money(-line.remaining)),
                    finance.expense, onOpenBudget)
            }
        }
        if (left.isNotEmpty()) {
            SubHeading(stringResource(R.string.budget_with_remaining))
            left.take(5).forEach { line ->
                LinkRow(categoryLabel(line.allocation.categoryId, snapshot), stringResource(R.string.budget_left, money(line.remaining)),
                    MaterialTheme.colorScheme.onSurface, onOpenBudget)
            }
        }
        TextButton(onClick = onOpenBudget) { Text(stringResource(R.string.view_budget)) }
    }
}

/** Budget consumed against time elapsed; neutral wording, it states the pace and does not judge it. */
@Composable
internal fun PaceLine(pace: SpendingPace) {
    val locale = currentLocale()
    val res = when (pace.status) {
        PaceStatus.AHEAD -> R.string.pace_ahead
        PaceStatus.ON_PACE -> R.string.pace_on
        PaceStatus.BEHIND -> R.string.pace_behind
    }
    Text(
        stringResource(res, Fmt.percent(pace.consumedPercent, locale), Fmt.percent(pace.elapsedPercent.toLong(), locale)),
        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Zero-based plan: planned amounts only, kept apart from actual spending. */
@Composable
internal fun AllocationCard(report: BudgetReport, onOpenBudget: () -> Unit) {
    val plan = report.plan
    val finance = LocalFinanceColors.current
    SectionCard(title = stringResource(R.string.allocation_insights)) {
        StatLine(stringResource(R.string.planning_income), money(plan.planningIncome), MaterialTheme.colorScheme.onSurface)
        StatLine(stringResource(R.string.allocated_total), money(plan.totalAllocated), MaterialTheme.colorScheme.onSurface)
        if (plan.savingsAllocations.isPositive) {
            StatLine(stringResource(R.string.savings_allocations), money(plan.savingsAllocations), finance.income)
        }
        StatLine(stringResource(R.string.unallocated), money(plan.unallocated), netColor(plan.unallocated), bold = true)
        if (plan.isOverAllocated) Caption(stringResource(R.string.over_allocated))
        Caption(stringResource(R.string.allocation_caption))
        TextButton(onClick = onOpenBudget) { Text(stringResource(R.string.view_budget)) }
    }
}

@Composable
internal fun CategoryTrendsCard(trends: CategoryTrends, snapshot: HouseholdSnapshot, onCategory: (String?) -> Unit) {
    val locale = currentLocale()
    SectionCard(title = stringResource(R.string.category_trends)) {
        if (trends.rows.isEmpty()) {
            Text(stringResource(R.string.no_spending_yet))
            return@SectionCard
        }
        if (!trends.hasPreviousData) Caption(stringResource(R.string.category_trends_no_previous))
        var sortName by rememberSaveable { mutableStateOf(CategoryTrendSort.AMOUNT.name) }
        val sort = CategoryTrendSort.valueOf(sortName)
        if (trends.hasPreviousData) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        (if (showAll) rows else rows.take(TREND_PREVIEW)).forEach { row ->
            val cat = row.categoryId?.let { snapshot.categoriesById[it] }
            val change = when (row.direction) {
                ChangeDirection.NEW -> stringResource(R.string.trend_new)
                ChangeDirection.STOPPED -> stringResource(R.string.trend_stopped)
                else -> row.changePercent?.let { signedPercent(it, locale) } ?: ""
            }
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onCategory(row.categoryId) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(cat?.colorValue() ?: MaterialTheme.colorScheme.primary, CircleShape))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(cat?.displayName() ?: stringResource(R.string.uncategorized), style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (trends.hasPreviousData) {
                        Text(stringResource(R.string.trend_was, money(row.previous), money(row.difference, signed = true)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(money(row.current), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (trends.hasPreviousData) {
                    // Neutral colour on purpose: a rise or a fall is not good or bad without context.
                    Text(change, Modifier.width(64.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (rows.size > TREND_PREVIEW) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) stringResource(R.string.show_fewer) else stringResource(R.string.show_all_count, rows.size))
            }
        }
        Caption(stringResource(R.string.category_trends_caption))
    }
}

private const val TREND_PREVIEW = 6

@Composable
internal fun LargestExpensesCard(
    largest: List<LargeExpense>,
    snapshot: HouseholdSnapshot,
    onOpen: (String) -> Unit,
) {
    val locale = currentLocale()
    SectionCard(title = stringResource(R.string.largest_expenses)) {
        if (largest.isEmpty()) {
            Text(stringResource(R.string.largest_expenses_empty))
            return@SectionCard
        }
        var ten by rememberSaveable { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!ten, { ten = false }, label = { Text(stringResource(R.string.top_n, 5)) })
            FilterChip(ten, { ten = true }, label = { Text(stringResource(R.string.top_n, 10)) })
        }
        val tx = snapshot.transactions.associateBy { it.id }
        largest.take(if (ten) 10 else 5).forEach { e ->
            val note = tx[e.entryId]?.note?.takeIf { it.isNotBlank() }
            val details = listOfNotNull(
                Fmt.date(e.occurredAtEpochMs, locale),
                stringResource(R.string.paid_by, snapshot.membersById[e.paidByUserId]?.displayName ?: "?"),
                snapshot.accountsById[e.accountId]?.name,
            ).joinToString(" · ")
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(e.entryId) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(categoryLabel(e.categoryId, snapshot), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    note?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (e.refunded.isPositive) {
                        Text(stringResource(R.string.largest_refunded, money(e.gross), money(e.refunded)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(money(e.net), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    color = LocalFinanceColors.current.expense)
            }
        }
        Caption(stringResource(R.string.largest_caption))
    }
}

/**
 * Payer by classification. Each amount opens the matching transactions. The caption says plainly that this is
 * not a balance between members.
 */
@Composable
internal fun PayerOwnershipCard(
    breakdown: PayerOwnershipBreakdown,
    name: (String) -> String,
    onFilter: (payerId: String?, ownership: Ownership?) -> Unit,
) {
    SectionCard(title = stringResource(R.string.payer_by_ownership)) {
        if (breakdown.isEmpty) {
            Text(stringResource(R.string.no_spending_yet))
            return@SectionCard
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(stringResource(R.string.col_payer), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            HeaderCell(stringResource(R.string.shared))
            HeaderCell(stringResource(R.string.personal))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        breakdown.rows.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name(r.payerId), Modifier.weight(1f).clickable(role = Role.Button) { onFilter(r.payerId, null) }.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AmountCell(money(r.shared)) { onFilter(r.payerId, Ownership.SHARED) }
                AmountCell(money(r.personal)) { onFilter(r.payerId, Ownership.PERSONAL) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.col_total), Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold)
            AmountCell(money(breakdown.sharedTotal), bold = true) { onFilter(null, Ownership.SHARED) }
            AmountCell(money(breakdown.personalTotal), bold = true) { onFilter(null, Ownership.PERSONAL) }
        }
        Caption(stringResource(R.string.payer_by_ownership_caption))
    }
}

@Composable
private fun HeaderCell(text: String) {
    Text(text, Modifier.width(CELL_WIDTH), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AmountCell(text: String, bold: Boolean = false, onClick: () -> Unit) {
    Text(
        text, Modifier.width(CELL_WIDTH).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
    )
}

private val CELL_WIDTH = 104.dp

@Composable
private fun SubHeading(text: String) {
    Text(text, Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LinkRow(label: String, value: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** What went toward savings goals this budget month, and which goals are keeping pace. Never part of cash flow. */
@Composable
internal fun SavingsGoalsCard(
    insights: SavingsGoalInsights,
    names: Map<String, String>,
    onGoal: (String) -> Unit,
) {
    val finance = LocalFinanceColors.current
    SectionCard(title = stringResource(R.string.savings_goals)) {
        StatLine(stringResource(R.string.goals_put_aside_month), money(insights.contributed), finance.income, bold = true)
        if (insights.withdrawn.isPositive) {
            StatLine(stringResource(R.string.goals_taken_out_month), money(insights.withdrawn), finance.expense)
        }
        StatLine(stringResource(R.string.goals_total_saved), stringResource(R.string.saved_of_target,
            money(insights.totalSaved), money(insights.totalTarget)), MaterialTheme.colorScheme.onSurface)
        if (insights.goals.any { it.status != GoalMonthStatus.NO_DEADLINE && it.status != GoalMonthStatus.REACHED }) {
            Caption(stringResource(R.string.goals_on_track_count, insights.onTrack.size, insights.onTrack.size + insights.behind.size))
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
        insights.goals.forEach { g ->
            val (statusText, color) = when (g.status) {
                GoalMonthStatus.REACHED -> stringResource(R.string.goal_reached) to finance.income
                GoalMonthStatus.ON_TRACK -> stringResource(R.string.goal_on_track) to finance.income
                GoalMonthStatus.BEHIND -> (g.needed?.let { stringResource(R.string.goal_behind_needed, money(it)) }
                    ?: stringResource(R.string.goal_past_date)) to finance.expense
                GoalMonthStatus.NO_DEADLINE -> stringResource(R.string.goal_no_date) to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onGoal(g.goalId) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(names[g.goalId] ?: "", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = color)
                }
                Text(money(g.net, signed = true), fontWeight = FontWeight.SemiBold,
                    color = if (g.net.isNegative) finance.expense else MaterialTheme.colorScheme.onSurface)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Caption(stringResource(R.string.goals_not_expenses_note))
    }
}
