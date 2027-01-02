package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.data.repo.toLedgerEntries
import com.baytna.app.ui.AppState
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.SectionTitle
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.Mishmish
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.RoomWindow
import com.baytna.app.ui.house.arch
import com.baytna.app.ui.money
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.shortAmount
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.BudgetReport
import com.baytna.domain.finance.CategoryBudgetLine
import com.baytna.domain.finance.HistoryFilter
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.model.AllocationType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** A room that can give [amount] of its limit and then [keeps] the rest; it never goes over itself. */
internal data class Helper(val line: CategoryBudgetLine, val amount: Money) {
    val keeps: Money get() = line.remaining - amount
}

private const val MAX_HELPERS = 3

/**
 * The rooms that can cover what [categoryId] is over by, those that can cover the most first. A limit only helps one
 * for the same account, or money would be planned on a card that does not have it. Categories with several limits are
 * left out on both sides, because their lines are changed one by one. Null when the room is not over.
 */
internal fun helpers(report: BudgetReport, categoryId: String): Pair<CategoryBudgetLine, List<Helper>>? {
    val single = report.lines.groupBy { it.allocation.categoryId }.values.mapNotNull { it.singleOrNull() }
    val room = single.firstOrNull { it.allocation.categoryId == categoryId && it.remaining.isNegative } ?: return null
    val options = single.filter { it !== room && it.allocation.accountId == room.allocation.accountId }.map { line ->
        // What was carried over from last month is not part of this month's limit, so it cannot be moved.
        Helper(line, Money(minOf(-room.remaining.minor, line.remaining.minor, line.allocation.allocated.minor)))
    }.filter { it.amount.isPositive }
    return room to options.sortedWith(compareByDescending<Helper> { it.amount }.thenByDescending { it.keeps }).take(MAX_HELPERS)
}

