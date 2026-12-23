package com.baytna.app.ui.screens

import com.baytna.app.ui.MiniFigure
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import com.baytna.app.ui.netColor
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.PieChart
import com.baytna.app.ui.HeroAmount
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.HoldingEntity
import com.baytna.app.data.repo.CertificateDraft
import com.baytna.app.data.repo.HoldingDraft
import com.baytna.app.data.repo.kindOrNull
import com.baytna.app.data.repo.price
import com.baytna.app.data.repo.stockPrices
import com.baytna.app.data.repo.terms
import com.baytna.app.data.repo.toInput
import com.baytna.app.ui.AppState
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currencyName
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.invest.AutoPrice
import com.baytna.domain.invest.Bucket
import com.baytna.domain.invest.EgxSymbols
import com.baytna.domain.invest.HoldingPriceSource
import com.baytna.domain.invest.CertificateSchedule
import com.baytna.domain.invest.CertificateTerms
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.PayoutFrequency
import com.baytna.domain.invest.Portfolio
import com.baytna.domain.invest.PortfolioSummary
import com.baytna.domain.invest.RateType
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.money.Rates
import java.text.NumberFormat
import java.util.Locale

// ------------------------------------------------------------------ labels and colours

internal fun bucketLabel(b: Bucket) = when (b) {
    Bucket.CERTIFICATES -> R.string.bucket_certificates
    Bucket.CASH_FUNDS -> R.string.bucket_cash_funds
    Bucket.GOLD -> R.string.bucket_gold
    Bucket.FOREIGN_CURRENCY -> R.string.bucket_foreign
    Bucket.STOCKS_AND_FUNDS -> R.string.bucket_stocks
}

private fun kindLabel(k: HoldingKind) = when (k) {
    HoldingKind.CERTIFICATE -> R.string.kind_certificate
    HoldingKind.MONEY_MARKET -> R.string.kind_money_market
    HoldingKind.FUND -> R.string.kind_fund
    HoldingKind.STOCK -> R.string.kind_stock
    HoldingKind.GOLD -> R.string.kind_gold
    HoldingKind.FOREIGN_CURRENCY -> R.string.kind_foreign
}

private fun payoutLabel(p: PayoutFrequency) = when (p) {
    PayoutFrequency.MONTHLY -> R.string.payout_monthly
    PayoutFrequency.QUARTERLY -> R.string.payout_quarterly
    PayoutFrequency.SEMI_ANNUAL -> R.string.payout_semi_annual
    PayoutFrequency.ANNUAL -> R.string.payout_annual
    PayoutFrequency.AT_MATURITY -> R.string.payout_at_maturity
}

/** Bucket colours come from the theme; every use also prints the bucket's name, so colour is never the only cue. */
@Composable
internal fun bucketColor(b: Bucket): Color {
    val c = MaterialTheme.colorScheme
    val finance = LocalFinanceColors.current
    return when (b) {
        Bucket.CERTIFICATES -> c.primary
        Bucket.CASH_FUNDS -> finance.transfer
        Bucket.GOLD -> finance.warning
        Bucket.FOREIGN_CURRENCY -> c.outline
        Bucket.STOCKS_AND_FUNDS -> c.tertiary
    }
}

/** "17.75%" from basis points. */
private fun ratePercent(bps: Int, locale: Locale): String =
    NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2; minimumFractionDigits = 0 }.format(bps / 10_000.0)

/** "+3.6%" from a gain in tenths of a percent. */
private fun gainPercent(permille: Long, locale: Locale): String =
    (if (permille > 0) "+" else "") + NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }.format(permille / 1000.0)

internal fun scaled(value: Long, locale: Locale, maxDigits: Int = 6): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = maxDigits }.format(value / 1_000_000.0)

internal fun HoldingEntity.isActiveHolding() = closedAt == null && kindOrNull() != null

internal fun summarize(holdings: List<HoldingEntity>, rates: Rates, stockPrices: Map<String, AutoPrice> = emptyMap()): PortfolioSummary =
    Portfolio.summarize(holdings.filter { it.isActiveHolding() }.mapNotNull { it.toInput(stockPrices) }, rates)

/**
 * Gain (market value minus cost) of the active investments in each account, for goals that follow that account.
 * Only accounts with at least one priced holding are listed; a holding with no price or rate is left out.
 */
