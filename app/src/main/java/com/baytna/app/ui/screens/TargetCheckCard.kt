package com.baytna.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.height
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baytna.app.R
import com.baytna.app.data.repo.stockPrices
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.invest.Bucket
import com.baytna.domain.invest.PortfolioHistory
import com.baytna.domain.money.Money
import com.baytna.domain.planning.InvestGuide
import com.baytna.domain.planning.TargetCheck
import com.baytna.domain.planning.TargetRow
import com.baytna.domain.planning.TargetStatus
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import kotlin.math.abs

/** Past this many months the plan's money alone will not bring the mix back in any useful time. */
private const val LONG_MONTHS = 24L

/** The comparison plus what it could not count: holdings with no price, and those kept for emergencies. */
internal data class TargetView(val check: TargetCheck, val unpriced: Int, val emergencyHeld: Boolean)

/** Real investments against the plan's mix. Shared by Investments and the savings plan, so both suggest the same amounts. */
@Composable
internal fun rememberTargetView(vm: MainViewModel, state: AppState.Ready): TargetView {
    val snapshot = state.snapshot
    val plan = snapshot.household.savingsPlan
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val planning by vm.planning.collectAsStateWithLifecycle()
    val history by vm.portfolioHistory.collectAsStateWithLifecycle()
    // Money kept for emergencies is not part of the long-term mix, even when it sits in a money market fund.
    val emergencyAccount = emergencyGoal(planning)?.linkedAccountId
    val today = today()
    return remember(holdings, history, snapshot, plan, emergencyAccount, today, state.monthStarts) {
        val (emergency, counted) = holdings.filter { it.isActiveHolding() }.partition { it.accountId == emergencyAccount }
        val summary = summarize(counted, snapshot.rates, stockPrices(snapshot.autoPriceRows))
        val period = Period.month(budgetMonthOf(today, state.monthStarts), state.monthStarts)
        val invested = PortfolioHistory.waterfall(history, period)?.let { it.putIn - it.takenOut } ?: Money.ZERO
        val monthly = if (plan.isSet) plan.toInvest else Money.ZERO
        TargetView(
            TargetCheck.of(plan.mix, summary.buckets.associate { it.bucket to it.value }, monthly, invested),
            summary.unpriced, emergency.isNotEmpty(),
        )
    }
}

/** [amount] split by type like "What to buy next", largest part first, for a salary whose month may not have begun yet. */
@Composable
internal fun rememberInvestParts(vm: MainViewModel, state: AppState.Ready, amount: Money): List<Pair<Bucket, Money>> {
    val check = rememberTargetView(vm, state).check
    val mix = state.snapshot.household.savingsPlan.mix
    return remember(check, mix, amount) {
        InvestGuide.allocate(amount, mix, check.rows.associate { it.bucket to it.value }).toList()
            .filter { it.second.isPositive }.sortedByDescending { it.second.minor }
    }
}

/** Each type's share against its target, how far off the whole is, and what to buy next. */
@Composable
internal fun TargetCheckCard(vm: MainViewModel, state: AppState.Ready, onOpenPlan: () -> Unit) {
    if (!state.snapshot.household.savingsPlan.isSet) {
        SectionCard(title = stringResource(R.string.target_title), icon = Icons.Filled.TrackChanges) {
            Text(stringResource(R.string.target_no_plan), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onOpenPlan) { Text(stringResource(R.string.plan_create)) }
        }
        return
    }
    val view = rememberTargetView(vm, state)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BuyNextCard(view.check, onOpenPlan)
        CompareCard(view)
    }
}

/** The answer first: how much to invest now, and in what. */
@Composable
private fun BuyNextCard(check: TargetCheck, onOpenPlan: () -> Unit) {
    val buy = check.buy
    SectionCard(title = stringResource(R.string.target_buy_next), icon = Icons.Filled.ShoppingCart, action = stringResource(R.string.target_open_plan), onAction = onOpenPlan) {
        if (buy == null) {
            Text(stringResource(R.string.target_no_invest), style = MaterialTheme.typography.bodyMedium)
        } else {
            HeroAmount(money(buy.amount))
            Muted(stringResource(if (buy.nextMonth) R.string.target_next_month_short else R.string.target_this_month_short))
            Spacer(Modifier.height(8.dp))
            buy.parts.forEach { (bucket, amount) -> InvestPartRow(bucket, amount, buy.amount) }
        }
    }
}

/** Each type's share against its target, with a tag for how far off it is. */
@Composable
private fun CompareCard(view: TargetView) {
    val check = view.check
    val long = check.months?.let { it > LONG_MONTHS } == true
    SectionCard(title = stringResource(R.string.target_title), icon = Icons.Filled.TrackChanges, info = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.target_marker_hint))
            if (!check.onTarget && check.topUp.isPositive) {
                Text(stringResource(R.string.target_top_up, money(check.topUp)))
                if (long) Text(stringResource(R.string.target_months_long))
            }
            if (view.emergencyHeld) Text(stringResource(R.string.target_emergency))
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { check.rows.forEach { TargetRowView(it) } }
        if (check.outside.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Muted(stringResource(R.string.target_outside))
            check.outside.forEach { (bucket, value) ->
                StatLine(stringResource(bucketLabel(bucket)), money(value), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (view.unpriced > 0) Muted(stringResource(R.string.portfolio_unpriced, view.unpriced))
        if (!check.onTarget && check.topUp.isPositive) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            StatLine(stringResource(R.string.target_top_up_short), money(check.topUp), MaterialTheme.colorScheme.onSurface)
            check.months?.let { if (!long) Muted(stringResource(R.string.target_months, it.toInt())) }
        }
    }
}

@Composable
private fun TargetRowView(row: TargetRow) {
    val points = abs(row.drift)
    val status = when (row.status) {
        TargetStatus.ON_TARGET -> stringResource(R.string.target_ok)
        TargetStatus.ABOVE -> stringResource(R.string.target_above, points)
        TargetStatus.BELOW -> stringResource(R.string.target_below, points)
    }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(bucketLabel(row.bucket)), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(8.dp))
            when (row.status) {
                TargetStatus.ON_TARGET -> StatusTag(status, Tone.GOOD)
                TargetStatus.ABOVE -> StatusTag(status, Tone.WARN, icon = Icons.Filled.ArrowUpward)
                TargetStatus.BELOW -> StatusTag(status, Tone.WARN, icon = Icons.Filled.ArrowDownward)
            }
        }
        MarkerBar(
            fraction = row.actualPercent / 100f, marker = row.targetPercent / 100f, fill = bucketColor(row.bucket),
            track = MaterialTheme.colorScheme.surfaceContainerHigh, markerColor = MaterialTheme.colorScheme.onSurface,
        )
        Muted(stringResource(R.string.target_now_of, percentText(row.actualPercent), percentText(row.targetPercent)))
    }
}
