package com.baytna.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currencyName
import com.baytna.app.ui.currencySymbol
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser

/**
 * More > Exchange rates: what one dollar, euro, riyal or gram of gold is worth in EGP, set by hand and shared with the
 * household. Rates only change how foreign accounts are shown in EGP; saved transactions keep the EGP value they had.
 */
@Composable
fun RatesScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val snapshot = state.snapshot
    val base = snapshot.household.currency
    val byCode = snapshot.rateRows.associateBy { it.currency }
    val inUse = snapshot.accounts.map { it.currency }.toSet()
    // Currencies the household holds first, then the rest.
    val codes = CurrencyCode.entries.map { it.name }.filter { it != base }.sortedBy { if (it in inUse) 0 else 1 }
    var editing by remember { mutableStateOf<String?>(null) }
    val locale = currentLocale()
    SubScreen(stringResource(R.string.rates_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    Text(stringResource(R.string.rates_intro), style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(codes, key = { it }) { code ->
                val row = byCode[code]
                ListItem(
                    headlineContent = { Text(currencyName(code)) },
                    supportingContent = {
                        Text(
                            if (row == null) stringResource(R.string.rate_not_set)
                            else stringResource(R.string.rate_updated, Fmt.date(row.updatedAt, locale)) +
                                (row.updatedBy?.let { id -> snapshot.membersById[id]?.displayName?.let { " · $it" } } ?: ""),
                        )
                    },
                    trailingContent = {
                        Text(
                            row?.let { stringResource(R.string.rate_line, currencySymbol(code), money(Money(it.rateMinor))) } ?: "—",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    modifier = Modifier.clickable { editing = code },
                )
            }
        }
    }
    editing?.let { code ->
        var text by remember(code) { mutableStateOf(byCode[code]?.let { MoneyParser.toEditable(Money(it.rateMinor)) } ?: "") }
        val parsed = MoneyParser.parse(text)?.takeIf { it.isPositive }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(currencyName(code)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it }, singleLine = true, isError = text.isNotBlank() && parsed == null,
                        label = { Text(stringResource(R.string.rate_for_one, currencySymbol(code))) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        suffix = { Text(stringResource(R.string.currency_symbol)) })
                    Text(stringResource(R.string.rate_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = parsed != null, onClick = {
                    editing = null
                    vm.launch { setExchangeRate(snapshot.household.id, code, parsed!!.minor) }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