internal fun accountGains(holdings: List<HoldingEntity>, rates: Rates, stockPrices: Map<String, AutoPrice> = emptyMap()): Map<String, Money> =
    holdings.filter { it.isActiveHolding() }
        .mapNotNull { h -> h.toInput(stockPrices)?.let { input -> Portfolio.value(input, rates)?.let { h.accountId to (it - input.cost) } } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, gains) -> Money(gains.sumOf { it.minor }) }

// ------------------------------------------------------------------ portfolio

@Composable
fun InvestmentsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val rates = state.snapshot.rates
    val shares = remember(state.snapshot.autoPriceRows) { stockPrices(state.snapshot.autoPriceRows) }
    val active = holdings.filter { it.isActiveHolding() }
    val closed = holdings.filter { it.closedAt != null && it.kindOrNull() != null }
    val summary = remember(holdings, rates, shares) { summarize(holdings, rates, shares) }
    val values = summary.holdings.associateBy { it.id }
    SubScreen(stringResource(R.string.investments_title), nav, actions = {
        if (active.any { it.kindOrNull()?.isPriced == true }) {
            IconButton(onClick = { nav.navigate("invest/import") }) { Icon(Icons.Filled.AddPhotoAlternate, stringResource(R.string.import_screenshot)) }
        }
        IconButton(onClick = { nav.navigate("holding/new") }) { Icon(Icons.Filled.Add, stringResource(R.string.add_investment)) }
    }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (active.isEmpty() && closed.isEmpty()) {
                item { EmptyState(stringResource(R.string.no_investments)) }
                item {
                    Button(onClick = { nav.navigate("holding/new") }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.add_first_certificate))
                    }
                }
                item { Muted(stringResource(R.string.investments_note)) }
                return@LazyColumn
            }
            if (active.isNotEmpty()) {
                item { PortfolioTotalsCard(summary, null) }
                if (summary.buckets.isNotEmpty()) item { AllocationBar(summary) }
                item { TargetCheckCard(vm, state) { nav.navigate("savings-plan") } }
                item { PricesLine(state, active, nav) }
                item { StocksLine(state, active, shares) }
            }
            Bucket.entries.forEach { bucket ->
                val inBucket = active.filter { it.kindOrNull()?.bucket == bucket }
                if (inBucket.isNotEmpty()) {
                    item(key = "h_$bucket") {
                        Text(stringResource(bucketLabel(bucket)), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(inBucket, key = { it.id }) { h -> HoldingRow(h, values[h.id]?.value, shares) { nav.navigate("holding/${h.id}") } }
                }
            }
            if (closed.isNotEmpty()) {
                item(key = "closed") {
                    Text(stringResource(R.string.investments_closed), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                items(closed, key = { it.id }) { h -> HoldingRow(h, null, shares) { nav.navigate("holding/${h.id}") } }
            }
        }
    }
}

/**
 * How fresh the automatic prices behind gold and foreign-currency values are, with a way to the prices screen. Shows the
 * goldprice.dev link that its free plan asks for when a gold value uses its price.
 */
@Composable
private fun PricesLine(state: AppState.Ready, active: List<HoldingEntity>, nav: NavController) {
    val currencies = active.filter { it.kindOrNull()?.isForeignAmount == true }.map { it.currency }.toSet()
    if (currencies.isEmpty()) return
    val used = state.snapshot.prices.filter { it.currency in currencies }
    val autos = used.filter { it.source == com.baytna.domain.invest.PriceSource.AUTO }.mapNotNull { it.auto }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Muted(
                    autos.minOfOrNull { it.fetchedAt }?.let { stringResource(R.string.prices_updated_ago, priceAge(it, state.snapshot.readAt)) }
                        ?: stringResource(R.string.prices_typed_only),
                )
            }
            TextButton(onClick = { nav.navigate("rates") }) { Text(stringResource(R.string.see_prices)) }
        }
        if (autos.any { it.source == com.baytna.app.data.prices.PriceSources.GOLDPRICE_DEV }) {
            TextButton(onClick = { uri.openUri("https://goldprice.dev") }) { Text(stringResource(R.string.prices_gold_credit)) }
        }
    }
}

/**
 * The EGX30 level and how fresh the automatic share prices are, when the household holds a stock with a ticker. Yahoo
 * Finance is unofficial, so the line says where prices come from and that they may be late.
 */
