package com.baytna.app.ui.screens

import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Schedule
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.InfoButton
import com.baytna.app.ui.SectionTitle
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.GoalContributionEntity
import com.baytna.app.data.db.SavingsGoalEntity
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.IconBadge
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.targetDate
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.yearlyKind
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.YearlyCostDates
import com.baytna.domain.planning.YearlyCostKind
import com.baytna.domain.planning.YearlyCostMonth
import com.baytna.domain.planning.YearlyCostStatus
import java.time.LocalDate

@Composable
private fun kindLabel(k: YearlyCostKind): String = stringResource(
    when (k) {
        YearlyCostKind.SCHOOL -> R.string.yearly_kind_school
        YearlyCostKind.RAMADAN -> R.string.yearly_kind_ramadan
        YearlyCostKind.EID_FITR -> R.string.yearly_kind_eid_fitr
        YearlyCostKind.EID_ADHA -> R.string.yearly_kind_eid_adha
        YearlyCostKind.CAR_INSURANCE -> R.string.yearly_kind_car
        YearlyCostKind.OTHER -> R.string.yearly_kind_other
    },
)

private fun kindIcon(k: YearlyCostKind): ImageVector = when (k) {
    YearlyCostKind.SCHOOL -> Icons.Filled.School
    YearlyCostKind.RAMADAN -> Icons.Filled.NightsStay
    YearlyCostKind.EID_FITR, YearlyCostKind.EID_ADHA -> Icons.Filled.Celebration
    YearlyCostKind.CAR_INSURANCE -> Icons.Filled.DirectionsCar
    YearlyCostKind.OTHER -> Icons.Filled.DateRange
}

/** "Due 1 Mar 2027", or "Around 8 Feb 2027" for a date that follows the moon. */
@Composable
private fun dueText(kind: YearlyCostKind, date: LocalDate): String =
    stringResource(if (kind.hijri != null) R.string.yearly_around else R.string.yearly_due_on, dateText(date))

/** What a new cost starts with: empty, or filled in from a recurring bill. */
private data class CostDraft(val name: String = "", val amount: Money? = null, val date: LocalDate? = null)

@Composable
fun YearlyCostsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf<CostDraft?>(null) }
    val today = today()
    val plan = remember(planning, state.monthStarts, today) { planning.yearlyPlan(today, state.monthStarts) }
    val bills = remember(planning) { planning.yearlyBillsWithoutPlan() }
    val names = planning.yearlyCosts.associate { it.id to it.name }
    SubScreen(stringResource(R.string.yearly_title), nav, actions = {
        IconButton(onClick = { draft = CostDraft() }) { Icon(Icons.Filled.Add, stringResource(R.string.yearly_add)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (plan.costs.isEmpty()) {
                item { EmptyState(stringResource(R.string.yearly_empty)) }
            } else {
                item {
                    SectionCard(title = stringResource(R.string.yearly_this_month), icon = Icons.Filled.Savings, info = { Text(stringResource(R.string.yearly_note)) }) {
                        if (plan.leftThisMonth.isPositive) {
                            HeroAmount(money(plan.leftThisMonth))
                            Muted(stringResource(R.string.yearly_still_to_set_aside, money(plan.monthShare)))
                        } else {
                            StatusTag(stringResource(R.string.yearly_month_done), Tone.GOOD)
                        }
                        Spacer(Modifier.height(8.dp))
                        StatLine(stringResource(R.string.yearly_total_label), money(plan.yearTotal), MaterialTheme.colorScheme.onSurface)
                    }
                }
                items(plan.costs, key = { it.id }) { c -> CostCard(c, names[c.id].orEmpty()) { nav.navigate("yearly/${c.id}") } }
            }
            if (bills.isNotEmpty()) item {
                SectionCard(title = stringResource(R.string.yearly_bills_title), icon = Icons.Filled.DateRange,
                    info = { Text(stringResource(R.string.yearly_bills_hint)) }) {
                    bills.forEach { b ->
                        val due = LocalDate.parse(b.nextDueDate)
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(b.name)
                                Muted(money(Money(b.amountMinor)) + " · " + dueText(YearlyCostKind.OTHER, due))
                            }
                            TextButton(onClick = { draft = CostDraft(b.name, Money(b.amountMinor), due) }) {
                                Text(stringResource(R.string.yearly_plan_bill))
                            }
                        }
                    }
                }
            }
            if (plan.costs.isNotEmpty()) item {
                SectionCard(title = stringResource(R.string.yearly_ahead_title), icon = Icons.Filled.BarChart,
                    info = { Text(stringResource(R.string.yearly_ahead_hint)) }) {
                    val top = plan.months.maxOf { it.setAside.minor }.coerceAtLeast(1)
                    plan.months.forEach { m -> MonthAheadRow(m, top, names) }
                }
            }
        }
    }
    draft?.let { CostDialog(vm, state, null, it) { draft = null } }
}

