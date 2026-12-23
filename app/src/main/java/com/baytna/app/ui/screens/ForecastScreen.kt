package com.baytna.app.ui.screens

import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.CalendarMonth
import com.baytna.app.ui.InfoButton
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.baytna.app.R
import com.baytna.app.data.repo.HouseholdForecast
import com.baytna.app.ui.AppState
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.money
import com.baytna.app.ui.netColor
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.planning.BalanceForecast
import com.baytna.domain.planning.ForecastItem
import com.baytna.domain.planning.ForecastKind

@Composable
private fun rememberForecast(vm: MainViewModel, state: AppState.Ready): HouseholdForecast {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val today = today()
    return remember(state.snapshot, planning, extras, today, state.settings.forecastAccountId) {
        HouseholdForecast(state.snapshot, planning, extras, today, state.settings.forecastAccountId)
    }
}

/** More > Balance until salary: one account's expected balance each day until the next salary. */
@Composable
fun ForecastScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val household = rememberForecast(vm, state)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val accountId = picked?.takeIf { id -> household.accounts.any { it.id == id } } ?: household.mainAccountId
    val forecast = remember(household, accountId) { accountId?.let(household::of) }

    SubScreen(stringResource(R.string.forecast_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (accountId == null || forecast == null) {
                item { EmptyState(stringResource(R.string.forecast_no_account)) }
                return@LazyColumn
            }
            if (household.accounts.size > 1) {
                item {
                    FlowChips {
                        household.accounts.forEach { a -> FilterChip(a.id == accountId, { picked = a.id }, label = { Text(a.name) }) }
                    }
                }
            }
            item {
                val short = forecast.firstBelowZero != null
                SectionCard(title = stringResource(R.string.forecast_until, dateText(household.nextSalary)), icon = Icons.Filled.Timeline, info = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.forecast_note))
                        Text(stringResource(R.string.forecast_room) + ": " + stringResource(R.string.forecast_room_hint))
                    }
                }) {
                    HeroFigure(stringResource(R.string.forecast_before_salary), money(forecast.end), netColor(forecast.end)) {
                        if (short) StatusTag(stringResource(R.string.forecast_tag_short), Tone.BAD)
                        else StatusTag(stringResource(R.string.forecast_tag_ok), Tone.GOOD)
                    }
                    Spacer(Modifier.height(8.dp))
                    ForecastChart(forecast)
                    Spacer(Modifier.height(8.dp))
                    RoomLine(forecast)
                    StatLine(stringResource(R.string.forecast_now), money(forecast.opening), netColor(forecast.opening))
                    StatLine(stringResource(R.string.forecast_lowest, dateText(forecast.lowest.date)), money(forecast.lowest.balance),
                        netColor(forecast.lowest.balance))
                }
            }
            item { MovementsCard(forecast) }
            if (forecast.unconfirmedIncome.isNotEmpty()) {
                item {
                    SectionCard(title = stringResource(R.string.forecast_unconfirmed), icon = Icons.Filled.HourglassEmpty) {
                        forecast.unconfirmedIncome.forEach { StatLine(itemLabel(it), money(it.amount, signed = true), MaterialTheme.colorScheme.onSurface) }
                        Muted(stringResource(R.string.forecast_unconfirmed_hint))
                    }
                }
            }
            if (household.accounts.size > 1) {
                item {
                    val main = household.accounts.first { it.id == household.mainAccountId }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.forecast_taken_from, main.name), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            InfoButton(main.name) { Text(stringResource(R.string.forecast_main_note, main.name)) }
                        }
                        if (accountId != main.id) {
                            TextButton(onClick = { vm.setForecastAccount(accountId) }) { Text(stringResource(R.string.forecast_use_account)) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Home's short version, for the account that pays the household's plans. Nothing without an everyday account.
 * [showRoom] is off when Home already shows the budget's "Safe to spend", so there is one amount per day on the page.
 */
@Composable
fun ForecastHomeCard(vm: MainViewModel, state: AppState.Ready, showRoom: Boolean, onOpen: () -> Unit) {
    val household = rememberForecast(vm, state)
    val account = household.accounts.firstOrNull { it.id == household.mainAccountId } ?: return
    val forecast = remember(household) { household.of(account.id) } ?: return
    val short = forecast.firstBelowZero
    SectionCard(Modifier.clickable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Timeline, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.forecast_before_salary), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Muted(if (showRoom && short == null) stringResource(R.string.forecast_account_room, account.name,
                    stringResource(R.string.safe_to_spend_value, money(forecast.roomPerDay, whole = true))) else account.name)
            }
            Spacer(Modifier.width(8.dp))
            Text(money(forecast.end, whole = true), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = if (forecast.end.isNegative) LocalFinanceColors.current.expense else MaterialTheme.colorScheme.onSurface)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (short != null) {
            Spacer(Modifier.height(8.dp))
            RoomLine(forecast)
        }
    }
}

