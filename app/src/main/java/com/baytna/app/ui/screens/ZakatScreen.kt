package com.baytna.app.ui.screens

import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.foundation.layout.Box
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.InfoButton
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.ui.Fmt
import com.baytna.app.data.db.MemberStatus
import com.baytna.app.data.repo.zakatAssets
import com.baytna.app.data.repo.zakatDebts
import com.baytna.app.ui.AppState
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.RollingText
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.zakat.CertificateRule
import com.baytna.domain.zakat.ZakatCalculator
import com.baytna.domain.zakat.ZakatDay
import com.baytna.domain.zakat.ZakatEstimate
import com.baytna.domain.zakat.ZakatKind
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.FormatStyle

private val NISAB_RULING = R.string.zakat_src_nisab to "https://www.dar-alifta.org/ar/fatwa/details/17117"
private val CERTIFICATE_RULING = R.string.zakat_src_certificates to "https://www.dar-alifta.org/ar/fatwa/details/17026"
private val STOCK_RULING = R.string.zakat_src_stocks to "https://www.dar-alifta.org/ar/fatwa/details/22181"
private val GOLD_RULING = R.string.zakat_src_gold to "https://www.dar-alifta.org/ar/fatwa/details/22484"

/** The Dar al-Ifta rulings the calculator follows. Each opens beside the figure it explains, and all of them at the bottom. */
private val RULINGS = listOf(NISAB_RULING, CERTIFICATE_RULING, STOCK_RULING, GOLD_RULING)

/** More > Zakat calculator: the estimate, the yearly date, and a switch for every account, holding and debt behind it. */
@Composable
fun ZakatScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val excluded = state.settings.zakatExcluded
    val rule = if (state.settings.zakatCertificateInterest) CertificateRule.INTEREST else CertificateRule.VALUE
    val context = LocalContext.current
    val members = remember(snapshot) { snapshot.members.filter { it.status != MemberStatus.REMOVED } }
    var pickedId by rememberSaveable { mutableStateOf<String?>(null) }
    val person = members.firstOrNull { it.id == pickedId }

    val assets = remember(snapshot, holdings) { snapshot.zakatAssets(holdings) }
    val debts = remember(snapshot, extras, context) {
        snapshot.zakatDebts(extras.debts, extras.payments, extras.gameyas) { context.getString(R.string.zakat_debt_gameya, it) }
    }
    val nisab = remember(snapshot) { ZakatCalculator.nisab(snapshot.rates) }
    val estimate = remember(assets, debts, nisab, excluded, rule, person, members) {
        ZakatCalculator.estimate(assets, debts, nisab, excluded, rule, person?.id, members.size)
    }
    fun share(amount: Money, ownerId: String?) = ZakatCalculator.shareOf(amount, ownerId, person?.id, members.size)
    val shownAssets = assets.filter { ZakatCalculator.belongsTo(it.ownerId, person?.id) }
    val shownDebts = debts.filter { ZakatCalculator.belongsTo(it.ownerId, person?.id) }

    SubScreen(stringResource(R.string.zakat_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (members.size > 1) {
                item {
                    ChipRow {
                        FilterChip(person == null, { pickedId = null }, label = { Text(stringResource(R.string.zakat_together)) })
                        members.forEach { m -> FilterChip(person?.id == m.id, { pickedId = m.id }, label = { Text(m.displayName) }) }
                    }
                    if (person != null) Muted(stringResource(R.string.zakat_person_note, person.displayName))
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Muted(stringResource(R.string.zakat_together_short)) }
                        InfoButton(stringResource(R.string.zakat_together)) { Text(stringResource(R.string.zakat_together_note)) }
                    }
                }
            }
            item { EstimateCard(estimate) { nav.navigate("rates") } }
            item { ZakatDayCard(state.settings.zakatDay, vm::setZakatDay) }
            item {
                SectionCard(title = stringResource(R.string.zakat_items_title), icon = Icons.Filled.Checklist) {
                    if (shownAssets.isEmpty()) {
                        EmptyState(stringResource(R.string.zakat_items_empty))
                    } else {
                        Muted(stringResource(R.string.zakat_items_hint))
                        ZakatKind.entries.forEach { kind ->
                            val list = shownAssets.filter { it.kind == kind }
                            if (list.isNotEmpty()) {
                                KindHeader(kind)
                                list.forEach { a ->
                                    ItemRow(a.name, a.value?.let { share(it, a.ownerId) }, a.id !in excluded) { vm.setZakatCounted(a.id, it) }
                                }
                                if (kind == ZakatKind.CERTIFICATE) CertificateRuleChips(rule, vm::setZakatCertificateInterest)
                            }
                        }
                    }
                }
            }
            if (shownDebts.isNotEmpty()) {
                item {
                    SectionCard(title = stringResource(R.string.zakat_debts_title), icon = Icons.Filled.RemoveCircleOutline,
                        info = { Text(stringResource(R.string.zakat_debts_hint)) }) {
                        shownDebts.forEach { d ->
                            ItemRow(d.name, d.amount?.let { share(it, d.ownerId) }, d.id !in excluded) { vm.setZakatCounted(d.id, it) }
                        }
                    }
                }
            }
            item { AboutCard() }
        }
    }
}

