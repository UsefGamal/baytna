package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baytna.app.R
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.netColor
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.finance.TrendMonth
import com.baytna.domain.finance.netCashFlowRateTenths
import com.baytna.domain.money.Money
import com.baytna.domain.time.Period
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every number here comes from the domain layer, so Home and Insights never disagree on the same metric. */
@Composable
fun InsightsScreen(vm: MainViewModel, state: AppState.Ready) {
    val month by vm.month.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val startDay = state.settings.monthStartDay
    val memberIds = remember(snapshot) { snapshot.members.map { it.id } }
    val monthLedger = remember(snapshot, month, startDay) { snapshot.spendableLedgerIn(Period.month(month, startDay)) }
    val insights = remember(monthLedger, memberIds) { InsightsCalculator.forPeriod(monthLedger, memberIds) }
    val flow = insights.flow
    val trend = remember(snapshot, month, startDay) {
        InsightsCalculator.trend(snapshot.spendableLedger, month, startDay, System.currentTimeMillis())
    }
    // The previous budget month is the one before last in the trend; compare only when it has data.
    val comparison = remember(trend, flow) {
        trend.months.getOrNull(trend.months.size - 2)?.takeIf { it.hasData }?.let { InsightsCalculator.compare(flow, it.flow) }
    }
    val name: (String) -> String = { id -> snapshot.membersById[id]?.displayName ?: "?" }
    val palette = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, finance.transfer, MaterialTheme.colorScheme.secondary)

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MonthSelector(month, vm::setMonth, startDay = startDay) }
        item {
            SectionCard(title = stringResource(R.string.income_vs_expenses)) {
                // Net cash flow leads; the rate is a secondary line, never labelled as savings.
                Text(stringResource(R.string.net_cash_flow), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(money(flow.net, signed = true), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    color = netColor(flow.net))
                val rate = flow.netCashFlowRateTenths
                Text(
                    if (rate != null) stringResource(R.string.net_rate_retained, tenthsPercent(rate, locale))
                    else stringResource(R.string.net_rate_undefined),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                StatLine(stringResource(R.string.income), money(flow.income), finance.income)
                StatLine(stringResource(R.string.expenses), money(flow.expenses), finance.expense)
                if (comparison != null && !comparison.isEmpty) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    comparison.incomeChangePercent?.let {
                        CompareLine(stringResource(R.string.vs_previous_income), it, locale)
                    }
                    comparison.expensesChangePercent?.let {
                        CompareLine(stringResource(R.string.vs_previous_expenses), it, locale)
                    }
                }
            }
        }
        item { TrendCard(trend.months, trend.hasHistory, trend.monthsWithData, trend.averageIncome, trend.averageExpenses) }
        item {
            SectionCard(title = stringResource(R.string.spending_by_category)) {
                var showAll by rememberSaveable { mutableStateOf(false) }
                val rows = insights.categories
                if (rows.isEmpty()) Text(stringResource(R.string.no_spending_yet))
                (if (showAll) rows else rows.take(CATEGORY_PREVIEW)).forEach { row ->
                    val cat = row.categoryId?.let { snapshot.categoriesById[it] }
                    Column(Modifier.padding(vertical = 4.dp)) {
                        AmountShareRow(cat?.displayName() ?: stringResource(R.string.uncategorized), money(row.amount), row.percent, locale)
                        Bar(row.percent / 100f, cat?.colorValue() ?: MaterialTheme.colorScheme.primary)
                    }
                }
                if (rows.size > CATEGORY_PREVIEW) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(if (showAll) stringResource(R.string.show_fewer) else stringResource(R.string.show_all_count, rows.size))
                    }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.by_payer)) {
                // Who paid, not who the expense belongs to: that split is the next card.
                if (insights.payers.isEmpty()) {
                    Text(stringResource(R.string.no_spending_yet))
                } else {
                    SegmentedBar(insights.payers.mapIndexed { i, p -> p.amount.minor to palette[i % palette.size] })
                    Spacer(Modifier.height(8.dp))
                    insights.payers.forEachIndexed { i, p ->
                        AmountShareRow(name(p.userId), money(p.amount), p.percent, locale, dot = palette[i % palette.size])
                    }
                    Caption(stringResource(R.string.payer_caption, money(insights.payerTotal)))
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.shared_vs_personal)) {
                val o = insights.ownership
                val segments = listOf(o.shared.minor to palette[0]) +
                    o.personal.mapIndexed { i, p -> p.amount.minor to palette[(i + 1) % palette.size] }
                if (o.total.isPositive) {
                    SegmentedBar(segments)
                    Spacer(Modifier.height(8.dp))
                }
                AmountShareRow(stringResource(R.string.shared), money(o.shared), o.sharedPercent, locale, dot = palette[0])
                o.personal.forEachIndexed { i, p ->
                    AmountShareRow(stringResource(R.string.personal_of_member, name(p.userId)), money(p.amount), p.percent, locale,
                        dot = palette[(i + 1) % palette.size])
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.ownership_total, money(o.total)), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold)
                Caption(stringResource(R.string.personal_visible_note))
            }
        }
    }
}

