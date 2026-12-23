package com.baytna.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.repo.TransactionInput
import com.baytna.app.data.repo.kindOrNull
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.invest.PortfolioHistory
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.planning.SalaryArrival
import com.baytna.domain.planning.SalaryChecklist
import com.baytna.domain.planning.SalaryDay
import com.baytna.domain.planning.SalaryStep
import com.baytna.domain.planning.SalaryStepState
import java.time.LocalDate

/** The checklist for the newest salary, with each step read from the household's records; null when no recent salary is recorded. */
@Composable
internal fun rememberSalaryChecklist(vm: MainViewModel, state: AppState.Ready): SalaryChecklist? {
    val snapshot = state.snapshot
    val starts = state.monthStarts
    val today = today()
    val history by vm.portfolioHistory.collectAsStateWithLifecycle()
    val marked = state.settings.salaryStepsMarked
    val arrival = remember(snapshot, starts, today) {
        val categories = snapshot.categories.filter { it.systemKey == "salary" && it.type == CategoryType.INCOME }.map { it.id }.toSet()
        SalaryDay.latest(snapshot.spendableLedger, categories, starts, today)
    } ?: return null
    return remember(snapshot, starts, arrival, history, marked) {
        SalaryDay.checklist(
            arrival, starts, snapshot.household.savingsPlan, movedSince(state, arrival), investedSince(history, state, arrival),
            SalaryStep.entries.filter { "${arrival.month}:${it.name}" in marked }.toSet(),
        )
    }
}

private fun movedSince(state: AppState.Ready, arrival: SalaryArrival): Money = CashFlowCalculator.savingsMovements(
    state.snapshot.ledgerIn(SalaryDay.period(arrival, state.monthStarts)), state.snapshot.savingsAccountIds,
).net

private fun investedSince(history: List<com.baytna.domain.invest.PortfolioPoint>, state: AppState.Ready, arrival: SalaryArrival): Money? =
    PortfolioHistory.waterfall(history, SalaryDay.period(arrival, state.monthStarts))?.let { it.putIn - it.takenOut }

/** Home card while a salary's checklist is open. */
@Composable
internal fun SalaryDayCard(checklist: SalaryChecklist, onOpen: () -> Unit) {
    val onCard = MaterialTheme.colorScheme.onPrimaryContainer
    val next = when (checklist.next) {
        SalaryStep.START_MONTH -> R.string.salary_next_start
        SalaryStep.MOVE_SAVINGS -> R.string.salary_next_savings
        SalaryStep.INVEST -> R.string.salary_next_invest
        null -> return
    }
    SectionCard(Modifier.clickable(onClick = onOpen), container = MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Payments, null, tint = onCard)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.salary_home_title, Fmt.monthTitle(checklist.arrival.month, currentLocale())),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = onCard)
                Text(stringResource(R.string.salary_progress, checklist.doneCount, checklist.steps.size) + " · " + stringResource(next),
                    style = MaterialTheme.typography.bodySmall, color = onCard)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = onCard)
        }
    }
}

/** More > Salary day: start the month, move the savings and record the investments, one step after the other. */
@Composable
fun SalaryDayScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val checklist = rememberSalaryChecklist(vm, state)
    SubScreen(stringResource(R.string.salary_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (checklist == null) {
                item {
                    SectionCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.salary_empty), style = MaterialTheme.typography.bodyLarge)
                            Button(onClick = { nav.navigate(Routes.editTransaction(type = TransactionType.INCOME.name)) }) {
                                Text(stringResource(R.string.salary_record))
                            }
                        }
                    }
                }
                return@LazyColumn
            }
            val arrival = checklist.arrival
            item(key = "summary") {
                val month = Fmt.monthTitle(arrival.month, currentLocale())
                SectionCard(title = month) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(money(arrival.amount), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Muted(stringResource(R.string.salary_arrived, dateText(arrival.date)))
                        BudgetProgress(checklist.doneCount * 100L / checklist.steps.size, BudgetWarning.NONE)
                        Text(
                            if (checklist.allDone) stringResource(R.string.salary_all_done, month)
                            else stringResource(R.string.salary_progress, checklist.doneCount, checklist.steps.size),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            items(checklist.steps, key = { it.step.name }) { step ->
                val isNext = step.step == checklist.next
                val mark = { done: Boolean -> vm.markSalaryStep(arrival.month, step.step, done); Unit }
                when (step.step) {
                    SalaryStep.START_MONTH -> StartMonthStep(vm, state, arrival, step, isNext, mark)
                    SalaryStep.MOVE_SAVINGS -> MoveSavingsStep(vm, state, arrival, step, isNext, nav, mark)
                    SalaryStep.INVEST -> InvestStep(vm, state, arrival, step, isNext, nav, mark)
                }
            }
        }
    }
}

