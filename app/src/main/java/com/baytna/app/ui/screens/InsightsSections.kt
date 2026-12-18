package com.baytna.app.ui.screens

import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.TrackChanges
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.IconBadge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import com.baytna.domain.money.Money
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
            val (icon, tint) = observationIcon(o, snapshot)
            IconBadge(icon, tint, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Text(observationText(o, snapshot), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A decorative icon for each observation: the category's own icon and colour where there is one. */
@Composable
private fun observationIcon(o: Observation, snapshot: HouseholdSnapshot): Pair<androidx.compose.ui.graphics.vector.ImageVector, androidx.compose.ui.graphics.Color> {
    val finance = LocalFinanceColors.current
    val primary = MaterialTheme.colorScheme.primary
    fun category(id: String?) = id?.let { snapshot.categoriesById[it] }.let { c ->
        CategoryIcons.of(c?.icon ?: "other") to (c?.colorValue() ?: primary)
    }
    return when (o) {
        is Observation.ExpensesChanged -> Icons.Filled.BarChart to finance.expense
        is Observation.IncomeChanged -> Icons.Filled.BarChart to finance.income
        is Observation.CategoryIncrease -> category(o.categoryId)
        is Observation.CategoryDecrease -> category(o.categoryId)
        is Observation.TopCategory -> category(o.categoryId)
        is Observation.LargeSingleExpense -> category(o.categoryId)
        is Observation.MostlyShared -> Icons.Filled.Groups to primary
        is Observation.Concentrated -> Icons.Filled.PieChart to primary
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
    SectionCard(title = stringResource(R.string.budget_performance), icon = Icons.Filled.TrackChanges) {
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
    SectionCard(title = stringResource(R.string.allocation_insights), icon = Icons.Filled.CalendarMonth) {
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
internal fun LargestExpensesCard(
    largest: List<LargeExpense>,
    topTotal: Money,
    topPercent: Int?,
    snapshot: HouseholdSnapshot,
    onOpen: (String) -> Unit,
) {
    val locale = currentLocale()
    SectionCard(title = stringResource(R.string.largest_expenses), icon = Icons.AutoMirrored.Filled.ReceiptLong) {
        if (largest.isEmpty()) {
            Text(stringResource(R.string.largest_expenses_empty))
            return@SectionCard
        }
        // Concentration of the top five, on the same net-of-refunds basis as total expenses.
        if (topPercent != null) {
            Text(stringResource(R.string.top_expenses_share, minOf(largest.size, LARGEST_PREVIEW), money(topTotal),
                percentText(topPercent, locale)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        // Top five up front; "Show all" lists every expense the domain ranked (up to ten), largest first.
        var showAll by rememberSaveable { mutableStateOf(false) }
        val tx = snapshot.transactions.associateBy { it.id }
        largest.take(if (showAll) largest.size else LARGEST_PREVIEW).forEach { e ->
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
                val cat = e.categoryId?.let { snapshot.categoriesById[it] }
                IconBadge(CategoryIcons.of(cat?.icon ?: "other"), cat?.colorValue() ?: MaterialTheme.colorScheme.primary, size = 36.dp)
                Spacer(Modifier.width(12.dp))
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
        if (largest.size > LARGEST_PREVIEW) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(if (showAll) stringResource(R.string.show_fewer) else stringResource(R.string.show_all_count, largest.size))
            }
        }
        Caption(stringResource(R.string.largest_caption))
    }
}

private const val LARGEST_PREVIEW = 5

/**
 * Payer by classification, shown as a tab of the household section. Each amount opens the matching transactions.
 * The caption says plainly that this is not a balance between members.
 */
@Composable
internal fun PayerOwnershipTable(
    breakdown: PayerOwnershipBreakdown,
    name: (String) -> String,
    onFilter: (payerId: String?, ownership: Ownership?) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (breakdown.isEmpty) {
            Text(stringResource(R.string.no_spending_yet))
            return@Column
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

/**
 * Savings goals: each goal's cumulative progress toward its target, and separately what its own contribution and
 * withdrawal records add up to in this budget month. A goal balance is never a monthly contribution, and goal
 * figures are never part of cash flow or savings-account movements.
 */
@Composable
internal fun SavingsGoalsCard(
    insights: SavingsGoalInsights,
    names: Map<String, String>,
    onGoal: (String) -> Unit,
) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    SectionCard(title = stringResource(R.string.savings_goals), icon = Icons.Filled.Savings) {
        if (insights.hasMonthActivity) {
            StatLine(stringResource(R.string.goals_month_contributions), money(insights.contributed), MaterialTheme.colorScheme.onSurface)
            StatLine(stringResource(R.string.goals_month_withdrawals), money(insights.withdrawn), MaterialTheme.colorScheme.onSurface)
            StatLine(stringResource(R.string.goals_month_net), money(insights.net, signed = true), MaterialTheme.colorScheme.onSurface, bold = true)
        } else {
            Caption(stringResource(R.string.goals_no_month_activity))
        }
        if (insights.goals.any { it.status != GoalMonthStatus.NO_DEADLINE && it.status != GoalMonthStatus.REACHED }) {
            Caption(stringResource(R.string.goals_on_track_count, insights.onTrack.size, insights.onTrack.size + insights.behind.size))
        }
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
        insights.goals.forEach { g ->
            val (statusText, color) = when (g.status) {
                GoalMonthStatus.REACHED -> stringResource(R.string.goal_reached) to finance.income
                GoalMonthStatus.ON_TRACK -> stringResource(R.string.goal_on_track) to finance.income
                GoalMonthStatus.BEHIND -> (g.needed?.let { stringResource(R.string.goal_behind_needed, money(it)) }
                    ?: stringResource(R.string.goal_past_date)) to finance.warning
                GoalMonthStatus.NO_DEADLINE -> stringResource(R.string.goal_no_date) to MaterialTheme.colorScheme.onSurfaceVariant
            }
            val progress = g.progressTenths
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onGoal(g.goalId) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(names[g.goalId] ?: "", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // Cumulative progress, not this month's activity.
                    Text(
                        if (g.target.isPositive) stringResource(R.string.saved_of_target, money(g.saved), money(g.target)) else money(g.saved),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    )
                    if (progress != null) {
                        Bar((progress / 1000f).coerceIn(0f, 1f), finance.transfer, Modifier.padding(vertical = 4.dp))
                        Text(stringResource(R.string.goal_progress_line, tenthsPercentText(progress, locale), money(g.remaining)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (g.movementsInMonth > 0) {
                        Text(stringResource(R.string.goal_month_activity, money(g.contributed), money(g.withdrawn)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = color)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Caption(stringResource(R.string.goals_not_expenses_note))
    }
}

internal fun tenthsPercentText(tenths: Long, locale: Locale): String = java.text.NumberFormat.getPercentInstance(locale).apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(tenths / 1000.0)
