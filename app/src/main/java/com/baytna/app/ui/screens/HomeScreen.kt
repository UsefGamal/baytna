package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.draw.clip
import com.baytna.app.ui.IconBadge
import com.baytna.app.ui.SectionTitle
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
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.HorizontalDivider
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.InfoButton
import com.baytna.app.ui.MiniFigure
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import com.baytna.app.ui.shortAmount
import com.baytna.app.ui.toneColor
import com.baytna.app.R
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.netColor
import com.baytna.app.ui.AppState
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
import com.baytna.app.ui.RollingText
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.sharedCard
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
    val starts = state.monthStarts
    val period = remember(month, starts) { Period.month(month, starts) }
    val monthLedger = remember(snapshot, period) { snapshot.ledgerIn(period) }
    // Savings accounts stay out of income/expense figures; account cards still use the full ledger.
    val spendable = remember(snapshot, period) { snapshot.spendableLedgerIn(period) }
    val flow = remember(spendable) { CashFlowCalculator.summarize(spendable) }
    val moved = remember(monthLedger, snapshot) { CashFlowCalculator.movedToSavings(monthLedger, snapshot.savingsAccountIds) }
    val byCategory = remember(spendable) { CashFlowCalculator.spendingByCategory(spendable) }
    val insights = remember(spendable, snapshot.members) { InsightsCalculator.forPeriod(spendable, snapshot.members.map { it.id }) }
    // Same engine as Insights; Home shows only the first two observations.
    val highlights = remember(snapshot, month, starts) {
        com.baytna.domain.finance.AdvancedInsightsCalculator.build(
            snapshot.spendableLedger, month, starts, System.currentTimeMillis(), snapshot.members.map { it.id }, largestLimit = 1,
        ).observations.take(2)
    }
    val recent = remember(snapshot, period) { snapshot.active.filter { period.contains(it.occurredAt) }.take(3) }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val today = java.time.LocalDate.now(com.baytna.domain.time.CAIRO)
    val current = !today.isBefore(period.startDate) && !today.isAfter(period.endDateInclusive)
    val due = remember(planning, today) { planning.dueBy(today.plusDays(3)) }
    val bills = remember(planning, snapshot, period, today) { planning.bills(snapshot, period, today) }
    val salary = rememberSalaryChecklist(vm, state)?.takeIf { it.isCurrent(today) }
    val yearly = remember(planning, today, starts) { planning.yearlyPlan(today, starts) }
    var confirming by remember { mutableStateOf<com.baytna.app.data.db.RecurringRuleEntity?>(null) }
    confirming?.let { r -> ConfirmOccurrenceDialog(vm, state, r) { confirming = null } }

    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Home, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(snapshot.household.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    val hidden = state.settings.hideAmounts
                    FilledTonalIconButton(onClick = { vm.setHideAmounts(!hidden) }) {
                        Icon(
                            if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts),
                        )
                    }
                }
                // The sync status can be long, so it sits under the household's name instead of squeezing it.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hello_member, state.me.displayName), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    SyncChip(state.pendingSync, linked = state.settings.linkedHouseholdId == state.snapshot.household.id) { nav.navigate("cloud") }
                }
            }
        }
        val offer = !state.settings.remindersEnabled && !state.settings.reminderOfferDismissed
        if (salary != null || extras.drafts.isNotEmpty() || due.isNotEmpty() || offer) {
            item(key = "todo") {
                TodoCard(vm, state, nav, salary, extras.drafts.size, due, today, offer) { confirming = it }
            }
        }
        if (com.baytna.domain.finance.Weeks.isCheckInDay(today)) {
            item(key = "week") {
                val week = remember(snapshot, today) {
                    com.baytna.domain.finance.WeekCalculator.summarize(snapshot.spendableLedger, com.baytna.domain.finance.Weeks.lastComplete(today))
                }
                WeekCheckInCard(week)
            }
        }
        item { MonthSelector(month, vm::setMonth, starts = state.monthStarts) }
        item(key = "available") {
            // The savings plan holds back what is not moved yet, and the yearly costs their share of the month. Only in
            // the budget month in progress, and never more than what is there.
            val plan = snapshot.household.savingsPlan
            val held = if (plan.isSet && current) {
                com.baytna.domain.planning.SavingsPlanMonth(plan, moved, flow.income).held(flow.net - moved)
            } else Money.ZERO
            val heldYearly = if (current) {
                Money(minOf(yearly.toHold(plan, moved).minor, (flow.net - moved - held).minor.coerceAtLeast(0)))
            } else Money.ZERO
            AvailableCard(flow, moved, held, heldYearly, current) { nav.navigateTabRoute("transactions") }
        }
        // Account cards show each account in its own currency.
        item { AccountCards(snapshot, snapshot.nativeLedgerIn(period), onOpen = { nav.navigate(Routes.account(it)) }) { nav.navigate("accounts") } }
        item(key = "budget") { HomeBudgetCard(budget, byCategory, period, today) { nav.navigateTabRoute("budgets") } }
        // Always about now, so it only shows with the budget month in progress.
        if (current) {
            item(key = "forecast") { ForecastHomeCard(vm, state, showRoom = budget == null) { nav.navigate("forecast") } }
        }
        if (!bills.isEmpty) {
            item { CommitmentsCard(planning.rules, bills, today, limit = 3, hideRuleIds = due.map { it.id }.toSet()) { nav.navigate("recurring") } }
        }
        if (highlights.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.what_stands_out), icon = Icons.Filled.Lightbulb,
                    container = MaterialTheme.colorScheme.tertiaryContainer) {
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
            // Home keeps only the top three as tiles; the full breakdown with shares lives on Insights.
            val openInsights = {
                nav.navigate("insights") {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
            SectionCard(
                title = stringResource(R.string.top_categories), icon = Icons.Filled.Category,
                action = stringResource(R.string.see_all).takeIf { insights.categories.size > 3 },
                onAction = openInsights,
            ) {
                val rows = insights.categories.take(3)
                if (rows.isEmpty()) Text(stringResource(R.string.no_spending_yet), style = MaterialTheme.typography.bodyMedium)
                val max = rows.maxOfOrNull { it.amount.minor } ?: 1L
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        val cat = row.categoryId?.let { snapshot.categoriesById[it] }
                        CategoryTile(
                            name = cat?.displayName() ?: stringResource(R.string.uncategorized),
                            icon = com.baytna.app.ui.CategoryIcons.of(cat?.icon ?: "other"),
                            color = cat?.colorValue() ?: MaterialTheme.colorScheme.primary,
                            amount = money(row.amount, whole = true),
                            fraction = row.amount.minor.toFloat() / max,
                            modifier = Modifier.weight(1f),
                        ) { nav.navigate(Routes.history(com.baytna.domain.finance.HistoryFilter.spendingIn(row.categoryId))) }
                    }
                    // Keep tiles the same width when there are fewer than three categories.
                    repeat(3 - rows.size) { if (rows.isNotEmpty()) Spacer(Modifier.weight(1f)) }
                }
            }
        }
        item {
            SectionCard(
                title = stringResource(R.string.recent_transactions), icon = Icons.AutoMirrored.Filled.ReceiptLong,
                action = stringResource(R.string.see_all),
                onAction = { nav.navigateTabRoute("transactions") },
            ) {
                if (recent.isEmpty()) EmptyState(stringResource(R.string.no_transactions_month))
                recent.forEach { tx ->
                    TransactionRow(tx, snapshot, showDate = true, horizontalPadding = 0.dp) { nav.navigate(Routes.editTransaction(id = tx.id)) }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

/**
 * The answer Home leads with: what is left to spend this month, with income, expenses and savings under it. Tapping the
 * card shows how it is worked out, to the piastre. A finished month holds nothing back, so there it is what was left over.
 */
@Composable
private fun AvailableCard(
    flow: com.baytna.domain.finance.CashFlowSummary, moved: Money, held: Money, heldYearly: Money, current: Boolean, onTransactions: () -> Unit,
) {
    val finance = LocalFinanceColors.current
    val available = flow.net - moved - held - heldYearly
    val label = stringResource(if (current) R.string.available_to_spend else R.string.remaining_after_savings)
    var open by remember { mutableStateOf(false) }
    val how = stringResource(R.string.how_worked_out)
    SectionCard(Modifier.clickable(onClickLabel = how) { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(label, Icons.Filled.Payments, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        RollingText(available.minor, money(available, whole = true)) { shown ->
            HeroAmount(shown, color = if (available.isNegative) finance.expense else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniFigure(Icons.Filled.ArrowDownward, stringResource(R.string.income), shortAmount(flow.income), finance.income, Modifier.weight(1f))
            MiniFigure(Icons.Filled.ArrowUpward, stringResource(R.string.expenses), shortAmount(flow.expenses), finance.expense, Modifier.weight(1f))
            MiniFigure(Icons.Filled.Savings, stringResource(R.string.review_saved), shortAmount(moved), finance.transfer, Modifier.weight(1f))
        }
    }
    if (open) {
        DetailsSheet(how, onDismiss = { open = false }) {
            AvailableDetails(flow, moved, held, heldYearly, label) { open = false; onTransactions() }
        }
    }
}

@Composable
internal fun AvailableDetails(
    flow: com.baytna.domain.finance.CashFlowSummary, moved: Money, held: Money, heldYearly: Money, label: String, onTransactions: () -> Unit,
) {
    val finance = LocalFinanceColors.current
    val available = flow.net - moved - held - heldYearly
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    StatLine(stringResource(R.string.income), money(flow.income), finance.income)
    StatLine(stringResource(R.string.expenses), money(-flow.expenses), finance.expense)
    if (flow.refunds.isPositive) {
        Text(stringResource(R.string.expenses_net_of_refunds, money(flow.refunds)), style = MaterialTheme.typography.bodySmall, color = muted)
    }
    StatLine(stringResource(R.string.net_cash_flow), money(flow.net, signed = true), netColor(flow.net))
    if (moved.minor != 0L) StatLine(stringResource(R.string.moved_to_savings), money(-moved, signed = true), finance.transfer)
    if (held.isPositive) StatLine(stringResource(R.string.plan_held), money(-held), finance.transfer)
    if (heldYearly.isPositive) StatLine(stringResource(R.string.yearly_held), money(-heldYearly), finance.transfer)
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    StatLine(label, money(available), netColor(available), bold = true)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.transfers_excluded), style = MaterialTheme.typography.bodySmall, color = muted)
    Spacer(Modifier.height(16.dp))
    Button(onClick = onTransactions, Modifier.fillMaxWidth()) { Text(stringResource(R.string.see_transactions)) }
}

/** The month's budget at a glance: what is left, a bar with today's even pace, and one tag for its state. */
@Composable
private fun HomeBudgetCard(
    budget: com.baytna.app.ui.BudgetState?, byCategory: Map<String?, Money>, period: Period, today: java.time.LocalDate, onOpen: () -> Unit,
) {
    val title = stringResource(R.string.budget_this_month)
    if (budget == null) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(title, Icons.Filled.TrackChanges, modifier = Modifier.weight(1f))
                StatusTag(stringResource(R.string.budget_not_set), Tone.NEUTRAL)
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.budget_empty_short), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onOpen, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_up_budget)) }
        }
        return
    }
    val report = BudgetMath.report(Money(budget.budget.planningIncomeMinor), budget.allocations.map { it.toAllocation() }, byCategory)
    val warning = BudgetMath.warningFor(report.totalActual, report.totalAvailable)
    val pace = com.baytna.domain.finance.BudgetInsights.pace(report, period, System.currentTimeMillis())
    val ahead = pace?.status == com.baytna.domain.finance.PaceStatus.AHEAD
    val tone = when {
        warning == BudgetWarning.OVER_100 -> Tone.BAD
        warning == BudgetWarning.AT_90 || ahead -> Tone.WARN
        else -> Tone.GOOD
    }
    SectionCard(Modifier.clickable(onClickLabel = stringResource(R.string.view_budget), onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, Icons.Filled.TrackChanges, modifier = Modifier.weight(1f))
            if (pace != null) {
                InfoButton(title) {
                    PaceLine(pace)
                    Text(stringResource(R.string.pace_marker_hint), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (report.totalAvailable.isPositive) {
                StatusTag(
                    when {
                        warning == BudgetWarning.OVER_100 || warning == BudgetWarning.AT_90 -> warningLabel(warning) ?: ""
                        ahead -> stringResource(R.string.budget_ahead)
                        else -> stringResource(R.string.budget_on_track)
                    },
                    tone,
                )
            }
        }
        StatLine(stringResource(R.string.budget_remaining), money(report.totalRemaining, whole = true),
            if (report.totalRemaining.isNegative) toneColor(Tone.BAD) else MaterialTheme.colorScheme.onSurface, bold = true)
        Spacer(Modifier.height(4.dp))
        MarkerBar(
            fraction = report.percentUsed / 100f, marker = pace?.let { it.elapsedPercent / 100f },
            fill = toneColor(tone), track = MaterialTheme.colorScheme.surfaceContainerHigh,
            markerColor = MaterialTheme.colorScheme.onSurface,
        )
        Text(stringResource(R.string.budget_spent_of, money(report.totalActual, whole = true), money(report.totalAvailable, whole = true)),
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        com.baytna.domain.finance.SafeToSpendCalculator.of(report, period, today)?.let { safe ->
            StatLine(stringResource(R.string.safe_to_spend), money(safe.perDay, whole = true), MaterialTheme.colorScheme.onSurface)
        }
        val overs = report.lines.count { it.warning == BudgetWarning.OVER_100 }
        if (overs > 0) {
            Spacer(Modifier.height(4.dp))
            StatusTag(stringResource(R.string.categories_over_limit, overs), Tone.BAD)
        }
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
        SectionTitle(stringResource(R.string.accounts), Icons.Filled.AccountBalanceWallet, action = stringResource(R.string.see_all), onAction = onManage)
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
    SectionCard(Modifier.sharedCard("account-${account.id}").clickable(onClickLabel = stringResource(R.string.open_account), onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(accountIcon(account.type), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(accountTypeLabel(account.type), if (account.isShared) stringResource(R.string.shared) else owner)
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.account_balance), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        RollingText(balance.minor, money(balance, currency = cur, whole = true)) { shown ->
            Text(shown, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                color = if (balance.minor < 0) finance.expense else MaterialTheme.colorScheme.onSurface)
        }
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
        Spacer(Modifier.height(8.dp))
        // Only the change here; the account's own page lists what came in and went out.
        if (activity.count == 0) {
            Text(stringResource(R.string.account_no_activity), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val up = !activity.net.isNegative
            StatusTag(stringResource(R.string.account_change_month, money(activity.net, signed = true, currency = cur, whole = true)),
                if (up) Tone.GOOD else Tone.NEUTRAL, icon = if (up) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown)
        }
    }
}

/** What came into and went out of one account in a budget month, in the account's own currency. */
@Composable
internal fun AccountActivityLines(account: AccountEntity, monthLedger: List<LedgerEntry>) {
    val finance = LocalFinanceColors.current
    val cur = account.currency
    val activity = remember(account.id, monthLedger) { AccountActivityCalculator.summarize(account.id, monthLedger) }
    if (activity.count == 0) {
        Text(stringResource(R.string.account_no_activity), style = MaterialTheme.typography.bodyMedium)
        return
    }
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

@Composable
fun SyncChip(pending: Int, linked: Boolean, onClick: () -> Unit) {
    if (linked && pending == 0) {
        // All synced: a quiet icon and word instead of a chip, still tappable to open sync settings.
        Box(Modifier.minimumInteractiveComponentSize().clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Row(
                Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CloudDone, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.sync_on_short), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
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
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(animatedFraction(fraction)).height(6.dp).background(color, shape))
    }
}

private fun accountIcon(type: AccountType): androidx.compose.ui.graphics.vector.ImageVector = when (type) {
    AccountType.CASH -> Icons.Filled.Payments
    AccountType.BANK -> Icons.Filled.AccountBalance
    AccountType.CREDIT_CARD -> Icons.Filled.CreditCard
    AccountType.SAVINGS -> Icons.Filled.Savings
    else -> Icons.Filled.AccountBalanceWallet
}

/** One of Home's three top-category tiles: icon, name, amount and a thin bar scaled to the largest of the three. */
@Composable
private fun CategoryTile(
    name: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: androidx.compose.ui.graphics.Color,
    amount: String,
    fraction: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconBadge(icon, color, size = 36.dp)
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(amount, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        Bar(fraction, color)
    }
}
