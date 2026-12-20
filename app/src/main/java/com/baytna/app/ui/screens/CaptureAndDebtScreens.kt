package com.baytna.app.ui.screens

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.capture.Capture
import com.baytna.app.data.db.CaptureDraftEntity
import com.baytna.app.data.db.DebtEntity
import com.baytna.app.data.db.DebtPaymentEntity
import com.baytna.app.data.db.GameyaEntity
import com.baytna.app.data.repo.CaptureChannel
import com.baytna.app.data.repo.CaptureRepository
import com.baytna.app.data.repo.DraftKind
import com.baytna.app.data.repo.kindOrNull
import com.baytna.app.data.db.HoldingEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.domain.invest.FillSide
import com.baytna.app.data.repo.noonCairo
import com.baytna.app.data.repo.plan
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.planning.Debts
import com.baytna.domain.planning.Frequency
import com.baytna.domain.planning.Gameyas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.abs

// ------------------------------------------------------------------ captured alerts

/** Drafts from bank and wallet alerts, and the switches for where they come from. */
@Composable
fun CapturedScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val extras by vm.extras.collectAsStateWithLifecycle()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val planning by vm.planning.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Permissions and notification access change in system settings: read them again whenever the screen returns.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val smsSupported = remember { Capture.smsSupported(context) }
    val smsOn = remember(tick) { Capture.hasSmsPermission(context) }
    val listenerSupported = remember { Capture.notificationCaptureSupported(context) }
    val listenerOn = remember(tick) { Capture.hasNotificationAccess(context) }
    var pasted by remember { mutableStateOf("") }
    var dismissing by remember { mutableStateOf<CaptureDraftEntity?>(null) }

    fun scan() = scope.launch {
        val made = withContext(Dispatchers.IO) { runCatching { Capture.scanInbox(context, vm.container.capture) }.getOrDefault(0) }
        Toast.makeText(context, context.getString(R.string.capture_scan_done, made), Toast.LENGTH_LONG).show()
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        tick++
        if (result[Manifest.permission.READ_SMS] == true) scan()
        else if (result.values.none { it }) Toast.makeText(context, R.string.capture_sms_denied, Toast.LENGTH_LONG).show()
    }

    SubScreen(stringResource(R.string.captured_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(title = stringResource(R.string.capture_sources)) {
                    if (smsSupported) SourceRow(stringResource(R.string.capture_sms), stringResource(R.string.capture_sms_hint), smsOn) {
                        if (smsOn) scan() else smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                    }
                    if (listenerSupported) SourceRow(stringResource(R.string.capture_notifications), stringResource(R.string.capture_notifications_hint), listenerOn) {
                        runCatching { context.startActivity(Capture.notificationAccessIntent()) }
                    }
                    Muted(stringResource(R.string.capture_privacy))
                }
            }
            item {
                SectionCard(title = stringResource(R.string.capture_paste)) {
                    OutlinedTextField(
                        pasted, { pasted = it }, minLines = 2, maxLines = 6,
                        label = { Text(stringResource(R.string.capture_paste_hint)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(enabled = pasted.isNotBlank(), onClick = {
                        val text = pasted
                        scope.launch {
                            val id = runCatching { vm.container.capture.capture(text, CaptureChannel.SHARE) }.getOrNull()
                            if (id == null) Toast.makeText(context, R.string.capture_not_read, Toast.LENGTH_LONG).show() else pasted = ""
                        }
                    }) { Text(stringResource(R.string.capture_read)) }
                    Muted(stringResource(R.string.capture_share_hint))
                }
            }
            item {
                Text(stringResource(R.string.capture_to_review, extras.drafts.size), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            if (extras.drafts.isEmpty()) item { EmptyState(stringResource(R.string.capture_empty)) }
            items(extras.drafts, key = { it.id }) { d ->
                val review = { nav.navigate(Routes.editTransaction(draft = d.id)) }
                when (DraftKind.of(d.kind)) {
                    DraftKind.CERTIFICATE_PAYOUT -> PayoutDraftCard(vm, d, state, holdings, planning.rules, onReview = review, onDismiss = { dismissing = d })
                    DraftKind.BROKER_FILL -> FillDraftCard(vm, d, state, holdings, onDismiss = { dismissing = d })
                    DraftKind.TRANSACTION -> DraftCard(d, state, onReview = review, onDismiss = { dismissing = d })
                }
            }
        }
    }
    dismissing?.let { d ->
        AlertDialog(
            onDismissRequest = { dismissing = null },
            title = { Text(stringResource(R.string.capture_dismiss_q)) },
            text = { Text(stringResource(R.string.capture_dismiss_body)) },
            confirmButton = {
                TextButton(onClick = { dismissing = null; scope.launch { vm.container.capture.dismiss(d.id) } }) {
                    Text(stringResource(R.string.capture_dismiss))
                }
            },
            dismissButton = { TextButton(onClick = { dismissing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SourceRow(title: String, hint: String, on: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(hint) },
        trailingContent = {
            if (on) TextButton(onClick = onClick) { Text(stringResource(R.string.capture_on)) }
            else OutlinedButton(onClick = onClick) { Text(stringResource(R.string.capture_turn_on)) }
        },
        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
}

@Composable
private fun DraftCard(d: CaptureDraftEntity, state: AppState.Ready, onReview: () -> Unit, onDismiss: () -> Unit) {
    val credit = d.direction == "CREDIT"
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val type = if (credit) TransactionType.INCOME else TransactionType.EXPENSE
    // Already typed in by hand? Same amount and kind within two days.
    val maybeDuplicate = remember(d, state.snapshot) {
        state.snapshot.active.any { it.type == type && it.amountMinor == d.amountMinor && abs(it.occurredAt - d.receivedAt) < 2 * DAY_MS }
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.counterparty ?: stringResource(if (credit) R.string.capture_money_in else R.string.capture_money_out),
                    style = MaterialTheme.typography.titleMedium)
                Muted(listOfNotNull(
                    CaptureRepository.sourceLabel(d.source),
                    d.last4?.let { "•••• $it" },
                    Fmt.date(d.receivedAt, locale),
                ).joinToString(" · "))
            }
            Text(money(if (credit) Money(d.amountMinor) else Money(-d.amountMinor), signed = true) +
                if (d.currency != "EGP") " ${d.currency}" else "",
                color = if (credit) finance.income else finance.expense, fontWeight = FontWeight.SemiBold)
        }
        if (d.currency != "EGP") Muted(stringResource(R.string.capture_foreign, d.currency))
        if (maybeDuplicate) Muted(stringResource(R.string.capture_maybe_duplicate))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onReview, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_review)) }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_dismiss)) }
        }
    }
}