@Composable
private fun StepCard(title: String, step: SalaryStepState, isNext: Boolean, onMark: (Boolean) -> Unit, markLabel: String? = null, content: @Composable () -> Unit) {
    val finance = LocalFinanceColors.current
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (step.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                    tint = if (step.done) finance.income else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(if (step.done) R.string.guide_done else if (isNext) R.string.guide_now else R.string.guide_later),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
            if (step.marked) {
                TextButton(onClick = { onMark(false) }) { Text(stringResource(R.string.salary_undo)) }
            } else if (!step.done) {
                TextButton(onClick = { onMark(true) }) { Text(markLabel ?: stringResource(R.string.salary_mark_done)) }
            }
        }
    }
}

/** The step to do now gets the filled button, so the screen has one main action at a time. */
@Composable
private fun StepButton(label: String, main: Boolean, onClick: () -> Unit) {
    if (main) Button(onClick = onClick) { Text(label) } else OutlinedButton(onClick = onClick) { Text(label) }
}

@Composable
private fun StartMonthStep(vm: MainViewModel, state: AppState.Ready, arrival: SalaryArrival, step: SalaryStepState, isNext: Boolean, onMark: (Boolean) -> Unit) {
    val starts = state.monthStarts
    val month = Fmt.monthTitle(arrival.month, currentLocale())
    val current = dateText(starts.startOf(arrival.month))
    StepCard(stringResource(R.string.salary_step_start, month), step, isNext, onMark, stringResource(R.string.salary_start_keep, current)) {
        val newStart = SalaryDay.newStart(arrival, starts)
        if (step.done || newStart == null) {
            Text(stringResource(R.string.salary_starts_on, month, current), style = MaterialTheme.typography.bodyLarge)
        } else {
            val date = dateText(newStart)
            Text(stringResource(R.string.salary_start_hint, month, current, date), style = MaterialTheme.typography.bodyLarge)
            StepButton(stringResource(R.string.salary_start_button, date), isNext) { vm.setMonthStart(arrival.month, newStart) }
        }
    }
}

