package com.baytna.app.ui.screens

import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.SkipNext
import com.baytna.app.ui.toneColor
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material.icons.filled.Pause
import com.baytna.app.ui.InfoButton
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Savings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.IconBadge
import com.baytna.app.ui.MiniFigure
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.shortAmount
import com.baytna.domain.finance.CashFlowSummary
import com.baytna.domain.finance.HistoryFilter
import com.baytna.domain.model.LedgerEntry
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.compose.material.icons.automirrored.filled.EventNote
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import androidx.compose.foundation.layout.height
import com.baytna.app.R
import com.baytna.app.data.db.ActivityEntity
import com.baytna.app.data.db.GoalContributionEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.db.SavingsGoalEntity
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.RecurringInput
import com.baytna.app.data.repo.noonCairo
import com.baytna.app.ui.netColor
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.Routes
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.SwitchRow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.typeLabel
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.netCashFlowRateTenths
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.planning.CommitmentStatus
import com.baytna.domain.planning.CommitmentsSummary
import com.baytna.domain.planning.ContributionType
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.LinkedGoalMath
import com.baytna.domain.model.AccountType
import com.baytna.domain.planning.Recurrence
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

internal fun today(): LocalDate = LocalDate.now(CAIRO)

@Composable
internal fun dateText(d: LocalDate): String = Fmt.date(noonCairo(d), currentLocale())

@Composable
internal fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun AmountField(value: String, onChange: (String) -> Unit, label: String) {
    val parsed = if (value.isBlank()) null else MoneyParser.parse(value)
    OutlinedTextField(
        value, onChange, singleLine = true, isError = value.isNotBlank() && parsed == null,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        suffix = { Text(stringResource(R.string.currency_symbol)) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A button that opens a date picker. With [onClear], the date is optional. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateField(label: String, date: LocalDate?, onChange: (LocalDate) -> Unit, onClear: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.DateRange, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (date == null) label else "$label: ${dateText(date)}")
        }
        if (onClear != null && date != null) {
            TextButton(onClick = onClear) { Text(stringResource(R.string.clear)) }
        }
    }
    if (open) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: today()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text(stringResource(R.string.set_date)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(pickerState) }
    }
}

@Composable
internal fun ConfirmDelete(title: String, body: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------ savings goals

@Composable
fun SavingsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val today = today()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val gains = remember(holdings, state.snapshot.rates, state.snapshot.autoPriceRows) {
        accountGains(holdings, state.snapshot.rates, com.baytna.app.data.repo.stockPrices(state.snapshot.autoPriceRows))
    }
    if (creating) {
        GoalForm(vm, state, null) { creating = false }
        return
    }
    SubScreen(stringResource(R.string.savings_goals), nav, actions = {
        IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_goal)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(title = stringResource(R.string.total_saved), icon = Icons.Filled.Savings,
                    info = { Text(stringResource(R.string.savings_note)) }) {
                    val total = planning.goals.sumOf { planning.progress(it, today, state.snapshot.ledger, gains, state.monthStarts).current.minor }
                    HeroAmount(money(Money(total)))
                }
            }
            if (planning.goals.isEmpty()) item { EmptyState(stringResource(R.string.no_goals)) }
            items(planning.goals, key = { it.id }) { g ->
                GoalCard(g, planning.progress(g, today, state.snapshot.ledger, gains, state.monthStarts), state) { nav.navigate("goal/${g.id}") }
            }
        }
    }
}

@Composable
private fun GoalCard(goal: SavingsGoalEntity, p: com.baytna.domain.planning.GoalProgress, state: AppState.Ready, onClick: () -> Unit) {
    SectionCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(goal.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(Fmt.percent(p.percent, currentLocale()), fontWeight = FontWeight.SemiBold)
        }
        BudgetProgress(p.percent, BudgetWarning.NONE)
        Text(stringResource(R.string.saved_of_target, money(p.current), money(p.target)), style = MaterialTheme.typography.bodyMedium)
        PutInLine(p)
        GoalHints(goal, p, state)
    }
}