/**
 * Certificate interest from a bank alert. When it matches a certificate whose payout is due, confirming posts that
 * payout (the same entry Upcoming would post), so it is never counted twice. Otherwise it is reviewed as income.
 */
@Composable
private fun PayoutDraftCard(
    vm: MainViewModel,
    d: CaptureDraftEntity,
    state: AppState.Ready,
    holdings: List<HoldingEntity>,
    rules: List<RecurringRuleEntity>,
    onReview: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    val cert = holdings.firstOrNull { it.id == d.holdingId && it.closedAt == null }
    val rule = cert?.recurringRuleId?.let { id -> rules.firstOrNull { it.id == id && it.isActive && it.deletedAt == null } }
    // The payout this alert is for: due within about a payout period of the alert.
    val due = rule?.let { LocalDate.parse(it.nextDueDate) }
    val received = java.time.Instant.ofEpochMilli(d.receivedAt).atZone(com.baytna.domain.time.CAIRO).toLocalDate()
    val dueMatches = due != null && !due.isAfter(received.plusDays(10))
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.capture_payout_title), style = MaterialTheme.typography.titleMedium)
                Muted(listOfNotNull(cert?.name, CaptureRepository.sourceLabel(d.source), Fmt.date(d.receivedAt, locale)).joinToString(" · "))
            }
            Text(money(Money(d.amountMinor), signed = true), color = finance.income, fontWeight = FontWeight.SemiBold)
        }
        when {
            cert == null -> Muted(stringResource(R.string.capture_payout_no_match))
            dueMatches -> Muted(stringResource(R.string.capture_payout_due, dateText(due!!)))
            else -> Muted(stringResource(R.string.capture_payout_not_due))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (rule != null && dueMatches) {
                Button(onClick = {
                    vm.launch {
                        val tx = confirmRecurring(rule.id, rule.version, Money(d.amountMinor), state.me.id)
                        vm.container.capture.confirm(d.id, tx)
                    }
                }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_payout_confirm)) }
            } else {
                Button(onClick = onReview, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_review)) }
            }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_dismiss)) }
        }
    }
}