private const val CATEGORY_PREVIEW = 6

@Composable
private fun TrendCard(
    months: List<TrendMonth>,
    hasHistory: Boolean,
    monthsWithData: Int,
    avgIncome: Money?,
    avgExpenses: Money?,
) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val fmt = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
    SectionCard(title = stringResource(R.string.six_month_trend)) {
        if (!hasHistory) {
            Caption(stringResource(R.string.trend_empty))
            return@SectionCard
        }
        Caption(stringResource(R.string.trend_subtitle))
        Spacer(Modifier.height(8.dp))
        // Selection is by position so it follows the month selector; the newest month is selected by default.
        var selected by rememberSaveable(months.lastOrNull()?.month?.toString()) { mutableStateOf(months.lastIndex) }
        val max = months.maxOf { maxOf(it.flow.income.minor, it.flow.expenses.minor) }.coerceAtLeast(1)
        val grid = MaterialTheme.colorScheme.outlineVariant
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            // Three faint gridlines (top, middle, base) with the scale written on the top one.
            Column(Modifier.fillMaxSize().padding(top = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(3) { Box(Modifier.fillMaxWidth().height(1.dp).background(grid.copy(alpha = if (it == 2) 1f else 0.5f))) }
            }
            Text(money(Money(max)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp))
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                months.forEachIndexed { i, m ->
                    val isSel = i == selected
                    val spoken = if (m.hasData) {
                        stringResource(R.string.chart_month_desc, m.month.format(fmt), money(m.flow.income), money(m.flow.expenses))
                    } else m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable { selected = i }
                            .clearAndSetSemantics { contentDescription = spoken; role = Role.Tab; this.selected = isSel },
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Row(Modifier.weight(1f).padding(top = 18.dp), verticalAlignment = Alignment.Bottom) {
                            when {
                                !m.hasData -> Unit
                                m.isZeroActivity -> Box(Modifier.width(23.dp).height(2.dp).background(grid))
                                else -> {
                                    VBar(m.flow.income.minor, max, finance.income)
                                    Spacer(Modifier.width(3.dp))
                                    VBar(m.flow.expenses.minor, max, finance.expense)
                                }
                            }
                        }
                        Text(
                            m.month.format(fmt), style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (m.hasData) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.height(20.dp).padding(top = 4.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(stringResource(R.string.income), finance.income)
            Legend(stringResource(R.string.expenses), finance.expense)
        }
        months.getOrNull(selected)?.let { m ->
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    !m.hasData -> m.month.format(fmt) + ": " + stringResource(R.string.trend_no_data)
                    m.isZeroActivity -> m.month.format(fmt) + ": " + stringResource(R.string.trend_zero)
                    else -> stringResource(R.string.trend_selected, m.month.format(fmt), money(m.flow.income), money(m.flow.expenses))
                },
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            )
        }
        if (avgIncome != null && avgExpenses != null && monthsWithData > 1) {
            Caption(stringResource(R.string.trend_average, monthsWithData, money(avgIncome), money(avgExpenses)))
        }
    }
}

/** A bar that is never drawn for zero and never thinner than 3dp for a small but real amount. */
@Composable
private fun VBar(value: Long, max: Long, color: Color) {
    if (value <= 0) {
        Spacer(Modifier.width(10.dp))
        return
    }
    Box(
        Modifier.width(10.dp).heightIn(min = 3.dp).fillMaxHeight((value.toFloat() / max).coerceIn(0f, 1f))
            .background(color, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
    )
}

/** One horizontal bar split into proportional segments; zero segments take no space. */
@Composable
private fun SegmentedBar(segments: List<Pair<Long, Color>>) {
    val parts = segments.filter { it.first > 0 }
    if (parts.isEmpty()) return
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).clearAndSetSemantics { }) {
        parts.forEachIndexed { i, (v, c) ->
            Box(Modifier.weight(v.toFloat()).fillMaxHeight().background(c))
            if (i < parts.lastIndex) Spacer(Modifier.width(2.dp))
        }
    }
}

/** Name on the start side; amount and share in fixed columns so they line up row to row. */
@Composable
private fun AmountShareRow(label: String, amount: String, percent: Int?, locale: Locale, dot: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            percent?.let { NumberFormat.getPercentInstance(locale).format(it / 100.0) } ?: "",
            Modifier.width(48.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CompareLine(label: String, change: Int, locale: Locale) {
    val sign = if (change > 0) "+" else if (change < 0) "−" else ""
    val value = sign + NumberFormat.getPercentInstance(locale).format(kotlin.math.abs(change) / 100.0)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun tenthsPercent(tenths: Long, locale: Locale): String = NumberFormat.getPercentInstance(locale).apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(tenths / 1000.0)

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
