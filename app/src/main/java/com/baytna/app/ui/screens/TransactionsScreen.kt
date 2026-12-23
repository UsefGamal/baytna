package com.baytna.app.ui.screens

import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.SwitchRow
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.toLedgerEntries
import com.baytna.domain.model.Splits
import com.baytna.domain.model.Tags
import com.baytna.app.ui.AppState
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.Routes
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.typeLabel
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.HistoryFilter
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.TransactionType
import com.baytna.domain.time.Period

private val HistoryFilterSaver = listSaver<HistoryFilter, String>(
    save = { f ->
        listOf(f.categoryId.orEmpty(), if (f.uncategorized) "1" else "", f.payerId.orEmpty(), f.ownership?.name.orEmpty(),
            f.accountId.orEmpty(), if (f.spendingOnly) "1" else "")
    },
    restore = { v ->
        HistoryFilter(
            categoryId = v[0].ifEmpty { null }, uncategorized = v[1] == "1", payerId = v[2].ifEmpty { null },
            ownership = Ownership.entries.firstOrNull { it.name == v[3] }, accountId = v[4].ifEmpty { null }, spendingOnly = v[5] == "1",
        )
    },
)

/**
 * History. [initial] comes from a tapped Insights or Home figure; with [standalone] the list opens as its own
 * screen with a back arrow, so Back returns to the figure. The month is the shared month selector, the same
 * period Insights shows, so a spending list adds up to the figure tapped.
 */
@Composable
fun TransactionsScreen(
    vm: MainViewModel,
    state: AppState.Ready,
    nav: NavController,
    initial: HistoryFilter = HistoryFilter(),
    standalone: Boolean = false,
) {
    if (standalone) {
        SubScreen(stringResource(R.string.tab_transactions), nav) { HistoryList(vm, state, nav, initial) }
    } else {
        HistoryList(vm, state, nav, initial)
    }
}