/** What fits each day, or the day the account runs short. */
@Composable
private fun RoomLine(forecast: BalanceForecast) {
    val short = forecast.firstBelowZero
    if (short == null) {
        StatLine(stringResource(R.string.forecast_room), stringResource(R.string.safe_to_spend_value, money(forecast.roomPerDay)),
            MaterialTheme.colorScheme.primary, bold = true)
    } else {
        Text(stringResource(R.string.forecast_short, dateText(short.date), money(-forecast.lowest.balance)),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = LocalFinanceColors.current.expense)
    }
}

/** One bar a day on a shared zero line, so a day below zero hangs under it. A Row, so days run right to left in Arabic. */
@Composable
private fun ForecastChart(forecast: BalanceForecast) {
    val finance = LocalFinanceColors.current
    val primary = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outline
    val low = minOf(0L, forecast.lowest.balance.minor)
    val high = maxOf(1L, forecast.days.maxOf { it.balance.minor })
    val span = (high - low).toFloat()
    val spoken = stringResource(R.string.forecast_chart_description, money(forecast.days.first().balance), money(forecast.end),
        money(forecast.lowest.balance), dateText(forecast.lowest.date))
    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Row(Modifier.fillMaxWidth().height(120.dp)) {
            forecast.days.forEach { day ->
                val value = day.balance.minor
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    val zero = size.height * (high / span)
                    val y = size.height * ((high - value) / span)
                    val gap = minOf(1.dp.toPx(), size.width / 4)
                    drawRect(if (value < 0) finance.expense else primary, Offset(gap, minOf(y, zero)),
                        Size(size.width - gap * 2, kotlin.math.abs(zero - y)))
                    drawLine(axis, Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(stringResource(R.string.today), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (forecast.days.size > 1) {
                Text(dateText(forecast.days.last().date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Every planned movement by day, with the balance the day ends on. */
@Composable
private fun MovementsCard(forecast: BalanceForecast) {
    SectionCard(title = stringResource(R.string.forecast_movements), icon = Icons.Filled.CalendarMonth,
        info = { Text(stringResource(R.string.forecast_estimate) + ": " + stringResource(R.string.forecast_estimated)) }) {
        val days = forecast.days.filter { it.items.isNotEmpty() }
        if (days.isEmpty()) Muted(stringResource(R.string.forecast_nothing_planned))
        days.forEachIndexed { i, day ->
            if (i > 0) Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(if (day.date == today()) stringResource(R.string.today) else dateText(day.date), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.forecast_balance_after, money(day.balance)), style = MaterialTheme.typography.labelLarge,
                    color = netColor(day.balance))
            }
            day.items.forEach { item ->
                StatLine(itemLabel(item), money(item.amount, signed = true), netColor(item.amount))
                if (item.late) StatusTag(stringResource(R.string.overdue_since, dateText(item.date)), Tone.BAD)
                if (item.estimated) StatusTag(stringResource(R.string.forecast_estimate), Tone.NEUTRAL)
            }
        }
    }
}

@Composable
private fun itemLabel(item: ForecastItem): String = when (item.kind) {
    ForecastKind.BILL, ForecastKind.INCOME, ForecastKind.TRANSFER_IN, ForecastKind.TRANSFER_OUT -> item.name
    ForecastKind.CARD_PAYMENT -> stringResource(R.string.forecast_card, item.name)
    ForecastKind.GAMEYA -> stringResource(R.string.forecast_gameya, item.name)
    ForecastKind.GAMEYA_PAYOUT -> stringResource(R.string.forecast_payout, item.name)
    ForecastKind.SAVINGS -> stringResource(R.string.forecast_savings)
    ForecastKind.YEARLY_COSTS -> stringResource(R.string.forecast_yearly)
    ForecastKind.DEBT -> stringResource(R.string.forecast_debt, item.name)
}