@Composable
private fun EstimateCard(e: ZakatEstimate, onPrices: () -> Unit) {
    val zakat = e.zakat
    SectionCard(title = stringResource(R.string.zakat_estimate), icon = Icons.Filled.VolunteerActivism, info = {
        Text(stringResource(R.string.zakat_nisab) + (e.nisab?.let { ": " + money(it) } ?: ""))
        RulingLink(NISAB_RULING)
    }) {
        if (zakat == null) {
            Text(stringResource(R.string.zakat_no_price), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onPrices) { Text(stringResource(R.string.see_prices)) }
        } else {
            RollingText(zakat.minor, money(zakat)) { HeroAmount(it) }
            Spacer(Modifier.height(4.dp))
            StatusTag(stringResource(if (e.reachesNisab) R.string.zakat_tag_above else R.string.zakat_tag_below), Tone.NEUTRAL,
                icon = if (e.reachesNisab) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward)
            if (e.reachesNisab) {
                if (e.wealthCounted.isPositive) Muted(stringResource(R.string.zakat_rate, money(e.wealthCounted)))
                if (e.interestCounted.isPositive) Muted(stringResource(R.string.zakat_rate_interest, money(e.interestCounted)))
            } else {
                Muted(stringResource(R.string.zakat_below))
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        FigureRow(stringResource(R.string.zakat_counted), money(e.counted))
        if (e.debts.isPositive) {
            FigureRow(stringResource(R.string.zakat_debts), money(-e.debts))
            FigureRow(stringResource(R.string.zakat_net), money(e.net))
        }
        e.nisab?.let { FigureRow(stringResource(R.string.zakat_nisab), money(it)) }
        if (e.unpriced > 0) Muted(stringResource(R.string.zakat_unpriced, e.unpriced))
    }
}

@Composable
private fun FigureRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun KindHeader(kind: ZakatKind) {
    val (label, hint) = when (kind) {
        ZakatKind.EVERYDAY -> R.string.zakat_kind_everyday to R.string.zakat_kind_everyday_hint
        ZakatKind.SAVINGS -> R.string.zakat_kind_savings to R.string.zakat_kind_savings_hint
        ZakatKind.CERTIFICATE -> R.string.zakat_kind_certificate to null
        ZakatKind.CASH_FUND -> R.string.zakat_kind_cash_fund to null
        ZakatKind.FUND -> R.string.zakat_kind_fund to null
        ZakatKind.STOCK -> R.string.zakat_kind_stock to R.string.zakat_kind_stock_short
        ZakatKind.GOLD -> R.string.zakat_kind_gold to R.string.zakat_kind_gold_hint
        ZakatKind.FOREIGN_CURRENCY -> R.string.zakat_kind_foreign_currency to null
    }
    Column(Modifier.padding(top = 12.dp)) {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            val title = stringResource(label)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            when (kind) {
                ZakatKind.CERTIFICATE -> InfoButton(title) { Text(stringResource(R.string.zakat_cert_hint)); RulingLink(CERTIFICATE_RULING) }
                ZakatKind.STOCK -> InfoButton(title) { Text(stringResource(R.string.zakat_kind_stock_hint)); RulingLink(STOCK_RULING) }
                ZakatKind.GOLD -> InfoButton(title) { Text(stringResource(R.string.zakat_kind_gold_hint)); RulingLink(GOLD_RULING) }
                else -> Unit
            }
        }
        hint?.let { Muted(stringResource(it)) }
    }
}

/** One account, holding or debt with its EGP value; the whole row is the switch. */
@Composable
private fun ItemRow(name: String, value: Money?, counted: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = counted, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Muted(value?.let { money(it) } ?: stringResource(R.string.zakat_item_no_price))
        }
        Switch(counted, onCheckedChange = null)
    }
}