/**
 * A filled Thndr order. Confirming adds the units to (or takes them out of) the matching stock; with no match, a buy
 * can start a new stock in a Savings account. Account balances do not change: the money moved to the broker earlier.
 */
@Composable
private fun FillDraftCard(vm: MainViewModel, d: CaptureDraftEntity, state: AppState.Ready, holdings: List<HoldingEntity>, onDismiss: () -> Unit) {
    val locale = currentLocale()
    val side = runCatching { FillSide.valueOf(d.direction) }.getOrDefault(FillSide.BUY)
    val units = d.unitsMicro ?: 0L
    val priced = holdings.filter { it.closedAt == null && it.kindOrNull()?.isPriced == true }
    var chosen by remember(d.id) { mutableStateOf(d.holdingId?.takeIf { id -> priced.any { it.id == id } }) }
    val savings = state.snapshot.accounts.filter { it.type == com.baytna.domain.model.AccountType.SAVINGS && it.isActive }
    var newIn by remember(d.id) { mutableStateOf(savings.firstOrNull()?.id) }
    val unitsText = java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 6 }.format(units / 1_000_000.0)
    val priceText = d.priceMicro?.let { java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 4 }.format(it / 1_000_000.0) }
    val what = d.symbol ?: stringResource(R.string.capture_fill_shares)
    SectionCard {
        Text(
            stringResource(if (side == FillSide.BUY) R.string.capture_fill_bought else R.string.capture_fill_sold, unitsText, what),
            style = MaterialTheme.typography.titleMedium,
        )
        Muted(listOfNotNull(
            priceText?.let { stringResource(R.string.capture_fill_at, it) },
            d.amountMinor.takeIf { it > 0 }?.let { money(Money(it)) },
            CaptureRepository.sourceLabel(d.source), Fmt.date(d.receivedAt, locale),
        ).joinToString(" · "))
        Text(stringResource(R.string.import_which_holding), style = MaterialTheme.typography.labelLarge)
        FlowChips {
            priced.forEach { h -> FilterChip(chosen == h.id, { chosen = h.id }, label = { Text(h.name) }) }
            if (side == FillSide.BUY) FilterChip(chosen == null, { chosen = null }, label = { Text(stringResource(R.string.capture_fill_new)) })
        }
        if (chosen == null && side == FillSide.BUY) {
            if (savings.isEmpty()) Muted(stringResource(R.string.invest_needs_savings))
            else {
                Text(stringResource(R.string.holding_kept_in), style = MaterialTheme.typography.labelLarge)
                FlowChips { savings.forEach { a -> FilterChip(newIn == a.id, { newIn = a.id }, label = { Text(a.name) }) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val target = priced.firstOrNull { it.id == chosen }
            val canApply = units > 0 && (target != null || (side == FillSide.BUY && newIn != null))
            Button(enabled = canApply, onClick = {
                vm.launch {
                    if (target != null) vm.container.invest.applyFill(target.id, side, units, d.priceMicro, target.version)
                    else vm.container.invest.createFromFill(state.snapshot.household.id, newIn!!, d.symbol ?: what, d.symbol, units, d.priceMicro)
                    vm.container.capture.confirmApplied(d.id)
                }
            }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_fill_apply)) }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.capture_dismiss)) }
        }
    }
}

private const val DAY_MS = 24L * 60 * 60 * 1000

// ------------------------------------------------------------------ debts