@Composable
private fun CostCard(c: YearlyCostStatus, name: String, onClick: () -> Unit) {
    SectionCard(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(kindIcon(c.kind), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Muted(dueText(c.kind, c.dueDate))
            }
            CostTag(c)
        }
        Spacer(Modifier.height(8.dp))
        CostProgress(c)
    }
}

/** Where a cost stands, in a word. */
@Composable
private fun CostTag(c: YearlyCostStatus) = when {
    c.isDue -> StatusTag(stringResource(R.string.yearly_tag_due), Tone.WARN)
    c.ready -> StatusTag(stringResource(R.string.yearly_tag_ready), Tone.GOOD)
    c.leftThisMonth.isPositive -> StatusTag(stringResource(R.string.plan_this_month), Tone.NEUTRAL, icon = Icons.Filled.Schedule)
    else -> StatusTag(stringResource(R.string.guide_done), Tone.GOOD)
}

@Composable
private fun CostProgress(c: YearlyCostStatus) {
    BudgetProgress(c.percent, BudgetWarning.NONE)
    Text(stringResource(R.string.saved_of_target, money(c.saved), money(c.cost)) + " · " + percentText(c.percent.toInt()),
        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
    when {
        c.isDue -> Text(stringResource(R.string.yearly_is_due), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        c.ready -> Unit
        c.leftThisMonth.isPositive -> Text(stringResource(R.string.yearly_left_this_month, money(c.leftThisMonth), c.monthsLeft),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        else -> Muted(stringResource(R.string.yearly_month_done))
    }
}

@Composable
private fun MonthAheadRow(m: YearlyCostMonth, top: Long, names: Map<String, String>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}) {
        Row {
            Text(Fmt.monthTitle(m.month, currentLocale()), Modifier.weight(1f))
            Text(money(m.setAside), fontWeight = FontWeight.SemiBold)
        }
        Box(
            Modifier.padding(vertical = 4.dp).fillMaxWidth().height(6.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(3.dp)),
        ) {
            Box(
                Modifier.fillMaxWidth(animatedFraction(m.setAside.minor.toFloat() / top)).height(6.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)),
            )
        }
        if (m.dueIds.isNotEmpty()) {
            Muted(stringResource(R.string.yearly_month_due, m.dueIds.map { names[it].orEmpty() }.distinct().joinToString(" · "), money(m.dueTotal)))
        }
    }
}

@Composable
fun YearlyCostDetailScreen(vm: MainViewModel, state: AppState.Ready, id: String, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val today = today()
    val plan = remember(planning, state.monthStarts, today) { planning.yearlyPlan(today, state.monthStarts) }
    val goal = planning.yearlyCosts.firstOrNull { it.id == id }
    val cost = plan.costs.firstOrNull { it.id == id }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<ContributionType?>(null) }
    var removing by remember { mutableStateOf<GoalContributionEntity?>(null) }
    SubScreen(goal?.name ?: stringResource(R.string.yearly_title), nav, actions = {
        if (goal != null) {
            IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.yearly_edit)) }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
        }
    }) {
        if (goal == null || cost == null) {
            EmptyState(stringResource(R.string.yearly_not_found))
            return@SubScreen
        }
        val movements = planning.contributionsByGoal[goal.id].orEmpty()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(dueText(cost.kind, cost.dueDate), kindIcon(cost.kind), modifier = Modifier.weight(1f))
                        if (cost.kind.hijri != null) InfoButton(goal.name) { Text(stringResource(R.string.yearly_hijri_hint)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    // Beside the amount, not the date, so large text does not cut the date off.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HeroAmount(money(cost.saved), Modifier.weight(1f))
                        CostTag(cost)
                    }
                    CostProgress(cost)
                    if (!cost.ready) Muted(stringResource(R.string.remaining_amount, money(cost.remaining)))
                    Spacer(Modifier.height(8.dp))
                    // The one filled button is what the cost needs next: saving, or closing it once it is saved or due.
                    val payFirst = cost.isDue || cost.ready
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val add = { moving = ContributionType.CONTRIBUTION }
                        val pay = { paying = true }
                        if (payFirst) Button(onClick = pay, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.yearly_mark_paid)) }
                        else Button(onClick = add, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.add_money)) }
                        if (payFirst) OutlinedButton(onClick = add, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.add_money)) }
                        else OutlinedButton(onClick = pay, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.yearly_mark_paid)) }
                    }
                    if (cost.saved.isPositive) {
                        TextButton(onClick = { moving = ContributionType.WITHDRAWAL }) { Text(stringResource(R.string.withdraw)) }
                    }
                }
            }
            item {
                Text(stringResource(R.string.history), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            if (movements.isEmpty()) item { EmptyState(stringResource(R.string.no_movements)) }
            items(movements, key = { it.id }) { c -> MovementRow(state, c) { removing = c } }
        }
    }
    if (goal != null && cost != null) {
        if (editing) CostDialog(vm, state, goal, CostDraft()) { editing = false }
        if (paying) PaidDialog(vm, state, goal, cost, today) { paying = false }
        moving?.let { type ->
            MovementDialog(vm, state, goal, type, suggested = cost.leftThisMonth.takeIf { type == ContributionType.CONTRIBUTION }) { moving = null }
        }
        if (deleting) {
            ConfirmDelete(stringResource(R.string.yearly_delete_q, goal.name), stringResource(R.string.delete_goal_body),
                onConfirm = { vm.launch(onSuccess = { nav.popBackStack() }) { deleteGoal(goal.id, goal.version) } },
                onDismiss = { deleting = false })
        }
        removing?.let { c ->
            ConfirmDelete(stringResource(R.string.delete_movement_q), stringResource(R.string.yearly_delete_movement_body),
                onConfirm = { vm.launch { deleteGoalMovement(c.id, c.version) } },
                onDismiss = { removing = null })
        }
    }
}