/** "You put in X, now worth Y" under a goal whose account holds investments, so a gain or loss is visible. */
@Composable
private fun PutInLine(p: com.baytna.domain.planning.GoalProgress) {
    val worth = p.worth ?: return
    val change = worth - p.saved
    Text(
        stringResource(R.string.goal_put_in_worth, money(p.saved), money(worth)) +
            if (change.minor != 0L) " (" + money(change, signed = true) + ")" else "",
        color = netColor(change),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun GoalHints(goal: SavingsGoalEntity, p: com.baytna.domain.planning.GoalProgress, state: AppState.Ready) {
    val locale = currentLocale()
    val owner = goal.ownerUserId?.let { state.snapshot.membersById[it]?.displayName }
    Muted(listOfNotNull(
        owner?.let { stringResource(R.string.personal_for, it) } ?: stringResource(R.string.shared),
        goal.linkedAccountId?.let { state.snapshot.accountsById[it]?.name }?.let { stringResource(R.string.goal_follows, it) },
        goal.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { stringResource(R.string.target_by, dateText(it)) },
    ).joinToString(" · "))
    when {
        p.reached -> StatusTag(stringResource(R.string.goal_reached), Tone.GOOD, Modifier.padding(top = 4.dp))
        else -> {
            p.neededPerMonth?.let { Muted(stringResource(R.string.needed_per_month, money(it))) }
            p.estimatedCompletion?.let { Muted(stringResource(R.string.estimated_completion, Fmt.monthTitle(it, locale))) }
        }
    }
}

@Composable
fun GoalDetailScreen(vm: MainViewModel, state: AppState.Ready, goalId: String, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val goal = planning.goals.firstOrNull { it.id == goalId }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<ContributionType?>(null) }
    var removing by remember { mutableStateOf<GoalContributionEntity?>(null) }
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val gains = remember(holdings, state.snapshot.rates, state.snapshot.autoPriceRows) {
        accountGains(holdings, state.snapshot.rates, com.baytna.app.data.repo.stockPrices(state.snapshot.autoPriceRows))
    }
    if (goal != null && editing) {
        GoalForm(vm, state, goal) { editing = false }
        return
    }
    SubScreen(goal?.name ?: stringResource(R.string.savings_goals), nav, actions = {
        if (goal != null) {
            IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.edit_goal)) }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
        }
    }) {
        if (goal == null) {
            EmptyState(stringResource(R.string.goal_not_found))
            return@SubScreen
        }
        val p = planning.progress(goal, today(), state.snapshot.ledger, gains, state.monthStarts)
        val linked = goal.linkedAccountId
        val movements = if (linked != null) emptyList() else planning.contributionsByGoal[goal.id].orEmpty()
        val transferIds = linked?.let { id -> LinkedGoalMath.transfers(state.snapshot.ledger, id, goal.createdAt).map { it.id }.toSet() }
        val transfers = transferIds?.let { ids -> state.snapshot.active.filter { it.id in ids }.sortedByDescending { it.occurredAt } }.orEmpty()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    Text(money(p.current), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.saved_of_target, money(p.current), money(p.target)))
                    BudgetProgress(p.percent, BudgetWarning.NONE)
                    PutInLine(p)
                    if (!p.reached) Muted(stringResource(R.string.remaining_amount, money(p.remaining)))
                    p.monthlyPace?.let { Muted(stringResource(R.string.monthly_pace, money(it))) }
                    GoalHints(goal, p, state)
                    if (linked != null) {
                        Muted(stringResource(R.string.goal_follows_note, state.snapshot.accountsById[linked]?.name ?: ""))
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { moving = ContributionType.CONTRIBUTION }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.add_money))
                        }
                        OutlinedButton(onClick = { moving = ContributionType.WITHDRAWAL }, enabled = p.saved.isPositive,
                            modifier = Modifier.weight(1f)) { Text(stringResource(R.string.withdraw)) }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.history), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                    if (linked != null) TextButton(onClick = {
                        nav.navigate(Routes.history(com.baytna.domain.finance.HistoryFilter(accountId = linked)))
                    }) { Text(stringResource(R.string.see_all)) }
                }
            }
            if (movements.isEmpty() && transfers.isEmpty()) item { EmptyState(stringResource(R.string.no_movements)) }
            items(transfers, key = { it.id }) { tx ->
                TransactionRow(tx, state.snapshot, showDate = true) { nav.navigate(Routes.editTransaction(id = tx.id)) }
            }
            items(movements, key = { it.id }) { c ->
                MovementRow(state, c) { removing = c }
            }
        }
    }
    if (goal != null) {
        moving?.let { type -> MovementDialog(vm, state, goal, type) { moving = null } }
        if (deleting) {
            ConfirmDelete(stringResource(R.string.delete_goal_q), stringResource(R.string.delete_goal_body),
                onConfirm = { vm.launch(onSuccess = { nav.popBackStack() }) { deleteGoal(goal.id, goal.version) } },
                onDismiss = { deleting = false })
        }
        removing?.let { c ->
            ConfirmDelete(stringResource(R.string.delete_movement_q), stringResource(R.string.delete_movement_body),
                onConfirm = { vm.launch { deleteGoalMovement(c.id, c.version) } },
                onDismiss = { removing = null })
        }
    }
}

/** Money put into or taken out of a goal or a yearly cost. */
@Composable
internal fun MovementRow(state: AppState.Ready, c: GoalContributionEntity, onDelete: () -> Unit) {
    val plus = c.type == ContributionType.CONTRIBUTION
    val finance = LocalFinanceColors.current
    ListItem(
        headlineContent = {
            Text(stringResource(if (plus) R.string.contribution else R.string.withdrawal) +
                (c.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""))
        },
        supportingContent = {
            Text(listOfNotNull(state.snapshot.membersById[c.memberId]?.displayName, Fmt.date(c.occurredAt, currentLocale())).joinToString(" · "))
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(money(if (plus) Money(c.amountMinor) else Money(-c.amountMinor), signed = true),
                    color = if (plus) finance.income else finance.expense, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
            }
        },
    )
}

@Composable
private fun GoalForm(vm: MainViewModel, state: AppState.Ready, existing: SavingsGoalEntity?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var target by remember { mutableStateOf(existing?.let { MoneyParser.toEditable(Money(it.targetMinor)) } ?: "") }
    var ownerId by remember { mutableStateOf(existing?.ownerUserId) }
    var targetDate by remember { mutableStateOf(existing?.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    var linkedId by remember { mutableStateOf(existing?.linkedAccountId) }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val taken = planning.goals.filter { it.id != existing?.id }.mapNotNull { it.linkedAccountId }.toSet()
    val savingsAccounts = state.snapshot.accounts.filter { it.isActive && it.type == AccountType.SAVINGS && it.id !in taken }
    val targetMinor = MoneyParser.parse(target)?.minor
    FormPage(
        title = stringResource(if (existing == null) R.string.add_goal else R.string.edit_goal),
        canSave = name.isNotBlank() && targetMinor != null && targetMinor > 0,
        onClose = onDismiss,
        onSave = {
            onDismiss()
            vm.launch {
                saveGoal(state.snapshot.household.id, existing?.id, existing?.version, name, targetMinor ?: 0L, ownerId, targetDate,
                    linkedAccountId = linkedId)
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.goal_name)) },
            modifier = Modifier.fillMaxWidth())
        AmountField(target, { target = it }, stringResource(R.string.target_amount))
        FlowChips {
            FilterChip(ownerId == null, { ownerId = null }, label = { Text(stringResource(R.string.shared)) })
            state.snapshot.members.forEach { m -> FilterChip(ownerId == m.id, { ownerId = m.id }, label = { Text(m.displayName) }) }
        }
        DateField(stringResource(R.string.target_date), targetDate, { targetDate = it }, onClear = { targetDate = null })
        if (savingsAccounts.isNotEmpty() || linkedId != null) {
            Text(stringResource(R.string.goal_money_from), style = MaterialTheme.typography.labelLarge)
            FlowChips {
                FilterChip(linkedId == null, { linkedId = null }, label = { Text(stringResource(R.string.goal_manual)) })
                savingsAccounts.forEach { a -> FilterChip(linkedId == a.id, { linkedId = a.id }, label = { Text(a.name) }) }
            }
            Muted(stringResource(if (linkedId == null) R.string.goal_manual_hint else R.string.goal_linked_hint))
        }
    }
}

