package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.stockPrices
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.PlanningState
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.finance.Percent
import com.baytna.domain.invest.Bucket
import com.baytna.domain.invest.FiStatus
import com.baytna.domain.invest.MilestoneKind
import com.baytna.domain.invest.PortfolioHistory
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.money.Money
import com.baytna.domain.money.MoneyParser
import com.baytna.domain.planning.GuideStep
import com.baytna.domain.planning.InvestGuide
import com.baytna.domain.planning.InvestMix
import com.baytna.domain.planning.PlanSuggestion
import com.baytna.domain.planning.SavingsMath
import com.baytna.domain.planning.SavingsPlan
import com.baytna.domain.planning.SavingsPlanMonth
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.text.NumberFormat
import kotlin.math.roundToInt

/** More > Savings and investment plan: the monthly amount, its split, and how the current budget month stands. */
@Composable
fun SavingsPlanScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val snapshot = state.snapshot
    val plan = snapshot.household.savingsPlan
    var editing by rememberSaveable { mutableStateOf(false) }
    var editingMix by rememberSaveable { mutableStateOf(false) }
    val fi = rememberFiStatus(vm, state)
    val planning by vm.planning.collectAsStateWithLifecycle()
    val suggestion = remember(snapshot, planning, fi, state.monthStarts) { fi?.let { suggestion(state, planning, it) } }

    SubScreen(stringResource(R.string.plan_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!plan.isSet) {
                item {
                    SectionCard {
                        Text(stringResource(R.string.plan_intro), style = MaterialTheme.typography.bodyLarge)
                        Button(onClick = { editing = true }) { Text(stringResource(R.string.plan_create)) }
                    }
                }
            } else {
                item {
                    SectionCard(title = stringResource(R.string.plan_every_month), action = stringResource(R.string.edit),
                        onAction = { editing = true }) {
                        Text(money(plan.monthly), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        PlanSplit(plan)
                    }
                }
                item { PlanMonthCard(vm, state, plan) { nav.navigate("investments") } }
            }
            item { GuideCard(fi, suggestion, plan) { share -> vm.launch { setSavingsPlan(plan.monthly.minor, share) } } }
            if (plan.isSet && plan.toInvest.isPositive) item { WhereToInvestCard(vm, state, plan) { editingMix = true } }
            if (snapshot.savingsAccountIds.isEmpty()) item { Muted(stringResource(R.string.plan_needs_savings)) }
            item { Muted(stringResource(R.string.plan_note)) }
            item { Muted(stringResource(R.string.guide_disclaimer)) }
        }
    }
    if (editing) PlanDialog(vm, plan, suggestion) { editing = false }
    if (editingMix) MixDialog(vm, plan.mix) { editingMix = false }
}

/** Suggested amount and share from the last three complete months' income, the card and the emergency fund. */
private fun suggestion(state: AppState.Ready, planning: PlanningState, fi: FiStatus): PlanSuggestion {
    val starts = state.monthStarts
    val months = InsightsCalculator.trend(
        state.snapshot.spendableLedger, budgetMonthOf(today(), starts), starts, System.currentTimeMillis(), count = 4,
        savingsAccountIds = state.snapshot.savingsAccountIds,
    ).months.filter { it.isComplete }
    val income = if (months.isEmpty()) null else Money(months.sumOf { it.flow.income.minor } / months.size)
    fun reached(kind: MilestoneKind) = fi.milestones.first { it.kind == kind }.reached
    // What the fund was missing when the budget month began: today's amount without what was added since.
    val snapshot = state.snapshot
    val period = Period.month(budgetMonthOf(today(), starts), starts)
    val added = emergencyGoal(planning)?.let { g ->
        SavingsMath.saved(planning.movements(g, snapshot.ledger).filter { !it.date.isBefore(period.startDate) })
    } ?: CashFlowCalculator.movedToSavings(snapshot.ledgerIn(period), snapshot.savingsAccountIds)
    val fund = fi.milestones.first { it.kind == MilestoneKind.EMERGENCY_FUND }
    val gap = (fund.target ?: Money.ZERO) - (fund.current ?: Money.ZERO) + added
    return InvestGuide.suggest(
        income, cardOverdue = !reached(MilestoneKind.NO_CARD_DEBT), emergencyFull = fund.reached,
        gapAtMonthStart = Money(gap.minor.coerceAtLeast(0)), planned = snapshot.household.savingsPlan.monthly,
    )
}

