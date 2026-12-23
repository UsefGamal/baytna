package com.baytna.app.ui.screens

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
        SectionCard(title = stringResource(R.string.target_title)) {
            Text(stringResource(R.string.target_no_plan), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onOpenPlan) { Text(stringResource(R.string.plan_create)) }
        }
        return
    }
    val view = rememberTargetView(vm, state)
    val check = view.check
    SectionCard(title = stringResource(R.string.target_title), action = stringResource(R.string.target_open_plan), onAction = onOpenPlan) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (check.onTarget) {
                Text(stringResource(R.string.target_on_track), color = LocalFinanceColors.current.income, fontWeight = FontWeight.SemiBold)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { check.rows.forEach { TargetRowView(it) } }
            if (check.outside.isNotEmpty()) {
                Muted(stringResource(R.string.target_outside))
                check.outside.forEach { (bucket, value) ->
                    StatLine(stringResource(bucketLabel(bucket)), money(value), MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (view.unpriced > 0) Muted(stringResource(R.string.portfolio_unpriced, view.unpriced))
            if (view.emergencyHeld) Muted(stringResource(R.string.target_emergency))

            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.target_buy_next), style = MaterialTheme.typography.titleSmall)
            val buy = check.buy
            if (buy == null) {
                Muted(stringResource(R.string.target_no_invest))
            } else {
                Muted(stringResource(if (buy.nextMonth) R.string.target_buy_next_month else R.string.target_buy_this_month, money(buy.amount)))
                buy.parts.forEachIndexed { i, (bucket, amount) ->
                    StatLine(stringResource(bucketLabel(bucket)), money(amount), MaterialTheme.colorScheme.onSurface, bold = i == 0)
                }
            }
            if (!check.onTarget && check.topUp.isPositive) {
                Muted(stringResource(R.string.target_top_up, money(check.topUp)))
                check.months?.let {
                    Muted(if (it > LONG_MONTHS) stringResource(R.string.target_months_long) else stringResource(R.string.target_months, it.toInt()))
                }
            }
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
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(bucketLabel(row.bucket)), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.width(8.dp))
            Text(status, style = MaterialTheme.typography.labelLarge,
                color = if (row.status == TargetStatus.ON_TARGET) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
        }
        MarkerBar(
            fraction = row.actualPercent / 100f, marker = row.targetPercent / 100f, fill = bucketColor(row.bucket),
            track = MaterialTheme.colorScheme.surfaceContainerHigh, markerColor = MaterialTheme.colorScheme.onSurface,
        )
        Muted(stringResource(R.string.target_now_of, percentText(row.actualPercent), percentText(row.targetPercent)))
    }
}