@Composable
internal fun MovementDialog(
    vm: MainViewModel, state: AppState.Ready, goal: SavingsGoalEntity, type: ContributionType,
    suggested: Money? = null, onDismiss: () -> Unit,
) {
    var amount by remember { mutableStateOf(suggested?.takeIf { it.isPositive }?.let { MoneyParser.toEditable(it) } ?: "") }
    var note by remember { mutableStateOf("") }
    var memberId by remember { mutableStateOf(state.me.id) }
    var date by remember { mutableStateOf(today()) }
    val parsed = MoneyParser.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (type == ContributionType.CONTRIBUTION) R.string.add_money else R.string.withdraw)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, stringResource(R.string.amount))
                ChipRow {
                    state.snapshot.members.forEach { m -> FilterChip(memberId == m.id, { memberId = m.id }, label = { Text(m.displayName) }) }
                }
                DateField(stringResource(R.string.date), date, { date = it })
                OutlinedTextField(note, { note = it }, singleLine = true, label = { Text(stringResource(R.string.note)) },
                    modifier = Modifier.fillMaxWidth())
                Muted(stringResource(R.string.movement_note))
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null && parsed.isPositive, onClick = {
                onDismiss()
                val at = if (date == today()) System.currentTimeMillis() else noonCairo(date)
                vm.launch { addGoalMovement(goal.id, type, parsed ?: Money.ZERO, memberId, note, at) }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------ recurring

@Composable
private fun frequencyLabel(f: Frequency, interval: Int): String = if (interval <= 1) {
    stringResource(
        when (f) {
            Frequency.WEEKLY -> R.string.freq_weekly
            Frequency.MONTHLY -> R.string.freq_monthly
            Frequency.YEARLY -> R.string.freq_yearly
        },
    )
} else {
    stringResource(
        when (f) {
            Frequency.WEEKLY -> R.string.freq_every_n_weeks
            Frequency.MONTHLY -> R.string.freq_every_n_months
            Frequency.YEARLY -> R.string.freq_every_n_years
        },
        interval,
    )
}

@Composable
fun RecurringScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    var confirming by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    val today = today()
    val due = planning.dueBy(today.plusDays(3))
    val starts = state.monthStarts
    val bills = remember(planning, state.snapshot, today, starts) {
        planning.bills(state.snapshot, Period.month(budgetMonthOf(today, starts), starts), today)
    }
    val finance = LocalFinanceColors.current
    var tab by rememberSaveable { mutableStateOf(RecurringTab.MONTH) }
    if (creating || editing != null) {
        RuleForm(vm, state, editing) { creating = false; editing = null }
        return
    }
    SubScreen(stringResource(R.string.recurring), nav, actions = {
        IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_recurring)) }
    }) {
        SecondaryTabRow(tab.ordinal, containerColor = MaterialTheme.colorScheme.background) {
            RecurringTab.entries.forEach { t ->
                Tab(selected = t == tab, onClick = { tab = t }, text = {
                    Text(stringResource(if (t == RecurringTab.MONTH) R.string.plan_this_month else R.string.filter_all), maxLines = 1)
                })
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tab == RecurringTab.MONTH) {
                if (due.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.due_now)) }
                            InfoButton(stringResource(R.string.due_now)) { Text(stringResource(R.string.recurring_note)) }
                        }
                    }
                    items(due, key = { "due_" + it.id }) { r -> DueRow(vm, state, r, today) { confirming = r } }
                }
                if (!bills.isEmpty) item { CommitmentsCard(planning.rules, bills, today, hideRuleIds = due.map { it.id }.toSet()) }
                if (due.isEmpty() && bills.isEmpty) item {
                    EmptyState(stringResource(if (planning.rules.isEmpty()) R.string.no_recurring else R.string.recurring_month_empty))
                }
            } else {
                item {
                    SectionCard(title = stringResource(R.string.monthly_commitments), icon = Icons.Filled.CalendarMonth) {
                        val active = planning.rules.filter { it.isActive }
                        fun monthly(t: TransactionType) = Money(active.filter { it.type == t }
                            .sumOf { Recurrence.monthlyEquivalentMinor(it.amountMinor, it.frequency, it.interval) })
                        StatLine(stringResource(R.string.expected_income), money(monthly(TransactionType.INCOME)), finance.income)
                        StatLine(stringResource(R.string.expected_bills), money(monthly(TransactionType.EXPENSE)), finance.expense)
                    }
                }
                if (planning.rules.isEmpty()) item { EmptyState(stringResource(R.string.no_recurring)) }
                items(planning.rules, key = { it.id }) { r -> RuleRow(vm, state, r) { editing = r } }
            }
        }
    }
    confirming?.let { r -> ConfirmOccurrenceDialog(vm, state, r) { confirming = null } }
}

