package com.baytna.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChipDefaults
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
        val period = Period.month(month, state.settings.monthStartDay)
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
    val selectedChip = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    )

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        item { MonthSelector(month, vm::setMonth, startDay = state.settings.monthStartDay) }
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
                HistoryFilterRow(filter, snapshot) { filter = it }
                if (!filter.spendingOnly) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(typeFilter == null, { typeFilter = null }, label = { Text(stringResource(R.string.filter_all)) },
                            shape = pill, colors = selectedChip)
                        TransactionType.entries.forEach { t ->
                            FilterChip(typeFilter == t.name, { typeFilter = if (typeFilter == t.name) null else t.name },
                                label = { Text(typeLabel(t)) }, shape = pill, colors = selectedChip)
                        }
                        FilterChip(showDeleted, { showDeleted = !showDeleted }, label = { Text(stringResource(R.string.show_deleted)) },
                            shape = pill)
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
                        OutlinedButton(onClick = {
                            query = ""; typeFilter = null; showDeleted = false; filter = HistoryFilter()
                        }) { Text(stringResource(R.string.clear_filters)) }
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

/** Category, payer, classification and account pickers, plus a removable chip when only spending is shown. */
@Composable
private fun HistoryFilterRow(filter: HistoryFilter, snapshot: HouseholdSnapshot, onChange: (HistoryFilter) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (filter.spendingOnly) {
            InputChip(
                selected = true, onClick = { onChange(filter.copy(spendingOnly = false)) },
                label = { Text(stringResource(R.string.expenses)) },
                trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.clear)) },
            )
        }
        val categoryText = when {
            filter.uncategorized -> stringResource(R.string.uncategorized)
            filter.categoryId != null -> categoryLabel(filter.categoryId, snapshot)
            else -> null
        }
        PickerChip(
            label = stringResource(R.string.category), value = categoryText,
            onClear = { onChange(filter.copy(categoryId = null, uncategorized = false)) },
            options = listOf(stringResource(R.string.uncategorized) to { onChange(filter.copy(categoryId = null, uncategorized = true)) }) +
                snapshot.categories.filter { it.isActive || it.id == filter.categoryId }.sortedBy { it.sortOrder }
                    .map { c -> c.displayName() to { onChange(filter.copy(categoryId = c.id, uncategorized = false)) } },
        )
        PickerChip(
            label = stringResource(R.string.paid_by_label),
            value = filter.payerId?.let { snapshot.membersById[it]?.displayName ?: "?" },
            onClear = { onChange(filter.copy(payerId = null)) },
            options = snapshot.members.map { m -> m.displayName to { onChange(filter.copy(payerId = m.id)) } },
        )
        val sharedText = stringResource(R.string.shared)
        val personalText = stringResource(R.string.personal)
        PickerChip(
            label = "$sharedText / $personalText",
            value = filter.ownership?.let { if (it == Ownership.SHARED) sharedText else personalText },
            onClear = { onChange(filter.copy(ownership = null)) },
            options = listOf(
                sharedText to { onChange(filter.copy(ownership = Ownership.SHARED)) },
                personalText to { onChange(filter.copy(ownership = Ownership.PERSONAL)) },
            ),
        )
        PickerChip(
            label = stringResource(R.string.account),
            value = filter.accountId?.let { snapshot.accountsById[it]?.name ?: "?" },
            onClear = { onChange(filter.copy(accountId = null)) },
            options = snapshot.accounts.filter { it.isActive || it.id == filter.accountId }
                .map { a -> a.name to { onChange(filter.copy(accountId = a.id)) } },
        )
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
