package com.baytna.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baytna.app.R
import com.baytna.app.data.db.BudgetAllocationEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.PageTop
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.SectionTitle
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.Tone
import com.baytna.app.ui.bleed
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.house.LitIcon
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.BudgetDraft
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.CategoryBudgetLine
import com.baytna.domain.finance.DraftLimit
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.AllocationType
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.CategoryType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.money.sum
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate
import java.time.YearMonth

/** A budget line being added or changed. A new one starts with [accountId] and [categoryId] chosen. */
internal data class AllocationEdit(
    val type: AllocationType, val existing: BudgetAllocationEntity?, val accountId: String? = null, val categoryId: String? = null,
)

@Composable
fun BudgetsScreen(vm: MainViewModel, state: AppState.Ready) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budgetState by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val finance = LocalFinanceColors.current
    val canImport by vm.canImportBudget.collectAsStateWithLifecycle()
    var managing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<BudgetChange?>(null) }
    var editIncome by remember { mutableStateOf(false) }
    var editAllocation by remember { mutableStateOf<AllocationEdit?>(null) }
    val locale = currentLocale()

    val today = LocalDate.now(CAIRO)
    val entries = remember(snapshot, month, state.monthStarts) { snapshot.spendableLedgerIn(Period.month(month, state.monthStarts)) }
    // The same income as Home and Insights show for this month.
    val received = remember(entries) { CashFlowCalculator.summarize(entries).income }
    // The account whose limits are listed; null lists them all.
    var accountShown by rememberSaveable { mutableStateOf<String?>(null) }

    // Last month's real figures, offered as a starting point while this month has no budget.
    val previousMonth = month.minusMonths(1)
    val previousPeriod = Period.month(previousMonth, state.monthStarts)
    val (draft, draftByAccount) = remember(snapshot, month, state.monthStarts) {
        fun draft(split: Set<String>) = BudgetDraft.fromMonth(
            snapshot.ledgerIn(previousPeriod), snapshot.savingsAccountIds,
            snapshot.categories.filter { it.type == CategoryType.EXPENSE && it.isActive }.map { it.id }.toSet(), split,
        )
        draft(emptySet()) to draft(snapshot.limitAccounts().map { it.id }.toSet())
    }
    var reviewing by rememberSaveable(month.toString()) { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "top") {
            PageTop(stringResource(R.string.family_rooms), LocalHouseColors.current.wall, LocalHouseColors.current.onWall, Modifier.bleed(16.dp)) {
                MonthSelector(month, vm::setMonth, starts = state.monthStarts)
            }
        }
        val bs = budgetState
        if (reviewing) {
            item {
                BudgetDraftCard(
                    month = month,
                    sourceMonth = previousMonth,
                    unfinished = !previousPeriod.endDateInclusive.isBefore(LocalDate.now(CAIRO)),
                    draft = draft,
                    draftByAccount = draftByAccount,
                    state = state,
                    replaces = bs != null,
                    onCancel = { reviewing = false },
                    onCreate = { income, limits, savings ->
                        vm.launch(onSuccess = { reviewing = false }) {
                            createBudgetWithLimits(snapshot.household.id, month, income.minor, limits, savings.minor,
                                replaceVersion = bs?.budget?.version)
                        }
                    },
                )
            }
            return@LazyColumn
        }
        if (bs == null) {
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LitIcon(Ph.Target)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.no_budget_for, Fmt.monthTitle(month, locale)), style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                            Spacer(Modifier.height(4.dp))
                            Text(stringResource(R.string.budget_explainer), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    val copyPrevious = { vm.launch { createMonthlyBudget(snapshot.household.id, month, copyPrevious = true, starts = state.monthStarts) } }
                    if (draft.limits.isNotEmpty()) {
                        Button(onClick = { reviewing = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.create_from_spending), textAlign = TextAlign.Center)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    // Only when there is one: importing nothing would leave an empty budget behind.
                    if (canImport) {
                        OutlinedButton(onClick = copyPrevious, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.create_from_last_month), textAlign = TextAlign.Center)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedButton(onClick = { vm.launch { createMonthlyBudget(snapshot.household.id, month, copyPrevious = false, starts = state.monthStarts) } },
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.create_empty_budget)) }
                }
            }
            return@LazyColumn
        }

        val report = BudgetMath.report(Money(bs.budget.planningIncomeMinor), bs.allocations.map { it.toAllocation() }, entries)
        val plan = report.plan

        item {
            SectionCard(
                title = stringResource(R.string.zero_based_plan), icon = Ph.CalendarDots,
                action = stringResource(R.string.edit), onAction = { editIncome = true },
                info = { Text(stringResource(R.string.allocations_not_transactions)) },
            ) {
                val over = plan.isOverAllocated
                HeroFigure(stringResource(R.string.unallocated), money(plan.unallocated), if (over) finance.expense else MaterialTheme.colorScheme.onSurface) {
                    when {
                        over -> StatusTag(stringResource(R.string.plan_over_income), Tone.BAD)
                        plan.planningIncome.isPositive && plan.unallocated.minor == 0L -> StatusTag(stringResource(R.string.budget_all_assigned), Tone.GOOD)
                    }
                }
                if (over) Text(stringResource(R.string.over_allocated), style = MaterialTheme.typography.bodyMedium, color = finance.expense)
                PlanShares(plan.planningIncome, listOf(
                    Triple(R.string.category_limits_total, plan.categoryAllocations, MaterialTheme.colorScheme.primary),
                    Triple(R.string.savings_allocations, plan.savingsAllocations, finance.transfer),
                    Triple(R.string.reserve, plan.reserve, MaterialTheme.colorScheme.tertiary),
                    Triple(R.string.other_planned, plan.otherAllocations, MaterialTheme.colorScheme.outline),
                ))
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                StatLine(stringResource(R.string.planning_income), money(plan.planningIncome), MaterialTheme.colorScheme.onSurface, bold = true)
                if (received.isPositive && received != plan.planningIncome) {
                    UseAmountRow(stringResource(R.string.budget_income_received, money(received)), received) {
                        vm.launch { updateBudget(bs.budget.id, bs.budget.version, received.minor, bs.budget.rolloverEnabled) }
                    }
                }
                SwitchRow(stringResource(R.string.rollover_next_month), bs.budget.rolloverEnabled, { enabled ->
                    vm.launch { updateBudget(bs.budget.id, bs.budget.version, bs.budget.planningIncomeMinor, enabled) }
                }, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { managing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.budget_manage), textAlign = TextAlign.Center)
                }
            }
        }

        item {
            SectionCard(
                title = stringResource(R.string.category_limits), icon = Ph.SquaresFour,
                action = stringResource(R.string.add),
                onAction = { editAllocation = AllocationEdit(AllocationType.CATEGORY_LIMIT, null, accountShown) },
            ) {
                if (report.lines.isEmpty()) {
                    Text(stringResource(R.string.no_category_limits), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Accounts to look at one by one, once a limit is for one of them.
                val accountIds = report.lines.mapNotNull { it.allocation.accountId }.distinct()
                val shown = accountShown?.takeIf { it in accountIds }
                if (accountIds.isNotEmpty()) {
                    FlowChips {
                        FilterChip(shown == null, { accountShown = null }, label = { Text(stringResource(R.string.limit_all)) })
                        accountIds.forEach { id -> FilterChip(shown == id, { accountShown = id }, label = { Text(limitAccountName(id, snapshot)) }) }
                    }
                }
                val lines = report.lines.filter { shown == null || it.allocation.accountId == shown }
                if (shown != null) AccountLimitsSummary(lines, CashFlowCalculator.spendingByAccountAndCategory(entries)[shown].orEmpty().values.toList().sum())
                val rates = remember(report, entries, today) { spendingRates(report, entries, Period.month(month, state.monthStarts), today) }
                // Limits in trouble first, then the household's own order.
                lines.sortedByDescending { it.warning }.forEachIndexed { i, line ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val cat = line.allocation.categoryId?.let { snapshot.categoriesById[it] }
                    val entity = bs.allocations.first { it.id == line.allocation.id }
                    Row(
                        Modifier.fillMaxWidth().clickable { editAllocation = AllocationEdit(AllocationType.CATEGORY_LIMIT, entity) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LitIcon(CategoryIcons.of(cat?.icon ?: "other"))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val rate = rates.of(line)
                            if (rate != null) {
                                // With one account on screen its name is on the chip.
                                RateRow(if (shown == null) limitLabel(cat?.displayName() ?: "", line, snapshot) else cat?.displayName() ?: "", rate)
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(cat?.displayName() ?: "", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.width(8.dp))
                                    LimitTag(line.warning)
                                }
                                if (shown == null) limitAccount(line, snapshot)?.let { Muted(it) }
                                Spacer(Modifier.height(6.dp))
                                BudgetProgress(line.percentUsed, line.warning)
                            }
                            Spacer(Modifier.height(4.dp))
                            // Two lines when they do not fit side by side, never a narrow column of broken amounts.
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.spent_of_limit, money(line.actual), money(line.available)), Modifier.padding(end = 8.dp),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    if (line.remaining.isNegative) stringResource(R.string.review_budget_over, money(-line.remaining))
                                    else stringResource(R.string.remaining_amount, money(line.remaining)),
                                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                    color = if (line.remaining.isNegative) finance.expense else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            if (line.allocation.rollover.minor != 0L) {
                                Muted(stringResource(R.string.includes_rollover, money(line.allocation.rollover, signed = true)))
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionCard {
                SectionTitle(stringResource(R.string.savings_and_reserve), Ph.PiggyBank)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editAllocation = AllocationEdit(AllocationType.SAVINGS, null) }) { Text(stringResource(R.string.add_savings)) }
                    TextButton(onClick = { editAllocation = AllocationEdit(AllocationType.RESERVE, null) }) { Text(stringResource(R.string.add_reserve)) }
                }
                // The savings plan is one amount for every month, so only this month and later ones are held against it.
                val saving = snapshot.household.savingsPlan
                val current = budgetMonthOf(LocalDate.now(CAIRO), state.monthStarts)
                if (saving.isSet && month >= current && plan.savingsAllocations != saving.monthly) {
                    // With several savings lines there is no telling which one to change.
                    val lines = bs.allocations.filter { it.allocationType == AllocationType.SAVINGS }
                    val line = lines.singleOrNull()
                    val use = {
                        vm.launch {
                            saveAllocation(bs.budget.id, line?.id, line?.version, AllocationType.SAVINGS, null, saving.monthly.minor, line?.label)
                        }
                    }
                    UseAmountRow(stringResource(R.string.budget_savings_plan, money(saving.monthly)), saving.monthly, use.takeIf { lines.size <= 1 })
                }
                val others = bs.allocations.filter { it.allocationType != AllocationType.CATEGORY_LIMIT }
                others.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().clickable { editAllocation = AllocationEdit(a.allocationType, a) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LitIcon(if (a.allocationType == AllocationType.RESERVE) Ph.Shield else Ph.PiggyBank)
                        Spacer(Modifier.width(12.dp))
                        Text(a.label?.takeIf { it.isNotBlank() } ?: allocationTypeLabel(a.allocationType), Modifier.weight(1f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(money(Money(a.allocatedMinor)), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    val bs = budgetState
    if (editIncome && bs != null) {
        AmountDialog(
            title = stringResource(R.string.planning_income),
            initial = Money(bs.budget.planningIncomeMinor),
            onDismiss = { editIncome = false },
            onSave = { m ->
                editIncome = false
                vm.launch { updateBudget(bs.budget.id, bs.budget.version, m.minor, bs.budget.rolloverEnabled) }
            },
        )
    }
    val thisTitle = Fmt.monthTitle(month, locale)
    val previousTitle = Fmt.monthTitle(previousMonth, locale)
    if (managing && bs != null) {
        DetailsSheet(stringResource(R.string.budget_manage), onDismiss = { managing = false }) {
            BudgetManageOptions(
                previousTitle, hasSpending = draft.limits.isNotEmpty(), canImport = canImport,
                onFill = { managing = false; reviewing = true },
                onImport = { managing = false; confirm = BudgetChange.IMPORT },
                onDelete = { managing = false; confirm = BudgetChange.DELETE },
            )
        }
    }
    val change = confirm
    if (change != null && bs != null) {
        val delete = change == BudgetChange.DELETE
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (delete) stringResource(R.string.budget_delete_q, thisTitle) else stringResource(R.string.budget_import_q, previousTitle)) },
            text = { Text(if (delete) stringResource(R.string.budget_delete_body) else stringResource(R.string.budget_replace_warning, thisTitle)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.launch {
                        if (delete) deleteBudget(bs.budget.id, bs.budget.version)
                        else createMonthlyBudget(snapshot.household.id, month, copyPrevious = true, starts = state.monthStarts, replaceVersion = bs.budget.version)
                    }
                }) {
                    Text(stringResource(if (delete) R.string.delete else R.string.budget_replace), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val edit = editAllocation
    if (edit != null && bs != null) {
        AllocationDialog(
            vm = vm,
            state = state,
            budgetId = bs.budget.id,
            edit = edit,
            used = bs.allocations.mapNotNull { a -> a.categoryId?.let { it to a.accountId } }.toSet(),
            onDismiss = { editAllocation = null },
        )
    }
}

private enum class BudgetChange { IMPORT, DELETE }

/** Where this month's amounts can come from instead, and deleting the budget. */
@Composable
internal fun BudgetManageOptions(
    previousTitle: String, hasSpending: Boolean, canImport: Boolean, onFill: () -> Unit, onImport: () -> Unit, onDelete: () -> Unit,
) {
    ManageRow(
        Ph.ClockCounterClockwise, stringResource(R.string.budget_fill_spending),
        if (hasSpending) stringResource(R.string.budget_fill_hint) else stringResource(R.string.budget_no_spending, previousTitle),
        enabled = hasSpending, onClick = onFill,
    )
    ManageRow(
        Ph.Copy, stringResource(R.string.create_from_last_month),
        if (canImport) stringResource(R.string.budget_import_hint, previousTitle) else stringResource(R.string.budget_nothing_to_import, previousTitle),
        enabled = canImport, onClick = onImport,
    )
    ManageRow(
        Ph.Trash, stringResource(R.string.budget_delete), stringResource(R.string.budget_delete_hint),
        color = MaterialTheme.colorScheme.error, onClick = onDelete,
    )
}

@Composable
private fun ManageRow(icon: ImageVector, label: String, hint: String, color: Color = MaterialTheme.colorScheme.onSurface, enabled: Boolean = true, onClick: () -> Unit) {
    val shown = if (enabled) color else color.copy(alpha = 0.38f)
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(hint) },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = shown, leadingIconColor = shown),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
}

/** Accounts a limit can be for: the ones whose spending counts in budgets. */
private fun HouseholdSnapshot.limitAccounts() = accounts.filter { it.isActive && it.type != AccountType.SAVINGS }

@Composable
private fun limitAccountName(id: String, snapshot: HouseholdSnapshot): String =
    snapshot.accountsById[id]?.name ?: stringResource(R.string.limit_missing_account)

/** The account a limit is for, "Other accounts" when it covers what the category's account limits leave, or null for all accounts. */
@Composable
internal fun limitAccount(line: CategoryBudgetLine, snapshot: HouseholdSnapshot): String? =
    line.allocation.accountId?.let { limitAccountName(it, snapshot) } ?: if (line.otherAccounts) stringResource(R.string.limit_other_accounts) else null

/** A limit's [category] name, with its account when it is not for all of them. */
@Composable
internal fun limitLabel(category: String, line: CategoryBudgetLine, snapshot: HouseholdSnapshot): String =
    listOfNotNull(category, limitAccount(line, snapshot)).joinToString(" · ")

/** One account's limits together, and what was spent from it that none of them covers. */
@Composable
private fun AccountLimitsSummary(lines: List<CategoryBudgetLine>, spent: Money) {
    val available = lines.map { it.available }.sum()
    val actual = lines.map { it.actual }.sum()
    val left = available - actual
    StatLine(stringResource(R.string.budget_remaining), money(left), if (left.isNegative) LocalFinanceColors.current.expense else MaterialTheme.colorScheme.onSurface, bold = true)
    Muted(stringResource(R.string.spent_of_limit, money(actual), money(available)))
    val outside = spent - actual
    if (outside.isPositive) Muted(stringResource(R.string.limit_outside, money(outside)))
}

/** Where a limit stands, in a word. */
@Composable
private fun LimitTag(warning: BudgetWarning) = when (warning) {
    BudgetWarning.OVER_100 -> StatusTag(stringResource(R.string.budget_tag_over), Tone.BAD)
    BudgetWarning.AT_90, BudgetWarning.AT_75 -> StatusTag(stringResource(R.string.budget_tag_close), Tone.WARN)
    BudgetWarning.NONE -> StatusTag(stringResource(R.string.budget_tag_ok), Tone.GOOD)
}

/** How the planned income is divided: one bar, then a line per part. The empty end of the bar is what is not assigned. */
@Composable
private fun PlanShares(income: Money, parts: List<Triple<Int, Money, Color>>) {
    val used = parts.filter { it.second.isPositive }
    if (used.isEmpty()) return
    val total = used.sumOf { it.second.minor }
    Spacer(Modifier.height(8.dp))
    // The lines under the bar say the same in words, so screen readers skip it.
    Row(
        Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        used.forEach { (_, amount, color) -> Box(Modifier.weight(amount.minor.toFloat()).fillMaxHeight().background(color)) }
        val free = income.minor - total
        if (free > 0) Spacer(Modifier.weight(free.toFloat()))
    }
    Spacer(Modifier.height(8.dp))
    used.forEach { (label, amount, color) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(money(amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** An amount known from elsewhere in the app that differs from the one planned here, with a button to use it. */
@Composable
private fun UseAmountRow(text: String, amount: Money, onUse: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onUse != null) TextButton(onClick = onUse) { Text(stringResource(R.string.budget_use_amount, money(amount))) }
    }
}

/** Last month's income, spending and savings as editable amounts; nothing is saved until the user creates the budget. */
@Composable
private fun BudgetDraftCard(
    month: YearMonth,
    sourceMonth: YearMonth,
    unfinished: Boolean,
    draft: BudgetDraft,
    /** The same figures with a limit for each account that was spent from. */
    draftByAccount: BudgetDraft,
    state: AppState.Ready,
    /** The month already has a budget, and creating this one takes its place. */
    replaces: Boolean,
    onCancel: () -> Unit,
    onCreate: (income: Money, limits: List<DraftLimit>, savings: Money) -> Unit,
) {
    val locale = currentLocale()
    var byAccount by rememberSaveable(month.toString()) { mutableStateOf(false) }
    val suggestedLimits = if (byAccount) draftByAccount.limits else draft.limits
    // Only what the user typed, by limit or by the two keys below; the rest follows the draft.
    var edits by rememberSaveable(month.toString()) { mutableStateOf(mapOf<String, String>()) }
    fun text(key: String, suggested: Money) = edits[key] ?: if (suggested.minor == 0L) "" else MoneyParser.toEditable(suggested)
    fun amount(key: String, suggested: Money) = text(key, suggested).let { if (it.isBlank()) Money.ZERO else MoneyParser.parse(it) }

    val income = amount(INCOME_KEY, draft.income)
    val savings = amount(SAVINGS_KEY, draft.savings)
    val limits = suggestedLimits.associateWith { amount(it.key, it.amount) }
    val validLimits = limits.mapNotNull { (l, m) -> m?.let { l.copy(amount = it) } }
    val valid = income != null && savings != null && validLimits.size == limits.size

    BackHandler(onBack = onCancel)
    SectionCard(title = stringResource(R.string.draft_title, Fmt.monthTitle(month, locale)), icon = Ph.Target) {
        val note = MaterialTheme.typography.bodyMedium
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text(stringResource(R.string.draft_explainer, Fmt.monthTitle(sourceMonth, locale)), style = note, color = muted)
        if (unfinished) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.draft_unfinished, Fmt.monthTitle(sourceMonth, locale)), style = note, color = muted)
        }
        if (replaces) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.budget_replace_warning, Fmt.monthTitle(month, locale)), style = note)
        }
        Spacer(Modifier.height(12.dp))
        DraftField(stringResource(R.string.planning_income), text(INCOME_KEY, draft.income), income == null) { edits = edits + (INCOME_KEY to it) }
        Spacer(Modifier.height(16.dp))
        SectionTitle(stringResource(R.string.category_limits), Ph.SquaresFour)
        if (draftByAccount.limits.any { it.accountId != null }) {
            SwitchRow(stringResource(R.string.limit_split), byAccount, { byAccount = it }, style = note)
        }
        suggestedLimits.forEach { l ->
            val cat = state.snapshot.categoriesById[l.categoryId]
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                LitIcon(CategoryIcons.of(cat?.icon ?: "other"))
                Spacer(Modifier.width(12.dp))
                val account = when {
                    l.accountId != null -> limitAccountName(l.accountId!!, state.snapshot)
                    byAccount -> stringResource(R.string.limit_other_accounts)
                    else -> null
                }
                DraftField(listOfNotNull(cat?.displayName(), account).joinToString(" · "), text(l.key, l.amount), limits[l] == null) {
                    edits = edits + (l.key to it)
                }
            }
        }
        if (draft.leftOut.isPositive) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.draft_left_out, money(draft.leftOut)), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Spacer(Modifier.height(16.dp))
        SectionTitle(stringResource(R.string.savings_allocations), Ph.PiggyBank)
        Spacer(Modifier.height(8.dp))
        DraftField(stringResource(R.string.savings_allocation), text(SAVINGS_KEY, draft.savings), savings == null) { edits = edits + (SAVINGS_KEY to it) }

        if (income != null && savings != null && valid) {
            Spacer(Modifier.height(16.dp))
            val limitsTotal = validLimits.map { it.amount }.sum()
            val left = income - limitsTotal - savings
            PlanLine(stringResource(R.string.category_limits_total), money(limitsTotal))
            PlanLine(stringResource(R.string.unallocated), money(left))
            if (left.isNegative) {
                Text(stringResource(R.string.over_allocated), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { if (income != null && savings != null) onCreate(income, validLimits, savings) },
            enabled = valid, modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(if (replaces) R.string.budget_replace else R.string.create_budget)) }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
    }
}

private val DraftLimit.key get() = "$categoryId/${accountId.orEmpty()}"
private const val INCOME_KEY = "income"
private const val SAVINGS_KEY = "savings"

@Composable
private fun DraftField(label: String, value: String, isError: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, isError = isError,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        suffix = { Text(stringResource(R.string.currency_symbol)) },
    )
}