/** The three steps in order, which one the household is on, and what that means for the plan. */
@Composable
private fun GuideCard(fi: FiStatus?, suggestion: PlanSuggestion?, plan: SavingsPlan, onUse: (Int) -> Unit) {
    SectionCard(title = stringResource(R.string.guide_title)) {
        if (fi == null || suggestion == null) {
            Muted(stringResource(R.string.guide_needs_data))
            return@SectionCard
        }
        val emergency = fi.milestones.first { it.kind == MilestoneKind.EMERGENCY_FUND }
        GuideRow(GuideStep.CLEAR_CARD, suggestion.step, stringResource(R.string.guide_card), stringResource(R.string.guide_card_hint))
        GuideRow(GuideStep.EMERGENCY_FUND, suggestion.step, stringResource(R.string.guide_emergency),
            stringResource(R.string.fi_amount_of, money(emergency.current ?: Money.ZERO), money(emergency.target ?: Money.ZERO)))
        GuideRow(GuideStep.INVEST, suggestion.step, stringResource(R.string.guide_invest), stringResource(R.string.guide_invest_hint))
        suggestion.monthly?.let {
            Text(stringResource(R.string.guide_suggest_amount, money(it), percentText(InvestGuide.SAVE_PERCENT)), style = MaterialTheme.typography.bodyLarge)
        }
        val fundFirst = suggestion.fundFirst
        Text(
            if (fundFirst != null) stringResource(R.string.guide_suggest_fund_first, percentText(suggestion.investPercent), money(fundFirst),
                percentText(InvestGuide.INVEST_PERCENT))
            else stringResource(
                when (suggestion.step) {
                    GuideStep.CLEAR_CARD -> R.string.guide_suggest_card
                    GuideStep.EMERGENCY_FUND -> R.string.guide_suggest_emergency
                    GuideStep.INVEST -> R.string.guide_suggest_invest
                },
                percentText(suggestion.investPercent),
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (plan.isSet && plan.investPercent != suggestion.investPercent) {
            Button(onClick = { onUse(suggestion.investPercent) }) {
                Text(stringResource(R.string.guide_use_share, percentText(suggestion.investPercent)))
            }
        }
    }
}

@Composable
private fun GuideRow(step: GuideStep, now: GuideStep, title: String, hint: String) {
    val status = stringResource(
        when {
            step == now -> R.string.guide_now
            step < now -> R.string.guide_done
            else -> R.string.guide_later
        },
    )
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (step == now) FontWeight.SemiBold else FontWeight.Normal)
            Text(status, style = MaterialTheme.typography.labelMedium,
                color = if (step == now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Muted(hint)
    }
}

/** [amount] split by type so the investments move toward the plan's mix. */
@Composable
internal fun rememberInvestParts(vm: MainViewModel, state: AppState.Ready, plan: SavingsPlan, amount: Money): Map<Bucket, Money> {
    val snapshot = state.snapshot
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val planning by vm.planning.collectAsStateWithLifecycle()
    // Money kept for emergencies is not part of the long-term mix, even when it sits in a money market fund.
    val emergencyAccount = emergencyGoal(planning)?.linkedAccountId
    return remember(holdings, snapshot, plan, amount, emergencyAccount) {
        val summary = summarize(holdings.filter { it.accountId != emergencyAccount }, snapshot.rates, stockPrices(snapshot.autoPriceRows))
        InvestGuide.allocate(amount, plan.mix, summary.buckets.associate { it.bucket to it.value })
    }
}

/** This month's investment money split by type, leaning toward the types that are below their share today. */
@Composable
private fun WhereToInvestCard(vm: MainViewModel, state: AppState.Ready, plan: SavingsPlan, onEditMix: () -> Unit) {
    val parts = rememberInvestParts(vm, state, plan, plan.toInvest)
    SectionCard(title = stringResource(R.string.mix_title), action = stringResource(R.string.mix_edit), onAction = onEditMix) {
        Muted(stringResource(R.string.mix_hint, money(plan.toInvest)))
        parts.forEach { (bucket, amount) ->
            StatLine(
                stringResource(R.string.mix_line, stringResource(bucketLabel(bucket)), percentText(plan.mix.percent(bucket))),
                money(amount), MaterialTheme.colorScheme.onSurface,
            )
            Muted(stringResource(bucketWhy(bucket)))
        }
    }
}

private fun bucketWhy(b: Bucket) = when (b) {
    Bucket.CERTIFICATES -> R.string.why_certificates
    Bucket.CASH_FUNDS -> R.string.why_cash_funds
    Bucket.GOLD -> R.string.why_gold
    Bucket.FOREIGN_CURRENCY -> R.string.why_foreign
    Bucket.STOCKS_AND_FUNDS -> R.string.why_stocks
}

@Composable
private fun MixDialog(vm: MainViewModel, current: InvestMix, onDismiss: () -> Unit) {
    var percents by rememberSaveable { mutableStateOf(Bucket.entries.map { current.percent(it) }) }
    val mix = InvestMix(Bucket.entries.zip(percents).toMap())
    fun change(index: Int, by: Int) { percents = percents.mapIndexed { i, v -> if (i == index) (v + by).coerceIn(0, 100) else v } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mix_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Bucket.entries.forEachIndexed { i, b ->
                    val name = stringResource(bucketLabel(b))
                    Stepper(
                        stringResource(R.string.mix_line, name, percentText(percents[i])),
                        stringResource(R.string.mix_less, name), percents[i] > 0, { change(i, -SavingsPlan.INVEST_STEP) },
                        stringResource(R.string.mix_more, name), percents[i] < 100, { change(i, SavingsPlan.INVEST_STEP) },
                    )
                }
                Text(stringResource(R.string.mix_total, percentText(mix.total)), fontWeight = FontWeight.SemiBold,
                    color = if (mix.isValid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                TextButton(onClick = { percents = Bucket.entries.map { InvestMix.SUGGESTED.percent(it) } }) {
                    Text(stringResource(R.string.mix_reset))
                }
                TextButton(onClick = { percents = Bucket.entries.map { InvestMix.INVESTING_APP.percent(it) } }) {
                    Text(stringResource(R.string.mix_app))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = mix.isValid, onClick = { onDismiss(); vm.launch { setInvestMix(mix) } }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun percentText(value: Int): String = NumberFormat.getPercentInstance(currentLocale()).format(value / 100.0)

/** One bar split between investing and plain savings. Both parts are also written out, so color is never the only cue. */
@Composable
private fun PlanSplit(plan: SavingsPlan) {
    val invest = MaterialTheme.colorScheme.primary
    val keep = LocalFinanceColors.current.transfer
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (plan.investPercent > 0) Box(Modifier.weight(plan.investPercent.toFloat()).height(10.dp).background(invest))
            if (plan.investPercent < 100) Box(Modifier.weight(100f - plan.investPercent).height(10.dp).background(keep))
        }
        StatLine(stringResource(R.string.plan_invest_share, percentText(plan.investPercent)), money(plan.toInvest), invest)
        StatLine(stringResource(R.string.plan_keep_share, percentText(100 - plan.investPercent)), money(plan.toKeep), keep)
    }
}

@Composable
private fun PlanMonthCard(vm: MainViewModel, state: AppState.Ready, plan: SavingsPlan, onOpenInvestments: () -> Unit) {
    val snapshot = state.snapshot
    val starts = state.monthStarts
    val today = today()
    val period = remember(today, starts) { Period.month(budgetMonthOf(today, starts), starts) }
    val month = remember(snapshot, period, plan) {
        SavingsPlanMonth.of(
            plan,
            CashFlowCalculator.savingsMovements(snapshot.ledgerIn(period), snapshot.savingsAccountIds),
            CashFlowCalculator.summarize(snapshot.spendableLedgerIn(period)).income,
        )
    }
    val history by vm.portfolioHistory.collectAsStateWithLifecycle()
    val invested = remember(history, period) { PortfolioHistory.waterfall(history, period) }

    SectionCard(title = stringResource(R.string.plan_this_month)) {
        BudgetProgress(month.percent, BudgetWarning.NONE)
        Text(stringResource(R.string.plan_moved_of, money(month.moved), money(plan.monthly)), style = MaterialTheme.typography.bodyLarge)
        if (month.done) {
            Text(stringResource(R.string.plan_done), color = LocalFinanceColors.current.income, fontWeight = FontWeight.SemiBold)
        } else {
            Text(stringResource(R.string.plan_left, money(month.remaining)), fontWeight = FontWeight.SemiBold)
        }
        month.shareOfIncome?.let { Muted(stringResource(R.string.plan_of_income, percentText(it))) }
        if (plan.toInvest.isPositive) {
            Text(stringResource(R.string.plan_invested), style = MaterialTheme.typography.titleSmall)
            if (invested == null) {
                Muted(stringResource(R.string.plan_invested_unknown))
            } else {
                val added = invested.putIn - invested.takenOut
                BudgetProgress((Percent.of(added.minor.coerceAtLeast(0), plan.toInvest.minor) ?: 0).toLong(), BudgetWarning.NONE)
                Text(stringResource(R.string.plan_invested_of, money(added), money(plan.toInvest)), style = MaterialTheme.typography.bodyLarge)
                if (invested.partial) Muted(stringResource(R.string.plan_invested_since, dateText(invested.from)))
            }
            TextButton(onClick = onOpenInvestments) { Text(stringResource(R.string.plan_open_investments)) }
        }
    }
}

@Composable
private fun PlanDialog(vm: MainViewModel, current: SavingsPlan, suggestion: PlanSuggestion?, onDismiss: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf((if (current.isSet) current.monthly else suggestion?.monthly)?.let { MoneyParser.toEditable(it) } ?: "") }
    var percent by rememberSaveable { mutableIntStateOf(if (current.isSet) current.investPercent else suggestion?.investPercent ?: SavingsPlan.DEFAULT_INVEST_PERCENT) }
    val parsed = MoneyParser.parse(amount)?.takeIf { it.isPositive }
    val percentLabel = stringResource(R.string.plan_percent_label, percentText(percent))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, stringResource(R.string.plan_monthly))
                Text(percentLabel, style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = percent.toFloat(),
                    onValueChange = { percent = (it / SavingsPlan.INVEST_STEP).roundToInt() * SavingsPlan.INVEST_STEP },
                    valueRange = 0f..100f,
                    steps = 100 / SavingsPlan.INVEST_STEP - 1,
                    modifier = Modifier.semantics { contentDescription = percentLabel },
                )
                if (parsed != null) PlanSplit(SavingsPlan(parsed, percent))
                if (current.isSet) {
                    TextButton(onClick = { onDismiss(); vm.launch { setSavingsPlan(0, 0) } }) {
                        Text(stringResource(R.string.plan_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = {
                onDismiss()
                parsed?.let { p -> vm.launch { setSavingsPlan(p.minor, percent) } }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