@Composable
private fun CertificateRuleChips(rule: CertificateRule, onInterest: (Boolean) -> Unit) {
    Text(stringResource(R.string.zakat_cert_rule), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
    FlowChips {
        FilterChip(rule == CertificateRule.VALUE, { onInterest(false) }, label = { Text(stringResource(R.string.zakat_cert_value)) })
        FilterChip(rule == CertificateRule.INTEREST, { onInterest(true) }, label = { Text(stringResource(R.string.zakat_cert_interest)) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZakatDayCard(day: ZakatDay?, onSet: (ZakatDay) -> Unit) {
    val locale = currentLocale()
    val today = LocalDate.now(CAIRO)
    val next = day?.next(today)
    var picking by rememberSaveable { mutableStateOf(false) }
    SectionCard(title = stringResource(R.string.zakat_day_title), icon = Icons.Filled.CalendarMonth, info = {
        Text(stringResource(R.string.zakat_day_none))
        Muted(stringResource(R.string.zakat_day_note))
    }) {
        if (day == null || next == null) {
            Muted(stringResource(R.string.zakat_day_short))
        } else {
            val hijri = ZakatDay.of(next)
            val hijriText = NumberFormat.getIntegerInstance(locale).format(hijri.day) + " " + stringArrayResource(R.array.hijri_months)[hijri.month - 1]
            val gregorian = next.format(Fmt.dateFormat(FormatStyle.LONG, locale))
            val left = day.daysLeft(today)
            Text(
                if (left == 0L) stringResource(R.string.zakat_day_today) else stringResource(R.string.zakat_day_next, hijriText, gregorian),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(4.dp))
            if (left > 0) StatusTag(stringResource(R.string.zakat_day_left, left), Tone.NEUTRAL, icon = Icons.Filled.Schedule)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_date)) }
    }
    if (picking) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = (next ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { onSet(ZakatDay.of(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())) }
                    picking = false
                }) { Text(stringResource(R.string.set_date)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(picker) }
    }
}

@Composable
private fun RulingLink(ruling: Pair<Int, String>) {
    val uri = LocalUriHandler.current
    TextButton(onClick = { uri.openUri(ruling.second) }) { Text(stringResource(ruling.first)) }
}

@Composable
private fun AboutCard() {
    SectionCard(title = stringResource(R.string.zakat_rules_title), icon = Icons.AutoMirrored.Filled.MenuBook, info = {
        Text(stringResource(R.string.zakat_rules))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.zakat_not_counted))
        RULINGS.forEach { RulingLink(it) }
    }) {
        Text(stringResource(R.string.zakat_rules_short), style = MaterialTheme.typography.bodyMedium)
    }
}
