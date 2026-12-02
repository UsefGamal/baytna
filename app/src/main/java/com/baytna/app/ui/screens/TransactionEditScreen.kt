package com.baytna.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.mutableStateListOf
import com.baytna.app.ui.SectionCard
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.TransactionEntity
import com.baytna.app.data.repo.TransactionInput
import com.baytna.app.ui.AppState
import com.baytna.app.ui.CategoryIcons
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.typeLabel
import com.baytna.domain.finance.TransactionRules
import androidx.compose.ui.Alignment
import com.baytna.domain.model.AccountType
import com.baytna.domain.model.CategoryType
import com.baytna.domain.model.Ownership
import com.baytna.domain.model.SplitLine
import com.baytna.domain.model.Splits
import com.baytna.domain.model.Tags
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.time.CAIRO
import com.baytna.app.data.repo.toLedger
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditScreen(
    vm: MainViewModel,
    state: AppState.Ready,
    editId: String?,
    duplicateOf: String?,
    initialType: String?,
    nav: NavController,
    /** A captured alert to turn into a transaction; null for a normal add or edit. */
    draft: com.baytna.app.data.db.CaptureDraftEntity? = null,
) {
    val snapshot = state.snapshot
    val existing: TransactionEntity? = remember(editId) { editId?.let { id -> snapshot.transactions.firstOrNull { it.id == id } } }
    // Re-read the live row so that version and deleted state stay current after delete/restore.
    val live = editId?.let { id -> snapshot.transactions.firstOrNull { it.id == id } }
    val template: TransactionEntity? = existing ?: remember(duplicateOf) { duplicateOf?.let { id -> snapshot.transactions.firstOrNull { it.id == id } } }
    val activeAccounts = snapshot.accounts.filter { it.isActive || it.id == template?.accountId || it.id == template?.destinationAccountId }
    val hints = vm.container.captureHints
    val draftType = draft?.let { if (it.direction == "CREDIT") TransactionType.INCOME else TransactionType.EXPENSE }
    val draftAccount = remember(draft) {
        draft?.let { d -> hints.account(d.source, d.last4)?.takeIf { id -> activeAccounts.any { it.id == id && it.isActive } } }
    }
    val draftCategory = remember(draft) {
        draft?.let { d ->
            val wanted = if (draftType == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            hints.category(d.counterparty)?.takeIf { id -> snapshot.categoriesById[id]?.let { it.isActive && it.type == wanted } == true }
        }
    }

    var type by rememberSaveable {
        mutableStateOf(template?.type ?: draftType ?: initialType?.let { runCatching { TransactionType.valueOf(it) }.getOrNull() } ?: TransactionType.EXPENSE)
    }
    var amountText by rememberSaveable {
        mutableStateOf((template?.amountMinor ?: draft?.amountMinor)?.let { MoneyParser.toEditable(Money(it)) } ?: "")
    }
    var accountId by rememberSaveable { mutableStateOf(template?.accountId ?: draftAccount ?: activeAccounts.firstOrNull { it.isActive }?.id) }
    var destinationId by rememberSaveable { mutableStateOf(template?.destinationAccountId) }
    var categoryId by rememberSaveable { mutableStateOf(template?.categoryId ?: draftCategory) }
    var paidBy by rememberSaveable { mutableStateOf(template?.paidByUserId ?: state.me.id) }
    var ownership by rememberSaveable { mutableStateOf(template?.ownership ?: Ownership.SHARED) }
    var ownerId by rememberSaveable { mutableStateOf(template?.personalOwnerUserId ?: state.me.id) }
    val today = LocalDate.now(CAIRO)
    var dateEpochDay by rememberSaveable {
        mutableStateOf(
            when {
                existing != null -> Fmt.localDate(existing.occurredAt).toEpochDay()
                draft != null -> Fmt.localDate(draft.receivedAt).toEpochDay()
                else -> today.toEpochDay()
            },
        )
    }
    var note by rememberSaveable { mutableStateOf(template?.note ?: draft?.counterparty ?: "") }
    var originalId by rememberSaveable { mutableStateOf(template?.originalTransactionId) }
    var tagsText by rememberSaveable { mutableStateOf(Tags.decode(template?.tags).joinToString(", ")) }
    // Split lines: category and amount text per line. Two lines minimum while splitting.
    val splitLines = remember {
        mutableStateListOf<Pair<String?, String>>().apply {
            addAll(Splits.decode(template?.splits).map { it.categoryId to MoneyParser.toEditable(it.amount) })
        }
    }
    var splitting by rememberSaveable { mutableStateOf(splitLines.size >= 2) }
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }
    val locale = currentLocale()
    // A new entry starts with the keyboard on the amount: it is the one field every transaction needs.
    LaunchedEffect(Unit) { if (editId == null && draft == null) runCatching { amountFocus.requestFocus() } }

    val parsedAmount = MoneyParser.parse(amountText)
    val date = LocalDate.ofEpochDay(dateEpochDay)
    val categoryType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
    val categories = snapshot.categories.filter { it.type == categoryType && (it.isActive || it.id == categoryId) }

    // Candidate originals for a refund: non-deleted expenses with refundable remainder, newest first.
    val refundCandidates = remember(snapshot, type) {
        if (type != TransactionType.REFUND) emptyList() else {
            val refundsByOriginal = snapshot.active.filter { it.type == TransactionType.REFUND && it.id != editId }
                .groupBy { it.originalTransactionId }
            snapshot.active.filter { it.type == TransactionType.EXPENSE }
                .map { it to TransactionRules.refundableRemaining(it.toLedger(), refundsByOriginal[it.id].orEmpty().map { r -> r.toLedger() }) }
                .filter { it.second.isPositive || it.first.id == originalId }
                .take(30)
        }
    }

    val canSplit = type == TransactionType.EXPENSE || type == TransactionType.INCOME
    val useSplit = canSplit && splitting
    val parsedSplits = splitLines.map { (cat, text) -> cat to MoneyParser.parse(text) }
    val splitTotal = parsedSplits.sumOf { it.second?.minor ?: 0L }
    val splitRemaining = (parsedAmount?.minor ?: 0L) - splitTotal
    val splitReady = !useSplit || (parsedSplits.size >= 2 && parsedSplits.all { it.first != null && it.second?.isPositive == true } &&
        parsedSplits.map { it.first }.distinct().size == parsedSplits.size && splitRemaining == 0L)
    val knownTags = remember(snapshot) {
        snapshot.active.asSequence().flatMap { Tags.decode(it.tags) }.distinctBy { it.lowercase() }.take(12).toList()
    }

    fun save() {
        val amount = parsedAmount ?: Money.ZERO
        val occurredAt = when {
            existing != null && Fmt.localDate(existing.occurredAt) == date -> existing.occurredAt
            draft != null && Fmt.localDate(draft.receivedAt) == date -> draft.receivedAt
            existing == null && date == today -> System.currentTimeMillis()
            else -> date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli()
        }
        saving = true
        val input = TransactionInput(
            id = existing?.id,
            expectedVersion = live?.version,
            type = type,
            amount = amount,
            accountId = accountId,
            destinationAccountId = if (type == TransactionType.TRANSFER) destinationId else null,
            categoryId = if (type == TransactionType.TRANSFER) null else categoryId,
            paidByUserId = paidBy,
            ownership = if (type == TransactionType.TRANSFER) Ownership.SHARED else ownership,
            personalOwnerUserId = if (type != TransactionType.TRANSFER && ownership == Ownership.PERSONAL) ownerId else null,
            occurredAt = occurredAt,
            note = note,
            originalTransactionId = if (type == TransactionType.REFUND) originalId else null,
            actorUserId = state.me.id,
            splits = if (useSplit) parsedSplits.map { SplitLine(it.first!!, it.second!!) } else emptyList(),
            tags = Tags.parse(tagsText),
        )
        vm.launch(onSuccess = { saving = false; nav.popBackStack() }, onFailure = { saving = false }) {
            val savedId = saveTransaction(input)
            if (draft != null) {
                vm.container.capture.confirm(draft.id, savedId)
                accountId?.let { hints.remember(draft.source, draft.last4, it, draft.counterparty, input.categoryId) }
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = { Text(stringResource(if (existing != null) R.string.edit_transaction else R.string.add_transaction)) },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                }
            },
            actions = {
                if (existing != null && live != null) {
                    IconButton(onClick = { nav.navigate(Routes.editTransaction(duplicateOf = existing.id)) }) {
                        Icon(Icons.Filled.ContentCopy, stringResource(R.string.duplicate))
                    }
                    if (live.deletedAt == null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    } else {
                        IconButton(onClick = {
                            vm.launch { restoreTransaction(live.id, live.version) }
                        }) { Icon(Icons.Filled.Restore, stringResource(R.string.restore)) }
                    }
                }
            },
        )

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (live?.deletedAt != null) {
                Text(stringResource(R.string.transaction_deleted_banner), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium)
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TransactionType.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = type == t,
                        onClick = {
                            val switchesCategoryType = (t == TransactionType.INCOME) != (type == TransactionType.INCOME)
                            type = t
                            if (switchesCategoryType) categoryId = null
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, TransactionType.entries.size),
                        label = { Text(typeLabel(t), maxLines = 1) },
                    )
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                modifier = Modifier.fillMaxWidth().focusRequester(amountFocus),
                label = { Text(stringResource(R.string.amount)) },
                singleLine = true,
                isError = amountText.isNotEmpty() && (parsedAmount == null || !parsedAmount.isPositive),
                textStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.SemiBold),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                suffix = { Text(stringResource(R.string.currency_symbol)) },
            )

            if (type == TransactionType.REFUND) {
                Label(stringResource(R.string.refund_of))
                if (refundCandidates.isEmpty()) {
                    Text(stringResource(R.string.no_refundable_expenses), style = MaterialTheme.typography.bodyMedium)
                }
                refundCandidates.forEach { (tx, remaining) ->
                    val cat = tx.categoryId?.let { snapshot.categoriesById[it] }
                    FilterChip(
                        selected = originalId == tx.id,
                        onClick = {
                            originalId = tx.id
                            categoryId = tx.categoryId
                            accountId = tx.accountId
                            if (amountText.isBlank()) amountText = MoneyParser.toEditable(remaining)
                        },
                        label = {
                            Text(
                                listOfNotNull(cat?.displayName(), Fmt.date(tx.occurredAt, locale), money(Money(tx.amountMinor)),
                                    stringResource(R.string.refundable, money(remaining))).joinToString(" · "),
                            )
                        },
                    )
                }
            }

            Label(stringResource(if (type == TransactionType.TRANSFER) R.string.from_account else R.string.account))
            ChipRow {
                activeAccounts.forEach { a ->
                    // The destination list hides the source account, so a destination equal to the new source would
                    // stay selected out of sight and fail on save.
                    FilterChip(accountId == a.id, { accountId = a.id; if (destinationId == a.id) destinationId = null }, label = { Text(a.name) })
                }
            }
            if (type == TransactionType.TRANSFER) {
                Label(stringResource(R.string.to_account))
                ChipRow {
                    activeAccounts.filter { it.id != accountId }.forEach { a ->
                        FilterChip(destinationId == a.id, { destinationId = a.id }, label = { Text(a.name) })
                    }
                }
            } else if (useSplit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(stringResource(R.string.split_categories))
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { splitting = false }) { Text(stringResource(R.string.split_off)) }
                }
                splitLines.forEachIndexed { i, (cat, text) ->
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = text,
                                onValueChange = { v -> splitLines[i] = cat to v },
                                modifier = Modifier.weight(1f),
                                label = { Text(stringResource(R.string.split_line_amount, i + 1)) },
                                singleLine = true,
                                isError = text.isNotEmpty() && MoneyParser.parse(text)?.isPositive != true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                suffix = { Text(stringResource(R.string.currency_symbol)) },
                            )
                            if (splitLines.size > 2) {
                                IconButton(onClick = { splitLines.removeAt(i) }) {
                                    Icon(Icons.Filled.Close, stringResource(R.string.split_remove_line, i + 1))
                                }
                            }
                        }
                        ChipRow {
                            categories.forEach { c ->
                                FilterChip(cat == c.id, { splitLines[i] = c.id to text }, label = { Text(c.displayName()) },
                                    leadingIcon = { Icon(CategoryIcons.of(c.icon), null, Modifier.size(18.dp)) })
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            splitRemaining > 0 -> stringResource(R.string.split_left_to_assign, money(Money(splitRemaining)))
                            splitRemaining < 0 -> stringResource(R.string.split_over_by, money(Money(-splitRemaining)))
                            else -> stringResource(R.string.split_balanced)
                        },
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        color = if (splitRemaining == 0L) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = {
                        splitLines += null to (if (splitRemaining > 0) MoneyParser.toEditable(Money(splitRemaining)) else "")
                    }) { Text(stringResource(R.string.split_add_line)) }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(stringResource(R.string.category))
                    Spacer(Modifier.weight(1f))
                    if (canSplit) {
                        TextButton(onClick = {
                            // Start with the chosen category holding the whole amount and an empty second line.
                            splitLines.clear()
                            splitLines += categoryId to amountText
                            splitLines += null to ""
                            splitting = true
                        }) { Text(stringResource(R.string.split_on)) }
                    }
                }
                FlowChips {
                    categories.forEach { c ->
                        FilterChip(
                            categoryId == c.id, { categoryId = c.id },
                            label = { Text(c.displayName()) },
                            leadingIcon = { Icon(CategoryIcons.of(c.icon), null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }

            val pickedSavingsCategory = type == TransactionType.EXPENSE &&
                categories.firstOrNull { it.id == categoryId }?.systemKey == "savings_planning" &&
                snapshot.accounts.any { it.isActive && it.type == AccountType.SAVINGS }
            if (pickedSavingsCategory) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.savings_category_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { type = TransactionType.TRANSFER }) { Text(stringResource(R.string.use_transfer)) }
                }
            }

            Label(stringResource(R.string.paid_by_label))
            ChipRow {
                snapshot.members.forEach { m -> FilterChip(paidBy == m.id, { paidBy = m.id }, label = { Text(m.displayName) }) }
            }

            if (type != TransactionType.TRANSFER) {
                // One row answers "who is this for": the household (shared) or one member (personal).
                Label(stringResource(R.string.spending_for))
                ChipRow {
                    FilterChip(ownership == Ownership.SHARED, { ownership = Ownership.SHARED },
                        label = { Text(stringResource(R.string.for_household)) })
                    snapshot.members.forEach { m ->
                        FilterChip(ownership == Ownership.PERSONAL && ownerId == m.id,
                            { ownership = Ownership.PERSONAL; ownerId = m.id }, label = { Text(m.displayName) })
                    }
                }
                Text(stringResource(R.string.personal_visible_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.DateRange, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (date == today) stringResource(R.string.today) else Fmt.date(date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli(), locale))
            }

            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.note)) })
            if (type != TransactionType.TRANSFER) {
                OutlinedTextField(tagsText, { tagsText = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.tags)) },
                    supportingText = { Text(stringResource(R.string.tags_hint)) })
                val current = Tags.parse(tagsText).map { it.lowercase() }.toSet()
                val suggestions = knownTags.filter { it.lowercase() !in current }
                if (suggestions.isNotEmpty()) {
                    ChipRow {
                        suggestions.forEach { tag ->
                            AssistChip(onClick = { tagsText = (Tags.parse(tagsText) + tag).joinToString(", ") }, label = { Text("#$tag") })
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Button(
            onClick = { save() },
            enabled = !saving && parsedAmount != null && parsedAmount.isPositive && splitReady,
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
        ) { Text(stringResource(R.string.save)) }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        dateEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.set_date)) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(pickerState) }
    }

    if (confirmDelete && live != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                val what = when {
                    live.type == TransactionType.TRANSFER -> typeLabel(live.type)
                    else -> live.categoryId?.let { snapshot.categoriesById[it] }?.displayName() ?: typeLabel(live.type)
                }
                Text(stringResource(R.string.delete_transaction_named, what, money(Money(live.amountMinor))))
            },
            text = { Text(stringResource(R.string.delete_transaction_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.launch(onSuccess = { nav.popBackStack() }) { softDeleteTransaction(live.id, live.version) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FlowChips(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) { content() }
}