@Composable
fun DebtsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val extras by vm.extras.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val today = today()
    val statuses = extras.debts.map { it to extras.debtStatus(it, today) }
    val open = statuses.filter { !it.second.settled }
    val settled = statuses.filter { it.second.settled }
    val totals = Debts.totals(open.map { it.first.direction to it.second.remaining })
    val finance = LocalFinanceColors.current
    SubScreen(stringResource(R.string.debts_title), nav, actions = {
        IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_debt)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Muted(stringResource(R.string.debts_owed_to_us))
                            Text(money(totals.owedToUs), style = MaterialTheme.typography.titleLarge, color = finance.income, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Muted(stringResource(R.string.debts_we_owe))
                            Text(money(totals.weOwe), style = MaterialTheme.typography.titleLarge, color = finance.expense, fontWeight = FontWeight.Bold)
                        }
                    }
                    Muted(stringResource(R.string.debts_note))
                }
            }
            if (extras.debts.isEmpty()) item { EmptyState(stringResource(R.string.no_debts)) }
            items(open, key = { it.first.id }) { (d, s) -> DebtCard(d, s, state) { nav.navigate("debt/${d.id}") } }
            if (settled.isNotEmpty()) item {
                Text(stringResource(R.string.debts_settled), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            items(settled, key = { it.first.id }) { (d, s) -> DebtCard(d, s, state) { nav.navigate("debt/${d.id}") } }
        }
    }
    if (creating) DebtDialog(vm, state, null) { creating = false }
}

@Composable
private fun DebtCard(d: DebtEntity, s: com.baytna.domain.planning.DebtStatus, state: AppState.Ready, onClick: () -> Unit) {
    val finance = LocalFinanceColors.current
    val lent = d.direction == DebtDirection.LENT
    SectionCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.personName, style = MaterialTheme.typography.titleMedium)
                Muted(stringResource(if (lent) R.string.debt_they_owe else R.string.debt_we_owe_them))
            }
            Text(money(s.remaining), color = if (lent) finance.income else finance.expense, fontWeight = FontWeight.SemiBold)
        }
        val percent = if (d.amountMinor > 0) s.paid.minor * 100 / d.amountMinor else 0
        BudgetProgress(percent, BudgetWarning.NONE)
        DebtHints(d, s, state)
    }
}

