package com.baytna.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baytna.app.R
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.house.LitIcon
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.money
import com.baytna.app.ui.netColor
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.toneColor
import com.baytna.app.ui.warningLabel
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.BudgetReport
import com.baytna.domain.finance.LargeExpense
import com.baytna.domain.finance.Observation
import com.baytna.domain.finance.ObservationTarget
import com.baytna.domain.finance.PaceStatus
import com.baytna.domain.finance.PayerOwnershipBreakdown
import com.baytna.domain.finance.SpendingPace
import com.baytna.domain.finance.SpendingRates
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.Ownership
import com.baytna.domain.money.Money
import com.baytna.domain.planning.GoalMonthStatus
import com.baytna.domain.planning.SavingsGoalInsights
import com.baytna.domain.time.Period
import java.text.NumberFormat
import java.time.LocalDate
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
            LitIcon(observationIcon(o, snapshot))
            Spacer(Modifier.width(12.dp))
            Text(observationText(o, snapshot), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(Ph.CaretRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A decorative icon for each observation: the category's own icon and colour where there is one. */
private fun observationIcon(o: Observation, snapshot: HouseholdSnapshot): androidx.compose.ui.graphics.vector.ImageVector {
    fun category(id: String?) = CategoryIcons.of(id?.let { snapshot.categoriesById[it] }?.icon ?: "other")
    return when (o) {
        is Observation.ExpensesChanged, is Observation.IncomeChanged -> Ph.ChartBar
        is Observation.CategoryIncrease -> category(o.categoryId)
        is Observation.CategoryDecrease -> category(o.categoryId)
        is Observation.TopCategory -> category(o.categoryId)
        is Observation.LargeSingleExpense -> category(o.categoryId)
        is Observation.MostlyShared -> Ph.UsersThree
        is Observation.Concentrated -> Ph.ChartPie
    }
}

@Composable
internal fun ObservationsCard(observations: List<Observation>, snapshot: HouseholdSnapshot, onTap: (ObservationTarget) -> Unit) {
    SectionCard(title = stringResource(R.string.observations_title)) {
        ObservationList(observations, snapshot, onTap)
        Caption(stringResource(R.string.observations_caption))
    }
}

private const val MAX_RATE_ROWS = 5

/**
 * Shown only when the selected month has a budget with category limits. Never shows 0% for a missing budget. In the month
 * in progress it says how long the money lasts; before there is a daily rate, and for other months, what is left.
 */
@Composable
internal fun BudgetPerformanceCard(
    report: BudgetReport,
    pace: SpendingPace?,
    rates: SpendingRates?,
    period: Period,
    today: LocalDate,
    snapshot: HouseholdSnapshot,
    onOpenBudget: () -> Unit,
) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val warning = BudgetMath.warningFor(report.totalActual, report.totalAvailable)
    val ahead = pace?.status == PaceStatus.AHEAD
    val tone = when {
        warning == BudgetWarning.OVER_100 -> Tone.BAD
        warning == BudgetWarning.AT_90 || ahead -> Tone.WARN
        else -> Tone.GOOD
    }
    val left = report.lines.filter { it.remaining.isPositive }.sortedByDescending { it.remaining.minor }
    SectionCard(title = stringResource(R.string.budget_performance), icon = Ph.Target, info = {
        StatLine(stringResource(R.string.budget_allocated), money(report.totalAvailable), MaterialTheme.colorScheme.onSurface)
        StatLine(stringResource(R.string.budget_spent), money(report.totalActual), finance.expense)
        StatLine(stringResource(R.string.budget_remaining), money(report.totalRemaining), netColor(report.totalRemaining), bold = true)
        pace?.let { PaceLine(it) }
        if (left.isNotEmpty()) {
            SubHeading(stringResource(R.string.budget_with_remaining))
            left.take(5).forEach { line ->
                StatLine(limitLabel(categoryLabel(line.allocation.categoryId, snapshot), line, snapshot), stringResource(R.string.budget_left, money(line.remaining)),
                    MaterialTheme.colorScheme.onSurface)
            }
        }
    }) {
        val rate = rates?.total
        if (rate != null) {
            Caption(stringResource(R.string.budget_spent_of, money(report.totalActual), money(report.totalAvailable)) + " · " +
                if (report.totalRemaining.isNegative) stringResource(R.string.budget_over_by, money(-report.totalRemaining))
                else stringResource(R.string.budget_left, money(report.totalRemaining)))
            SpendingWall(rate, period, today)
            SubHeading(stringResource(R.string.rate_each_category))
            rates.ranked().take(MAX_RATE_ROWS).forEachIndexed { i, (line, lineRate) ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpenBudget).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LitIcon(CategoryIcons.of(line.allocation.categoryId?.let { snapshot.categoriesById[it] }?.icon ?: "other"))
                    RateRow(limitLabel(categoryLabel(line.allocation.categoryId, snapshot), line, snapshot), lineRate, Modifier.weight(1f).padding(start = 12.dp))
                }
            }
        } else {
            HeroFigure(stringResource(R.string.budget_remaining), money(report.totalRemaining), netColor(report.totalRemaining)) {
                StatusTag(
                    when {
                        warning == BudgetWarning.OVER_100 || warning == BudgetWarning.AT_90 -> warningLabel(warning) ?: ""
                        ahead -> stringResource(R.string.budget_ahead)
                        else -> stringResource(R.string.budget_on_track)
                    },
                    tone,
                )
            }
            Spacer(Modifier.height(8.dp))
            MarkerBar(
                fraction = report.percentUsed / 100f, marker = pace?.let { it.elapsedPercent / 100f },
                fill = toneColor(tone), track = MaterialTheme.colorScheme.surfaceContainerHigh,
                markerColor = MaterialTheme.colorScheme.onSurface,
            )
            Caption(stringResource(R.string.budget_spent_of, money(report.totalActual), money(report.totalAvailable)) +
                " · " + Fmt.percent(report.percentUsed, locale))
            val over = report.lines.filter { it.warning == BudgetWarning.OVER_100 }
            if (over.isNotEmpty()) {
                SubHeading(stringResource(R.string.budget_over_limit))
                over.forEach { line ->
                    LinkRow(limitLabel(categoryLabel(line.allocation.categoryId, snapshot), line, snapshot), stringResource(R.string.budget_over_by, money(-line.remaining)),
                        finance.expense, onOpenBudget)
                }
            }
        }
        TextButton(onClick = onOpenBudget) { Text(stringResource(R.string.view_budget)) }
    }
}