private enum class RecurringTab { MONTH, ALL }

/** One recurring item: what repeats, then when it is next due, with its amount and an on/off switch. */
@Composable
private fun RuleRow(vm: MainViewModel, state: AppState.Ready, r: RecurringRuleEntity, onClick: () -> Unit) {
    val finance = LocalFinanceColors.current
    val category = r.categoryId?.let { state.snapshot.categoriesById[it] }
    val next = LocalDate.parse(r.nextDueDate)
    val end = r.endDate?.let { LocalDate.parse(it) }
    val finished = end != null && next.isAfter(end)
    val payment = end?.let {
        val start = LocalDate.parse(r.startDate)
        val total = Recurrence.occurrenceNumber(start, r.frequency, r.interval, it)
        if (finished) stringResource(R.string.installments_done, total)
        else stringResource(R.string.installment_n_of, Recurrence.occurrenceNumber(start, r.frequency, r.interval, next), total)
    }
    ListItem(
        headlineContent = { Text(r.name) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(listOfNotNull(frequencyLabel(r.frequency, r.interval), category?.displayName(), transferRoute(state, r)).joinToString(" · "))
                val then = listOfNotNull(if (r.isActive) stringResource(R.string.next_on, dateText(next)) else null, payment)
                if (then.isNotEmpty()) Text(then.joinToString(" · "))
                if (!r.isActive && !finished) StatusTag(stringResource(R.string.paused), Tone.NEUTRAL, icon = Icons.Filled.Pause)
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(money(Money(r.amountMinor)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = when (r.type) {
                    TransactionType.INCOME -> finance.income
                    TransactionType.TRANSFER -> finance.transfer
                    else -> finance.expense
                })
                Switch(r.isActive, { on -> vm.launch { setRecurringActive(r.id, on, r.version) } },
                    Modifier.semantics { contentDescription = r.name })
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp))
}

/** "Cash → Savings" for a recurring transfer, null for income and expenses. */
@Composable
private fun transferRoute(state: AppState.Ready, r: RecurringRuleEntity): String? {
    if (r.type != TransactionType.TRANSFER) return null
    val byId = state.snapshot.accounts.associateBy { it.id }
    return stringResource(R.string.transfer_from_to, byId[r.accountId]?.name ?: "", byId[r.destinationAccountId]?.name ?: "")
}

/** A recurring item waiting for confirmation, with Confirm and Skip. Shared by the recurring list and Home. */
@Composable
fun DueRow(vm: MainViewModel, state: AppState.Ready, r: RecurringRuleEntity, today: LocalDate, onConfirm: () -> Unit) {
    val dueDate = LocalDate.parse(r.nextDueDate)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleSmall)
                Muted(listOf(transferRoute(state, r) ?: typeLabel(r.type), dateText(dueDate)).joinToString(" · "))
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(money(Money(r.amountMinor)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                when {
                    dueDate.isBefore(today) -> StatusTag(stringResource(R.string.card_overdue), Tone.BAD)
                    dueDate == today -> StatusTag(stringResource(R.string.today), Tone.WARN)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onConfirm, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.confirm_post)) }
            OutlinedButton(onClick = { vm.launch { skipRecurring(r.id, r.version) } }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.skip))
            }
        }
    }
}

/**
 * Recurring bills for one budget month: what is still owed, what was paid, and each occurrence with its status.
 * Built only from real recurring rules and the transactions they posted. With [limit], only the next open bills show.
 * [hideRuleIds] are listed above the card with Confirm buttons: Home leaves those rules out, and the full list leaves
 * out only the occurrence shown above. The totals always count everything.
 */
@Composable
fun CommitmentsCard(
    rules: List<RecurringRuleEntity>,
    summary: CommitmentsSummary,
    today: LocalDate,
    limit: Int? = null,
    hideRuleIds: Set<String> = emptySet(),
    onSeeAll: (() -> Unit)? = null,
) {
    val finance = LocalFinanceColors.current
    val byId = remember(rules) { rules.associateBy { it.id } }
    val counted = summary.occurrences.count { it.status != CommitmentStatus.SKIPPED }
    SectionCard {
        com.baytna.app.ui.SectionTitle(stringResource(R.string.upcoming_commitments), Icons.AutoMirrored.Filled.EventNote,
            stringResource(R.string.see_all).takeIf { onSeeAll != null }, onSeeAll)
        Spacer(Modifier.height(4.dp))
        if (limit == null) HeroFigure(stringResource(R.string.still_to_pay), money(Money(summary.remainingMinor)), MaterialTheme.colorScheme.onSurface)
        else StatLine(stringResource(R.string.still_to_pay), money(Money(summary.remainingMinor), whole = true),
            MaterialTheme.colorScheme.onSurface, bold = true)
        // Home shows the state as a tag; the full list on Recurring also has what was paid.
        if (limit == null) StatLine(stringResource(R.string.paid_so_far), money(Money(summary.paidMinor)), MaterialTheme.colorScheme.onSurface)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (summary.overdueCount > 0) StatusTag(stringResource(R.string.bills_overdue_count, summary.overdueCount), Tone.BAD)
            StatusTag(stringResource(R.string.bills_paid_count, summary.paidCount, counted),
                if (counted > 0 && summary.paidCount == counted) Tone.GOOD else Tone.NEUTRAL)
        }
        val shown = if (limit != null) summary.open.filter { it.ruleId !in hideRuleIds }.take(limit)
            else summary.occurrences.filterNot { it.isOpen && it.ruleId in hideRuleIds && byId[it.ruleId]?.nextDueDate == it.date.toString() }
        if (limit != null && summary.open.isEmpty()) Muted(stringResource(R.string.all_bills_paid))
        shown.forEach { o ->
            val name = byId[o.ruleId]?.name ?: ""
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    Muted(dateText(o.date))
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(money(Money(o.amountMinor), whole = limit != null), fontWeight = FontWeight.SemiBold,
                        color = if (o.isOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    when (o.status) {
                        CommitmentStatus.PAID -> StatusTag(stringResource(R.string.bill_paid), Tone.GOOD)
                        CommitmentStatus.SKIPPED -> StatusTag(stringResource(R.string.bill_skipped), Tone.NEUTRAL)
                        CommitmentStatus.OVERDUE -> StatusTag(stringResource(R.string.card_overdue), Tone.BAD)
                        CommitmentStatus.DUE_TODAY -> StatusTag(stringResource(R.string.today), Tone.WARN)
                        CommitmentStatus.UPCOMING -> Unit
                    }
                }
            }
        }
    }
}