@Composable
private fun DebtHints(d: DebtEntity, s: com.baytna.domain.planning.DebtStatus, state: AppState.Ready) {
    val owner = d.ownerUserId?.let { state.snapshot.membersById[it]?.displayName }
    val due = d.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    Muted(listOfNotNull(
        stringResource(R.string.debt_paid_of, money(s.paid), money(Money(d.amountMinor))),
        owner,
        due?.let { stringResource(R.string.debt_due_on, dateText(it)) },
    ).joinToString(" · "))
    when {
        s.settled -> Text(stringResource(R.string.debt_settled), color = LocalFinanceColors.current.income, fontWeight = FontWeight.SemiBold)
        s.overdue -> Text(stringResource(R.string.reminder_debt_late, (-(s.daysToDue ?: 0L)).toInt()),
            color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun DebtDetailScreen(vm: MainViewModel, state: AppState.Ready, debtId: String, nav: NavController) {
    val extras by vm.extras.collectAsStateWithLifecycle()
    val debt = extras.debts.firstOrNull { it.id == debtId }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<DebtPaymentEntity?>(null) }
    SubScreen(debt?.personName ?: stringResource(R.string.debts_title), nav, actions = {
        if (debt != null) {
            IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.edit_debt)) }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
        }
    }) {
        if (debt == null) {
            EmptyState(stringResource(R.string.debt_not_found))
            return@SubScreen
        }
        val s = extras.debtStatus(debt, today())
        val payments = extras.paymentsByDebt[debt.id].orEmpty()
        val locale = currentLocale()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    Muted(stringResource(if (debt.direction == DebtDirection.LENT) R.string.debt_they_owe else R.string.debt_we_owe_them))
                    Text(money(s.remaining), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    DebtHints(debt, s, state)
                    if (debt.note.isNotBlank()) Muted(debt.note)
                    if (!s.settled) Button(onClick = { paying = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.debt_add_payment))
                    }
                }
            }
            item { Text(stringResource(R.string.history), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            if (payments.isEmpty()) item { EmptyState(stringResource(R.string.no_payments)) }
            items(payments, key = { it.id }) { p ->
                ListItem(
                    headlineContent = { Text(stringResource(R.string.debt_payment) + (p.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")) },
                    supportingContent = {
                        Text(listOfNotNull(state.snapshot.membersById[p.memberId]?.displayName, Fmt.date(p.occurredAt, locale)).joinToString(" · "))
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(money(Money(p.amountMinor)), fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { removing = p }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                        }
                    },
                )
            }
        }
    }
    if (debt != null) {
        if (editing) DebtDialog(vm, state, debt) { editing = false }
        if (paying) PaymentDialog(vm, state, debt, extras.debtStatus(debt, today()).remaining) { paying = false }
        if (deleting) ConfirmDelete(stringResource(R.string.delete_debt_q), stringResource(R.string.delete_debt_body),
            onConfirm = { vm.launch(onSuccess = { nav.popBackStack() }) { vm.container.debts.deleteDebt(debt.id, debt.version) } },
            onDismiss = { deleting = false })
        removing?.let { p ->
            ConfirmDelete(stringResource(R.string.delete_payment_q), stringResource(R.string.delete_movement_body),
                onConfirm = { vm.launch { vm.container.debts.deletePayment(p.id, p.version) } },
                onDismiss = { removing = null })
        }
    }
}

@Composable
private fun DebtDialog(vm: MainViewModel, state: AppState.Ready, existing: DebtEntity?, onDismiss: () -> Unit) {
    var person by remember { mutableStateOf(existing?.personName ?: "") }
    var direction by remember { mutableStateOf(existing?.direction ?: DebtDirection.LENT) }
    var amount by remember { mutableStateOf(existing?.let { MoneyParser.toEditable(Money(it.amountMinor)) } ?: "") }
    var ownerId by remember { mutableStateOf(existing?.ownerUserId) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var start by remember { mutableStateOf(existing?.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today()) }
    var due by remember { mutableStateOf(existing?.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    val parsed = MoneyParser.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.add_debt else R.string.edit_debt)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowChips {
                    FilterChip(direction == DebtDirection.LENT, { direction = DebtDirection.LENT }, label = { Text(stringResource(R.string.debt_lent)) })
                    FilterChip(direction == DebtDirection.BORROWED, { direction = DebtDirection.BORROWED },
                        label = { Text(stringResource(R.string.debt_borrowed)) })
                }
                OutlinedTextField(person, { person = it }, singleLine = true, label = { Text(stringResource(R.string.debt_person)) },
                    modifier = Modifier.fillMaxWidth())
                AmountField(amount, { amount = it }, stringResource(R.string.amount))
                FlowChips {
                    FilterChip(ownerId == null, { ownerId = null }, label = { Text(stringResource(R.string.shared)) })
                    state.snapshot.members.forEach { m -> FilterChip(ownerId == m.id, { ownerId = m.id }, label = { Text(m.displayName) }) }
                }
                DateField(stringResource(R.string.debt_start), start, { start = it })
                DateField(stringResource(R.string.debt_due), due, { due = it }, onClear = { due = null })
                Muted(stringResource(R.string.debt_due_hint))
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = person.isNotBlank() && parsed?.isPositive == true, onClick = {
                onDismiss()
                vm.launch {
                    vm.container.debts.saveDebt(state.snapshot.household.id, existing?.id, existing?.version, person, direction,
                        parsed ?: Money.ZERO, ownerId, note, start, due)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PaymentDialog(vm: MainViewModel, state: AppState.Ready, debt: DebtEntity, remaining: Money, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(MoneyParser.toEditable(remaining)) }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today()) }
    val parsed = MoneyParser.parse(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.debt_add_payment)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, stringResource(R.string.amount))
                Muted(stringResource(R.string.debt_remaining, money(remaining)))
                DateField(stringResource(R.string.date), date, { date = it })
                OutlinedTextField(note, { note = it }, singleLine = true, label = { Text(stringResource(R.string.note)) },
                    modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null && parsed.isPositive && parsed.minor <= remaining.minor, onClick = {
                onDismiss()
                vm.launch { vm.container.debts.addPayment(debt.id, parsed ?: Money.ZERO, state.me.id, note, noonCairo(date)) }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------ gam'eya

@Composable
fun GameyasScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val extras by vm.extras.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    SubScreen(stringResource(R.string.gameya_title), nav, actions = {
        IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_gameya)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Muted(stringResource(R.string.gameya_note)) }
            if (extras.gameyas.isEmpty()) item { EmptyState(stringResource(R.string.no_gameyas)) }
            items(extras.gameyas, key = { it.id }) { g -> GameyaCard(g) { nav.navigate("gameya/${g.id}") } }
        }
    }
    if (creating) GameyaDialog(vm, state, null) { creating = false }
}

@Composable
private fun GameyaCard(g: GameyaEntity, onClick: () -> Unit) {
    val plan = remember(g) { runCatching { g.plan() }.getOrNull() } ?: return
    val s = Gameyas.status(plan, Gameyas.decodeRounds(g.paidRounds), g.payoutReceived, today())
    SectionCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(money(s.payout), fontWeight = FontWeight.SemiBold)
        }
        BudgetProgress((s.totalRounds - (s.leftToPay.minor / plan.contribution.minor)) * 100L / s.totalRounds, BudgetWarning.NONE)
        GameyaHints(g, s)
    }
}

@Composable
private fun GameyaHints(g: GameyaEntity, s: com.baytna.domain.planning.GameyaStatus) {
    Muted(listOfNotNull(
        stringResource(R.string.gameya_each_round, money(Money(g.contributionMinor))),
        stringResource(R.string.gameya_my_turn, g.myTurn, s.totalRounds, dateText(s.myTurnDate)),
    ).joinToString(" · "))
    when {
        s.finished -> Text(stringResource(R.string.gameya_finished), color = LocalFinanceColors.current.income, fontWeight = FontWeight.SemiBold)
        s.unpaidDue.isNotEmpty() -> Text(stringResource(R.string.gameya_unpaid, s.unpaidDue.size), color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold)
        s.nextRound != null && s.nextRoundDate != null -> Muted(stringResource(R.string.gameya_next_round, s.nextRound!!, dateText(s.nextRoundDate!!)))
    }
}

@Composable
fun GameyaDetailScreen(vm: MainViewModel, state: AppState.Ready, gameyaId: String, nav: NavController) {
    val extras by vm.extras.collectAsStateWithLifecycle()
    val g = extras.gameyas.firstOrNull { it.id == gameyaId }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    SubScreen(g?.name ?: stringResource(R.string.gameya_title), nav, actions = {
        if (g != null) {
            IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.edit_gameya)) }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
        }
    }) {
        val plan = g?.let { runCatching { it.plan() }.getOrNull() }
        if (g == null || plan == null) {
            EmptyState(stringResource(R.string.gameya_not_found))
            return@SubScreen
        }
        val paid = Gameyas.decodeRounds(g.paidRounds)
        val s = Gameyas.status(plan, paid, g.payoutReceived, today())
        val finance = LocalFinanceColors.current
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    Muted(stringResource(R.string.gameya_payout))
                    Text(money(s.payout), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    GameyaHints(g, s)
                    Muted(stringResource(R.string.gameya_paid_left, money(s.paidSoFar), money(s.leftToPay)))
                    if (g.note.isNotBlank()) Muted(g.note)
                    val turnCome = !s.myTurnDate.isAfter(today())
                    if (g.payoutReceived) {
                        Text(stringResource(R.string.gameya_payout_received), color = finance.income, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { vm.launch { vm.container.debts.setPayoutReceived(g.id, g.version, false) } }) {
                            Text(stringResource(R.string.gameya_undo))
                        }
                    } else Button(enabled = turnCome, onClick = { vm.launch { vm.container.debts.setPayoutReceived(g.id, g.version, true) } },
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gameya_mark_received)) }
                }
            }
            item { Text(stringResource(R.string.gameya_rounds), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            items((1..s.totalRounds).toList(), key = { it }) { round ->
                val date = Gameyas.roundDate(plan, round)
                val isPaid = round in paid
                ListItem(
                    headlineContent = {
                        Text(stringResource(R.string.gameya_round, round) +
                            if (round == g.myTurn) " · " + stringResource(R.string.gameya_your_turn) else "",
                            fontWeight = if (round == g.myTurn) FontWeight.SemiBold else null)
                    },
                    supportingContent = { Text(dateText(date)) },
                    trailingContent = {
                        Checkbox(checked = isPaid, onCheckedChange = { on ->
                            vm.launch { vm.container.debts.setRoundPaid(g.id, g.version, round, on) }
                        })
                    },
                )
            }
        }
    }
    if (g != null) {
        if (editing) GameyaDialog(vm, state, g) { editing = false }
        if (deleting) ConfirmDelete(stringResource(R.string.delete_gameya_q), stringResource(R.string.delete_gameya_body),
            onConfirm = { vm.launch(onSuccess = { nav.popBackStack() }) { vm.container.debts.deleteGameya(g.id, g.version) } },
            onDismiss = { deleting = false })
    }
}

