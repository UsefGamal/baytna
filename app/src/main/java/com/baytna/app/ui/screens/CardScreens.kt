package com.baytna.app.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.TransactionInput
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.data.repo.installmentProgress
import com.baytna.app.data.repo.installmentsLeft
import com.baytna.app.data.repo.isInstallment
import com.baytna.app.data.repo.isSubscription
import com.baytna.app.data.repo.monthlyMinor
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.CardStatus
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.time.CAIRO
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** "Due in 6 days", "Due today" or "Overdue": always words, never colour alone. */
@Composable
internal fun dueLabel(status: CardStatus): String = when {
    status.isOverdue -> stringResource(R.string.card_overdue)
    status.daysLeft == 0 -> stringResource(R.string.card_due_today)
    else -> stringResource(R.string.card_due_in_days, status.daysLeft)
}

/** Amber within a week of the due date, red once a payment is late, plain otherwise. */
@Composable
internal fun dueColor(status: CardStatus) = when {
    status.isOverdue -> LocalFinanceColors.current.expense
    status.daysLeft <= 7 && status.statementDue.isPositive -> LocalFinanceColors.current.warning
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** The top of a credit card's page: countdown, what the statement wants, the debt and what is charged to the card. */
@Composable
internal fun CardSection(vm: MainViewModel, state: AppState.Ready, card: AccountEntity, rules: List<RecurringRuleEntity>, nav: NavController) {
    val snapshot = state.snapshot
    val finance = LocalFinanceColors.current
    val today = LocalDate.now(CAIRO)
    val status = snapshot.cardStatus(card, today)
    val cur = card.currency
    var paying by remember { mutableStateOf(false) }
    val onCard = rules.filter { it.accountId == card.id }
    val subs = onCard.filter { it.isSubscription }.sortedBy { it.nextDueDate }
    val installments = onCard.filter { it.isInstallment }
    val stillToCome = installments.fold(Money.ZERO) { acc, r -> acc + r.installmentsLeft() }
    val balance = snapshot.balances[card.id] ?: Money.ZERO
    val owed = if (balance.isNegative) -balance else Money.ZERO

    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(title = stringResource(R.string.card_next_payment)) {
            if (status == null) {
                Caption(stringResource(R.string.card_needs_due_day))
            } else {
                val ringColor = dueColor(status).takeIf { status.isOverdue || status.daysLeft <= 7 } ?: MaterialTheme.colorScheme.primary
                val track = MaterialTheme.colorScheme.surfaceVariant
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(88.dp).clearAndSetSemantics { contentDescription = "" }, contentAlignment = Alignment.Center) {
                        // The ring empties as the due date gets closer: a full month is a full ring.
                        val frac = (status.daysLeft / 30f).coerceIn(0.02f, 1f)
                        Canvas(Modifier.size(88.dp)) {
                            val stroke = 8.dp.toPx()
                            val inset = stroke / 2
                            val arcSize = Size(size.width - stroke, size.height - stroke)
                            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                            drawArc(ringColor, -90f, 360f * frac, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(status.daysLeft.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.card_days), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (card.statementDay != null) R.string.card_statement_due else R.string.card_owed),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(money(status.statementDue, currency = cur), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(dueLabel(status) + " · " + stringResource(R.string.card_pay_by, dateText(status.nextDue)),
                            style = MaterialTheme.typography.bodyMedium, color = dueColor(status), fontWeight = FontWeight.Medium)
                        if (status.minimum.isPositive) {
                            Text(stringResource(R.string.card_minimum, money(status.minimum, currency = cur)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        status.statementDate?.let { d ->
                            Text(stringResource(if (status.statementIssued) R.string.card_statement_closed else R.string.card_statement_closes, dateText(d)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (status.isOverdue) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.card_overdue_amount, money(status.overdue, currency = cur)),
                        style = MaterialTheme.typography.bodyMedium, color = finance.expense, fontWeight = FontWeight.SemiBold)
                }
                if (status.minimum.isPositive && status.minimum < status.statementDue) {
                    Caption(stringResource(R.string.card_minimum_warning))
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { paying = true }, enabled = owed.isPositive, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.pay_card))
            }
        }

        SectionCard(title = stringResource(R.string.card_debt)) {
            StatLine(stringResource(R.string.card_owed_now), money(-owed, signed = true, currency = cur), finance.expense)
            if (status != null && card.statementDay != null) {
                StatLine(stringResource(R.string.card_on_statement), money(status.statementDue, currency = cur), MaterialTheme.colorScheme.onSurface)
                StatLine(stringResource(R.string.card_new_charges), money(status.newCharges, currency = cur), MaterialTheme.colorScheme.onSurface)
            }
            if (stillToCome.isPositive) {
                StatLine(stringResource(R.string.card_installments_to_come), money(stillToCome, currency = cur), MaterialTheme.colorScheme.onSurface)
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                StatLine(stringResource(R.string.card_total_to_pay_off), money(owed + stillToCome, currency = cur),
                    MaterialTheme.colorScheme.onSurface, bold = true)
            }
            card.creditLimitMinor?.takeIf { it > 0 }?.let { limit ->
                val used = (owed.minor.toFloat() / limit).coerceIn(0f, 1f)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = finance.expense, trackColor = MaterialTheme.colorScheme.surfaceVariant, drawStopIndicator = {})
                Spacer(Modifier.height(4.dp))
                Row {
                    Text(stringResource(R.string.card_limit_used, (owed.minor * 100 / limit).toInt()), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.card_available_of, money(Money(limit) - owed, currency = cur), money(Money(limit), currency = cur)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        SectionCard(title = stringResource(R.string.card_subscriptions)) {
            if (subs.isEmpty()) {
                Caption(stringResource(R.string.card_no_subscriptions))
            } else {
                Text(stringResource(R.string.per_month, money(Money(subs.sumOf { it.monthlyMinor() }), currency = cur)),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                subs.forEach { r -> SubscriptionRow(r, today, cur) { nav.navigate("subscriptions") } }
            }
            TextButton(onClick = { nav.navigate("subscriptions") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.all_subscriptions))
            }
        }

        if (installments.isNotEmpty()) {
            SectionCard(title = stringResource(R.string.card_installments)) {
                installments.forEach { r ->
                    val (n, total) = r.installmentProgress() ?: return@forEach
                    Row(Modifier.padding(top = 6.dp)) {
                        Text(r.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.per_month, money(Money(r.amountMinor), currency = cur)), style = MaterialTheme.typography.bodyLarge)
                    }
                    LinearProgressIndicator(progress = { ((n - 1).toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(6.dp), drawStopIndicator = {})
                    Caption(stringResource(R.string.installment_n_of, n, total) + " · " +
                        stringResource(R.string.amount_left, money(r.installmentsLeft(), currency = cur)))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
    if (paying) PayCardDialog(vm, state, card, status, owed) { paying = false }
}

@Composable
private fun SubscriptionRow(r: RecurringRuleEntity, today: LocalDate, currency: String, onClick: () -> Unit) {
    val next = LocalDate.parse(r.nextDueDate)
    val days = ChronoUnit.DAYS.between(today, next).toInt()
    val whenText = when {
        days < 0 -> stringResource(R.string.sub_waiting_since, dateText(next))
        days == 0 -> stringResource(R.string.sub_renews_today)
        else -> stringResource(R.string.sub_renews_in, days, dateText(next))
    }
    ListItem(
        headlineContent = { Text(r.name) },
        supportingContent = {
            Text(whenText, color = if (days <= 3) LocalFinanceColors.current.warning else MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent = { Text(money(Money(r.amountMinor), currency = currency)) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private enum class PayChoice { STATEMENT, ALL, MINIMUM, OTHER }

/** Pays a card with a transfer from another account, so a payment never counts as spending. */
@Composable
private fun PayCardDialog(vm: MainViewModel, state: AppState.Ready, card: AccountEntity, status: CardStatus?, owed: Money, onDismiss: () -> Unit) {
    val snapshot = state.snapshot
    val cur = card.currency
    val sources = snapshot.accounts.filter { it.isActive && it.id != card.id && it.currency == cur && it.type != AccountType.CREDIT_CARD }
    val hasStatement = status != null && card.statementDay != null && status.statementDue.isPositive
    var choice by remember { mutableStateOf(if (hasStatement) PayChoice.STATEMENT else PayChoice.ALL) }
    var other by remember { mutableStateOf("") }
    var fromId by remember { mutableStateOf(sources.firstOrNull { it.type == AccountType.BANK }?.id ?: sources.firstOrNull()?.id) }
    val amount: Money? = when (choice) {
        PayChoice.STATEMENT -> status?.statementDue
        PayChoice.ALL -> owed
        PayChoice.MINIMUM -> status?.minimum
        PayChoice.OTHER -> MoneyParser.parse(other)
    }?.takeIf { it.isPositive }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pay_card_title, card.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Caption(stringResource(R.string.pay_card_hint))
                Column(Modifier.selectableGroup()) {
                    if (hasStatement) PayOption(choice == PayChoice.STATEMENT, stringResource(R.string.pay_statement),
                        money(status!!.statementDue, currency = cur)) { choice = PayChoice.STATEMENT }
                    PayOption(choice == PayChoice.ALL, stringResource(R.string.pay_everything), money(owed, currency = cur)) { choice = PayChoice.ALL }
                    if (status != null && status.minimum.isPositive) PayOption(choice == PayChoice.MINIMUM, stringResource(R.string.pay_minimum),
                        money(status.minimum, currency = cur)) { choice = PayChoice.MINIMUM }
                    PayOption(choice == PayChoice.OTHER, stringResource(R.string.pay_other), null) { choice = PayChoice.OTHER }
                }
                if (choice == PayChoice.OTHER) {
                    OutlinedTextField(other, { other = it }, singleLine = true, isError = other.isNotBlank() && amount == null,
                        label = { Text(stringResource(R.string.amount)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                Text(stringResource(R.string.pay_from), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                if (sources.isEmpty()) Caption(stringResource(R.string.pay_no_source))
                FlowChips {
                    sources.forEach { a ->
                        FilterChip(fromId == a.id, { fromId = a.id }, label = {
                            Text(a.name + " · " + money(snapshot.balances[a.id] ?: Money.ZERO, currency = a.currency))
                        })
                    }
                }
                if (amount != null) {
                    val after = owed - amount
                    Caption(if (after.isPositive) stringResource(R.string.pay_after, money(after, currency = cur))
                        else stringResource(R.string.pay_after_clear))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null && fromId != null, onClick = {
                val from = fromId ?: return@TextButton
                val pay = amount ?: return@TextButton
                onDismiss()
                vm.launch {
                    saveTransaction(TransactionInput(
                        type = TransactionType.TRANSFER, amount = pay, accountId = from, destinationAccountId = card.id,
                        categoryId = null, paidByUserId = state.me.id, ownership = Ownership.SHARED, personalOwnerUserId = null,
                        occurredAt = System.currentTimeMillis(), note = "", originalTransactionId = null, actorUserId = state.me.id,
                    ))
                }
            }) { Text(amount?.let { stringResource(R.string.pay_amount, money(it, currency = cur)) } ?: stringResource(R.string.pay_card)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PayOption(selected: Boolean, label: String, value: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** More > Subscriptions: every recurring expense with no end date, grouped by the account it is charged to. */
@Composable
fun SubscriptionsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val today = LocalDate.now(CAIRO)
    val subs = planning.rules.filter { it.isSubscription }
    val groups = subs.groupBy { it.accountId }.toList().sortedBy { (id, _) -> snapshot.accountsById[id]?.name ?: "" }
    var moving by remember { mutableStateOf<String?>(null) }
    val base = snapshot.household.currency
    SubScreen(stringResource(R.string.subscriptions), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(title = stringResource(R.string.all_subscriptions)) {
                    if (subs.isEmpty()) {
                        Caption(stringResource(R.string.no_subscriptions))
                    } else {
                        // Totals only add accounts in the household currency: amounts in other currencies are never summed.
                        val monthly = subs.filter { (snapshot.accountsById[it.accountId]?.currency ?: base) == base }.sumOf { it.monthlyMinor() }
                        Text(stringResource(R.string.per_month, money(Money(monthly))), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold)
                        Caption(stringResource(R.string.subs_per_year, money(Money(monthly * 12)), subs.size))
                    }
                }
            }
            items(groups, key = { it.first }) { (accountId, rules) ->
                val account = snapshot.accountsById[accountId]
                val cur = account?.currency ?: base
                SectionCard(title = account?.name ?: "") {
                    Text(stringResource(R.string.per_month, money(Money(rules.sumOf { it.monthlyMinor() }), currency = cur)),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    rules.sortedBy { it.nextDueDate }.forEach { r -> SubscriptionRow(r, today, cur) { nav.navigate("recurring") } }
                    TextButton(onClick = { moving = accountId }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.move_subscriptions))
                    }
                }
            }
            item {
                Button(onClick = { nav.navigate("recurring") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.add_subscription))
                }
                Caption(stringResource(R.string.add_subscription_hint))
            }
        }
    }
    moving?.let { fromId ->
        val rules = subs.filter { it.accountId == fromId }
        MoveSubscriptionsDialog(vm, snapshot, fromId, rules) { moving = null }
    }
}

@Composable
private fun MoveSubscriptionsDialog(vm: MainViewModel, snapshot: HouseholdSnapshot, fromId: String, rules: List<RecurringRuleEntity>, onDismiss: () -> Unit) {
    val from = snapshot.accountsById[fromId]
    val targets = snapshot.accounts.filter { it.isActive && it.id != fromId && it.currency == from?.currency }
    var toId by remember { mutableStateOf<String?>(null) }
    val to = toId?.let { snapshot.accountsById[it] }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_subscriptions)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Caption(stringResource(R.string.move_subscriptions_hint, rules.size, from?.name ?: ""))
                if (targets.isEmpty()) Caption(stringResource(R.string.pay_no_source))
                FlowChips { targets.forEach { a -> FilterChip(toId == a.id, { toId = a.id }, label = { Text(a.name) }) } }
            }
        },
        confirmButton = {
            TextButton(enabled = to != null && rules.isNotEmpty(), onClick = {
                val target = toId ?: return@TextButton
                onDismiss()
                vm.launch { moveRecurring(rules.map { it.id }, target) }
            }) { Text(to?.let { stringResource(R.string.move_to, rules.size, it.name) } ?: stringResource(R.string.move_subscriptions)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
