package com.baytna.app.ui.screens

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.ui.Fmt
import com.baytna.app.data.repo.isSubscription
import com.baytna.app.data.repo.monthlyMinor
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.PeriodReview
import com.baytna.domain.finance.PeriodReviewCalculator
import com.baytna.domain.finance.ReviewSpan
import com.baytna.domain.invest.PortfolioHistory
import com.baytna.domain.invest.PortfolioWaterfall
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import java.text.NumberFormat

/** Quarter or year review on its own screen, opened from the quarter-end notification. */
@Composable
fun PeriodReviewScreen(vm: MainViewModel, state: AppState.Ready, spanId: String, nav: NavController) {
    val span = remember(spanId) { ReviewSpan.parse(spanId) } ?: ReviewSpan.lastCompleteQuarter(
        java.time.LocalDate.now(com.baytna.domain.time.CAIRO), state.monthStarts)
    SubScreen(spanTitle(span), nav) {
        val cards = rememberPeriodReviewCards(vm, state, span, nav)
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            cards.forEach { card -> item { card() } }
        }
    }
}

@Composable
internal fun spanTitle(span: ReviewSpan): String =
    if (span.kind == ReviewSpan.Kind.QUARTER) stringResource(R.string.period_quarter_title, span.quarter!!, span.year)
    else stringResource(R.string.period_year_title, span.year)

/**
 * The cards of a quarter or year review, shared by Insights (Quarter and Year chips) and the review screen. Each card
 * answers one question; one with nothing to show is left out.
 */
@Composable
internal fun rememberPeriodReviewCards(vm: MainViewModel, state: AppState.Ready, span: ReviewSpan, nav: NavController): List<@Composable () -> Unit> {
    val snapshot = state.snapshot
    val starts = state.monthStarts
    val review = remember(snapshot, span, starts) {
        PeriodReviewCalculator.build(snapshot.spendableLedger, span, starts, snapshot.savingsAccountIds)
    }
    val planning by vm.planning.collectAsStateWithLifecycle()
    val fi = rememberFiStatus(vm, state)
    val base = snapshot.household.currency
    val fixed = remember(planning, snapshot) {
        planning.rules.filter { it.isSubscription && it.type == TransactionType.EXPENSE && (snapshot.accountsById[it.accountId]?.currency ?: base) == base }
            .map { it.name to Money(it.monthlyMinor() * 12) }.sortedByDescending { it.second.minor }
    }
    val history by vm.portfolioHistory.collectAsStateWithLifecycle()
    val waterfall = remember(history, span, starts) { PortfolioHistory.waterfall(history, span.period(starts)) }
    if (!review.hasData) {
        val empty: @Composable () -> Unit = { SectionCard { Text(stringResource(R.string.period_no_data)) } }
        return listOf(empty)
    }
    return buildList<@Composable () -> Unit> {
        add { HeadlineCard(review) }
        add { MonthsCard(review) }
        fi?.let { f -> add { SavingsRateCard(f, state.settings.fiSettings) } }
        if (review.savings.movedIn.isPositive || review.savings.takenOut.isPositive) add { SavingsMovedCard(review) }
        waterfall?.let { w -> add { NetWorthWaterfallCard(w) } }
        if (review.drift.isNotEmpty()) add { DriftCard(review, state) }
        if (fixed.isNotEmpty()) add { FixedCostsCard(fixed) { nav.navigate("subscriptions") } }
    }
}