/** Confirms the oldest open occurrence; the amount can be changed for bills that vary. */
@Composable
fun ConfirmOccurrenceDialog(vm: MainViewModel, state: AppState.Ready, rule: RecurringRuleEntity, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(MoneyParser.toEditable(Money(rule.amountMinor))) }
    val parsed = MoneyParser.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(rule.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.confirm_occurrence_body, dateText(LocalDate.parse(rule.nextDueDate))))
                AmountField(amount, { amount = it }, stringResource(R.string.amount))
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null && parsed.isPositive, onClick = {
                onDismiss()
                vm.launch { confirmRecurring(rule.id, rule.version, parsed, state.me.id) }
            }) { Text(stringResource(R.string.confirm_post)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun RuleForm(vm: MainViewModel, state: AppState.Ready, existing: RecurringRuleEntity?, onDismiss: () -> Unit) {
    val snapshot = state.snapshot
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: TransactionType.EXPENSE) }
    var amount by remember { mutableStateOf(existing?.let { MoneyParser.toEditable(Money(it.amountMinor)) } ?: "") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: snapshot.accounts.firstOrNull { it.isActive }?.id) }
    var destinationId by remember { mutableStateOf(existing?.destinationAccountId) }
    var categoryId by remember { mutableStateOf(existing?.categoryId) }
    var frequency by remember { mutableStateOf(existing?.frequency ?: Frequency.MONTHLY) }
    var interval by remember { mutableStateOf((existing?.interval ?: 1).toString()) }
    var start by remember { mutableStateOf(existing?.startDate?.let { LocalDate.parse(it) } ?: today()) }
    var payerId by remember { mutableStateOf(existing?.paidByUserId ?: state.me.id) }
    var personal by remember { mutableStateOf(existing?.ownership == Ownership.PERSONAL) }
    var ownerId by remember { mutableStateOf(existing?.personalOwnerUserId ?: state.me.id) }
    var deleting by remember { mutableStateOf(false) }
    // Installment plans: a set number of payments. Blank = repeats until stopped.
    var payments by remember {
        mutableStateOf(existing?.endDate?.let {
            Recurrence.occurrenceNumber(LocalDate.parse(existing.startDate), existing.frequency, existing.interval, LocalDate.parse(it)).toString()
        } ?: "")
    }
    val paymentsValue = payments.toIntOrNull()?.takeIf { it in 1..360 }
    val parsed = MoneyParser.parse(amount)
    val intervalValue = interval.toIntOrNull()?.takeIf { it in 1..99 }
    val catType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
    val categories = snapshot.categories.filter { it.type == catType && (it.isActive || it.id == categoryId) }
    if (categoryId != null && categories.none { it.id == categoryId }) categoryId = null
    val isTransfer = type == TransactionType.TRANSFER
    val accountChoices = snapshot.accounts.filter { it.isActive || it.id == accountId || it.id == destinationId }

    FormPage(
        title = stringResource(if (existing == null) R.string.add_recurring else R.string.edit_recurring),
        canSave = name.isNotBlank() && parsed != null && parsed.isPositive && accountId != null && intervalValue != null &&
            (payments.isBlank() || paymentsValue != null) &&
            (if (isTransfer) destinationId != null && destinationId != accountId else categoryId != null),
        onClose = onDismiss,
        onSave = {
            onDismiss()
            val isPersonal = personal && type == TransactionType.EXPENSE
            vm.launch {
                saveRecurring(
                    RecurringInput(
                        id = existing?.id, expectedVersion = existing?.version, name = name, type = type,
                        amount = parsed ?: Money.ZERO, accountId = accountId ?: "",
                        destinationAccountId = if (isTransfer) destinationId else null,
                        categoryId = if (isTransfer) null else categoryId,
                        paidByUserId = payerId, ownership = if (isPersonal) Ownership.PERSONAL else Ownership.SHARED,
                        personalOwnerUserId = if (isPersonal) ownerId else null, frequency = frequency,
                        interval = intervalValue ?: 1, startDate = start, paymentCount = paymentsValue,
                    ),
                )
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.recurring_name)) },
            placeholder = { Text(stringResource(R.string.recurring_name_hint)) }, modifier = Modifier.fillMaxWidth())
        ChipRow {
            listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER).forEach { t ->
                FilterChip(type == t, { type = t }, label = { Text(typeLabel(t)) })
            }
        }
        AmountField(amount, { amount = it }, stringResource(R.string.amount))
        Muted(stringResource(if (isTransfer) R.string.from_account else R.string.account))
        FlowChips {
            accountChoices.filter { it.isActive || it.id == accountId }.forEach { a ->
                FilterChip(accountId == a.id, { accountId = a.id }, label = { Text(a.name) })
            }
        }
        if (isTransfer) {
            Muted(stringResource(R.string.to_account))
            FlowChips {
                accountChoices.filter { it.id != accountId && (it.isActive || it.id == destinationId) }.forEach { a ->
                    FilterChip(destinationId == a.id, { destinationId = a.id }, label = { Text(a.name) })
                }
            }
            Muted(stringResource(R.string.transfers_excluded))
        } else {
            Muted(stringResource(R.string.category))
            FlowChips {
                categories.forEach { c -> FilterChip(categoryId == c.id, { categoryId = c.id }, label = { Text(c.displayName()) }) }
            }
        }
        Muted(stringResource(R.string.repeats))
        ChipRow {
            Frequency.entries.forEach { f -> FilterChip(frequency == f, { frequency = f }, label = { Text(frequencyLabel(f, 1)) }) }
        }
        DateField(stringResource(R.string.first_date), start, { start = it })
        MoreDetails(
            listOfNotNull(
                intervalValue?.let { frequencyLabel(frequency, it) },
                paymentsValue?.let { stringResource(R.string.installment_payments, it) },
                snapshot.membersById[payerId]?.displayName,
                if (personal && type == TransactionType.EXPENSE) stringResource(R.string.personal) else null,
            ).joinToString(" · "),
            // Save is off while one of these is wrong, so the field has to stay in sight.
            forceOpen = intervalValue == null || (payments.isNotBlank() && paymentsValue == null),
        ) {
            OutlinedTextField(interval, { interval = it.filter(Char::isDigit).take(2) }, singleLine = true,
                isError = intervalValue == null, label = { Text(stringResource(R.string.every_n)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(payments, { payments = it.filter(Char::isDigit).take(3) }, singleLine = true,
                isError = payments.isNotBlank() && paymentsValue == null,
                label = { Text(stringResource(R.string.installment_count)) },
                supportingText = {
                    Text(if (paymentsValue != null && parsed != null && parsed.isPositive)
                        stringResource(R.string.installment_total, money(Money(parsed.minor * paymentsValue)))
                    else stringResource(R.string.installment_count_hint))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Muted(stringResource(if (type == TransactionType.INCOME) R.string.received_by else R.string.paid_by_label))
            ChipRow {
                snapshot.members.forEach { m -> FilterChip(payerId == m.id, { payerId = m.id }, label = { Text(m.displayName) }) }
            }
            if (type == TransactionType.EXPENSE) {
                SwitchRow(stringResource(R.string.personal_expense), personal, { personal = it })
                if (personal) {
                    ChipRow {
                        snapshot.members.forEach { m -> FilterChip(ownerId == m.id, { ownerId = m.id }, label = { Text(m.displayName) }) }
                    }
                }
            }
        }
        if (existing != null) {
            TextButton(onClick = { deleting = true }) {
                Text(stringResource(R.string.delete_recurring), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (deleting && existing != null) {
        ConfirmDelete(stringResource(R.string.delete_recurring_q), stringResource(R.string.delete_recurring_body),
            onConfirm = { onDismiss(); vm.launch { deleteRecurring(existing.id, existing.version) } },
            onDismiss = { deleting = false })
    }
}

// ------------------------------------------------------------------ activity

@Composable
private fun entityLabel(a: ActivityEntity): String {
    val detailType = a.detail?.let { d -> TransactionType.entries.firstOrNull { it.name == d } }
    return when (a.entityType) {
        "transaction" -> if (detailType != null) typeLabel(detailType) else stringResource(R.string.ent_transaction)
        "recurring_rule" -> stringResource(R.string.ent_recurring)
        "savings_goal" -> stringResource(R.string.ent_goal)
        "goal_contribution" -> stringResource(if (a.detail == ContributionType.WITHDRAWAL.name) R.string.withdrawal else R.string.contribution)
        "account" -> stringResource(R.string.ent_account)
        "category" -> stringResource(R.string.ent_category)
        "budget" -> stringResource(R.string.ent_budget)
        "budget_allocation" -> stringResource(R.string.ent_budget_line)
        "member" -> stringResource(R.string.ent_member)
        "household" -> stringResource(R.string.ent_household)
        "debt" -> stringResource(R.string.ent_debt)
        "debt_payment" -> stringResource(R.string.debt_payment)
        "gameya" -> stringResource(R.string.ent_gameya)
        "exchange_rate" -> stringResource(R.string.ent_rate)
        "holding" -> stringResource(R.string.ent_holding)
        else -> a.entityType
    }
}

@Composable
private fun actionLabel(action: String): String = stringResource(
    when (action) {
        "CREATE" -> R.string.act_added
        "DELETE" -> R.string.act_deleted
        BaytnaRepository.ACTION_SKIP -> R.string.act_skipped
        else -> R.string.act_edited
    },
)

/** The same kind of change always has the same icon; the row's text names it too. */
private fun actionIcon(action: String): Pair<ImageVector, Tone> = when (action) {
    "CREATE" -> Icons.Filled.AddCircle to Tone.GOOD
    "DELETE" -> Icons.Filled.Delete to Tone.BAD
    BaytnaRepository.ACTION_SKIP -> Icons.Filled.SkipNext to Tone.NEUTRAL
    else -> Icons.Filled.Edit to Tone.NEUTRAL
}

@Composable
fun ActivityScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val locale = currentLocale()
    val snapshot = state.snapshot
    val byDay = remember(planning.activity) { planning.activity.groupBy { Fmt.localDate(it.createdAt) } }
    val timeFmt = remember(locale) { Fmt.dateFormat("HH:mm", locale) }
    SubScreen(stringResource(R.string.activity), nav) {
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            if (planning.activity.isEmpty()) item { EmptyState(stringResource(R.string.no_activity), Modifier.padding(16.dp)) }
            byDay.forEach { (day, rows) ->
                item(key = "day_$day") {
                    Text(Fmt.dayHeader(day, locale), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                items(rows, key = { it.id }) { a ->
                    val actor = a.actorMemberId?.let { snapshot.membersById[it]?.displayName } ?: stringResource(R.string.someone)
                    val label = a.label ?: when (a.entityType) {
                        "transaction" -> snapshot.transactions.firstOrNull { it.id == a.entityId }?.categoryId
                            ?.let { snapshot.categoriesById[it]?.displayName() }
                        "category" -> snapshot.categoriesById[a.entityId]?.displayName()
                        "exchange_rate" -> com.baytna.app.ui.currencyName(a.entityId)
                        else -> null
                    }
                    val (icon, tone) = actionIcon(a.action)
                    ListItem(
                        leadingContent = { Icon(icon, null, tint = toneColor(tone)) },
                        headlineContent = { Text("$actor · ${actionLabel(a.action)} ${entityLabel(a)}") },
                        supportingContent = {
                            Text(listOfNotNull(
                                Instant.ofEpochMilli(a.createdAt).atZone(CAIRO).format(timeFmt),
                                a.amountMinor?.let { money(Money(it)) },
                                label,
                            ).joinToString(" · "))
                        },
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ reports

@Composable
fun ReportsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val gains = remember(holdings, state.snapshot.rates, state.snapshot.autoPriceRows) {
        accountGains(holdings, state.snapshot.rates, com.baytna.app.data.repo.stockPrices(state.snapshot.autoPriceRows))
    }
    var year by remember { mutableStateOf(budgetMonthOf(today(), state.monthStarts).year) }
    val snapshot = state.snapshot
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    val starts = state.monthStarts
    val period = remember(year, starts) { Period.year(year, starts) }
    val ledger = remember(snapshot, period) { snapshot.spendableLedgerIn(period) }
    val total = remember(ledger) { CashFlowCalculator.summarize(ledger) }
    val monthLedgers = remember(snapshot, year, starts) {
        (1..12).map { m -> YearMonth.of(year, m) }.map { ym -> ym to snapshot.spendableLedgerIn(Period.month(ym, starts)) }
    }
    val months = remember(monthLedgers) { monthLedgers.map { (ym, l) -> ym to CashFlowCalculator.summarize(l) } }
    val byCategory = remember(ledger) { CashFlowCalculator.spendingByCategory(ledger) }
    val byPayer = remember(ledger) { CashFlowCalculator.spendingByPayer(ledger) }
    val yearText = remember(year, locale) { YearMonth.of(year, 1).format(Fmt.dateFormat("yyyy", locale)) }
    // A tapped category or payer shows its months; a tapped month opens that month's transactions.
    var opened by remember(year) { mutableStateOf<ReportBreakdown?>(null) }
    val openMonth: (YearMonth, HistoryFilter) -> Unit = { ym, filter ->
        opened = null
        vm.setMonth(ym)
        nav.navigate(Routes.history(filter))
    }

    SubScreen(stringResource(R.string.reports), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = { year-- }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_year))
                    }
                    Text(yearText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { year++ }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_year))
                    }
                }
            }
            item {
                YearSummaryCard(total, months.map { it.second })
            }
            item { YearMonthsCard(months) { openMonth(it, HistoryFilter()) } }
            item {
                val rows = byCategory.entries.filter { it.value.isPositive }.sortedByDescending { it.value.minor }.map { (id, amount) ->
                    val cat = id?.let { snapshot.categoriesById[it] }
                    ReportBreakdown(cat?.displayName() ?: stringResource(R.string.uncategorized), amount, cat?.colorValue() ?: MaterialTheme.colorScheme.primary,
                        CategoryIcons.of(cat?.icon ?: "other"), HistoryFilter.spendingIn(id)) { CashFlowCalculator.spendingByCategory(it)[id] ?: Money.ZERO }
                }
                BreakdownCard(stringResource(R.string.spending_by_category), Icons.Filled.DonutLarge, rows) { opened = it }
            }
            item {
                val rows = byPayer.entries.map { (id, amount) ->
                    ReportBreakdown(snapshot.membersById[id]?.displayName ?: "?", amount, MaterialTheme.colorScheme.primary, Icons.Filled.Person,
                        HistoryFilter.spending(payerId = id)) { CashFlowCalculator.spendingByPayer(it)[id] ?: Money.ZERO }
                }
                BreakdownCard(stringResource(R.string.by_payer), Icons.Filled.Groups, rows) { opened = it }
            }
            item {
                SectionCard(title = stringResource(R.string.savings_goals), icon = Icons.Filled.Savings) {
                    val inYear = planning.goals.flatMap { planning.movements(it, state.snapshot.ledger) }
                        .filter { !it.date.isBefore(period.startDate) && !it.date.isAfter(period.endDateInclusive) }
                    val added = inYear.filter { it.type == ContributionType.CONTRIBUTION }.sumOf { it.amount.minor }
                    val taken = inYear.filter { it.type == ContributionType.WITHDRAWAL }.sumOf { it.amount.minor }
                    StatLine(stringResource(R.string.set_aside_this_year), money(Money(added)), finance.income)
                    StatLine(stringResource(R.string.withdrawn_this_year), money(Money(taken)), finance.expense)
                    val today = today()
                    planning.goals.forEach { g ->
                        val p = planning.progress(g, today, state.snapshot.ledger, gains, starts)
                        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { nav.navigate("goal/${g.id}") }.padding(vertical = 8.dp)) {
                            StatLine(g.name, "${money(p.current)} · ${Fmt.percent(p.percent, locale)}", MaterialTheme.colorScheme.onSurface)
                            Bar((p.percent / 100f).coerceIn(0f, 1f), finance.transfer)
                        }
                    }
                }
            }
        }
    }
    opened?.let { b ->
        DetailsSheet(b.label + " · " + yearText, onDismiss = { opened = null }) {
            BreakdownMonths(monthLedgers.map { (ym, l) -> ym to b.amountIn(l) }, b.color) { openMonth(it, b.filter) }
        }
    }
}

/** One bar on the yearly report: what it is, how to find its transactions, and its amount in any part of the year. */
internal class ReportBreakdown(
    val label: String,
    val amount: Money,
    val color: Color,
    val icon: ImageVector,
    val filter: HistoryFilter,
    val amountIn: (List<LedgerEntry>) -> Money,
)

@Composable
private fun YearSummaryCard(total: CashFlowSummary, months: List<CashFlowSummary>) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    // Same one-decimal, half-up rate as Insights.
    val rate = total.netCashFlowRateTenths
    val active = months.count { it.income.isPositive || it.expenses.isPositive }
    SectionCard(title = stringResource(R.string.net_cash_flow), icon = Icons.Filled.BarChart, info = {
        Text(stringResource(R.string.net_cash_flow_def))
        Muted(if (rate != null) stringResource(R.string.net_rate, java.text.NumberFormat.getNumberInstance(locale)
            .apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(rate / 10.0)) else stringResource(R.string.net_rate_undefined))
        if (active > 0) Muted(stringResource(R.string.avg_monthly_spending, money(Money(total.expenses.minor / active))))
    }) {
        HeroAmount(money(total.net, signed = true), color = netColor(total.net))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniFigure(Icons.Filled.ArrowDownward, stringResource(R.string.income), shortAmount(total.income), finance.income, Modifier.weight(1f))
            MiniFigure(Icons.Filled.ArrowUpward, stringResource(R.string.expenses), shortAmount(total.expenses), finance.expense, Modifier.weight(1f))
        }
    }
}

/** Income and expense bars for each month with activity, on one scale. A month opens its transactions. */
@Composable
private fun YearMonthsCard(months: List<Pair<YearMonth, CashFlowSummary>>, onMonth: (YearMonth) -> Unit) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val fmt = remember(locale) { Fmt.dateFormat("MMM", locale) }
    val active = months.filter { (_, s) -> s.income.minor != 0L || s.expenses.minor != 0L }
    val max = active.maxOfOrNull { maxOf(it.second.income.minor, it.second.expenses.minor) }?.coerceAtLeast(1) ?: 1
    SectionCard(title = stringResource(R.string.month_by_month), icon = Icons.Filled.CalendarMonth) {
        if (active.isEmpty()) Text(stringResource(R.string.period_no_data))
        active.forEach { (ym, s) ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onMonth(ym) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(ym.format(fmt), Modifier.width(56.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Column(Modifier.weight(1f)) {
                    LabelledBar(s.income, max, finance.income, stringResource(R.string.income))
                    LabelledBar(s.expenses, max, finance.expense, stringResource(R.string.expenses))
                }
                Spacer(Modifier.width(8.dp))
                // A fixed share of the row, so every month's bars are drawn on the same scale.
                Text(money(s.net, signed = true, whole = true), Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold, color = netColor(s.net), textAlign = TextAlign.End, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp))
            }
        }
        if (active.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Legend(stringResource(R.string.income), finance.income)
                Legend(stringResource(R.string.expenses), finance.expense)
            }
        }
    }
}

