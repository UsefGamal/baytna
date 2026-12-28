package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.CategoryEntity
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.AppState
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.IconBadge
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.RollingText
import com.baytna.app.ui.Routes
import com.baytna.app.ui.SectionTitle
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.house.EmptyWindow
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.RoofHeight
import com.baytna.app.ui.house.RoomWindow
import com.baytna.app.ui.house.SkyAndRoof
import com.baytna.app.ui.money
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.netColor
import com.baytna.app.ui.sharedCard
import com.baytna.app.ui.shortAmount
import com.baytna.app.ui.theme.HouseNight
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.AccountActivityCalculator
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.BudgetReport
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.CashFlowSummary
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.finance.SafeToSpendCalculator
import com.baytna.domain.finance.WeekCalculator
import com.baytna.domain.finance.Weeks
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SavingsPlanMonth
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * The House. Its sky says what is left to spend, every window is a category whose shutter comes down as its limit is
 * used, and Mishmish waits at the front door with one question at a time. Accounts and the latest entries are on the street.
 */
@Composable
fun HomeScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budget by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val starts = state.monthStarts
    val period = remember(month, starts) { Period.month(month, starts) }
    val monthLedger = remember(snapshot, period) { snapshot.ledgerIn(period) }
    // Savings accounts stay out of income/expense figures; the account rows still use the full ledger.
    val spendable = remember(snapshot, period) { snapshot.spendableLedgerIn(period) }
    val flow = remember(spendable) { CashFlowCalculator.summarize(spendable) }
    val moved = remember(monthLedger, snapshot) { CashFlowCalculator.movedToSavings(monthLedger, snapshot.savingsAccountIds) }
    val insights = remember(spendable, snapshot.members) { InsightsCalculator.forPeriod(spendable, snapshot.members.map { it.id }) }
    val recent = remember(snapshot, period) { snapshot.active.filter { period.contains(it.occurredAt) }.take(3) }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val today = LocalDate.now(CAIRO)
    val current = !today.isBefore(period.startDate) && !today.isAfter(period.endDateInclusive)
    val due = remember(planning, today) { planning.dueBy(today.plusDays(SOON_DAYS.toLong())) }
    val nextBill = remember(planning, today) { planning.dueBy(today.plusDays(31)).minByOrNull { it.nextDueDate } }
    val salary = rememberSalaryChecklist(vm, state)?.takeIf { it.isCurrent(today) }
    val yearly = remember(planning, today, starts) { planning.yearlyPlan(today, starts) }
    val report = remember(budget, spendable) {
        budget?.let { b -> BudgetMath.report(Money(b.budget.planningIncomeMinor), b.allocations.map { it.toAllocation() }, spendable) }
    }
    val rooms = remember(snapshot, report, insights) {
        homeRooms(snapshot.categories, report, insights.categories.mapNotNull { c -> c.categoryId?.let { it to c.amount } }.toMap())
    }
    var confirming by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    confirming?.let { r -> ConfirmOccurrenceDialog(vm, state, r) { confirming = null } }

    // The savings plan holds back what is not moved yet, and the yearly costs their share of the month. Only in the
    // budget month in progress, and never more than what is there.
    val plan = snapshot.household.savingsPlan
    val held = if (plan.isSet && current) SavingsPlanMonth(plan, moved, flow.income).held(flow.net - moved) else Money.ZERO
    val heldYearly = if (current) {
        Money(minOf(yearly.toHold(plan, moved).minor, (flow.net - moved - held).minor.coerceAtLeast(0)))
    } else Money.ZERO

    val offer = !state.settings.remindersEnabled && !state.settings.reminderOfferDismissed
    val questions = catQuestions(vm, state, nav, salary, extras.drafts.size, due, today, offer) { confirming = it }
    val house = LocalHouseColors.current

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "sky") {
            HouseSky(
                vm, state, nav, month, flow, moved, held, heldYearly, current,
                budgetPerDay = SafeToSpendCalculator.of(report, period, today)?.perDay,
                daysLeft = if (current) (ChronoUnit.DAYS.between(today, period.endDateInclusive) + 1).toInt() else null,
            )
        }
        item(key = "rooms") {
            Rooms(snapshot.household.name, rooms, hasBudget = report != null, onRoom = { nav.navigate(Routes.room(it)) }) { nav.navigateTabRoute("budgets") }
        }
        item(key = "ground") {
            Column(Modifier.background(house.sky)) { GroundFloor(questions, state.settings.catQuestions, nextBill) }
        }
        if (Weeks.isCheckInDay(today)) {
            item(key = "week") {
                val week = remember(snapshot, today) { WeekCalculator.summarize(snapshot.spendableLedger, Weeks.lastComplete(today)) }
                Street { WeekCheckInCard(week) }
            }
        }
        item(key = "accounts") {
            Street {
                SectionTitle(stringResource(R.string.accounts), action = stringResource(R.string.see_all), onAction = { nav.navigate("accounts") })
                val accounts = snapshot.accounts.filter { it.isActive }
                if (accounts.isEmpty()) EmptyState(stringResource(R.string.no_active_accounts))
                accounts.forEach { a -> AccountRow(snapshot, a, today) { nav.navigate(Routes.account(a.id)) } }
            }
        }
        item(key = "recent") {
            Street {
                SectionTitle(stringResource(R.string.recent_transactions), action = stringResource(R.string.see_all),
                    onAction = { nav.navigateTabRoute("transactions") })
                if (recent.isEmpty()) EmptyState(stringResource(R.string.no_transactions_month))
                recent.forEach { tx ->
                    TransactionRow(tx, snapshot, showDate = true, horizontalPadding = 0.dp) { nav.navigate(Routes.editTransaction(id = tx.id)) }
                }
            }
        }
        item { Spacer(Modifier.fillMaxWidth().height(32.dp).background(MaterialTheme.colorScheme.background)) }
    }
}