@Composable
private fun StocksLine(state: AppState.Ready, active: List<HoldingEntity>, shares: Map<String, AutoPrice>) {
    val tickers = active.filter { it.kindOrNull() == HoldingKind.STOCK }.mapNotNull { it.symbol }
    if (tickers.isEmpty()) return
    val locale = currentLocale()
    val index = shares[EgxSymbols.EGX30]
    val oldest = tickers.mapNotNull { shares[it]?.fetchedAt }.minOrNull()
    Column {
        if (index != null) Text(stringResource(R.string.egx30_level, scaled(index.rateMinor, locale, 2)), style = MaterialTheme.typography.bodyMedium)
        Muted(
            if (oldest != null) stringResource(R.string.stock_prices_from, priceAge(oldest, state.snapshot.readAt))
            else stringResource(R.string.stock_prices_waiting),
        )
    }
}

/** Total in EGP, gain since cost, and what is held in each currency before conversion. Shared with Insights. */
@Composable
internal fun PortfolioTotalsCard(summary: PortfolioSummary, onOpen: (() -> Unit)?) {
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    SectionCard(
        title = stringResource(R.string.portfolio_title),
        icon = Icons.AutoMirrored.Filled.ShowChart,
        action = onOpen?.let { stringResource(R.string.see_all_investments) },
        onAction = onOpen,
        info = { Text(stringResource(R.string.investments_note)) },
    ) {
        Muted(stringResource(R.string.portfolio_total_egp))
        HeroAmount(money(summary.total))
        if (summary.costOfValued.isPositive) {
            val gain = summary.gain
            val pct = summary.gainPermille?.let { " (" + gainPercent(it, locale) + ")" } ?: ""
            Text(
                stringResource(R.string.portfolio_gain, money(gain, signed = true) + pct),
                color = if (gain.isNegative) finance.expense else finance.income,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (summary.native.size > 1 || summary.native.any { it.currency != CurrencyCode.EGP.name }) {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            summary.native.forEach { n ->
                Row(Modifier.fillMaxWidth()) {
                    Text(currencyName(n.currency), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(money(Money(n.amountMinor), currency = n.currency), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (summary.unpriced > 0) Muted(stringResource(R.string.portfolio_unpriced, summary.unpriced))
    }
}

@Composable
private fun AllocationBar(summary: PortfolioSummary) {
    val parts = mutableListOf<String>()
    for (b in summary.buckets) parts += stringResource(bucketLabel(b.bucket)) + " " + b.percent + "%"
    val description = parts.joinToString(", ")
    SectionCard(title = stringResource(R.string.portfolio_allocation), icon = Icons.Filled.PieChart) {
        Row(
            Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).semantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            summary.buckets.forEach { b ->
                if (b.percent > 0) Box(Modifier.weight(b.percent.toFloat()).fillMaxHeight().background(bucketColor(b.bucket)))
            }
        }
        summary.buckets.forEach { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(bucketColor(b.bucket)))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(bucketLabel(b.bucket)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("${Fmt.percent(b.percent.toLong(), currentLocale())} · ${money(b.value)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun HoldingRow(h: HoldingEntity, value: Money?, shares: Map<String, AutoPrice>, onClick: () -> Unit) {
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    val kind = h.kindOrNull() ?: return
    val subtitle = holdingSubtitle(h, kind, locale, shares)
    SectionCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(h.name, style = MaterialTheme.typography.titleMedium)
                Muted(subtitle)
            }
            Column(horizontalAlignment = Alignment.End) {
                when {
                    h.closedAt != null -> Muted(stringResource(R.string.holding_closed_on, Fmt.date(h.closedAt, locale)))
                    value != null -> {
                        Text(money(value), fontWeight = FontWeight.SemiBold)
                        val gain = value - Money(h.costMinor)
                        if (kind != HoldingKind.CERTIFICATE && h.costMinor > 0 && gain.minor != 0L) {
                            Text(money(gain, signed = true), style = MaterialTheme.typography.bodySmall,
                                color = if (gain.isNegative) finance.expense else finance.income)
                        }
                    }
                    else -> Text(stringResource(R.string.holding_no_price), style = MaterialTheme.typography.bodySmall, color = finance.warning)
                }
            }
        }
    }
}

@Composable
private fun holdingSubtitle(h: HoldingEntity, kind: HoldingKind, locale: Locale, shares: Map<String, AutoPrice> = emptyMap()): String {
    return when (kind) {
        HoldingKind.CERTIFICATE -> {
            val t = h.terms()
            val next = t?.let { CertificateSchedule.nextPayout(it, today()) }
            listOfNotNull(
                h.bank?.takeIf { it.isNotBlank() },
                h.rateBps?.let { ratePercent(it, locale) },
                next?.let { stringResource(R.string.holding_next_payout, dateText(it)) },
            ).joinToString(" · ")
        }
        HoldingKind.GOLD, HoldingKind.FOREIGN_CURRENCY -> money(Money(h.amountMinor), currency = h.currency)
        HoldingKind.MONEY_MARKET, HoldingKind.FUND, HoldingKind.STOCK -> listOfNotNull(
            h.symbol,
            stringResource(R.string.holding_units, scaled(h.unitsMicro, locale)),
            h.price(shares).priceMicro?.let { stringResource(R.string.holding_price_each, scaled(it, locale, 4)) },
        ).joinToString(" · ")
    }
}

// ------------------------------------------------------------------ detail

@Composable
fun HoldingDetailScreen(vm: MainViewModel, state: AppState.Ready, holdingId: String, nav: NavController) {
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val h = holdings.firstOrNull { it.id == holdingId }
    val kind = h?.kindOrNull()
    var deleting by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var pricing by remember { mutableStateOf(false) }
    SubScreen(h?.name ?: stringResource(R.string.investments_title), nav, actions = {
        if (h != null && kind != null) {
            IconButton(onClick = { nav.navigate("holding/edit/${h.id}") }) { Icon(Icons.Filled.Edit, stringResource(R.string.edit_investment)) }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
        }
    }) {
        if (h == null || kind == null) {
            EmptyState(stringResource(R.string.holding_not_found))
            return@SubScreen
        }
        val locale = currentLocale()
        val accounts = state.snapshot.accounts.associateBy { it.id }
        val shares = stockPrices(state.snapshot.autoPriceRows)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (h.closedAt != null) item { SectionCard { Muted(stringResource(R.string.holding_closed_on, Fmt.date(h.closedAt, locale))) } }
            val terms = h.terms()
            if (terms != null) {
                item { CertificateCard(h, terms, accounts[h.payoutAccountId]?.name, accounts[h.accountId]?.name) }
                item { MaturityCard(terms) }
                item { PayoutsCard(terms) }
            } else {
                item {
                    val value = h.toInput(shares)?.let { Portfolio.value(it, state.snapshot.rates) }
                    SectionCard {
                        Muted(stringResource(kindLabel(kind)) + (accounts[h.accountId]?.name?.let { " · $it" } ?: ""))
                        HeroAmount(value?.let { money(it) } ?: stringResource(R.string.holding_no_price))
                        if (h.costMinor > 0) Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniFigure(Icons.Filled.ShoppingCart, stringResource(R.string.holding_cost), money(Money(h.costMinor)),
                                MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                            if (value != null) {
                                val gain = value - Money(h.costMinor)
                                MiniFigure(Icons.AutoMirrored.Filled.ShowChart, stringResource(R.string.holding_gain), money(gain, signed = true),
                                    netColor(gain), Modifier.weight(1f))
                            }
                        }
                        LabelValue(stringResource(R.string.holding_amount_held), holdingSubtitle(h, kind, locale, shares))
                        if (kind.isPriced) {
                            val p = h.price(shares)
                            when (p.source) {
                                HoldingPriceSource.AUTO -> p.at?.let { Muted(stringResource(R.string.holding_price_auto, priceAge(it, state.snapshot.readAt))) }
                                else -> h.priceUpdatedAt?.let { Muted(stringResource(R.string.holding_price_updated, Fmt.date(it, locale))) }
                            }
                            if (kind == HoldingKind.STOCK && h.symbol == null && h.closedAt == null) Muted(stringResource(R.string.holding_add_ticker_hint))
                            if (h.closedAt == null) Button(onClick = { pricing = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.holding_set_price))
                            }
                        }
                        if (kind.isForeignAmount && state.snapshot.rates.rate(h.currency) == null) {
                            Muted(stringResource(R.string.holding_needs_rate, currencyName(h.currency)))
                            TextButton(onClick = { nav.navigate("rates") }) { Text(stringResource(R.string.rates_title)) }
                        }
                    }
                }
            }
            if (h.note.isNotBlank()) item { SectionCard { Muted(h.note) } }
            if (h.closedAt == null) item {
                TextButton(onClick = { closing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (kind == HoldingKind.CERTIFICATE) R.string.holding_break_early else R.string.holding_cash_in))
                }
            }
        }
    }
    if (h != null) {
        if (deleting) ConfirmDelete(
            stringResource(R.string.delete_holding_q, h.name, moneyFor(h)),
            stringResource(R.string.delete_holding_body),
            onConfirm = { vm.launch(onSuccess = { nav.popBackStack() }) { vm.container.invest.delete(h.id, h.version) } },
            onDismiss = { deleting = false },
        )
        if (closing) AlertDialog(
            onDismissRequest = { closing = false },
            title = { Text(stringResource(if (kind == HoldingKind.CERTIFICATE) R.string.holding_break_q else R.string.holding_cash_in_q, h.name)) },
            text = { Text(stringResource(R.string.holding_close_body)) },
            confirmButton = {
                TextButton(onClick = { closing = false; vm.launch { vm.container.invest.close(h.id, h.version) } }) {
                    Text(stringResource(if (kind == HoldingKind.CERTIFICATE) R.string.holding_break_early else R.string.holding_cash_in))
                }
            },
            dismissButton = { TextButton(onClick = { closing = false }) { Text(stringResource(R.string.cancel)) } },
        )
        if (pricing) PriceDialog(vm, h) { pricing = false }
    }
}

@Composable
private fun moneyFor(h: HoldingEntity): String = when (h.kindOrNull()) {
    HoldingKind.CERTIFICATE -> money(Money(h.principalMinor))
    HoldingKind.GOLD, HoldingKind.FOREIGN_CURRENCY -> money(Money(h.amountMinor), currency = h.currency)
    else -> money(Money(h.costMinor))
}

@Composable
private fun LabelValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
}

@Composable
private fun CertificateCard(h: HoldingEntity, t: CertificateTerms, payoutAccount: String?, keptIn: String?) {
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    val variable = RateType.of(h.rateType) == RateType.VARIABLE
    SectionCard {
        Muted(stringResource(R.string.certificate_term_line, t.termMonths) + (h.bank?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""))
        HeroAmount(money(t.principal))
        StatusTag(stringResource(if (variable) R.string.rate_variable else R.string.rate_fixed), Tone.NEUTRAL,
            icon = if (variable) Icons.Filled.SwapVert else Icons.Filled.Lock)
        Spacer(Modifier.height(8.dp))
        LabelValue(stringResource(R.string.certificate_rate), stringResource(R.string.certificate_rate_value, ratePercent(t.rateBps, locale)))
        LabelValue(stringResource(payoutLabel(t.payout)), money(CertificateSchedule.payoutAmount(t)))
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.certificate_paid_so_far), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(money(CertificateSchedule.paidSoFar(t, today()), signed = true), color = finance.income, fontWeight = FontWeight.SemiBold)
        }
        payoutAccount?.let { LabelValue(stringResource(R.string.certificate_pays_into), it) }
        keptIn?.let { LabelValue(stringResource(R.string.holding_kept_in), it) }
        LabelValue(stringResource(R.string.certificate_total_interest), money(CertificateSchedule.totalInterest(t)))
    }
}

