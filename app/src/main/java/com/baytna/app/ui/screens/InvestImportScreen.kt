package com.baytna.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.capture.ScreenshotImport
import com.baytna.app.data.db.HoldingEntity
import com.baytna.app.data.repo.kindOrNull
import com.baytna.app.ui.AppState
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.domain.invest.HoldingMatcher
import com.baytna.domain.invest.ReadHolding
import com.baytna.domain.invest.ScreenshotParser
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One holding read from the screenshot, with the person's choices: which holding it is, and the numbers to save. */
private data class ImportRow(val read: ReadHolding, val holdingId: String?, val units: String, val price: String)

/**
 * Updates funds and stocks from a portfolio screenshot (shared from Thndr or a bank app, or picked here). Shows what was
 * read next to each matching holding; nothing is saved until the person taps Save. The image itself is never kept.
 */
@Composable
fun InvestImportScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val context = LocalContext.current
    val locale = currentLocale()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val priced = holdings.filter { it.closedAt == null && it.kindOrNull()?.isPriced == true }
    val shared by ScreenshotImport.pending.collectAsStateWithLifecycle()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var reading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var readOnce by remember { mutableStateOf(false) }
    val rows = remember { mutableStateListOf<ImportRow>() }

    LaunchedEffect(shared) {
        shared?.let { uri = it; ScreenshotImport.pending.value = null }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked -> if (picked != null) uri = picked }
    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        reading = true
        failed = false
        rows.clear()
        val read = withContext(Dispatchers.Default) {
            runCatching { ScreenshotParser.parse(ScreenshotImport.read(context, u)) }.getOrNull()
        }
        if (read == null) failed = true
        val candidates = priced.map { HoldingMatcher.Candidate(it.id, it.name, it.symbol) }
        val taken = mutableSetOf<String>()
        read.orEmpty().forEach { r ->
            val match = HoldingMatcher.best(r.name, r.symbol, candidates.filter { it.id !in taken })
            if (match != null) taken += match
            rows += ImportRow(
                r, match,
                r.unitsMicro?.let { MoneyParser.toEditableScaled(it, 6) } ?: "",
                r.priceMicro?.let { MoneyParser.toEditableScaled(it, 6) } ?: "",
            )
        }
        reading = false
        readOnce = true
        // The picked or shared image is not kept: only the numbers above are used.
        uri = null
    }

    val ready = rows.mapNotNull { row ->
        val h = priced.firstOrNull { it.id == row.holdingId } ?: return@mapNotNull null
        val price = MoneyParser.parseScaled(row.price, 6)?.takeIf { it > 0 } ?: return@mapNotNull null
        val units = if (row.units.isBlank()) null else MoneyParser.parseScaled(row.units, 6)?.takeIf { it > 0 } ?: return@mapNotNull null
        Triple(h, units, price)
    }

    SubScreen(stringResource(R.string.import_screenshot), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard {
                    Text(stringResource(R.string.import_intro))
                    OutlinedButton(
                        enabled = !reading,
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(if (readOnce) R.string.import_choose_another else R.string.import_choose)) }
                    Muted(stringResource(R.string.import_privacy))
                }
            }
            if (reading) item {
                Muted(stringResource(R.string.import_reading))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (failed) item { EmptyState(stringResource(R.string.import_failed)) }
            else if (readOnce && !reading && rows.isEmpty()) item { EmptyState(stringResource(R.string.import_shot_nothing)) }
            itemsIndexed(rows, key = { i, r -> "$i-${r.read.name}" }) { i, row ->
                val takenElsewhere = rows.filterIndexed { j, _ -> j != i }.mapNotNull { it.holdingId }.toSet()
                ImportRowCard(row, priced.filter { it.id !in takenElsewhere }, locale) { rows[i] = it }
            }
            if (rows.isNotEmpty()) item {
                Button(enabled = ready.isNotEmpty(), onClick = {
                    val updates = ready
                    vm.launch(onSuccess = {
                        Toast.makeText(context, context.getString(R.string.import_saved, updates.size), Toast.LENGTH_LONG).show()
                        nav.popBackStack()
                    }) {
                        updates.forEach { (h, units, price) -> vm.container.invest.applySnapshot(h.id, units, price, h.version) }
                    }
                }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.import_save, ready.size))
                }
            }
        }
    }
}

@Composable
private fun ImportRowCard(row: ImportRow, choices: List<HoldingEntity>, locale: java.util.Locale, onChange: (ImportRow) -> Unit) {
    val r = row.read
    SectionCard {
        Text(listOfNotNull(r.name, r.symbol?.takeIf { it != r.name }).joinToString(" · "), style = MaterialTheme.typography.titleMedium)
        Muted(
            listOfNotNull(
                r.unitsMicro?.let { stringResource(R.string.holding_units, scaled(it, locale)) },
                r.priceMicro?.let { stringResource(R.string.holding_price_each, scaled(it, locale, 4)) },
                r.valueMinor?.let { money(Money(it)) },
            ).joinToString(" · "),
        )
        Text(stringResource(R.string.import_which_holding), style = MaterialTheme.typography.labelLarge)
        FlowChips {
            choices.forEach { h -> FilterChip(row.holdingId == h.id, { onChange(row.copy(holdingId = h.id)) }, label = { Text(h.name) }) }
            FilterChip(row.holdingId == null, { onChange(row.copy(holdingId = null)) }, label = { Text(stringResource(R.string.import_skip)) })
        }
        val current = choices.firstOrNull { it.id == row.holdingId }
        if (current != null) {
            Muted(stringResource(R.string.import_now, scaled(current.unitsMicro, locale),
                current.priceMicro?.let { scaled(it, locale, 4) } ?: "—"))
            val unitsBad = row.units.isNotBlank() && MoneyParser.parseScaled(row.units, 6)?.takeIf { it > 0 } == null
            OutlinedTextField(row.units, { onChange(row.copy(units = it)) }, singleLine = true, isError = unitsBad,
                label = { Text(stringResource(R.string.holding_units_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            val priceBad = MoneyParser.parseScaled(row.price, 6)?.takeIf { it > 0 } == null
            OutlinedTextField(row.price, { onChange(row.copy(price = it)) }, singleLine = true, isError = priceBad,
                label = { Text(stringResource(R.string.holding_price_per_unit)) }, suffix = { Text(stringResource(R.string.currency_symbol)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        } else {
            Muted(stringResource(R.string.import_no_match))
        }
    }
}