/** One category as a room of the house: its window, its limit, who can help when it is over, and its latest entries. */
@Composable
fun RoomScreen(vm: MainViewModel, state: AppState.Ready, categoryId: String, nav: NavController) {
    val month by vm.month.collectAsStateWithLifecycle()
    val budget by vm.budget.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val category = snapshot.categoriesById[categoryId] ?: return
    val period = remember(month, state.monthStarts) { Period.month(month, state.monthStarts) }
    val spendable = remember(snapshot, period) { snapshot.spendableLedgerIn(period) }
    val report = remember(budget, spendable) {
        budget?.let { b -> BudgetMath.report(Money(b.budget.planningIncomeMinor), b.allocations.map { it.toAllocation() }, spendable) }
    }
    val room = remember(category, report, spendable) {
        val spent = InsightsCalculator.forPeriod(spendable, snapshot.members.map { it.id }).categories
        roomOf(category, report, spent.mapNotNull { c -> c.categoryId?.let { it to c.amount } }.toMap())
    }
    val filter = remember(categoryId) { HistoryFilter.spendingIn(categoryId) }
    val entries = remember(snapshot, period, filter) {
        snapshot.active.filter { tx -> period.contains(tx.occurredAt) && tx.toLedgerEntries().any { filter.matches(it, snapshot.savingsAccountIds) } }
    }
    val today = LocalDate.now(CAIRO)
    val finished = period.endDateInclusive.isBefore(today)
    val daysLeft = if (finished || today.isBefore(period.startDate)) null else (ChronoUnit.DAYS.between(today, period.endDateInclusive) + 1).toInt()
    val lines = report?.lines.orEmpty().filter { it.allocation.categoryId == categoryId }
    val rates = remember(report, spendable, period, today) { report?.let { spendingRates(it, spendable, period, today) } }
    var edit by remember { mutableStateOf<AllocationEdit?>(null) }
    val editLine = { line: CategoryBudgetLine ->
        edit = budget?.allocations?.firstOrNull { it.id == line.allocation.id }?.let { AllocationEdit(AllocationType.CATEGORY_LIMIT, it) }
    }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        item(key = "window") { BigWindow(room, month, cat = rates?.of(lines) == null) { nav.popBackStack() } }
        item(key = "limit") {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
                room.limit?.let { limit ->
                    Text(stringResource(R.string.room_spent_of, money(room.spent), money(limit)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val rollover = Money(lines.sumOf { it.allocation.rollover.minor })
                    if (rollover.minor != 0L) Muted(stringResource(R.string.includes_rollover, money(rollover, signed = true)))
                    val perDay = daysLeft?.let { perDay(limit - room.spent, null, it) }
                    val rate = rates?.of(lines)
                    if (rate != null) {
                        SpendingWall(rate, period, today)
                    } else if (daysLeft != null && perDay != null) {
                        Muted(stringResource(R.string.per_day_and_days, shortAmount(perDay), pluralStringResource(R.plurals.days_left, daysLeft, daysLeft)))
                    }
                }
                val help = remember(report, categoryId) { report?.let { helpers(it, categoryId) } }
                if (help != null && !finished) RoomHelp(vm, help.first, help.second, snapshot, budget?.allocations.orEmpty().associate { it.id to it.version })
                when {
                    lines.size > 1 -> {
                        SectionTitle(stringResource(R.string.room_limits))
                        lines.forEach { line -> LimitRow(line, snapshot) { editLine(line) } }
                    }
                    lines.size == 1 -> OutlinedButton(onClick = { editLine(lines[0]) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Text(stringResource(if (room.over) R.string.room_raise_limit else R.string.room_change_limit))
                    }
                    else -> OutlinedButton(
                        // Without a budget there is nothing to add a limit to yet, so the Budget page starts one.
                        onClick = {
                            if (budget == null) nav.navigateTabRoute("budgets")
                            else edit = AllocationEdit(AllocationType.CATEGORY_LIMIT, null, categoryId = categoryId)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.room_set_limit)) }
                }
            }
        }
        item(key = "entries") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                val more = entries.isNotEmpty()
                SectionTitle(stringResource(R.string.room_entries), action = if (more) stringResource(R.string.see_all) else null,
                    onAction = { nav.navigate(Routes.history(filter)) })
                if (!more) Muted(stringResource(R.string.room_no_entries))
            }
        }
        items(entries.take(5), key = { it.id }) { tx ->
            val counted = Money(tx.toLedgerEntries().filter { filter.matches(it, snapshot.savingsAccountIds) }.sumOf { it.amount.minor })
            TransactionRow(tx, snapshot, showDate = true, showCategory = false, horizontalPadding = 20.dp, counted = counted.takeIf { it.minor != tx.amountMinor }) {
                nav.navigate(Routes.editTransaction(id = tx.id))
            }
        }
        item(key = "end") { Spacer(Modifier.height(32.dp)) }
    }

    val b = budget
    val editing = edit
    if (b != null && editing != null) {
        AllocationDialog(vm, state, b.budget.id, editing, b.allocations.mapNotNull { a -> a.categoryId?.let { it to a.accountId } }.toSet()) { edit = null }
    }
}