@Composable
private fun MaturityCard(t: CertificateTerms) {
    val today = today()
    val pct = CertificateSchedule.progressPercent(t, today)
    val maturity = CertificateSchedule.maturity(t)
    SectionCard(title = stringResource(R.string.certificate_time_to_maturity), icon = Icons.Filled.Schedule) {
        LinearProgressIndicator(
            progress = { pct / 100f },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                .semantics { contentDescription = "$pct%" },
        )
        Row(Modifier.fillMaxWidth()) {
            Muted(stringResource(R.string.certificate_started, dateText(t.start)))
            Spacer(Modifier.weight(1f))
            Text(
                if (maturity.isAfter(today)) stringResource(R.string.certificate_months_left, CertificateSchedule.monthsLeft(t, today).toInt())
                else stringResource(R.string.certificate_matured),
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            )
        }
        Muted(stringResource(R.string.certificate_matures, dateText(maturity)))
    }
}

@Composable
private fun PayoutsCard(t: CertificateTerms) {
    val today = today()
    val dates = CertificateSchedule.payoutDates(t)
    if (dates.isEmpty()) return
    val amount = CertificateSchedule.payoutAmount(t)
    val upcoming = dates.filter { it.isAfter(today) }.take(3)
    val past = dates.filter { !it.isAfter(today) }.takeLast(3).reversed()
    SectionCard(title = stringResource(R.string.certificate_payouts)) {
        upcoming.forEach { d -> LabelValue(dateText(d) + " · " + stringResource(R.string.payout_upcoming), money(amount)) }
        past.forEach { d -> LabelValue(dateText(d) + " · " + stringResource(R.string.payout_due_passed), money(amount, signed = true)) }
        Muted(stringResource(R.string.certificate_payouts_note))
    }
}

