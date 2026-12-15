package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.baytna.app.R
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.netColor
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.Routes
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.warningLabel
import com.baytna.domain.finance.AccountActivityCalculator
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period

@Composable
fun HomeScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budget by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val startDay = state.settings.monthStartDay
    val period = remember(month, startDay) { Period.month(month, startDay) }
    val monthLedger = remember(snapshot, period) { snapshot.ledgerIn(period) }
    // Savings accounts stay out of income/expense figures; account cards still use the full ledger.
    val spendable = remember(snapshot, period) { snapshot.spendableLedgerIn(period) }
    val flow = remember(spendable) { CashFlowCalculator.summarize(spendable) }
    val moved = remember(monthLedger, snapshot) { CashFlowCalculator.movedToSavings(monthLedger, snapshot.savingsAccountIds) }
    val byCategory = remember(spendable) { CashFlowCalculator.spendingByCategory(spendable) }
    val insights = remember(spendable, snapshot.members) { InsightsCalculator.forPeriod(spendable, snapshot.members.map { it.id }) }
    // Same engine as Insights; Home shows only the first two observations.
    val highlights = remember(snapshot, month, startDay) {
        com.baytna.domain.finance.AdvancedInsightsCalculator.build(
            snapshot.spendableLedger, month, startDay, System.currentTimeMillis(), snapshot.members.map { it.id }, largestLimit = 1,
        ).observations.take(2)
    }
    val recent = remember(snapshot, period) { snapshot.active.filter { period.contains(it.occurredAt) }.take(5) }
    val finance = LocalFinanceColors.current
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val today = java.time.LocalDate.now(com.baytna.domain.time.CAIRO)
    val due = remember(planning, today) { planning.dueBy(today.plusDays(3)) }
    val bills = remember(planning, snapshot, period, today) { planning.bills(snapshot, period, today) }
    var confirming by remember { mutableStateOf<com.baytna.app.data.db.RecurringRuleEntity?>(null) }
    confirming?.let { r -> ConfirmOccurrenceDialog(vm, state, r) { confirming = null } }

    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(snapshot.household.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.hello_member, state.me.displayName), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val hidden = state.settings.hideAmounts
                IconButton(onClick = { vm.setHideAmounts(!hidden) }) {
                    Icon(
                        if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SyncChip(state.pendingSync, linked = state.settings.linkedHouseholdId == state.snapshot.household.id) { nav.navigate("cloud") }
            }
        }
        if (extras.drafts.isNotEmpty()) {
            item(key = "captured") {
                SectionCard(Modifier.clickable { nav.navigate("captured") }) {
                    Text(stringResource(R.string.capture_home_banner, extras.drafts.size), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.capture_home_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (due.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.due_soon), style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { nav.navigate("recurring") }) { Text(stringResource(R.string.see_all)) }
                }
            }
            items(due.take(3), key = { "due_" + it.id }) { r -> DueRow(vm, state, r, today) { confirming = r } }
        }
        item { MonthSelector(month, vm::setMonth, startDay = state.settings.monthStartDay) }
        // Account cards show each account in its own currency.
        item { AccountCards(snapshot, snapshot.nativeLedgerIn(period), onOpen = { nav.navigate(Routes.account(it)) }) { nav.navigate("accounts") } }
        item {
            SectionCard(title = stringResource(R.string.cash_flow_this_month)) {
                StatLine(stringResource(R.string.income), money(flow.income), finance.income)
                StatLine(stringResource(R.string.expenses), money(flow.expenses), finance.expense)
                if (flow.refunds.isPositive) {
                    Text(stringResource(R.string.expenses_net_of_refunds, money(flow.refunds)), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatLine(stringResource(R.string.net_cash_flow), money(flow.net, signed = true), netColor(flow.net), bold = moved.minor == 0L)
                if (moved.minor != 0L) {
                    StatLine(stringResource(R.string.moved_to_savings), money(Money(-moved.minor), signed = true), finance.transfer)
                    val available = flow.net - moved
                    StatLine(stringResource(R.string.available_to_spend), money(available, signed = true), netColor(available), bold = true)
                }
                Text(stringResource(R.string.transfers_excluded), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!bills.isEmpty) {
            item { CommitmentsCard(planning.rules, bills, today, limit = 3, hideRuleIds = due.map { it.id }.toSet()) { nav.navigate("recurring") } }
        }
        if (highlights.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.highlights_title)) {
                    ObservationList(highlights, snapshot) { t ->
                        when (t) {
                            is com.baytna.domain.finance.ObservationTarget.Category -> nav.navigate(
                                Routes.history(com.baytna.domain.finance.HistoryFilter.spendingIn(t.categoryId)),
                            )
                            is com.baytna.domain.finance.ObservationTarget.Transaction -> nav.navigate(Routes.editTransaction(id = t.entryId))
                            is com.baytna.domain.finance.ObservationTarget.Section -> nav.navigateTabRoute("insights")
                        }
                    }
                }
            }
        }
        item {
            val b = budget
            SectionCard(title = stringResource(R.string.budget_this_month)) {
                if (b == null) {
                    // A real call to action instead of a one-line notice: what a budget is for, then the button.
                    Text(stringResource(R.string.budget_not_set), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.budget_empty_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.budget_empty_body), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onClick = { nav.navigate("budgets") }) { Text(stringResource(R.string.set_up_budget)) }
                } else {
                    val report = BudgetMath.report(Money(b.budget.planningIncomeMinor), b.allocations.map { it.toAllocation() }, byCategory)
                    val warning = BudgetMath.warningFor(report.totalActual, report.totalAvailable)
                    StatLine(stringResource(R.string.budget_allocated), money(report.totalAvailable), MaterialTheme.colorScheme.onSurface)
                    StatLine(stringResource(R.string.budget_spent), money(report.totalActual), finance.expense)
                    StatLine(stringResource(R.string.budget_remaining), money(report.totalRemaining), netColor(report.totalRemaining), bold = true)
                    Spacer(Modifier.height(8.dp))
                    BudgetProgress(report.percentUsed, warning)
                    // Pace only for the month in progress with real limits; hidden during the pilot (no budget).
                    com.baytna.domain.finance.BudgetInsights.pace(report, period, System.currentTimeMillis())?.let { PaceLine(it) }
                    warningLabel(warning)?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val overs = report.lines.count { it.warning == BudgetWarning.OVER_100 }
                    if (overs > 0) Text(stringResource(R.string.categories_over_limit, overs), color = finance.expense,
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { nav.navigate("budgets") }) { Text(stringResource(R.string.view_budget)) }
                }
            }
        }
        item {
            // Home keeps only the top three; the full breakdown with shares lives on Insights.
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.top_categories), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (insights.categories.size > 3) {
                        TextButton(onClick = {
                            nav.navigate("insights") {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }) { Text(stringResource(R.string.see_all)) }
                    }
                }
                val rows = insights.categories.take(3)
                if (rows.isEmpty()) Text(stringResource(R.string.no_spending_yet), style = MaterialTheme.typography.bodyMedium)
                val max = rows.maxOfOrNull { it.amount.minor } ?: 1L
                rows.forEach { row ->
                    val cat = row.categoryId?.let { snapshot.categoriesById[it] }
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Row {
                            Text(cat?.displayName() ?: stringResource(R.string.uncategorized), Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium)
                            Text(money(row.amount), style = MaterialTheme.typography.bodyMedium)
                        }
                        Bar(row.amount.minor.toFloat() / max, cat?.colorValue() ?: MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.recent_transactions), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { nav.navigate("transactions") }) { Text(stringResource(R.string.see_all)) }
            }
        }
        if (recent.isEmpty()) item { EmptyState(stringResource(R.string.no_transactions_month)) }
        items(recent, key = { it.id }) { tx ->
            TransactionRow(tx, snapshot, showDate = true) { nav.navigate(Routes.editTransaction(id = tx.id)) }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

/**
 * One swipeable card per active account. Each account keeps its own purpose (cash, savings, a member's wallet),
 * so balances are shown side by side and never summed into one household number.
 */
@Composable
fun AccountCards(snapshot: HouseholdSnapshot, monthLedger: List<LedgerEntry>, onOpen: (String) -> Unit = {}, onManage: () -> Unit) {
    val accounts = remember(snapshot) { snapshot.accounts.filter { it.isActive } }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.accounts), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onManage) { Text(stringResource(R.string.see_all)) }
        }
        if (accounts.isEmpty()) {
            EmptyState(stringResource(R.string.no_active_accounts))
            return@Column
        }
        val pager = rememberPagerState { accounts.size }
        HorizontalPager(
            state = pager,
            // The next card peeks in, so it is clear the row scrolls sideways.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(end = if (accounts.size > 1) 40.dp else 0.dp),
            pageSpacing = 12.dp,
            verticalAlignment = Alignment.Top,
            key = { accounts[it].id },
        ) { page ->
            AccountCard(snapshot, accounts[page], monthLedger) { onOpen(accounts[page].id) }
        }
        if (accounts.size > 1) {
            val label = stringResource(R.string.account_page, pager.currentPage + 1, accounts.size)
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).semantics { contentDescription = label },
                horizontalArrangement = Arrangement.Center,
            ) {
                accounts.indices.forEach { i ->
                    val selected = i == pager.currentPage
                    androidx.compose.foundation.layout.Box(
                        Modifier.padding(horizontal = 2.dp).size(if (selected) 6.dp else 5.dp).background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountCard(snapshot: HouseholdSnapshot, account: AccountEntity, monthLedger: List<LedgerEntry>, onOpen: () -> Unit) {
    val finance = LocalFinanceColors.current
    val balance = snapshot.balances[account.id] ?: Money.ZERO
    val activity = remember(account.id, monthLedger) { AccountActivityCalculator.summarize(account.id, monthLedger) }
    val owner = account.ownerUserId?.let { snapshot.membersById[it]?.displayName }
    val cur = account.currency
    SectionCard(Modifier.clickable(onClickLabel = stringResource(R.string.open_account), onClick = onOpen)) {
        Text(account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            listOfNotNull(accountTypeLabel(account.type), if (account.isShared) stringResource(R.string.shared) else owner)
                .joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.account_balance), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(money(balance, currency = cur), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            color = if (balance.minor < 0) finance.expense else MaterialTheme.colorScheme.onSurface)
        if (cur != snapshot.household.currency) ForeignValueLine(snapshot, account)
        if (account.type == AccountType.CREDIT_CARD) {
            // A card's balance is negative while money is owed; the limit minus what is owed is what can still be spent.
            val owed = if (balance.isNegative) -balance else Money.ZERO
            StatLine(stringResource(R.string.card_owed), money(owed, currency = cur), finance.expense)
            account.creditLimitMinor?.let { limit ->
                StatLine(stringResource(R.string.card_available), money(Money(limit) - owed, currency = cur), MaterialTheme.colorScheme.onSurface)
            }
            val status = snapshot.cardStatus(account, java.time.LocalDate.now(com.baytna.domain.time.CAIRO))
            if (status != null && (status.statementDue.isPositive || status.isOverdue)) {
                Text(dueLabel(status) + " · " + stringResource(R.string.card_pay_amount_by, money(status.statementDue, currency = cur),
                    dateText(status.nextDue)), style = MaterialTheme.typography.bodyMedium, color = dueColor(status), fontWeight = FontWeight.Medium)
            } else account.paymentDueDay?.let { day ->
                Text(stringResource(R.string.card_due_day, day), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        // Labelled as this account's own movements: household income can land in a different account.
        Text(stringResource(R.string.account_activity_month), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (activity.count == 0) {
            Text(stringResource(R.string.account_no_activity), style = MaterialTheme.typography.bodyMedium)
        } else {
            StatLine(stringResource(R.string.account_money_in), money(activity.moneyIn, currency = cur), finance.income)
            StatLine(stringResource(R.string.account_money_out), money(activity.moneyOut, currency = cur), finance.expense)
            if (activity.transfersIn.isPositive) {
                StatLine(stringResource(R.string.account_transfers_in), money(activity.transfersIn, currency = cur), MaterialTheme.colorScheme.onSurface)
            }
            if (activity.transfersOut.isPositive) {
                StatLine(stringResource(R.string.account_transfers_out), money(activity.transfersOut, currency = cur), MaterialTheme.colorScheme.onSurface)
            }
            StatLine(stringResource(R.string.account_net_change), money(activity.net, signed = true, currency = cur), netColor(activity.net), bold = true)
        }
    }
}

@Composable
fun SyncChip(pending: Int, linked: Boolean, onClick: () -> Unit) {
    if (linked && pending == 0) {
        // All synced: a quiet icon and word instead of a chip, still tappable to open sync settings.
        Row(
            Modifier.minimumInteractiveComponentSize().clickable(onClick = onClick).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.CloudDone, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.sync_on_short), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    // Tapping the status opens sync settings, so the chip never looks tappable without doing anything.
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                when {
                    linked && pending > 0 -> stringResource(R.string.sync_on_pending, pending)
                    linked -> stringResource(R.string.sync_on_short)
                    pending > 0 -> stringResource(R.string.sync_local_pending, pending)
                    else -> stringResource(R.string.sync_local_only)
                },
            )
        },
        leadingIcon = {
            val icon = when {
                linked && pending > 0 -> Icons.Filled.CloudUpload
                linked -> Icons.Filled.CloudDone
                pending > 0 -> Icons.Filled.CloudOff
                else -> Icons.Filled.PhoneAndroid
            }
            Icon(icon, null, Modifier.size(18.dp))
        },
    )
}

@Composable
fun StatLine(label: String, value: String, color: androidx.compose.ui.graphics.Color, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(8.dp))
        Text(value, color = color, style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
fun Bar(fraction: Float, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(3.dp)
    androidx.compose.foundation.layout.Box(
        modifier.padding(top = 4.dp).fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, shape),
    ) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(color, shape))
    }
}