/** The room's window on the wall, with its figure on a plate and Mishmish on the sill. */
@Composable
private fun BigWindow(room: Room, month: YearMonth, cat: Boolean, onBack: () -> Unit) {
    val house = LocalHouseColors.current
    val name = room.category.displayName()
    val left = room.left
    val figure = when {
        left == null -> stringResource(R.string.room_spent, shortAmount(room.spent))
        room.over -> stringResource(R.string.budget_over_by, shortAmount(-left))
        else -> stringResource(R.string.room_left, shortAmount(left))
    }
    Column(Modifier.fillMaxWidth().background(house.wall).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Ph.ArrowLeft, stringResource(R.string.back), tint = house.onWall) }
            Column(Modifier.weight(1f).padding(start = 4.dp, top = 4.dp)) {
                Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = house.onWall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Fmt.monthTitle(month, currentLocale()), style = MaterialTheme.typography.labelMedium, color = house.onWall)
            }
        }
        Box(Modifier.width(320.dp).padding(top = 8.dp), contentAlignment = Alignment.BottomCenter) {
            Box(contentAlignment = Alignment.TopCenter) {
                RoomWindow(CategoryIcons.of(room.category.icon), room.used, room.over, Modifier.width(196.dp))
                Text(
                    figure,
                    Modifier.padding(top = 42.dp).widthIn(max = 172.dp).background(HouseTokens.Trim, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 4.dp),
                    color = if (room.over) HouseTokens.RedText else HouseTokens.Ink, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    style = MaterialTheme.typography.headlineSmall, autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 26.sp),
                )
            }
            // On the wall below instead, while there is a daily rate.
            if (cat) Mishmish(if (room.over) CatMood.LOOKING else CatMood.HAPPY, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp).width(92.dp))
        }
        Box(Modifier.width(320.dp).height(12.dp).background(HouseTokens.Trim, RoundedCornerShape(3.dp)))
    }
}

/** The rooms with money left, and one button that moves the missing amount from the chosen one. */
@Composable
private fun RoomHelp(vm: MainViewModel, room: CategoryBudgetLine, options: List<Helper>, snapshot: HouseholdSnapshot, versions: Map<String, Int>) {
    if (options.isEmpty()) {
        Muted(stringResource(R.string.room_no_help))
        return
    }
    var picked by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf(false) }
    val chosen = options.firstOrNull { it.line.allocation.id == picked } ?: options.first()
    Text(stringResource(R.string.room_help), Modifier.padding(top = 14.dp, bottom = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            val category = snapshot.categoriesById[option.line.allocation.categoryId]
            val name = categoryLabel(category?.id, snapshot)
            val keeps = stringResource(R.string.room_keeps, shortAmount(option.keeps))
            val on = option === chosen
            val used = option.line.available.let { if (it.isPositive) option.line.actual.minor.toFloat() / it.minor else 0f }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).selectable(on, role = Role.RadioButton) { picked = option.line.allocation.id }
                    .padding(vertical = 4.dp).clearAndSetSemantics { contentDescription = "$name, $keeps" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RoomWindow(CategoryIcons.of(category?.icon ?: "other"), used, false,
                    Modifier.border(3.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, arch(10.dp)).padding(6.dp).width(66.dp))
                Text(name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp))
                Text(keeps, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        repeat(MAX_HELPERS - options.size) { Spacer(Modifier.weight(1f)) }
    }
    Button(
        enabled = !moving,
        onClick = {
            val from = chosen.line.allocation.id
            val to = room.allocation.id
            val fromVersion = versions[from]
            val toVersion = versions[to]
            if (fromVersion != null && toVersion != null) {
                moving = true
                vm.launch(onSuccess = { moving = false }, onFailure = { moving = false }) { moveLimit(from, fromVersion, to, toVersion, chosen.amount.minor) }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp),
    ) { Text(stringResource(R.string.room_move, money(chosen.amount), categoryLabel(chosen.line.allocation.categoryId, snapshot)), textAlign = TextAlign.Center) }
}

/** One of several limits of the same category, each for its own account. */
@Composable
private fun LimitRow(line: CategoryBudgetLine, snapshot: HouseholdSnapshot, onEdit: () -> Unit) {
    val over = line.remaining.isNegative
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onEdit).heightIn(min = 52.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(limitAccount(line, snapshot) ?: stringResource(R.string.limit_all), style = MaterialTheme.typography.bodyLarge)
            Muted(stringResource(R.string.spent_of_limit, money(line.actual), money(line.available)))
        }
        Text(
            if (over) stringResource(R.string.budget_over_by, shortAmount(-line.remaining)) else stringResource(R.string.room_left, shortAmount(line.remaining)),
            Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}