@Composable
private fun PriceDialog(vm: MainViewModel, h: HoldingEntity, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(h.priceMicro?.let { MoneyParser.toEditableScaled(it, 6) } ?: "") }
    val parsed = MoneyParser.parseScaled(text, 6)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.holding_set_price)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, isError = text.isNotBlank() && parsed == null,
                    label = { Text(stringResource(R.string.holding_price_per_unit)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = { Text(stringResource(R.string.currency_symbol)) }, modifier = Modifier.fillMaxWidth())
                Muted(stringResource(R.string.holding_price_hint))
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = {
                onDismiss()
                vm.launch { vm.container.invest.setPrice(h.id, parsed!!, h.version) }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------ add / edit

private val TERMS = listOf(12, 18, 24, 36, 60)

@Composable
fun HoldingEditScreen(vm: MainViewModel, state: AppState.Ready, holdingId: String?, nav: NavController) {
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val existing = holdingId?.let { id -> holdings.firstOrNull { it.id == id } }
    if (holdingId != null && existing == null) {
        SubScreen(stringResource(R.string.edit_investment), nav) { EmptyState(stringResource(R.string.holding_not_found)) }
        return
    }
    val savings = state.snapshot.accounts.filter { it.type == AccountType.SAVINGS && (it.isActive || it.id == existing?.accountId) }
    val payTargets = state.snapshot.accounts.filter { it.isActive || it.id == existing?.payoutAccountId }
    val t0 = existing?.terms()

    var kind by rememberSaveable { mutableStateOf(existing?.kindOrNull() ?: HoldingKind.CERTIFICATE) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var accountId by rememberSaveable { mutableStateOf(existing?.accountId ?: savings.firstOrNull()?.id) }
    var bank by rememberSaveable { mutableStateOf(existing?.bank ?: "") }
    var principal by rememberSaveable { mutableStateOf(t0?.let { MoneyParser.toEditable(it.principal) } ?: "") }
    var rate by rememberSaveable { mutableStateOf(t0?.let { MoneyParser.toEditableScaled(it.rateBps.toLong(), 2) } ?: "") }
    var rateType by rememberSaveable { mutableStateOf(RateType.of(existing?.rateType) ?: RateType.FIXED) }
    var termMonths by rememberSaveable { mutableStateOf(t0?.termMonths ?: 36) }
    var payout by rememberSaveable { mutableStateOf(t0?.payout ?: PayoutFrequency.MONTHLY) }
    var start by rememberSaveable { mutableStateOf(t0?.start ?: today()) }
    var payoutAccountId by rememberSaveable { mutableStateOf(existing?.payoutAccountId) }
    var currency by rememberSaveable {
        mutableStateOf(existing?.currency?.takeIf { existing.kindOrNull()?.isForeignAmount == true } ?: CurrencyCode.GOLD21.name)
    }
    var amount by rememberSaveable {
        mutableStateOf(existing?.takeIf { it.kindOrNull()?.isForeignAmount == true }?.let {
            MoneyParser.toEditable(Money(it.amountMinor), CurrencyCode.of(it.currency) ?: CurrencyCode.EGP)
        } ?: "")
    }
    var ticker by rememberSaveable { mutableStateOf(existing?.symbol ?: "") }
    var units by rememberSaveable { mutableStateOf(existing?.takeIf { it.unitsMicro > 0 }?.let { MoneyParser.toEditableScaled(it.unitsMicro, 6) } ?: "") }
    var price by rememberSaveable { mutableStateOf(existing?.priceMicro?.let { MoneyParser.toEditableScaled(it, 6) } ?: "") }
    var cost by rememberSaveable {
        mutableStateOf(existing?.takeIf { it.kindOrNull() != HoldingKind.CERTIFICATE && it.costMinor > 0 }?.let { MoneyParser.toEditable(Money(it.costMinor)) } ?: "")
    }
    var ownerId by rememberSaveable { mutableStateOf(existing?.ownerUserId) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var more by rememberSaveable { mutableStateOf(false) }

    // Gold karats and foreign currencies are both "currencies"; switching kind picks a sensible one.
    if (kind == HoldingKind.GOLD && CurrencyCode.of(currency)?.isGold != true) currency = CurrencyCode.GOLD21.name
    if (kind == HoldingKind.FOREIGN_CURRENCY && (CurrencyCode.of(currency)?.isGold != false || currency == CurrencyCode.EGP.name)) currency = CurrencyCode.USD.name

    val principalMoney = MoneyParser.parse(principal)?.takeIf { it.isPositive }
    val rateBps = MoneyParser.parseScaled(rate, 2)?.takeIf { it in 1..10_000 }?.toInt()
    val amountMinor = CurrencyCode.of(currency)?.let { MoneyParser.parse(amount, it) }?.minor?.takeIf { it > 0 }
    val unitsMicro = MoneyParser.parseScaled(units, 6)?.takeIf { it > 0 }
    val priceMicro = if (price.isBlank()) null else MoneyParser.parseScaled(price, 6)?.takeIf { it > 0 }
    val costMoney = if (cost.isBlank()) Money.ZERO else MoneyParser.parse(cost)
    val payTo = payoutAccountId ?: accountId
    val symbol = EgxSymbols.normalize(ticker)?.takeIf { it != EgxSymbols.EGX30 }
    val tickerOk = kind != HoldingKind.STOCK || ticker.isBlank() || symbol != null
    val valid = name.isNotBlank() && accountId != null && costMoney != null && tickerOk && when (kind) {
        HoldingKind.CERTIFICATE -> principalMoney != null && rateBps != null && payTo != null
        HoldingKind.GOLD, HoldingKind.FOREIGN_CURRENCY -> amountMinor != null
        else -> unitsMicro != null && (price.isBlank() || priceMicro != null)
    }

    SubScreen(stringResource(if (existing == null) R.string.add_investment else R.string.edit_investment), nav) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (savings.isEmpty()) {
                SectionCard {
                    Text(stringResource(R.string.invest_needs_savings))
                    Button(onClick = { nav.navigate("accounts") }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.invest_open_accounts)) }
                }
                return@Column
            }
            if (existing == null) {
                Text(stringResource(R.string.invest_what_kind), style = MaterialTheme.typography.titleSmall)
                FlowChips {
                    HoldingKind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text(stringResource(kindLabel(k))) }) }
                }
            }
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.holding_name)) },
                placeholder = { Text(stringResource(R.string.holding_name_hint)) }, modifier = Modifier.fillMaxWidth())
            when (kind) {
                HoldingKind.CERTIFICATE -> {
                    OutlinedTextField(bank, { bank = it }, singleLine = true, label = { Text(stringResource(R.string.certificate_bank)) },
                        modifier = Modifier.fillMaxWidth())
                    AmountField(principal, { principal = it }, stringResource(R.string.certificate_amount))
                    OutlinedTextField(rate, { rate = it }, singleLine = true, isError = rate.isNotBlank() && rateBps == null,
                        label = { Text(stringResource(R.string.certificate_rate)) }, suffix = { Text("%") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.certificate_term), style = MaterialTheme.typography.labelLarge)
                    FlowChips {
                        TERMS.forEach { m -> FilterChip(termMonths == m, { termMonths = m }, label = { Text(stringResource(R.string.months_n, m)) }) }
                    }
                    Text(stringResource(R.string.certificate_payout), style = MaterialTheme.typography.labelLarge)
                    FlowChips {
                        PayoutFrequency.entries.forEach { p -> FilterChip(payout == p, { payout = p }, label = { Text(stringResource(payoutLabel(p))) }) }
                    }
                    DateField(stringResource(R.string.certificate_start), start, { start = it })
                }
                HoldingKind.GOLD -> {
                    FlowChips {
                        listOf(CurrencyCode.GOLD24, CurrencyCode.GOLD21, CurrencyCode.GOLD18).forEach { c ->
                            FilterChip(currency == c.name, { currency = c.name }, label = { Text(currencyName(c.name)) })
                        }
                    }
                    ForeignAmountField(amount, { amount = it }, currency)
                }
                HoldingKind.FOREIGN_CURRENCY -> {
                    FlowChips {
                        listOf(CurrencyCode.USD, CurrencyCode.EUR, CurrencyCode.SAR).forEach { c ->
                            FilterChip(currency == c.name, { currency = c.name }, label = { Text(currencyName(c.name)) })
                        }
                    }
                    ForeignAmountField(amount, { amount = it }, currency)
                }
                else -> {
                    if (kind == HoldingKind.STOCK) {
                        OutlinedTextField(ticker, { ticker = it.take(12) }, singleLine = true, isError = !tickerOk,
                            label = { Text(stringResource(R.string.holding_ticker)) },
                            supportingText = { Text(stringResource(if (tickerOk) R.string.holding_ticker_hint else R.string.holding_ticker_invalid)) },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters), modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(units, { units = it }, singleLine = true, isError = units.isNotBlank() && unitsMicro == null,
                        label = { Text(stringResource(R.string.holding_units_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(price, { price = it }, singleLine = true, isError = price.isNotBlank() && priceMicro == null,
                        label = { Text(stringResource(R.string.holding_price_per_unit)) }, suffix = { Text(stringResource(R.string.currency_symbol)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
            }
            if (kind != HoldingKind.CERTIFICATE) {
                AmountField(cost, { cost = it }, stringResource(R.string.holding_cost_label))
                Muted(stringResource(R.string.holding_cost_hint))
            }
            Text(stringResource(R.string.holding_kept_in), style = MaterialTheme.typography.labelLarge)
            FlowChips {
                savings.forEach { a -> FilterChip(accountId == a.id, { accountId = a.id }, label = { Text(a.name) }) }
            }
            if (kind == HoldingKind.CERTIFICATE && principalMoney != null && rateBps != null) {
                val terms = CertificateTerms(principalMoney, rateBps, start, termMonths, payout)
                val count = CertificateSchedule.payoutCount(terms)
                SectionCard(container = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(stringResource(R.string.certificate_preview_title), fontWeight = FontWeight.SemiBold)
                    Text(
                        if (payout == PayoutFrequency.AT_MATURITY) stringResource(R.string.certificate_preview_maturity,
                            money(CertificateSchedule.payoutAmount(terms)), dateText(CertificateSchedule.maturity(terms)))
                        else stringResource(R.string.certificate_preview, money(CertificateSchedule.payoutAmount(terms)),
                            stringResource(payoutLabel(payout)).lowercase(currentLocale()), count,
                            dateText(CertificateSchedule.maturity(terms)), money(CertificateSchedule.totalInterest(terms))),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            TextButton(onClick = { more = !more }) {
                Text(stringResource(if (more) R.string.fewer_options else R.string.more_options))
            }
            if (more) {
                if (kind == HoldingKind.CERTIFICATE) {
                    Text(stringResource(R.string.certificate_pays_into), style = MaterialTheme.typography.labelLarge)
                    FlowChips {
                        payTargets.forEach { a -> FilterChip(payTo == a.id, { payoutAccountId = a.id }, label = { Text(a.name) }) }
                    }
                    Text(stringResource(R.string.certificate_rate_type), style = MaterialTheme.typography.labelLarge)
                    FlowChips {
                        FilterChip(rateType == RateType.FIXED, { rateType = RateType.FIXED }, label = { Text(stringResource(R.string.rate_fixed)) })
                        FilterChip(rateType == RateType.VARIABLE, { rateType = RateType.VARIABLE }, label = { Text(stringResource(R.string.rate_variable)) })
                    }
                    if (rateType == RateType.VARIABLE) Muted(stringResource(R.string.rate_variable_hint))
                }
                Text(stringResource(R.string.holding_owner), style = MaterialTheme.typography.labelLarge)
                FlowChips {
                    FilterChip(ownerId == null, { ownerId = null }, label = { Text(stringResource(R.string.shared)) })
                    state.snapshot.members.forEach { m -> FilterChip(ownerId == m.id, { ownerId = m.id }, label = { Text(m.displayName) }) }
                }
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.fillMaxWidth())
            }
            Button(enabled = valid, onClick = {
                val draft = HoldingDraft(
                    id = existing?.id, expectedVersion = existing?.version, kind = kind, name = name, accountId = accountId!!,
                    currency = currency, cost = costMoney ?: Money.ZERO, principal = principalMoney ?: Money.ZERO,
                    amountMinor = amountMinor ?: 0, unitsMicro = unitsMicro ?: 0, priceMicro = priceMicro,
                    ownerUserId = ownerId, note = note,
                    certificate = if (kind == HoldingKind.CERTIFICATE) CertificateDraft(bank, rateBps ?: 0, rateType, start, termMonths, payout, payTo!!) else null,
                    symbol = symbol,
                )
                vm.launch(onSuccess = {
                    if (symbol != null && symbol != existing?.symbol) vm.fetchStockPricesSoon()
                    nav.popBackStack()
                }) { vm.container.invest.save(state.snapshot.household.id, draft) }
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(if (kind == HoldingKind.CERTIFICATE) R.string.save_certificate else R.string.save_investment))
            }
        }
    }
}

@Composable
private fun ForeignAmountField(value: String, onChange: (String) -> Unit, currency: String) {
    val code = CurrencyCode.of(currency) ?: CurrencyCode.USD
    OutlinedTextField(
        value, onChange, singleLine = true, isError = value.isNotBlank() && MoneyParser.parse(value, code) == null,
        label = { Text(stringResource(if (code.isGold) R.string.holding_grams else R.string.amount)) },
        suffix = { Text(com.baytna.app.ui.currencySymbol(currency)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
    )
}