@Composable
private fun HistoryList(vm: MainViewModel, state: AppState.Ready, nav: NavController, initial: HistoryFilter) {
    val month by vm.month.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var typeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var showDeleted by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable(stateSaver = HistoryFilterSaver) { mutableStateOf(initial) }
    val snapshot = state.snapshot
    val context = LocalContext.current
    val locale = currentLocale()

    val filtered = remember(snapshot, month, query, typeFilter, showDeleted, filter) {
        val period = Period.month(month, state.monthStarts)
        val q = query.trim().lowercase(locale)
        snapshot.transactions.filter { tx ->
            period.contains(tx.occurredAt) &&
                (showDeleted || tx.deletedAt == null) &&
                (filter.spendingOnly || typeFilter == null || tx.type.name == typeFilter) &&
                (filter.isEmpty || tx.toLedgerEntries().any { filter.matches(it, snapshot.savingsAccountIds) }) &&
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
    val total = remember(filtered, filter) {
        if (filter.spendingOnly) CashFlowCalculator.summarize(
            filtered.flatMap { it.toLedgerEntries() }.filter { filter.isEmpty || filter.matches(it, snapshot.savingsAccountIds) },
        ).expenses else null
    }
    val grouped = remember(filtered) { filtered.groupBy { Fmt.localDate(it.occurredAt) } }

    val filtersActive = query.isNotBlank() || typeFilter != null || !filter.isEmpty || showDeleted
    val pill = RoundedCornerShape(50)
    var filtersOpen by remember { mutableStateOf(false) }
    val clearAll = { query = ""; typeFilter = null; showDeleted = false; filter = HistoryFilter() }

    if (filtersOpen) DetailsSheet(stringResource(R.string.filters), onDismiss = { filtersOpen = false }) {
        if (!filter.spendingOnly) {
            FilterLine(
                stringResource(R.string.filter_type), typeFilter?.let { typeLabel(TransactionType.valueOf(it)) }, { typeFilter = null },
                TransactionType.entries.map { t -> typeLabel(t) to { typeFilter = t.name } },
            )
        }
        FilterLines(filter, snapshot) { filter = it }
        if (!filter.spendingOnly) SwitchRow(stringResource(R.string.show_deleted), showDeleted, { showDeleted = it })
        Spacer(Modifier.height(8.dp))
        Button(onClick = { filtersOpen = false }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.filters_show, filtered.size))
        }
        if (filtersActive) {
            TextButton(onClick = clearAll, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.clear_filters)) }
        }
    }

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        item { MonthSelector(month, vm::setMonth, starts = state.monthStarts) }
        item {
            Column(Modifier.padding(top = 12.dp)) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = pill,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } }
                    } else null,
                    placeholder = { Text(stringResource(R.string.search_transactions)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                // One button for every filter; what is on shows beside it and is removed with a tap.
                val active = activeFilters(filter, snapshot) { filter = it } + listOfNotNull(
                    typeFilter?.takeIf { !filter.spendingOnly }?.let { t -> typeLabel(TransactionType.valueOf(t)) to { typeFilter = null } },
                    if (showDeleted) stringResource(R.string.show_deleted) to { showDeleted = false } else null,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = active.isNotEmpty(), onClick = { filtersOpen = true },
                        label = {
                            Text(if (active.isEmpty()) stringResource(R.string.filters) else stringResource(R.string.filters_on, active.size))
                        },
                        leadingIcon = { Icon(Icons.Filled.FilterList, null, Modifier.size(18.dp)) },
                        shape = pill,
                    )
                    active.forEach { (name, remove) ->
                        InputChip(
                            selected = true, onClick = remove, label = { Text(name) }, shape = pill,
                            trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.clear), Modifier.size(18.dp)) },
                        )
                    }
                }
                total?.let {
                    // The filtered total sits in its own band so it reads as the sum of the list below.
                    Text(
                        stringResource(R.string.filtered_total, money(it)), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer).padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.SearchOff, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.no_transactions_match), style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center)
                    if (filtersActive) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = clearAll) { Text(stringResource(R.string.clear_filters)) }
                    }
                }
            }
        }
        // One card per day: a tinted date band, then that day's transactions.
        grouped.forEach { (date, txs) ->
            item(key = "h$date") {
                Card(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(
                        Fmt.dayHeader(date, locale), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 16.dp, vertical = 10.dp).semantics { heading() },
                    )
                    txs.forEach { tx -> TransactionRow(tx, snapshot) { nav.navigate(Routes.editTransaction(id = tx.id)) } }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

/** The filters in [filter] that are on: a name for each and what removes it. */
@Composable
private fun activeFilters(filter: HistoryFilter, snapshot: HouseholdSnapshot, onChange: (HistoryFilter) -> Unit): List<Pair<String, () -> Unit>> =
    listOfNotNull(
        if (filter.spendingOnly) stringResource(R.string.expenses) to { onChange(filter.copy(spendingOnly = false)) } else null,
        categoryFilterText(filter, snapshot)?.let { it to { onChange(filter.copy(categoryId = null, uncategorized = false)) } },
        filter.payerId?.let { (snapshot.membersById[it]?.displayName ?: "?") to { onChange(filter.copy(payerId = null)) } },
        filter.ownership?.let { ownershipText(it) to { onChange(filter.copy(ownership = null)) } },
        filter.accountId?.let { (snapshot.accountsById[it]?.name ?: "?") to { onChange(filter.copy(accountId = null)) } },
    )

@Composable
private fun categoryFilterText(filter: HistoryFilter, snapshot: HouseholdSnapshot): String? = when {
    filter.uncategorized -> stringResource(R.string.uncategorized)
    filter.categoryId != null -> categoryLabel(filter.categoryId, snapshot)
    else -> null
}

@Composable
private fun ownershipText(o: Ownership) = stringResource(if (o == Ownership.SHARED) R.string.shared else R.string.personal)

/** Category, payer, classification and account, one line each. */
@Composable
internal fun FilterLines(filter: HistoryFilter, snapshot: HouseholdSnapshot, onChange: (HistoryFilter) -> Unit) {
    FilterLine(
        stringResource(R.string.category), categoryFilterText(filter, snapshot),
        { onChange(filter.copy(categoryId = null, uncategorized = false)) },
        listOf(stringResource(R.string.uncategorized) to { onChange(filter.copy(categoryId = null, uncategorized = true)) }) +
            snapshot.categories.filter { it.isActive || it.id == filter.categoryId }.sortedBy { it.sortOrder }
                .map { c -> c.displayName() to { onChange(filter.copy(categoryId = c.id, uncategorized = false)) } },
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
