package com.baytna.app.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.baytna.app.ui.SwitchRow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.currentLocale
import com.baytna.app.R
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.CategoryEntity
import com.baytna.app.data.db.MemberEntity
import com.baytna.app.ui.AppState
import com.baytna.app.ui.sharedCard
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.TransactionRow
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.resolvedColor
import com.baytna.app.ui.theme.CategoryPalette
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.currencyName
import com.baytna.app.ui.currencySymbol
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.money.CurrencyCode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubScreen(title: String, nav: NavController, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, Modifier.semantics { heading() }) },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            },
            actions = { actions() },
        )
        content()
    }
}

@Composable
internal fun accountTypeLabel(t: AccountType) = stringResource(
    when (t) {
        AccountType.CASH -> R.string.acct_cash
        AccountType.BANK -> R.string.acct_bank
        AccountType.DEBIT_CARD -> R.string.acct_debit_card
        AccountType.SAVINGS -> R.string.acct_savings
        AccountType.DIGITAL_WALLET -> R.string.acct_wallet
        AccountType.OTHER -> R.string.acct_other
        AccountType.CREDIT_CARD -> R.string.acct_credit_card
    },
)

/** The second line of a list row: plain text, then tags that wrap when space is short. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagLine(text: String? = null, tags: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        if (text != null) Text(text)
        tags()
    }
}

// ------------------------------------------------------------------ accounts

@Composable
fun AccountsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    var editing by remember { mutableStateOf<AccountEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    val snapshot = state.snapshot
    if (creating || editing != null) {
        AccountForm(vm, state, editing, onDismiss = { creating = false; editing = null })
        return
    }
    SubScreen(stringResource(R.string.accounts), nav, actions = {
        IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_account)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(snapshot.accounts, key = { it.id }) { a ->
                ListItem(
                    headlineContent = { Text(a.name) },
                    supportingContent = {
                        val owner = a.ownerUserId?.let { snapshot.membersById[it]?.displayName }
                        TagLine(listOfNotNull(accountTypeLabel(a.type), owner.takeIf { !a.isShared }).joinToString(" · ")) {
                            if (a.isShared) StatusTag(stringResource(R.string.shared), Tone.NEUTRAL, icon = Icons.Filled.Group)
                            if (!a.isActive) StatusTag(stringResource(R.string.archived), Tone.NEUTRAL, icon = Icons.Filled.Archive)
                        }
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(snapshot.balances[a.id] ?: Money.ZERO, currency = a.currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (a.currency != snapshot.household.currency) {
                                snapshot.balanceInBase(a.id)?.let {
                                    Text(stringResource(R.string.approx_value, money(it)), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    },
                    modifier = Modifier.clickable { nav.navigate(Routes.account(a.id)) },
                )
            }
        }
    }
}

@Composable
fun AccountDetailScreen(vm: MainViewModel, state: AppState.Ready, accountId: String, nav: NavController) {
    val snapshot = state.snapshot
    val account = snapshot.accountsById[accountId] ?: return
    var editing by remember { mutableStateOf(false) }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val ledger = snapshot.transactions.filter { it.deletedAt == null && (it.accountId == accountId || it.destinationAccountId == accountId) }
    if (editing) {
        AccountForm(vm, state, account, onDismiss = { editing = false })
        return
    }
    SubScreen(account.name, nav, actions = {
        IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.edit)) }
    }) {
        LazyColumn {
            if (account.type == AccountType.CREDIT_CARD) {
                item { CardSection(vm, state, account, planning.rules, nav) }
            }
            item {
                SectionCard(Modifier.padding(16.dp).sharedCard("account-$accountId"), title = stringResource(R.string.balance)) {
                    Text(money(snapshot.balances[accountId] ?: Money.ZERO, currency = account.currency),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (account.currency != snapshot.household.currency) ForeignValueLine(snapshot, account)
                    Text(stringResource(R.string.opening_balance_value, money(Money(account.openingBalanceMinor), currency = account.currency)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { nav.navigate(Routes.editTransaction(type = TransactionType.TRANSFER.name)) }) {
                            Text(stringResource(R.string.new_transfer))
                        }
                        OutlinedButton(onClick = {
                            vm.launch { setAccountActive(account.id, !account.isActive, account.version) }
                        }) { Text(stringResource(if (account.isActive) R.string.archive else R.string.unarchive)) }
                    }
                }
            }
            item {
                SectionCard(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    title = stringResource(R.string.account_month_activity, Fmt.monthTitle(month, currentLocale()))) {
                    AccountActivityLines(account, snapshot.nativeLedgerIn(com.baytna.domain.time.Period.month(month, state.monthStarts)))
                }
            }
            if (ledger.isEmpty()) item { EmptyState(stringResource(R.string.no_transactions_account)) }
            items(ledger, key = { it.id }) { tx -> TransactionRow(tx, snapshot) { nav.navigate(Routes.editTransaction(id = tx.id)) } }
        }
    }
}

/** "≈ 48,500 EGP at 1 USD = 48.50 EGP", or a prompt to set the rate when there is none. */
@Composable
fun ForeignValueLine(snapshot: com.baytna.app.data.repo.HouseholdSnapshot, account: AccountEntity) {
    val base = snapshot.balanceInBase(account.id)
    val rate = snapshot.rates.rate(account.currency)
    val text = if (base != null && rate != null) {
        stringResource(R.string.approx_value_at_rate, money(base), currencySymbol(account.currency), money(Money(rate)))
    } else stringResource(R.string.rate_missing_hint, currencyName(account.currency))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AccountForm(vm: MainViewModel, state: AppState.Ready, existing: AccountEntity?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: AccountType.CASH) }
    var opening by remember { mutableStateOf(existing?.let { MoneyParser.toEditable(Money(it.openingBalanceMinor)) } ?: "") }
    var shared by remember { mutableStateOf(existing?.isShared ?: true) }
    var ownerId by remember { mutableStateOf(existing?.ownerUserId ?: state.me.id) }
    val openingMinor = if (opening.isBlank()) 0L else MoneyParser.parse(opening)?.minor
    var limit by remember { mutableStateOf(existing?.creditLimitMinor?.let { MoneyParser.toEditable(Money(it)) } ?: "") }
    var dueDay by remember { mutableStateOf(existing?.paymentDueDay?.toString() ?: "") }
    val limitMinor = if (limit.isBlank()) null else MoneyParser.parse(limit)?.minor
    val dueDayValue = dueDay.toIntOrNull()?.takeIf { it in 1..28 }
    var stmtDay by remember { mutableStateOf(existing?.statementDay?.toString() ?: "") }
    val stmtDayValue = stmtDay.toIntOrNull()?.takeIf { it in 1..28 }
    var minPct by remember { mutableStateOf(existing?.minPaymentPercent?.toString() ?: "") }
    val minPctValue = minPct.toIntOrNull()?.takeIf { it in 1..100 }
    var minFloor by remember { mutableStateOf(existing?.minPaymentFloorMinor?.let { MoneyParser.toEditable(Money(it)) } ?: "") }
    val minFloorMinor = if (minFloor.isBlank()) null else MoneyParser.parse(minFloor)?.minor
    val isCard = type == AccountType.CREDIT_CARD
    val cardOk = !isCard || ((limit.isBlank() || limitMinor != null) && (dueDay.isBlank() || dueDayValue != null) &&
        (stmtDay.isBlank() || stmtDayValue != null) && (minPct.isBlank() || minPctValue != null) &&
        (minFloor.isBlank() || minFloorMinor != null))
    // Currency is chosen once, when the account is created; foreign accounts need the household's rate.
    val base = state.snapshot.household.currency
    var currency by remember { mutableStateOf(existing?.currency ?: base) }
    val foreign = currency != base
    var rate by remember(currency) {
        mutableStateOf(state.snapshot.rates.rate(currency)?.takeIf { foreign }?.let { MoneyParser.toEditable(Money(it)) } ?: "")
    }
    val rateMinor = MoneyParser.parse(rate)?.minor?.takeIf { it > 0 }
    val rateOk = !foreign || rateMinor != null
    val symbol = currencySymbol(currency)
    FormPage(
        title = stringResource(if (existing == null) R.string.add_account else R.string.edit_account),
        canSave = name.isNotBlank() && openingMinor != null && cardOk && rateOk,
        onClose = onDismiss,
        onSave = {
            onDismiss()
            vm.launch {
                val h = state.snapshot.household.id
                if (foreign && rateMinor != null) setExchangeRate(h, currency, rateMinor)
                saveAccount(h, existing?.id, existing?.version, name, type, openingMinor ?: 0L, shared, ownerId,
                    creditLimitMinor = limitMinor, paymentDueDay = dueDayValue, statementDay = stmtDayValue,
                    minPaymentPercent = minPctValue, minPaymentFloorMinor = minFloorMinor, currency = currency)
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) })
        FlowChips {
            AccountType.entries.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(accountTypeLabel(t)) }) }
        }
        if (existing == null) {
            Text(stringResource(R.string.account_currency), style = MaterialTheme.typography.labelLarge)
            FlowChips {
                CurrencyCode.entries.forEach { c ->
                    FilterChip(currency == c.name, { currency = c.name }, label = { Text(currencyName(c.name)) })
                }
            }
        } else if (foreign) {
            Text(stringResource(R.string.account_currency_fixed, currencyName(currency)), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (foreign) {
            OutlinedTextField(rate, { rate = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = rate.isNotBlank() && rateMinor == null,
                label = { Text(stringResource(R.string.rate_for_one, symbol)) },
                supportingText = { Text(stringResource(R.string.rate_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                suffix = { Text(stringResource(R.string.currency_symbol)) })
        }
        OutlinedTextField(opening, { opening = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = openingMinor == null,
            label = { Text(stringResource(R.string.opening_balance)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            suffix = { Text(symbol) })
        if (isCard) {
            Text(stringResource(R.string.credit_card_opening_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(limit, { limit = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = limit.isNotBlank() && limitMinor == null,
                label = { Text(stringResource(R.string.credit_limit)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                suffix = { Text(symbol) })
            OutlinedTextField(dueDay, { dueDay = it.filter(Char::isDigit).take(2) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                isError = dueDay.isNotBlank() && dueDayValue == null,
                label = { Text(stringResource(R.string.payment_due_day)) },
                supportingText = { Text(stringResource(R.string.payment_due_day_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(stmtDay, { stmtDay = it.filter(Char::isDigit).take(2) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                isError = stmtDay.isNotBlank() && stmtDayValue == null,
                label = { Text(stringResource(R.string.statement_day)) },
                supportingText = { Text(stringResource(R.string.statement_day_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(minPct, { minPct = it.filter(Char::isDigit).take(3) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                isError = minPct.isNotBlank() && minPctValue == null,
                label = { Text(stringResource(R.string.min_payment_percent)) },
                supportingText = { Text(stringResource(R.string.min_payment_percent_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                suffix = { Text("%") })
            OutlinedTextField(minFloor, { minFloor = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = minFloor.isNotBlank() && minFloorMinor == null,
                label = { Text(stringResource(R.string.min_payment_floor)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                suffix = { Text(symbol) })
        }
        SwitchRow(stringResource(R.string.shared_account), shared, { shared = it })
        if (!shared) {
            ChipRow {
                state.snapshot.members.forEach { m -> FilterChip(ownerId == m.id, { ownerId = m.id }, label = { Text(m.displayName) }) }
            }
        }
    }
}

// ------------------------------------------------------------------ categories

@Composable
fun CategoriesScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    SubScreen(stringResource(R.string.categories), nav, actions = {
        IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_category)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            listOf(CategoryType.EXPENSE to R.string.expense_categories, CategoryType.INCOME to R.string.income_categories).forEach { (type, title) ->
                item {
                    Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                items(state.snapshot.categories.filter { it.type == type }, key = { it.id }) { c ->
                    val archivedText = stringResource(R.string.archived)
                    val support: (@Composable () -> Unit)? = if (!c.isActive) { { TagLine { StatusTag(archivedText, Tone.NEUTRAL, icon = Icons.Filled.Archive) } } } else null
                    ListItem(
                        headlineContent = { Text(c.displayName()) },
                        supportingContent = support,
                        leadingContent = {
                            Box(Modifier.size(36.dp).background(c.colorValue().copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(CategoryIcons.of(c.icon), null, tint = c.colorValue())
                            }
                        },
                        trailingContent = {
                            val label = c.displayName()
                            Switch(c.isActive, { active -> vm.launch { setCategoryActive(c.id, active, c.version) } },
                                Modifier.semantics { contentDescription = label })
                        },
                        modifier = Modifier.clickable { editing = c },
                    )
                }
            }
        }
    }
    if (creating || editing != null) CategoryDialog(vm, state, editing, onDismiss = { creating = false; editing = null })
}

@Composable
private fun CategoryDialog(vm: MainViewModel, state: AppState.Ready, existing: CategoryEntity?, onDismiss: () -> Unit) {
    val currentName = existing?.displayName() ?: ""
    var name by remember { mutableStateOf(currentName) }
    var type by remember { mutableStateOf(existing?.type ?: CategoryType.EXPENSE) }
    var icon by remember { mutableStateOf(existing?.icon ?: "other") }
    var color by remember { mutableStateOf(existing?.resolvedColor() ?: CategoryIcons.palette.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.add_category else R.string.edit_category)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.name)) })
                if (existing == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(type == CategoryType.EXPENSE, { type = CategoryType.EXPENSE }, label = { Text(stringResource(R.string.type_expense)) })
                        FilterChip(type == CategoryType.INCOME, { type = CategoryType.INCOME }, label = { Text(stringResource(R.string.type_income)) })
                    }
                }
                FlowChips {
                    CategoryIcons.all.forEach { (key, vector) ->
                        FilterChip(icon == key, { icon = key }, label = { Icon(vector, null, Modifier.size(18.dp)) })
                    }
                }
                FlowChips {
                    CategoryIcons.palette.forEachIndexed { i, c ->
                        // 48dp touch target around a 36dp swatch; the selected one also shows a tick, not only a ring.
                        val colorLabel = stringResource(R.string.color_n, i + 1)
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .selectable(selected = c == color, role = Role.RadioButton) { color = c }
                                .semantics { contentDescription = colorLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(36.dp).background(Color(c), CircleShape)
                                    .then(if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (c == color) Icon(Icons.Filled.Check, null, tint = CategoryPalette.swatchCheck, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onDismiss()
                // Keep the localized system name unless the user actually changed it.
                val savedName = if (existing?.systemKey != null && name.trim() == currentName) existing.name else name
                vm.launch { saveCategory(state.snapshot.household.id, existing?.id, existing?.version, savedName, type, icon, color) }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------ members

@Composable
fun MembersScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    var editing by remember { mutableStateOf<MemberEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    SubScreen(stringResource(R.string.members), nav, actions = {
        IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, stringResource(R.string.add_member)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            items(state.snapshot.members, key = { it.id }) { m ->
                ListItem(
                    headlineContent = { Text(m.displayName) },
                    supportingContent = {
                        TagLine(stringResource(if (m.role.name == "OWNER") R.string.role_owner else R.string.role_member)) {
                            if (m.id == state.me.id) StatusTag(stringResource(R.string.this_phone), Tone.GOOD, icon = Icons.Filled.PhoneAndroid)
                        }
                    },
                    modifier = Modifier.clickable { editing = m },
                )
            }
            item {
                Text(stringResource(R.string.members_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
        }
    }
    val target = editing
    if (target != null || adding) {
        var name by remember(target) { mutableStateOf(target?.displayName ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null; adding = false },
            title = { Text(stringResource(if (target == null) R.string.add_member else R.string.rename_member)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.name)) }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    editing = null; adding = false
                    vm.launch {
                        if (target == null) addMember(state.snapshot.household.id, name) else renameMember(target.id, name, target.version)
                    }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null; adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