@Composable
private fun PlanLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun allocationTypeLabel(t: AllocationType) = stringResource(
    when (t) {
        AllocationType.CATEGORY_LIMIT -> R.string.category_limit
        AllocationType.SAVINGS -> R.string.savings_allocation
        AllocationType.RESERVE -> R.string.reserve
        AllocationType.OTHER -> R.string.other_planned
    },
)

@Composable
fun AmountDialog(title: String, initial: Money, onDismiss: () -> Unit, onSave: (Money) -> Unit) {
    var text by remember { mutableStateOf(if (initial.minor == 0L) "" else MoneyParser.toEditable(initial)) }
    val parsed = if (text.isBlank()) Money.ZERO else MoneyParser.parse(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it }, singleLine = true, isError = parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                suffix = { Text(stringResource(R.string.currency_symbol)) })
        },
        confirmButton = { TextButton(onClick = { parsed?.let(onSave) }, enabled = parsed != null) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun AllocationDialog(
    vm: MainViewModel,
    state: AppState.Ready,
    budgetId: String,
    edit: AllocationEdit,
    /** Category and account of every limit there is. */
    used: Set<Pair<String, String?>>,
    onDismiss: () -> Unit,
) {
    val existing = edit.existing
    var amountText by remember { mutableStateOf(existing?.let { MoneyParser.toEditable(Money(it.allocatedMinor)) } ?: "") }
    var categoryId by remember { mutableStateOf(if (existing != null) existing.categoryId else edit.categoryId) }
    var accountId by remember { mutableStateOf(if (existing != null) existing.accountId else edit.accountId) }
    var label by remember { mutableStateOf(existing?.label ?: "") }
    val parsed = MoneyParser.parse(amountText)
    val isCategory = edit.type == AllocationType.CATEGORY_LIMIT
    val categories = state.snapshot.categories.filter {
        it.type == CategoryType.EXPENSE && it.isActive && ((it.id to accountId) !in used || (it.id == existing?.categoryId && accountId == existing.accountId))
    }
    val canSave = parsed != null && (!isCategory || categoryId?.let { it to accountId }.let { it != null && (it !in used || it == existing?.let { e -> e.categoryId to e.accountId }) })
    var confirmRemove by remember { mutableStateOf(false) }

    if (confirmRemove && existing != null) {
        val what = existing.categoryId?.let { state.snapshot.categoriesById[it] }?.displayName()
            ?: existing.label?.takeIf { it.isNotBlank() } ?: allocationTypeLabel(edit.type)
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.remove_allocation_q, what, money(Money(existing.allocatedMinor)))) },
            text = { Text(stringResource(R.string.remove_allocation_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDismiss()
                    vm.launch { deleteAllocation(existing.id, existing.version) }
                }) { Text(stringResource(R.string.remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(allocationTypeLabel(edit.type)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amountText, { amountText = it }, singleLine = true, isError = amountText.isNotEmpty() && parsed == null,
                    label = { Text(stringResource(R.string.amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = { Text(stringResource(R.string.currency_symbol)) })
                if (isCategory) {
                    // An account that can no longer be chosen stays visible on the limit that has it.
                    val accounts = state.snapshot.limitAccounts().map { it.id }.let { ids -> ids + listOfNotNull(existing?.accountId).filter { it !in ids } }
                    if (accounts.size > 1 || existing?.accountId != null) {
                        Text(stringResource(R.string.account), style = MaterialTheme.typography.labelLarge)
                        FlowChips {
                            FilterChip(accountId == null, { accountId = null }, label = { Text(stringResource(R.string.limit_all)) })
                            accounts.forEach { id -> FilterChip(accountId == id, { accountId = id }, label = { Text(limitAccountName(id, state.snapshot)) }) }
                        }
                        if (accountId == null && used.any { it.first == categoryId && it.second != null }) Muted(stringResource(R.string.limit_rest_hint))
                        Text(stringResource(R.string.category), style = MaterialTheme.typography.labelLarge)
                    }
                    FlowChips {
                        categories.forEach { c -> FilterChip(categoryId == c.id, { categoryId = c.id }, label = { Text(c.displayName()) }) }
                    }
                } else {
                    OutlinedTextField(label, { label = it }, singleLine = true, label = { Text(stringResource(R.string.label_optional)) })
                }
                if (existing != null) {
                    TextButton(onClick = { confirmRemove = true }) { Text(stringResource(R.string.remove), color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = {
                onDismiss()
                vm.launch {
                    saveAllocation(budgetId, existing?.id, existing?.version, edit.type, categoryId, parsed!!.minor, label, accountId = accountId)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