/** A section below the house, on the page's own background. */
@Composable
private fun Street(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 16.dp, end = 16.dp, top = 16.dp), content = content)
}

/**
 * What is left to spend, over the roof. Tapping the amount shows how it is worked out, to the piastre. A finished month
 * holds nothing back, so there it is what was left over.
 */
@Composable
private fun HouseSky(
    vm: MainViewModel, state: AppState.Ready, nav: NavController, month: YearMonth, flow: CashFlowSummary,
    moved: Money, held: Money, heldYearly: Money, current: Boolean, budgetPerDay: Money?, daysLeft: Int?,
) {
    val house = LocalHouseColors.current
    val available = flow.net - moved - held - heldYearly
    val label = stringResource(if (current) R.string.available_to_spend else R.string.remaining_after_savings)
    val how = stringResource(R.string.how_worked_out)
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().background(house.sky)) {
        SkyAndRoof(house, night = house === HouseNight, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(bottom = RoofHeight)) {
            CompositionLocalProvider(LocalContentColor provides house.onSky) {
                Row(Modifier.padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picking = true }, colors = ButtonDefaults.textButtonColors(contentColor = house.onSky)) {
                        Text(Fmt.monthTitle(month, currentLocale()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Icon(Ph.CaretDown, stringResource(R.string.pick_month), Modifier.padding(start = 6.dp).size(16.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    SyncButton(state.pendingSync, linked = state.settings.linkedHouseholdId == state.snapshot.household.id) { nav.navigate("cloud") }
                    val hidden = state.settings.hideAmounts
                    IconButton(onClick = { vm.setHideAmounts(!hidden) }) {
                        Icon(if (hidden) Ph.EyeSlash else Ph.Eye, stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts), Modifier.size(26.dp))
                    }
                }
                Column(
                    Modifier.fillMaxWidth().clickable(onClickLabel = how) { open = true }.padding(start = 20.dp, end = 112.dp).semantics(mergeDescendants = true) {},
                ) {
                    RollingText(available.minor, shortAmount(available)) { shown ->
                        Text(shown, maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold,
                            autoSize = TextAutoSize.StepBased(minFontSize = 26.sp, maxFontSize = 52.sp),
                            style = MaterialTheme.typography.displayMedium.copy(lineHeight = 1.15.em))
                    }
                    Text(stringResource(if (current) R.string.home_available else R.string.home_left_over), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (daysLeft != null) {
                        val days = pluralStringResource(R.plurals.days_left, daysLeft, daysLeft)
                        val perDay = perDay(available, budgetPerDay, daysLeft)
                        Text(if (perDay == null) days else stringResource(R.string.per_day_and_days, shortAmount(perDay), days),
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
            // Larger text reaches the water tank, so it needs more sky.
            Spacer(Modifier.height(if (LocalDensity.current.fontScale > 1.1f) 26.dp else 4.dp))
        }
    }
    if (open) {
        DetailsSheet(how, onDismiss = { open = false }) {
            AvailableDetails(flow, moved, held, heldYearly, label) { open = false; nav.navigateTabRoute("transactions") }
        }
    }
    if (picking) {
        DetailsSheet(stringResource(R.string.pick_month), onDismiss = { picking = false }) {
            MonthSelector(month, vm::setMonth, starts = state.monthStarts)
        }
    }
}

/**
 * What can be spent each day: the lower of what is available and what the budget still allows, each over the days
 * left, so the figure under the available amount never promises more than it. Null when nothing is available.
 */
internal fun perDay(available: Money, budgetPerDay: Money?, daysLeft: Int): Money? {
    if (!available.isPositive || daysLeft <= 0) return null
    return Money(minOf(available.minor / daysLeft, budgetPerDay?.minor ?: Long.MAX_VALUE))
}

/** One window on Home. [limit] is null for a category without a limit this month. */
internal data class Room(val category: CategoryEntity, val spent: Money, val limit: Money?) {
    val left: Money? get() = limit?.let { it - spent }
    val over: Boolean get() = left?.isNegative == true
    val used: Float? get() = limit?.let { if (it.isPositive) spent.minor.toFloat() / it.minor else if (spent.isPositive) 1f else 0f }
}

/** With limits, both figures come from the same lines, so a window always agrees with the Budget page. */
internal fun roomOf(category: CategoryEntity, report: BudgetReport?, spent: Map<String, Money>): Room {
    val lines = report?.lines.orEmpty().filter { it.allocation.categoryId == category.id }
    return if (lines.isEmpty()) Room(category, spent[category.id] ?: Money.ZERO, null)
    else Room(category, Money(lines.sumOf { it.actual.minor }), Money(lines.sumOf { it.available.minor }))
}

/**
 * The categories worth a window: with a budget, those with a limit or spending; without one, those with spending. At
 * most seven, so the front door stays in view. Rooms over their limit always get one, then the largest; they keep the
 * household's own order, so a room does not move around during the month.
 */
internal fun homeRooms(categories: List<CategoryEntity>, report: BudgetReport?, spent: Map<String, Money>): List<Room> {
    val rooms = categories.filter { it.type == CategoryType.EXPENSE && it.isActive }.map { roomOf(it, report, spent) }
    val worth = rooms.filter { it.limit != null || it.spent.isPositive }.ifEmpty { rooms }
    val shown = worth.sortedWith(compareByDescending<Room> { it.over }.thenByDescending { maxOf(it.limit?.minor ?: 0L, it.spent.minor) })
        .take(MAX_ROOMS).map { it.category.id }.toSet()
    return worth.filter { it.category.id in shown }.sortedBy { it.category.sortOrder }
}

private const val MAX_ROOMS = 7
private const val ROOMS_PER_FLOOR = 4

@Composable
private fun Rooms(household: String, rooms: List<Room>, hasBudget: Boolean, onRoom: (String) -> Unit, onAll: () -> Unit) {
    val house = LocalHouseColors.current
    Column(Modifier.background(house.sky)) {
        Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().background(house.wall).padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (hasBudget) R.string.rooms_left else R.string.rooms_spent), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, color = house.onWall)
                // The household's name, as the plate on the building.
                Text(household, Modifier.widthIn(max = 150.dp).background(HouseTokens.Trim, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = HouseTokens.Ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            // The last window opens the Budget page.
            (rooms + null).chunked(ROOMS_PER_FLOOR).forEach { floor ->
                Row(Modifier.fillMaxWidth()) {
                    floor.forEach { room ->
                        val cell = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        if (room != null) RoomCell(room, hasBudget, cell) { onRoom(room.category.id) }
                        else WindowCell(cell, stringResource(if (hasBudget) R.string.rooms_all else R.string.rooms_set), null, false, null, onAll) {
                            EmptyWindow(if (hasBudget) Ph.SquaresFour else Ph.Plus, house.onWall, it)
                        }
                    }
                    repeat(ROOMS_PER_FLOOR - floor.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(11.dp).background(HouseTokens.Trim))
    }
}

@Composable
private fun RoomCell(room: Room, hasBudget: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val left = room.left
    val name = room.category.displayName()
    val amount = when {
        left == null -> if (hasBudget) stringResource(R.string.room_spent, shortAmount(room.spent)) else shortAmount(room.spent)
        room.over -> stringResource(R.string.budget_over_by, shortAmount(-left))
        else -> shortAmount(left)
    }
    val spoken = when {
        left == null -> stringResource(R.string.room_spoken_spent, name, money(room.spent, whole = true))
        room.over -> stringResource(R.string.room_spoken_over, name, money(-left, whole = true))
        else -> stringResource(R.string.room_spoken_left, name, money(left, whole = true), money(room.limit ?: Money.ZERO, whole = true))
    }
    WindowCell(modifier, name, amount, room.over, spoken, onClick) { RoomWindow(CategoryIcons.of(room.category.icon), room.used, room.over, it) }
}

@Composable
private fun WindowCell(
    modifier: Modifier, name: String, amount: String?, over: Boolean, spoken: String?, onClick: () -> Unit, window: @Composable (Modifier) -> Unit,
) {
    val house = LocalHouseColors.current
    val label = if (spoken == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = spoken }
    Column(
        modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp).then(label),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        window(Modifier.width(58.dp))
        Text(name, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium, color = house.onWall, maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp), overflow = TextOverflow.Ellipsis)
        if (amount != null) {
            // Over the limit is said in words on a light tag, not by the red shutter alone.
            val tag = if (over) Modifier.background(HouseTokens.Trim, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp) else Modifier
            Text(amount, tag, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp), color = if (over) HouseTokens.RedText else house.onWall)
        }
    }
}

/**
 * One line per active account. Each account keeps its own purpose (cash, savings, a member's wallet), so balances are
 * listed side by side and never summed into one household number.
 */
@Composable
private fun AccountRow(snapshot: HouseholdSnapshot, account: AccountEntity, today: LocalDate, onOpen: () -> Unit) {
    val balance = snapshot.balances[account.id] ?: Money.ZERO
    val owner = account.ownerUserId?.let { snapshot.membersById[it]?.displayName }
    Row(
        Modifier.fillMaxWidth().sharedCard("account-${account.id}").clickable(onClickLabel = stringResource(R.string.open_account), onClick = onOpen)
            .heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(accountIcon(account.type), MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(account.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val status = snapshot.cardStatus(account, today)
            if (status != null && (status.statementDue.isPositive || status.isOverdue)) {
                Text(dueLabel(status), style = MaterialTheme.typography.bodySmall, color = dueColor(status), fontWeight = FontWeight.Medium)
            } else {
                Text(listOfNotNull(accountTypeLabel(account.type), if (account.isShared) stringResource(R.string.shared) else owner).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(money(balance, currency = account.currency, whole = true), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = if (balance.isNegative) LocalFinanceColors.current.expense else MaterialTheme.colorScheme.onSurface)
    }
}

/** The sync state as an icon in the sky; tapping it opens sync settings. */
@Composable
private fun SyncButton(pending: Int, linked: Boolean, onClick: () -> Unit) {
    val (icon, text) = when {
        linked && pending > 0 -> Icons.Filled.CloudUpload to stringResource(R.string.sync_on_pending, pending)
        linked -> Icons.Filled.CloudDone to stringResource(R.string.sync_on_short)
        pending > 0 -> Icons.Filled.CloudOff to stringResource(R.string.sync_local_pending, pending)
        else -> Icons.Filled.PhoneAndroid to stringResource(R.string.sync_local_only)
    }
    IconButton(onClick = onClick) { Icon(icon, text) }
}

@Composable
internal fun AvailableDetails(
    flow: CashFlowSummary, moved: Money, held: Money, heldYearly: Money, label: String, onTransactions: () -> Unit,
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
fun StatLine(label: String, value: String, color: Color, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(8.dp))
        Text(value, color = color, style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier.padding(top = 4.dp).fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, shape),
    ) {
        Box(Modifier.fillMaxWidth(animatedFraction(fraction)).height(6.dp).background(color, shape))
    }
}

private fun accountIcon(type: AccountType): ImageVector = when (type) {
    AccountType.CASH -> Icons.Filled.Payments
    AccountType.BANK -> Icons.Filled.AccountBalance
    AccountType.CREDIT_CARD -> Icons.Filled.CreditCard
    AccountType.SAVINGS -> Icons.Filled.Savings
    else -> Icons.Filled.AccountBalanceWallet
}