@Composable
private fun HeadlineCard(review: PeriodReview) {
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    val rate = review.savingsRateTenths
    SectionCard {
        Text(
            if (rate != null) stringResource(R.string.period_savings_rate, NumberFormat.getPercentInstance(locale)
                .apply { maximumFractionDigits = 1 }.format(rate / 1000.0))
            else stringResource(R.string.period_no_income),
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        StatLine(stringResource(R.string.income), money(review.income), finance.income)
        StatLine(stringResource(R.string.expenses), money(review.expenses), finance.expense)
        StatLine(stringResource(R.string.period_saved_net), money(review.savedNet, signed = true), MaterialTheme.colorScheme.primary, bold = true)
        review.previousExpenses?.takeIf { it.isPositive }?.let { prev ->
            val change = ((review.expenses.minor - prev.minor) * 100 / prev.minor).toInt()
            Text(
                when {
                    change >= 3 -> stringResource(R.string.period_spending_up, change)
                    change <= -3 -> stringResource(R.string.period_spending_down, -change)
                    else -> stringResource(R.string.period_spending_same)
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Small multiples: income, spending and saved per budget month, all on one scale so months compare by eye. */
@Composable
private fun MonthsCard(review: PeriodReview) {
    val locale = currentLocale()
    val finance = LocalFinanceColors.current
    val fmt = remember(locale) { Fmt.dateFormat(if (review.months.size > 3) "MMMMM" else "MMM", locale) }
    val top = review.months.maxOf { maxOf(it.income.minor, it.expenses.minor, it.savedNet.minor) }.coerceAtLeast(1)
    val colors = listOf(finance.income, finance.expense, finance.transfer)
    val spoken = stringResource(R.string.period_months_description)
    SectionCard(title = stringResource(R.string.period_months_title), icon = Icons.Filled.BarChart) {
        Row(
            Modifier.fillMaxWidth().height(150.dp).clearAndSetSemantics { contentDescription = spoken },
            horizontalArrangement = Arrangement.spacedBy(if (review.months.size > 3) 4.dp else 16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            review.months.forEach { m ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val values = listOf(m.income, m.expenses, m.savedNet).map { animatedFraction(it.minor.coerceAtLeast(0).toFloat() / top) }
                    Canvas(Modifier.fillMaxWidth().height(126.dp)) {
                        val gap = 2.dp.toPx()
                        val w = (size.width - gap * 2) / 3
                        values.forEachIndexed { i, f ->
                            val h = size.height * f
                            drawRect(colors[i], Offset(i * (w + gap), size.height - h), Size(w, h))
                        }
                    }
                    Text(if (m.hasData) fmt.format(m.month) else "–", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(R.string.income, R.string.expenses, R.string.period_saved_net).forEachIndexed { i, res ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(colors[i], RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(res), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Moved in and taken out as bars about zero, with the net change in words. */
@Composable
private fun SavingsMovedCard(review: PeriodReview) {
    val finance = LocalFinanceColors.current
    val s = review.savings
    val top = maxOf(s.movedIn.minor, s.takenOut.minor).coerceAtLeast(1)
    SectionCard(title = stringResource(R.string.period_savings_title), icon = Icons.Filled.Savings) {
        listOf(
            Triple(stringResource(R.string.period_moved_in), s.movedIn, finance.income),
            Triple(stringResource(R.string.period_taken_out), -s.takenOut, finance.expense),
        ).forEach { (label, value, color) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.weight(1f)) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        if (value.minor < 0) Box(Modifier.fillMaxWidth(animatedFraction(-value.minor.toFloat() / top)).height(12.dp).background(color, RoundedCornerShape(3.dp)))
                    }
                    Box(Modifier.width(1.dp).height(18.dp).background(MaterialTheme.colorScheme.outline))
                    Box(Modifier.weight(1f)) {
                        if (value.minor > 0) Box(Modifier.fillMaxWidth(animatedFraction(value.minor.toFloat() / top)).height(12.dp).background(color, RoundedCornerShape(3.dp)))
                    }
                }
                Spacer(Modifier.width(8.dp))
                // One width for both rows, so their bars share the same zero line.
                Text(money(value, signed = true), Modifier.width(104.dp), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
            }
        }
        StatLine(stringResource(R.string.period_saved_net), money(s.net, signed = true), MaterialTheme.colorScheme.primary, bold = true)
    }
}

/**
 * Investments from the start of the period to its end: start, money put in, money taken out, market change, end.
 * Floating bars on one scale, so each step starts where the one before ended. Built from this phone's daily history.
 */
@Composable
private fun NetWorthWaterfallCard(w: PortfolioWaterfall) {
    val finance = LocalFinanceColors.current
    val locale = currentLocale()
    val primary = MaterialTheme.colorScheme.primary
    val s1 = w.start.minor + w.putIn.minor
    val s2 = s1 - w.takenOut.minor
    val lo = minOf(0L, w.start.minor, s1, s2, w.end.minor)
    val hi = maxOf(1L, w.start.minor, s1, s2, w.end.minor)
    val span = (hi - lo).toFloat()
    data class Step(val label: String, val from: Long, val to: Long, val shown: Money, val color: androidx.compose.ui.graphics.Color, val signed: Boolean)
    val steps = listOf(
        Step(stringResource(R.string.period_worth_start), 0, w.start.minor, w.start, primary, false),
        Step(stringResource(R.string.period_worth_put_in), w.start.minor, s1, w.putIn, finance.income, true),
        Step(stringResource(R.string.period_taken_out), s2, s1, -w.takenOut, finance.expense, true),
        Step(stringResource(R.string.period_worth_market), s2, w.end.minor, w.marketChange,
            if (w.marketChange.minor >= 0) finance.income else finance.expense, true),
        Step(stringResource(R.string.period_worth_end), 0, w.end.minor, w.end, primary, false),
    )
    val fmt = Fmt.dateFormat("d MMM yyyy", locale)
    SectionCard(title = stringResource(R.string.period_worth_title), icon = Icons.AutoMirrored.Filled.ShowChart) {
        Text(stringResource(R.string.period_worth_dates, w.from.format(fmt), w.to.format(fmt)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        steps.forEach { st ->
            val a = (minOf(st.from, st.to) - lo) / span
            val b = (maxOf(st.from, st.to) - lo) / span
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(st.label, Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.weight(1f)) {
                    if (a > 0f) Spacer(Modifier.weight(a))
                    Box(Modifier.weight((b - a).coerceAtLeast(0.005f)).height(12.dp)) {
                        Box(Modifier.fillMaxWidth(animatedFraction(1f)).height(12.dp).background(st.color, RoundedCornerShape(3.dp)))
                    }
                    if (b < 1f) Spacer(Modifier.weight(1f - b))
                }
                Spacer(Modifier.width(8.dp))
                Text(money(st.shown, signed = st.signed), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        if (w.partial) Text(stringResource(R.string.period_worth_partial), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Monthly averages per category, this span against the one before, sorted by size; change carries a sign and an arrow. */
@Composable
private fun DriftCard(review: PeriodReview, state: AppState.Ready) {
    val finance = LocalFinanceColors.current
    val uncategorized = stringResource(R.string.uncategorized)
    val arrow = if (LocalLayoutDirection.current == LayoutDirection.Rtl) " ← " else " → "
    SectionCard(title = stringResource(R.string.period_drift_title), icon = Icons.Filled.SwapVert) {
        Text(stringResource(R.string.period_drift_helper), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        review.drift.forEach { d ->
            val name = d.categoryId?.let { state.snapshot.categoriesById[it] }?.displayName() ?: uncategorized
            val diff = d.difference
            Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            diff.isPositive -> "▲ " + money(diff)
                            diff.minor < 0 -> "▼ " + money(-diff)
                            else -> "="
                        },
                        color = when {
                            diff.isPositive -> finance.expense
                            diff.minor < 0 -> finance.income
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(money(d.before) + arrow + money(d.now), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Every bill or subscription with no end date, by what it costs a year. */
@Composable
private fun FixedCostsCard(items: List<Pair<String, Money>>, onOpen: () -> Unit) {
    val total = Money(items.sumOf { it.second.minor })
    val top = items.first().second.minor.coerceAtLeast(1)
    val color = LocalFinanceColors.current.transfer
    SectionCard(title = stringResource(R.string.period_fixed_title), icon = Icons.Filled.Repeat, action = stringResource(R.string.see_all), onAction = onOpen) {
        StatLine(stringResource(R.string.period_fixed_total), money(total), MaterialTheme.colorScheme.onSurface, bold = true)
        items.take(8).forEach { (name, yearly) ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.width(120.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Box(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(animatedFraction(yearly.minor.toFloat() / top)).height(8.dp).background(color, RoundedCornerShape(4.dp)))
                }
                Spacer(Modifier.width(8.dp))
                Text(money(yearly), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
