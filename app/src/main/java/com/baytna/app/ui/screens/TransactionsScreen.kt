package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.toBaseLedgerEntries
import com.baytna.app.data.repo.toLedgerEntries
import com.baytna.app.ui.AppState
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.Routes
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.typeLabel
import com.baytna.domain.finance.HistoryFilter
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.Splits
import com.baytna.domain.model.Tags
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import java.time.LocalDate

/** Categories are kept apart, as the lit rooms, because several can be on. */
private val HistoryFilterSaver = listSaver<HistoryFilter, String>(
    save = { f -> listOf(f.payerId.orEmpty(), f.ownership?.name.orEmpty(), f.accountId.orEmpty(), if (f.spendingOnly) "1" else "") },
    restore = { v ->
        HistoryFilter(
            payerId = v[0].ifEmpty { null }, ownership = Ownership.entries.firstOrNull { it.name == v[1] },
            accountId = v[2].ifEmpty { null }, spendingOnly = v[3] == "1",
        )
    },
)

/**
 * The Diary. [initial] comes from a tapped Insights or Home figure; with [standalone] it opens as its own screen with a
 * back arrow, so Back returns to the figure. The month is the shared month selector, the same period Insights shows, so
 * a spending list adds up to the figure tapped.
 */
@Composable
fun TransactionsScreen(
    vm: MainViewModel,
    state: AppState.Ready,
    nav: NavController,
    initial: HistoryFilter = HistoryFilter(),
    standalone: Boolean = false,
) {
    val month by vm.month.collectAsStateWithLifecycle()
    // Null while the search field is closed.
    var search by rememberSaveable { mutableStateOf<String?>(null) }
    val query = search.orEmpty()
    var typeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var showDeleted by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable(stateSaver = HistoryFilterSaver) { mutableStateOf(initial.copy(categoryId = null, uncategorized = false)) }
    var lit by rememberSaveable(stateSaver = listSaver<List<String>, String>({ it }, { it })) {
        mutableStateOf(listOfNotNull(if (initial.uncategorized) NO_ROOM else initial.categoryId))
    }
    val snapshot = state.snapshot
    val context = LocalContext.current
    val locale = currentLocale()

    val inMonth = remember(snapshot, month) {
        val period = Period.month(month, state.monthStarts)
        snapshot.transactions.filter { period.contains(it.occurredAt) }
    }
    val shows = { e: LedgerEntry -> (filter.isEmpty || filter.matches(e, snapshot.savingsAccountIds)) && e.inRooms(lit) }
    val filtered = remember(inMonth, query, typeFilter, showDeleted, filter, lit) {
        val q = query.trim().lowercase(locale)
        inMonth.filter { tx ->
            (showDeleted || tx.deletedAt == null) &&
                (filter.spendingOnly || typeFilter == null || tx.type.name == typeFilter) &&
                tx.toLedgerEntries().any(shows) &&
                (q.isEmpty() || listOfNotNull(
                    tx.note,
                    tx.categoryId?.let { snapshot.categoriesById[it]?.displayName(context) },
                    snapshot.accountsById[tx.accountId]?.name,
                    tx.destinationAccountId?.let { snapshot.accountsById[it]?.name },
                    snapshot.membersById[tx.paidByUserId]?.displayName,
                ).plus(Tags.decode(tx.tags))
                    .plus(Splits.decode(tx.splits).mapNotNull { snapshot.categoriesById[it.categoryId]?.displayName(context) })
                    .any { it.lowercase(locale).contains(q) })
        }
    }
    val total = remember(filtered, filter, lit) {
        diaryTotal(filtered.flatMap { it.toBaseLedgerEntries() }.filter(shows), snapshot.savingsAccountIds, filtered.size)
    }
    val grouped = remember(filtered) { filtered.groupBy { Fmt.localDate(it.occurredAt) } }
    val used = remember(inMonth, showDeleted, lit) {
        inMonth.filter { showDeleted || it.deletedAt == null }.flatMap { it.toLedgerEntries() }
            .filter { it.type != TransactionType.TRANSFER }.map { it.categoryId ?: NO_ROOM }.toSet() + lit
    }
    val rooms = snapshot.categories.filter { it.id in used }.sortedBy { it.sortOrder }
        .map { DiaryRoom(it.id, it.displayName(), CategoryIcons.of(it.icon)) } +
        listOfNotNull(if (NO_ROOM in used) DiaryRoom(NO_ROOM, stringResource(R.string.uncategorized), CategoryIcons.of("other")) else null)

    val filtersActive = query.isNotBlank() || typeFilter != null || !filter.isEmpty || showDeleted || lit.isNotEmpty()
    var filtersOpen by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val clearAll = { search = null; typeFilter = null; showDeleted = false; filter = HistoryFilter(); lit = emptyList() }

    if (filtersOpen) DetailsSheet(stringResource(R.string.filters), onDismiss = { filtersOpen = false }) {
        if (!filter.spendingOnly) {
            FilterLine(
                stringResource(R.string.filter_type), typeFilter?.let { typeLabel(TransactionType.valueOf(it)) }, { typeFilter = null },
                TransactionType.entries.map { t -> typeLabel(t) to { typeFilter = t.name } },
            )
        }
        FilterLines(filter, lit, snapshot, onRooms = { lit = it }) { filter = it }
        if (!filter.spendingOnly) SwitchRow(stringResource(R.string.show_deleted), showDeleted, { showDeleted = it })
        Spacer(Modifier.height(8.dp))
        Button(onClick = { filtersOpen = false }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.filters_show, filtered.size))
        }
        if (filtersActive) {
            TextButton(onClick = clearAll, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.clear_filters)) }
        }
    }
    if (picking) DetailsSheet(stringResource(R.string.pick_month), onDismiss = { picking = false }) {
        MonthSelector(month, vm::setMonth, starts = state.monthStarts)
    }

    // What is on besides the rooms, which show it themselves.
    val active = activeFilters(filter, snapshot) { filter = it } + listOfNotNull(
        typeFilter?.takeIf { !filter.spendingOnly }?.let { t -> typeLabel(TransactionType.valueOf(t)) to { typeFilter = null } },
        if (showDeleted) stringResource(R.string.show_deleted) to { showDeleted = false } else null,
    )
    val today = LocalDate.now(CAIRO)
    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        item(key = "sky") {
            DiarySky(
                month, total, lit.size, lit.singleOrNull()?.let { roomName(it, snapshot) },
                mood = if (filtered.isEmpty()) CatMood.LOOKING else CatMood.HAPPY,
                query = search, onQuery = { search = it }, onMonth = { picking = true },
                onBack = if (standalone) ({ nav.popBackStack() }) else null,
                // A list opened from Insights goes back there with the arrow.
                onInsights = if (standalone) null else ({ nav.navigateTabRoute("insights") }),
            )
        }
        if (rooms.isNotEmpty()) item(key = "rooms") { DiaryWindows(rooms, lit) { lit = toggleRoom(lit, it) } }
        item(key = "filters") {
            Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (lit.isNotEmpty()) {
                            TextButton(onClick = { lit = emptyList() }, contentPadding = PaddingValues(end = 12.dp)) { Text(stringResource(R.string.diary_all_on)) }
                        } else if (rooms.isNotEmpty()) {
                            Text(stringResource(R.string.diary_tap_room), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = { filtersOpen = true }) {
                        Icon(Ph.Funnel, null, Modifier.padding(end = 6.dp).size(20.dp))
                        Text(if (active.isEmpty()) stringResource(R.string.filters) else stringResource(R.string.filters_on, active.size))
                    }
                }
                if (active.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        active.forEach { (name, remove) ->
                            InputChip(
                                selected = true, onClick = remove, label = { Text(name) }, shape = CircleShape,
                                trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.clear), Modifier.size(18.dp)) },
                            )
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(if (filtersActive) R.string.no_transactions_match else R.string.no_transactions_month),
                        style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                    if (filtersActive) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = clearAll) { Text(stringResource(R.string.clear_filters)) }
                    }
                }
            }
        }
        grouped.forEach { (date, txs) ->
            item(key = "h$date") {
                Text(
                    when (date) {
                        today -> stringResource(R.string.today)
                        today.minusDays(1) -> stringResource(R.string.diary_yesterday)
                        else -> Fmt.dayHeader(date, locale)
                    },
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 2.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                )
            }
            items(txs, key = { it.id }) { tx ->
                val counted = Money(tx.toLedgerEntries().filter(shows).sumOf { it.amount.minor }).takeIf { it.minor != tx.amountMinor }
                TransactionRow(tx, snapshot, horizontalPadding = 20.dp, counted = counted) { nav.navigate(Routes.editTransaction(id = tx.id)) }
            }
        }
        item(key = "end") { Spacer(Modifier.height(32.dp)) }
    }
}