@Composable
private fun MoveSavingsStep(
    vm: MainViewModel, state: AppState.Ready, arrival: SalaryArrival, step: SalaryStepState, isNext: Boolean, nav: NavController, onMark: (Boolean) -> Unit,
) {
    val snapshot = state.snapshot
    val plan = snapshot.household.savingsPlan
    val planning by vm.planning.collectAsStateWithLifecycle()
    var recording by rememberSaveable { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    val moved = remember(snapshot, arrival) { movedSince(state, arrival) }
    val remaining = Money((plan.monthly.minor - moved.minor).coerceAtLeast(0))
    StepCard(stringResource(R.string.salary_step_savings), step, isNext, onMark) {
        if (!plan.isSet) {
            Text(stringResource(R.string.salary_savings_no_plan), style = MaterialTheme.typography.bodyLarge)
            if (!step.done) StepButton(stringResource(R.string.plan_create), isNext) { nav.navigate("savings-plan") }
            return@StepCard
        }
        Text(stringResource(R.string.plan_moved_of, money(moved), money(plan.monthly)), style = MaterialTheme.typography.bodyLarge)
        if (step.done) return@StepCard
        if (savingsTargets(state).isEmpty()) {
            Muted(stringResource(R.string.plan_needs_savings))
            StepButton(stringResource(R.string.salary_savings_open_accounts), isNext) { nav.navigate("accounts") }
            return@StepCard
        }
        // A repeating transfer to savings already set up for this month is confirmed instead of recorded a second time.
        val period = SalaryDay.period(arrival, state.monthStarts)
        val rule = planning.rules.filter {
            it.isActive && it.type == TransactionType.TRANSFER && it.destinationAccountId in snapshot.savingsAccountIds &&
                LocalDate.parse(it.nextDueDate) in period.startDate..period.endDateInclusive
        }.minByOrNull { it.nextDueDate }
        val due = rule?.let { LocalDate.parse(it.nextDueDate) }
        if (rule != null && due != null && !due.isAfter(today())) {
            Text(stringResource(R.string.salary_repeat_due, rule.name), style = MaterialTheme.typography.bodyLarge)
            StepButton(stringResource(R.string.salary_repeat_confirm), isNext) { confirming = rule }
        } else {
            Muted(stringResource(R.string.salary_savings_hint))
            if (rule != null && due != null) Muted(stringResource(R.string.salary_repeat_later, rule.name, dateText(due)))
            StepButton(stringResource(R.string.salary_savings_button), isNext) { recording = true }
        }
    }
    if (recording) SavingsTransferDialog(vm, state, arrival, remaining) { recording = false }
    confirming?.let { r -> ConfirmOccurrenceDialog(vm, state, r) { confirming = null } }
}

private fun savingsTargets(state: AppState.Ready) = state.snapshot.accounts.filter {
    it.isActive && it.type == AccountType.SAVINGS && it.currency == state.snapshot.household.currency
}

@Composable
private fun SavingsTransferDialog(vm: MainViewModel, state: AppState.Ready, arrival: SalaryArrival, remaining: Money, onDismiss: () -> Unit) {
    val snapshot = state.snapshot
    val sources = snapshot.accounts.filter {
        it.isActive && it.type != AccountType.SAVINGS && it.type != AccountType.CREDIT_CARD && it.currency == snapshot.household.currency
    }
    val targets = savingsTargets(state)
    var amount by rememberSaveable { mutableStateOf(MoneyParser.toEditable(remaining)) }
    var fromId by rememberSaveable { mutableStateOf((sources.firstOrNull { it.id == arrival.accountId } ?: sources.firstOrNull())?.id) }
    // With several savings accounts the person picks one; a guess could send the record to the wrong place.
    var toId by rememberSaveable { mutableStateOf(targets.singleOrNull()?.id) }
    val parsed = MoneyParser.parse(amount)?.takeIf { it.isPositive }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.salary_step_savings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, stringResource(R.string.amount))
                Text(stringResource(R.string.pay_from), style = MaterialTheme.typography.labelLarge)
                if (sources.isEmpty()) Muted(stringResource(R.string.pay_no_source))
                FlowChips {
                    sources.forEach { a ->
                        FilterChip(fromId == a.id, { fromId = a.id }, label = { Text(a.name + " · " + money(snapshot.balances[a.id] ?: Money.ZERO)) })
                    }
                }
                Text(stringResource(R.string.to_account), style = MaterialTheme.typography.labelLarge)
                FlowChips { targets.forEach { a -> FilterChip(toId == a.id, { toId = a.id }, label = { Text(a.name) }) } }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null && fromId != null && toId != null, onClick = {
                val value = parsed ?: return@TextButton
                val from = fromId ?: return@TextButton
                val to = toId ?: return@TextButton
                onDismiss()
                vm.launch {
                    saveTransaction(TransactionInput(
                        type = TransactionType.TRANSFER, amount = value, accountId = from, destinationAccountId = to,
                        categoryId = null, paidByUserId = state.me.id, ownership = Ownership.SHARED, personalOwnerUserId = null,
                        occurredAt = System.currentTimeMillis(), note = "", originalTransactionId = null, actorUserId = state.me.id,
                    ))
                }
            }) { Text(stringResource(R.string.salary_savings_button)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun InvestStep(
    vm: MainViewModel, state: AppState.Ready, arrival: SalaryArrival, step: SalaryStepState, isNext: Boolean, nav: NavController, onMark: (Boolean) -> Unit,
) {
    val plan = state.snapshot.household.savingsPlan
    val history by vm.portfolioHistory.collectAsStateWithLifecycle()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val invested = remember(history, state, arrival) { investedSince(history, state, arrival) } ?: Money.ZERO
    val remaining = Money((plan.toInvest.minor - invested.minor).coerceAtLeast(0))
    val parts = rememberInvestParts(vm, state, plan, remaining)
    StepCard(stringResource(R.string.salary_step_invest), step, isNext, onMark) {
        if (step.done) {
            // A step ticked by hand may not match the recorded amount, so only a counted one shows it.
            if (!step.marked) Text(stringResource(R.string.plan_invested_of, money(invested), money(plan.toInvest)), style = MaterialTheme.typography.bodyLarge)
            return@StepCard
        }
        Text(stringResource(R.string.salary_invest_left, money(remaining)), style = MaterialTheme.typography.bodyLarge)
        parts.filterValues { it.isPositive }.forEach { (bucket, part) ->
            StatLine(stringResource(bucketLabel(bucket)), money(part), MaterialTheme.colorScheme.onSurface)
        }
        Muted(stringResource(R.string.salary_invest_hint))
        StepButton(stringResource(R.string.plan_open_investments), isNext) { nav.navigate("investments") }
        // Importing updates investments already in the app, so it is offered only once there are some.
        if (holdings.any { it.closedAt == null && it.kindOrNull()?.isPriced == true }) {
            TextButton(onClick = { nav.navigate("invest/import") }) { Text(stringResource(R.string.import_screenshot)) }
        }
    }
}