/** The one large number of a card when the title does not name it: a small label with an optional tag, then the amount. */
@Composable
internal fun HeroFigure(label: String, value: String, color: Color, tag: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tag?.invoke()
    }
    HeroAmount(value, color = color)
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
    SectionCard(title = stringResource(R.string.allocation_insights), icon = Ph.CalendarDots,
        info = { Text(stringResource(R.string.allocation_caption)) }) {
        HeroFigure(stringResource(R.string.unallocated), money(plan.unallocated), netColor(plan.unallocated)) {
            if (plan.isOverAllocated) StatusTag(stringResource(R.string.plan_over_income), Tone.BAD)
        }
        if (plan.planningIncome.isPositive) {
            Bar((plan.totalAllocated.minor.toFloat() / plan.planningIncome.minor).coerceIn(0f, 1f),
                if (plan.isOverAllocated) toneColor(Tone.BAD) else MaterialTheme.colorScheme.primary, Modifier.padding(vertical = 4.dp))
        }
        StatLine(stringResource(R.string.planning_income), money(plan.planningIncome), MaterialTheme.colorScheme.onSurface)
        StatLine(stringResource(R.string.allocated_total), money(plan.totalAllocated), MaterialTheme.colorScheme.onSurface)
        if (plan.savingsAllocations.isPositive) {
            StatLine(stringResource(R.string.savings_allocations), money(plan.savingsAllocations), finance.income)
        }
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
    SectionCard(title = stringResource(R.string.largest_expenses), icon = Ph.Receipt,
        info = { Text(stringResource(R.string.largest_caption)) }) {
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
                LitIcon(CategoryIcons.of(cat?.icon ?: "other"))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(categoryLabel(e.categoryId, snapshot), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    note?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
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
    }
}

private const val LARGEST_PREVIEW = 5

/** Who paid, crossed with shared or personal. Each amount opens the matching transactions. Never a balance between members. */
@Composable
internal fun PayerOwnershipCard(
    breakdown: PayerOwnershipBreakdown,
    name: (String) -> String,
    onFilter: (payerId: String?, ownership: Ownership?) -> Unit,
) {
    SectionCard(title = stringResource(R.string.household_crossed), icon = Ph.GridFour,
        info = { Text(stringResource(R.string.payer_by_ownership_caption)) }) {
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
        text, Modifier.width(CELL_WIDTH).clickable(role = Role.Button, onClick = onClick).padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp),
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
    SectionCard(title = stringResource(R.string.savings_goals), icon = Ph.PiggyBank, info = {
        if (insights.hasMonthActivity) {
            StatLine(stringResource(R.string.goals_month_contributions), money(insights.contributed), MaterialTheme.colorScheme.onSurface)
            StatLine(stringResource(R.string.goals_month_withdrawals), money(insights.withdrawn), MaterialTheme.colorScheme.onSurface)
            StatLine(stringResource(R.string.goals_month_net), money(insights.net, signed = true), MaterialTheme.colorScheme.onSurface, bold = true)
        } else {
            Text(stringResource(R.string.goals_no_month_activity))
        }
        if (insights.goals.any { it.status != GoalMonthStatus.NO_DEADLINE && it.status != GoalMonthStatus.REACHED }) {
            Caption(stringResource(R.string.goals_on_track_count, insights.onTrack.size, insights.onTrack.size + insights.behind.size))
        }
        Caption(stringResource(R.string.goals_not_expenses_note))
    }) {
        insights.goals.forEach { g ->
            val progress = g.progressTenths
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onGoal(g.goalId) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(names[g.goalId] ?: "", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        when (g.status) {
                            GoalMonthStatus.REACHED -> StatusTag(stringResource(R.string.goal_reached), Tone.GOOD)
                            GoalMonthStatus.ON_TRACK -> StatusTag(stringResource(R.string.budget_on_track), Tone.GOOD)
                            GoalMonthStatus.BEHIND -> StatusTag(stringResource(R.string.goal_behind), Tone.WARN)
                            GoalMonthStatus.NO_DEADLINE -> Unit
                        }
                    }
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
                    if (g.status == GoalMonthStatus.BEHIND) {
                        Text(g.needed?.let { stringResource(R.string.goal_needs, money(it)) } ?: stringResource(R.string.goal_past_date),
                            style = MaterialTheme.typography.bodySmall, color = finance.warning)
                    }
                }
                Icon(Ph.CaretRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun tenthsPercentText(tenths: Long, locale: Locale): String = java.text.NumberFormat.getPercentInstance(locale).apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(tenths / 1000.0)