/** The filters in [filter] that are on: a name for each and what removes it. */
@Composable
private fun activeFilters(filter: HistoryFilter, snapshot: HouseholdSnapshot, onChange: (HistoryFilter) -> Unit): List<Pair<String, () -> Unit>> =
    listOfNotNull(
        if (filter.spendingOnly) stringResource(R.string.expenses) to { onChange(filter.copy(spendingOnly = false)) } else null,
        filter.payerId?.let { (snapshot.membersById[it]?.displayName ?: "?") to { onChange(filter.copy(payerId = null)) } },
        filter.ownership?.let { ownershipText(it) to { onChange(filter.copy(ownership = null)) } },
        filter.accountId?.let { (snapshot.accountsById[it]?.name ?: "?") to { onChange(filter.copy(accountId = null)) } },
    )

@Composable
private fun roomName(id: String, snapshot: HouseholdSnapshot): String =
    if (id == NO_ROOM) stringResource(R.string.uncategorized) else categoryLabel(id, snapshot)

@Composable
private fun ownershipText(o: Ownership) = stringResource(if (o == Ownership.SHARED) R.string.shared else R.string.personal)

/** Category, payer, classification and account, one line each. */
@Composable
private fun FilterLines(
    filter: HistoryFilter, lit: List<String>, snapshot: HouseholdSnapshot, onRooms: (List<String>) -> Unit, onChange: (HistoryFilter) -> Unit,
) {
    FilterLine(
        stringResource(R.string.category),
        when (lit.size) {
            0 -> null
            1 -> roomName(lit[0], snapshot)
            else -> pluralStringResource(R.plurals.diary_rooms, lit.size, lit.size)
        },
        { onRooms(emptyList()) },
        listOf(stringResource(R.string.uncategorized) to { onRooms(listOf(NO_ROOM)) }) +
            snapshot.categories.filter { it.isActive || it.id in lit }.sortedBy { it.sortOrder }.map { c -> c.displayName() to { onRooms(listOf(c.id)) } },
    )
    FilterLine(
        stringResource(R.string.paid_by_label), filter.payerId?.let { snapshot.membersById[it]?.displayName ?: "?" },
        { onChange(filter.copy(payerId = null)) },
        snapshot.members.map { m -> m.displayName to { onChange(filter.copy(payerId = m.id)) } },
    )
    FilterLine(
        "${ownershipText(Ownership.SHARED)} / ${ownershipText(Ownership.PERSONAL)}", filter.ownership?.let { ownershipText(it) },
        { onChange(filter.copy(ownership = null)) },
        Ownership.entries.map { o -> ownershipText(o) to { onChange(filter.copy(ownership = o)) } },
    )
    FilterLine(
        stringResource(R.string.account), filter.accountId?.let { snapshot.accountsById[it]?.name ?: "?" },
        { onChange(filter.copy(accountId = null)) },
        snapshot.accounts.filter { it.isActive || it.id == filter.accountId }
            .map { a -> a.name to { onChange(filter.copy(accountId = a.id)) } },
    )
}

@Composable
private fun FilterLine(label: String, value: String?, onClear: () -> Unit, options: List<Pair<String, () -> Unit>>) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        PickerChip(stringResource(R.string.filter_all), value, onClear, options)
    }
}

/** A chip that opens a menu of [options]; once a [value] is picked, the menu's first item clears it. */
@Composable
private fun PickerChip(label: String, value: String?, onClear: () -> Unit, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = value != null, onClick = { open = true },
            label = { Text(value ?: label, maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            shape = RoundedCornerShape(50),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (value != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.filter_all)) }, onClick = { open = false; onClear() })
            }
            options.forEach { (text, pick) -> DropdownMenuItem(text = { Text(text) }, onClick = { open = false; pick() }) }
        }
    }
}