/** A thin bar with its amount written at the end. The label is spoken, not drawn: the legend names the colour. */
@Composable
private fun LabelledBar(amount: Money, max: Long, color: Color, label: String) {
    val fraction = (amount.minor.toFloat() / max).coerceIn(0f, 1f)
    val spoken = label + " " + shortAmount(amount)
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        // The bar may use up to 55% of the row, so the amount always has room beside it.
        if (fraction > 0f) {
            Box(Modifier.fillMaxWidth(0.55f * animatedFraction(fraction)).widthIn(min = 3.dp).height(8.dp).background(color, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(6.dp))
        }
        Text(shortAmount(amount), Modifier.semantics { contentDescription = spoken }, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.sp))
    }
}

/** Ranked bars with amount and share. A row opens its months. */
@Composable
private fun BreakdownCard(title: String, icon: ImageVector, rows: List<ReportBreakdown>, onOpen: (ReportBreakdown) -> Unit) {
    val locale = currentLocale()
    val sum = rows.sumOf { it.amount.minor }.coerceAtLeast(1)
    SectionCard(title = title, icon = icon) {
        if (rows.isEmpty()) Text(stringResource(R.string.no_spending_yet))
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(r) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(r.icon, r.color, size = 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        Text(money(r.amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(Fmt.percent((com.baytna.domain.finance.Percent.of(r.amount.minor, sum) ?: 0).toLong(), locale), Modifier.width(48.dp),
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Bar((r.amount.minor.toFloat() / sum).coerceIn(0f, 1f), r.color)
                }
            }
        }
    }
}

/** One category or payer, month by month. A month opens the transactions behind it. */
@Composable
internal fun BreakdownMonths(months: List<Pair<YearMonth, Money>>, color: Color, onMonth: (YearMonth) -> Unit) {
    val locale = currentLocale()
    val fmt = remember(locale) { Fmt.dateFormat("MMMM", locale) }
    val shown = months.filter { it.second.minor != 0L }
    val max = shown.maxOfOrNull { it.second.minor }?.coerceAtLeast(1) ?: 1
    shown.forEach { (ym, amount) ->
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onMonth(ym) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row {
                    Text(ym.format(fmt), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(money(amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                Bar((amount.minor.toFloat() / max).coerceIn(0f, 1f), color)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
