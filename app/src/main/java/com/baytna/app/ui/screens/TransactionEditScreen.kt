package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.time.Period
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
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
import com.baytna.app.ui.currencySymbol
import androidx.compose.runtime.collectAsState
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    // A new entry starts with the number pad open: the amount is the one thing every transaction needs. An entry that
    // already has one keeps the space for its details until the amount is tapped.
    var padOpen by rememberSaveable { mutableStateOf(amountText.isEmpty()) }
    var picking by remember { mutableStateOf<Picking?>(null) }
    val locale = currentLocale()

    val parsedAmount = MoneyParser.parse(amountText)

    // Multi-currency: the amount is in the account's currency. A foreign amount also records its EGP value (and a
    // transfer between currencies what reached the other account), worked out from the household's rates unless typed.
    val baseCurrency = snapshot.household.currency
    val currency = snapshot.accountsById[accountId]?.currency ?: baseCurrency
    val destinationCurrency = destinationId?.let { snapshot.accountsById[it]?.currency }
    val foreign = currency != baseCurrency
    val crossTransfer = type == TransactionType.TRANSFER && destinationCurrency != null && destinationCurrency != currency
    var baseText by rememberSaveable { mutableStateOf(template?.baseAmountMinor?.let { MoneyParser.toEditable(Money(it)) } ?: "") }
    var baseTyped by rememberSaveable { mutableStateOf(template?.baseAmountMinor != null) }
    var receivedText by rememberSaveable { mutableStateOf(template?.destinationAmountMinor?.let { MoneyParser.toEditable(Money(it)) } ?: "") }
    var receivedTyped by rememberSaveable { mutableStateOf(template?.destinationAmountMinor != null) }
    val suggestedBase = parsedAmount?.let { snapshot.rates.toBase(it.minor, currency) }?.let(::Money)
    val suggestedReceived = if (crossTransfer) parsedAmount?.let { snapshot.rates.convert(it.minor, currency, destinationCurrency!!) }?.let(::Money) else null
    val typedBase = MoneyParser.parse(baseText)?.takeIf { it.isPositive }
    val typedReceived = MoneyParser.parse(receivedText)?.takeIf { it.isPositive }
    val baseAmount = if (!foreign) null else if (baseTyped) typedBase else suggestedBase
    val receivedAmount = if (!crossTransfer) null else if (receivedTyped) typedReceived else suggestedReceived
    val currencyReady = (!foreign || baseAmount != null) && (!crossTransfer || receivedAmount != null)
    // Changing the amount or account makes a typed EGP value stale, so go back to the rate.
    fun resetConversion() { baseTyped = false; receivedTyped = false }

    // Receipt photos: on this phone only. Saved receipts of the row being edited, plus photos picked on this screen.
    val receiptStore = vm.container.receipts
    val savedReceipts by remember(existing?.id) {
        existing?.id?.let { receiptStore.observe(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val stagedReceipts = remember { mutableStateListOf<java.io.File>() }
    val date = LocalDate.ofEpochDay(dateEpochDay)
    val categoryType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
    val categories = snapshot.categories.filter { it.type == categoryType && (it.isActive || it.id == categoryId) }

    var allRefunds by rememberSaveable { mutableStateOf(false) }
    // The categories used most show at once; the rest open with one tap.
    var allCategories by rememberSaveable { mutableStateOf(false) }
    val often = remember(snapshot, categoryType) {
        snapshot.active.asSequence().mapNotNull { it.categoryId }.filter { snapshot.categoriesById[it]?.type == categoryType }
            .take(100).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
    val shownCategories = if (allCategories || categories.size <= SHORT_CATEGORIES + 1) categories else {
        val top = (often + categories.map { it.id }).distinct().filter { id -> categories.any { it.id == id } }.take(SHORT_CATEGORIES)
        categories.filter { it.id in top || it.id == categoryId }
    }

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

    val confirmHaptic = com.baytna.app.ui.rememberConfirmHaptic()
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
            baseAmount = baseAmount,
            destinationAmount = receivedAmount,
        )
        val staged = stagedReceipts.toList()
        vm.launch(onSuccess = { saving = false; confirmHaptic(); nav.popBackStack() }, onFailure = { saving = false }) {
            val savedId = saveTransaction(input)
            if (staged.isNotEmpty()) receiptStore.attach(savedId, staged)
            if (draft != null) {
                vm.container.capture.confirm(draft.id, savedId)
                accountId?.let { hints.remember(draft.source, draft.last4, it, draft.counterparty, input.categoryId) }
            }
        }
    }

    fun pickAccount(id: String) {
        accountId = id
        resetConversion()
        // The destination list hides the source account, so a destination equal to the new source would stay selected
        // out of sight and fail on save.
        if (destinationId == id) destinationId = null
    }

    val house = LocalHouseColors.current
    // A split has several rooms, and its own line says what is still to assign.
    val hint = catHint(vm, state, type, parsedAmount, baseAmount, categoryId, accountId, date, isNew = existing == null).takeUnless { useSplit }
    val savedCategory = categoryId?.let { snapshot.categoriesById[it] }?.takeIf { existing == null && !useSplit && type != TransactionType.TRANSFER }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().background(house.wall).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(titleOf(type, existing != null)), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = house.onWall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CompositionLocalProvider(LocalContentColor provides house.onWall) {
                if (existing != null && live != null) {
                    IconButton(onClick = { nav.navigate(Routes.editTransaction(duplicateOf = existing.id)) }) {
                        Icon(Icons.Filled.ContentCopy, stringResource(R.string.duplicate))
                    }
                    if (live.deletedAt == null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    } else {
                        IconButton(onClick = { vm.launch { restoreTransaction(live.id, live.version) } }) {
                            Icon(Icons.Filled.Restore, stringResource(R.string.restore))
                        }
                    }
                }
                IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
        }

        Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
            // The wall: what kind of entry, how much, and which room it belongs to.
            Column(Modifier.fillMaxWidth().background(house.wall)) {
                if (live?.deletedAt != null) {
                    Text(stringResource(R.string.transaction_deleted_banner), Modifier.padding(horizontal = 20.dp), color = house.onWall,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                TypeTabs(type) { t ->
                    val switchesCategoryType = (t == TransactionType.INCOME) != (type == TransactionType.INCOME)
                    type = t
                    if (switchesCategoryType) categoryId = null
                }
                BigAmount(amountText, currencySymbol(currency), wrong = amountText.isNotEmpty() && parsedAmount == null) { padOpen = !padOpen }
                if (type != TransactionType.TRANSFER && !useSplit) {
                    CategoryWindows(shownCategories, categoryId, onMore = if (shownCategories.size < categories.size) { { allCategories = true } } else null) {
                        categoryId = it
                    }
                }
                if (hint != null) CatHint(hint.text, hint.happy) else Spacer(Modifier.height(12.dp))
            }

            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (type == TransactionType.REFUND) {
                Label(stringResource(R.string.refund_of))
                if (refundCandidates.isEmpty()) {
                    Text(stringResource(R.string.no_refundable_expenses), style = MaterialTheme.typography.bodyMedium)
                }
                val shownRefunds = if (allRefunds) refundCandidates
                    else refundCandidates.filterIndexed { i, c -> i < SHORT_REFUNDS || c.first.id == originalId }
                shownRefunds.forEach { (tx, remaining) ->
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
                                listOfNotNull(cat?.displayName(), Fmt.date(tx.occurredAt, locale), money(Money(tx.amountMinor), currency = tx.currency),
                                    stringResource(R.string.refundable, money(remaining, currency = tx.currency))).joinToString(" · "),
                            )
                        },
                    )
                }
                if (shownRefunds.size < refundCandidates.size) {
                    TextButton(onClick = { allRefunds = true }) { Text(stringResource(R.string.refund_show_all, refundCandidates.size)) }
                }
            }

            if (type == TransactionType.TRANSFER) {
                Label(stringResource(R.string.from_account))
                ChipRow {
                    activeAccounts.forEach { a -> FilterChip(accountId == a.id, { pickAccount(a.id) }, label = { Text(accountChipLabel(a, baseCurrency)) }) }
                }
                Label(stringResource(R.string.to_account))
                ChipRow {
                    activeAccounts.filter { it.id != accountId }.forEach { a ->
                        FilterChip(destinationId == a.id, { destinationId = a.id; receivedTyped = false },
                            label = { Text(accountChipLabel(a, baseCurrency)) })
                    }
                }
                if (crossTransfer) {
                    OutlinedTextField(
                        value = if (receivedTyped) receivedText else suggestedReceived?.let { MoneyParser.toEditable(it) } ?: "",
                        onValueChange = { receivedText = it; receivedTyped = true },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.amount_received)) },
                        singleLine = true,
                        isError = receivedTyped && typedReceived == null,
                        supportingText = { Text(stringResource(if (suggestedReceived == null) R.string.rate_needed_hint else R.string.converted_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        suffix = { Text(currencySymbol(destinationCurrency!!)) },
                    )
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
                                suffix = { Text(currencySymbol(currency)) },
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
                            splitRemaining > 0 -> stringResource(R.string.split_left_to_assign, money(Money(splitRemaining), currency = currency))
                            splitRemaining < 0 -> stringResource(R.string.split_over_by, money(Money(-splitRemaining), currency = currency))
                            else -> stringResource(R.string.split_balanced)
                        },
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        color = if (splitRemaining == 0L) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = {
                        splitLines += null to (if (splitRemaining > 0) MoneyParser.toEditable(Money(splitRemaining)) else "")
                    }) { Text(stringResource(R.string.split_add_line)) }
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

            if (foreign) {
                OutlinedTextField(
                    value = if (baseTyped) baseText else suggestedBase?.let { MoneyParser.toEditable(it) } ?: "",
                    onValueChange = { baseText = it; baseTyped = true },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.worth_in_egp)) },
                    singleLine = true,
                    isError = baseTyped && typedBase == null,
                    supportingText = { Text(stringResource(if (suggestedBase == null) R.string.rate_needed_hint else R.string.converted_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = { Text(stringResource(R.string.currency_symbol)) },
                )
            }

            val dayText = if (date == today) stringResource(R.string.today)
                else Fmt.date(date.atTime(LocalTime.NOON).atZone(CAIRO).toInstant().toEpochMilli(), locale)
            PayerPills(snapshot.members.map { it.id to it.displayName }, paidBy) { paidBy = it }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (type != TransactionType.TRANSFER) {
                    PickerButton(stringResource(R.string.account), snapshot.accountsById[accountId]?.let { accountChipLabel(it, baseCurrency) } ?: "…",
                        Modifier.weight(1f)) { picking = Picking.ACCOUNT }
                    PickerButton(stringResource(R.string.spending_for),
                        if (ownership == Ownership.SHARED) stringResource(R.string.for_household) else snapshot.membersById[ownerId]?.displayName ?: "",
                        Modifier.weight(1f)) { picking = Picking.FOR }
                }
                PickerButton(stringResource(R.string.add_when), dayText, Modifier.weight(1f)) { showDatePicker = true }
            }
            if (canSplit && !useSplit) {
                TextButton(onClick = {
                    // Start with the chosen category holding the whole amount and an empty second line.
                    splitLines.clear()
                    splitLines += categoryId to amountText
                    splitLines += null to ""
                    splitting = true
                }) { Text(stringResource(R.string.split_on)) }
            }
            val receiptCount = savedReceipts.size + stagedReceipts.size
            MoreDetails(
                (listOf(note.trim()).filter { it.isNotEmpty() } +
                    (if (type == TransactionType.TRANSFER) emptyList() else Tags.parse(tagsText).map { "#$it" }) +
                    listOfNotNull(if (receiptCount > 0) stringResource(R.string.receipts_count, receiptCount) else null)).joinToString(" · "),
            ) {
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
                ReceiptsSection(
                    store = receiptStore,
                    saved = savedReceipts,
                    staged = stagedReceipts,
                    onRemoveSaved = { r -> vm.launch { receiptStore.remove(r.id) } },
                )
            }
            }
        }

        // The phone's own keyboard takes the pad's place while a text field is being filled.
        if (padOpen && !WindowInsets.isImeVisible) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                NumberPad(onKey = { amountText = typeAmount(amountText, it); resetConversion() }, onClear = { amountText = ""; resetConversion() })
            }
        }
        Button(
            onClick = { save() },
            enabled = !saving && parsedAmount != null && parsedAmount.isPositive && splitReady && currencyReady,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.background(MaterialTheme.colorScheme.background).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 54.dp),
        ) {
            Text(if (savedCategory != null) stringResource(R.string.add_to_room, savedCategory.displayName()) else stringResource(R.string.save),
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    when (picking) {
        null -> Unit
        Picking.ACCOUNT -> DetailsSheet(stringResource(R.string.account), { picking = null }) {
            FlowChips {
                activeAccounts.forEach { a ->
                    FilterChip(accountId == a.id, { pickAccount(a.id); picking = null }, label = { Text(accountChipLabel(a, baseCurrency)) })
                }
            }
        }
        // One list answers "who is this for": the household (shared) or one member (personal).
        Picking.FOR -> DetailsSheet(stringResource(R.string.spending_for), { picking = null }) {
            FlowChips {
                FilterChip(ownership == Ownership.SHARED, { ownership = Ownership.SHARED; picking = null },
                    label = { Text(stringResource(R.string.for_household)) })
                snapshot.members.forEach { m ->
                    FilterChip(ownership == Ownership.PERSONAL && ownerId == m.id,
                        { ownership = Ownership.PERSONAL; ownerId = m.id; picking = null }, label = { Text(m.displayName) })
                }
            }
            Muted(stringResource(R.string.personal_visible_note))
        }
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
                Text(stringResource(R.string.delete_transaction_named, what, money(Money(live.amountMinor), currency = live.currency)))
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

private enum class Picking { ACCOUNT, FOR }

private class Hint(val text: String, val happy: Boolean = false)

private fun titleOf(type: TransactionType, editing: Boolean): Int = if (editing) R.string.edit_transaction else when (type) {
    TransactionType.EXPENSE -> R.string.add_title_expense
    TransactionType.INCOME -> R.string.add_title_income
    TransactionType.REFUND -> R.string.add_title_refund
    TransactionType.TRANSFER -> R.string.add_title_transfer
}

/**
 * What Mishmish says about a new entry: what the room keeps after it, from the same lines as the Budget page, or what is
 * still to choose. Nothing while editing or with the cat's questions switched off.
 */
@Composable
private fun catHint(
    vm: MainViewModel, state: AppState.Ready, type: TransactionType, amount: Money?, baseAmount: Money?, categoryId: String?, accountId: String?,
    date: LocalDate, isNew: Boolean,
): Hint? {
    val budget by vm.budget.collectAsState()
    val month by vm.month.collectAsState()
    if (!isNew || !state.settings.catQuestions) return null
    if (type == TransactionType.TRANSFER) return Hint(stringResource(R.string.add_hint_transfer))
    if (type != TransactionType.EXPENSE) return null
    if (amount == null || !amount.isPositive) return Hint(stringResource(R.string.add_hint_amount))
    val category = categoryId?.let { state.snapshot.categoriesById[it] } ?: return Hint(stringResource(R.string.add_hint_room))
    val period = Period.month(month, state.monthStarts)
    val current = budget ?: return Hint(stringResource(R.string.add_hint_ready), happy = true)
    // The budget on hand is the month chosen on Home; an entry for another month says nothing about it.
    if (date.isBefore(period.startDate) || date.isAfter(period.endDateInclusive)) return Hint(stringResource(R.string.add_hint_ready), happy = true)
    val report = remember(current, state.snapshot, period) {
        BudgetMath.report(Money(current.budget.planningIncomeMinor), current.allocations.map { it.toAllocation() }, state.snapshot.spendableLedgerIn(period))
    }
    val left = leftAfter(report, category.id, accountId, baseAmount ?: amount) ?: return Hint(stringResource(R.string.add_hint_ready), happy = true)
    return if (left.isNegative) Hint(stringResource(R.string.add_hint_over, category.displayName(), money(-left, whole = true)))
        else Hint(stringResource(R.string.add_hint_left, category.displayName(), money(left, whole = true)), happy = true)
}

private const val SHORT_CATEGORIES = 7
private const val SHORT_REFUNDS = 5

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

/** Account chip text: the name, plus the currency when it is not EGP ("Dollars · USD"). */
@Composable
private fun accountChipLabel(a: com.baytna.app.data.db.AccountEntity, baseCurrency: String): String =
    if (a.currency == baseCurrency) a.name else "${a.name} · ${currencySymbol(a.currency)}"