@Composable
private fun CostDialog(vm: MainViewModel, state: AppState.Ready, existing: SavingsGoalEntity?, draft: CostDraft, onDismiss: () -> Unit) {
    val labels = YearlyCostKind.entries.associateWith { kindLabel(it) }
    var kind by remember { mutableStateOf(existing?.yearlyKind() ?: YearlyCostKind.OTHER) }
    var name by remember { mutableStateOf(existing?.name ?: draft.name) }
    var amount by remember { mutableStateOf((existing?.let { Money(it.targetMinor) } ?: draft.amount)?.let { MoneyParser.toEditable(it) } ?: "") }
    var picked by remember { mutableStateOf(existing?.targetDate() ?: draft.date) }
    // A saved Ramadan or Eid keeps its date until it is marked as paid; a new one takes the next.
    val date = kind.hijri?.let { day -> existing?.targetDate()?.takeIf { existing?.yearlyKind() == kind } ?: YearlyCostDates.nextHijri(day, today()) } ?: picked
    val minor = MoneyParser.parse(amount)?.minor
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.yearly_add else R.string.yearly_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowChips {
                    YearlyCostKind.entries.forEach { k ->
                        FilterChip(kind == k, {
                            // Fill the name in from the kind, but never over a name someone typed.
                            if (name.isBlank() || name in labels.values) name = if (k == YearlyCostKind.OTHER) "" else labels.getValue(k)
                            kind = k
                        }, label = { Text(labels.getValue(k)) })
                    }
                }
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.yearly_name)) },
                    modifier = Modifier.fillMaxWidth())
                AmountField(amount, { amount = it }, stringResource(R.string.yearly_amount))
                if (kind.hijri != null && date != null) {
                    Text(dueText(kind, date))
                    Muted(stringResource(R.string.yearly_hijri_hint))
                } else {
                    DateField(stringResource(R.string.yearly_date), picked, { picked = it })
                    Muted(stringResource(R.string.yearly_repeats_hint))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && minor != null && minor > 0 && date != null, onClick = {
                onDismiss()
                vm.launch {
                    saveGoal(state.snapshot.household.id, existing?.id, existing?.version, name, minor ?: 0L, existing?.ownerUserId, date, icon = kind.key)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PaidDialog(vm: MainViewModel, state: AppState.Ready, goal: SavingsGoalEntity, cost: YearlyCostStatus, today: LocalDate, onDismiss: () -> Unit) {
    var next by remember { mutableStateOf(MoneyParser.toEditable(cost.cost)) }
    val minor = MoneyParser.parse(next)?.minor
    val nextDate = YearlyCostDates.nextAfterPayment(cost.kind, cost.dueDate, today)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.yearly_paid_q, goal.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.yearly_paid_body, dateText(nextDate)))
                AmountField(next, { next = it }, stringResource(R.string.yearly_next_amount))
                Muted(stringResource(R.string.yearly_paid_record_hint))
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0, onClick = {
                onDismiss()
                vm.launch { markYearlyCostPaid(goal.id, goal.version, minor ?: 0L, state.me.id) }
            }) { Text(stringResource(R.string.yearly_mark_paid)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
