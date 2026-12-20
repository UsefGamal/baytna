package com.baytna.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.prices.PriceSources
import com.baytna.app.data.repo.RefreshOutcome
import com.baytna.app.data.repo.RefreshResult
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.currencyName
import com.baytna.app.ui.currencySymbol
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.domain.invest.PriceMath
import com.baytna.domain.invest.PriceSource
import com.baytna.domain.invest.ResolvedPrice
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import java.text.NumberFormat
import java.util.Locale

/** "+1.2%" from tenths of a percent. */
private fun changePercent(permille: Long, locale: Locale): String =
    (if (permille > 0) "+" else "") + NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }.format(permille / 1000.0)

/** How long ago [at] was: "5 min ago", "3 h ago", "2 days ago". */
@Composable
internal fun priceAge(at: Long, now: Long): String {
    val minutes = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> stringResource(R.string.age_now)
        minutes < 60 -> stringResource(R.string.age_minutes, minutes.toInt())
        minutes < 48 * 60 -> stringResource(R.string.age_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.age_days, (minutes / (24 * 60)).toInt())
    }
}

@Composable
internal fun sourceLabel(source: String): String = when (source) {
    PriceSources.FRANKFURTER_CBE -> stringResource(R.string.source_cbe)
    else -> source
}

/**
 * More > Prices and rates: what one dollar, euro, riyal or gram of gold is worth in EGP. Prices are fetched once a
 * day and shared with the household; a typed price always wins until "Use automatic price" is tapped. Rates only
 * change how foreign money is shown in EGP; saved transactions keep the EGP value they had.
 */
@Composable
fun RatesScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val snapshot = state.snapshot
    val byCode = snapshot.rateRows.associateBy { it.currency }
    val autoByCode = snapshot.autoPriceRows.associateBy { it.currency }
    val prices = snapshot.prices.associateBy { it.currency }
    val inUse = snapshot.accounts.map { it.currency }.toSet()
    // Currencies the household holds first, then the rest.
    val codes = CurrencyCode.entries.map { it.name }.filter { it != snapshot.household.currency }.sortedBy { if (it in inUse) 0 else 1 }
    val history by vm.priceHistory.collectAsStateWithLifecycle()
    val fetching by vm.fetchingPrices.collectAsStateWithLifecycle()
    var result by remember { mutableStateOf<RefreshResult?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    val locale = currentLocale()
    val now = snapshot.readAt
    val lastFetched = snapshot.autoPriceRows.maxOfOrNull { it.fetchedAt }
    val uri = LocalUriHandler.current
    SubScreen(stringResource(R.string.rates_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionCard {
                    Text(stringResource(R.string.rates_intro), style = MaterialTheme.typography.bodyMedium)
                    SwitchRow(stringResource(R.string.prices_auto), state.settings.autoPrices, { vm.setAutoPrices(it) })
                    if (state.settings.autoPrices) {
                        SwitchRow(stringResource(R.string.prices_wifi_only), state.settings.pricesWifiOnly, { vm.setPricesWifiOnly(it) })
                    }
                    Muted(lastFetched?.let { stringResource(R.string.prices_last_fetched, priceAge(it, now)) } ?: stringResource(R.string.prices_never_fetched))
                    Button(onClick = { vm.fetchPrices { result = it } }, enabled = !fetching, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (fetching) R.string.prices_fetching else R.string.prices_fetch_now))
                    }
                    result?.let { r ->
                        Text(
                            stringResource(
                                when {
                                    r.outcome == RefreshOutcome.FAILED -> R.string.prices_result_failed
                                    r.held > 0 -> R.string.prices_result_held
                                    else -> R.string.prices_result_updated
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            val held = codes.mapNotNull { c -> autoByCode[c]?.takeIf { it.heldRateMinor != null } }
            items(held, key = { "held_" + it.currency }) { p ->
                val newRate = p.heldRateMinor!!
                SectionCard(title = stringResource(R.string.price_held_title), container = MaterialTheme.colorScheme.errorContainer) {
                    val pct = PriceMath.changePermille(p.rateMinor, newRate)?.let { changePercent(it, locale) } ?: ""
                    Text(
                        stringResource(R.string.price_held_body, currencyName(p.currency), money(Money(p.rateMinor)), money(Money(newRate)), pct),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.acceptHeldPrice(p.currency) }) { Text(stringResource(R.string.price_held_accept)) }
                        TextButton(onClick = { vm.dismissHeldPrice(p.currency) }) { Text(stringResource(R.string.price_held_dismiss)) }
                    }
                }
            }
            items(codes, key = { it }) { code ->
                val price = prices[code]
                val week = history.filter { it.currency == code }
                val weekChange = if (week.size >= 2) PriceMath.changePermille(week.first().rateMinor, week.last().rateMinor) else null
                ListItem(
                    headlineContent = { Text(currencyName(code)) },
                    supportingContent = { PriceDetails(price, byCode[code]?.updatedBy?.let { snapshot.membersById[it]?.displayName }, weekChange, now, locale) },
                    trailingContent = {
                        Text(
                            price?.rateMinor?.let { stringResource(R.string.rate_line, currencySymbol(code), money(Money(it))) } ?: "—",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    modifier = Modifier.clickable { editing = code },
                )
            }
            item {
                Column(Modifier.padding(top = 8.dp)) {
                    Muted(stringResource(R.string.prices_credits))
                    // goldprice.dev's free plan asks for a visible link near the prices.
                    Row {
                        TextButton(onClick = { uri.openUri("https://goldprice.dev") }) { Text(stringResource(R.string.prices_gold_credit)) }
                    }
                }
            }
        }
    }
    editing?.let { code ->
        val typed = byCode[code]
        val auto = prices[code]?.auto
        var text by remember(code) { mutableStateOf(prices[code]?.rateMinor?.let { MoneyParser.toEditable(Money(it)) } ?: "") }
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
                    // A typed price is in use and an automatic one exists: offer to follow the automatic price.
                    if (typed != null && !typed.useAuto && auto != null) {
                        TextButton(onClick = {
                            editing = null
                            vm.launch { useAutomaticPrice(code) }
                        }) { Text(stringResource(R.string.use_auto_price, money(Money(auto.rateMinor)))) }
                    }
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

/** Where the price in use came from, how old it is, the automatic price when a typed one wins, and the week's change. */
@Composable
private fun PriceDetails(price: ResolvedPrice?, typedBy: String?, weekChange: Long?, now: Long, locale: Locale) {
    Column {
        when {
            price == null || price.source == PriceSource.NONE -> Text(stringResource(R.string.rate_not_set))
            price.source == PriceSource.MANUAL -> {
                Text(stringResource(R.string.price_typed, Fmt.date(price.updatedAt ?: now, locale)) + (typedBy?.let { " · $it" } ?: ""))
                price.auto?.let { Text(stringResource(R.string.price_auto_available, money(Money(it.rateMinor)), sourceLabel(it.source))) }
            }
            else -> {
                val auto = price.auto!!
                Text(stringResource(R.string.price_auto, sourceLabel(auto.source), priceAge(auto.fetchedAt, now)))
                if (price.stale) Text(stringResource(R.string.price_stale), color = MaterialTheme.colorScheme.error)
            }
        }
        if (price?.estimate == true) {
            Text(stringResource(R.string.price_world_gold))
        }
        if (price?.source == PriceSource.AUTO && weekChange != null && weekChange != 0L) {
            Text(stringResource(R.string.price_week_change, changePercent(weekChange, locale)))
        }
    }
}