@Composable
private fun GameyaDialog(vm: MainViewModel, state: AppState.Ready, existing: GameyaEntity?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var amount by remember { mutableStateOf(existing?.let { MoneyParser.toEditable(Money(it.contributionMinor)) } ?: "") }
    var membersText by remember { mutableStateOf(existing?.members?.toString() ?: "10") }
    var turnText by remember { mutableStateOf(existing?.myTurn?.toString() ?: "1") }
    var frequency by remember { mutableStateOf(existing?.frequency ?: Frequency.MONTHLY) }
    var start by remember { mutableStateOf(existing?.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today()) }
    var ownerId by remember { mutableStateOf(existing?.ownerUserId) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    val parsed = MoneyParser.parse(amount)
    val memberCount = membersText.trim().toIntOrNull()
    val turn = turnText.trim().toIntOrNull()
    val valid = name.isNotBlank() && parsed?.isPositive == true && memberCount != null && memberCount in 2..Gameyas.MAX_MEMBERS &&
        turn != null && turn in 1..memberCount
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.add_gameya else R.string.edit_gameya)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.gameya_name)) },
                    modifier = Modifier.fillMaxWidth())
                AmountField(amount, { amount = it }, stringResource(R.string.gameya_contribution))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(membersText, { membersText = it.filter(Char::isDigit).take(2) }, singleLine = true,
                        label = { Text(stringResource(R.string.gameya_members)) }, isError = memberCount == null || memberCount !in 2..Gameyas.MAX_MEMBERS,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(turnText, { turnText = it.filter(Char::isDigit).take(2) }, singleLine = true,
                        label = { Text(stringResource(R.string.gameya_turn)) }, isError = turn == null || memberCount == null || turn !in 1..memberCount,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                FlowChips {
                    FilterChip(frequency == Frequency.MONTHLY, { frequency = Frequency.MONTHLY }, label = { Text(stringResource(R.string.freq_monthly)) })
                    FilterChip(frequency == Frequency.WEEKLY, { frequency = Frequency.WEEKLY }, label = { Text(stringResource(R.string.freq_weekly)) })
                }
                DateField(stringResource(R.string.gameya_start), start, { start = it })
                FlowChips {
                    FilterChip(ownerId == null, { ownerId = null }, label = { Text(stringResource(R.string.shared)) })
                    state.snapshot.members.forEach { m -> FilterChip(ownerId == m.id, { ownerId = m.id }, label = { Text(m.displayName) }) }
                }
                if (parsed?.isPositive == true && memberCount != null && memberCount >= 2) {
                    Muted(stringResource(R.string.gameya_payout_preview, money(Money(parsed.minor * memberCount))))
                }
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onDismiss()
                vm.launch {
                    vm.container.debts.saveGameya(state.snapshot.household.id, existing?.id, existing?.version, name, parsed ?: Money.ZERO,
                        memberCount ?: 0, turn ?: 0, frequency, start, ownerId, note)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
