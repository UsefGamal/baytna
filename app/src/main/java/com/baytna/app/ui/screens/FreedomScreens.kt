package com.baytna.app.ui.screens

import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import com.baytna.app.ui.HeroAmount
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import com.baytna.domain.time.MonthStarts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.ui.Fmt
import com.baytna.app.data.db.HoldingEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.data.repo.stockPrices
import com.baytna.app.ui.AppState
import com.baytna.app.ui.BudgetProgress
import com.baytna.domain.model.BudgetWarning
import com.baytna.app.ui.EmptyState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.PlanningState
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.InsightsCalculator
import com.baytna.domain.invest.EmergencyFund
import com.baytna.domain.invest.FiCalculator
import com.baytna.domain.invest.FiSettings
import com.baytna.domain.invest.FiStatus
import com.baytna.domain.invest.Milestone
import com.baytna.domain.invest.MilestoneKind
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.budgetMonthOf
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** A goal with one of these words in its name is the emergency fund milestone. */
private val EMERGENCY_WORDS = listOf("emergency", "طوارئ", "طوارىء")

/**
 * Financial freedom status for the household, from the same sources as the rest of Insights: the spendable ledger
 * for spending and saving, the portfolio's market value for investments, Savings accounts or an "Emergency" goal
 * for the emergency fund, and card statements for card debt.
 */
internal fun fiStatus(
    snapshot: HouseholdSnapshot,
    holdings: List<HoldingEntity>,
    planning: PlanningState,
    gains: Map<String, Money>,
    starts: MonthStarts,
    settings: FiSettings,
    today: LocalDate = LocalDate.now(CAIRO),
    now: Long = System.currentTimeMillis(),
): FiStatus? {
    val trend = InsightsCalculator.trend(
        snapshot.spendableLedger, budgetMonthOf(today, starts), starts, now, count = 13,
        savingsAccountIds = snapshot.savingsAccountIds,
    )
    val invested = summarize(holdings, snapshot.rates, stockPrices(snapshot.autoPriceRows)).total
    val savings = Money(snapshot.savingsAccountIds.sumOf { snapshot.balanceInBase(it)?.minor ?: 0L })
    val emergency = emergencyGoal(planning)?.let { g ->
        val p = planning.progress(g, today, snapshot.ledger, gains, starts)
        EmergencyFund(p.current, p.target)
    }
    val overdue = snapshot.accounts.filter { it.type == AccountType.CREDIT_CARD && it.isActive }.sumOf { card ->
        snapshot.cardStatus(card, today)?.overdue?.let { snapshot.rates.toBase(it.minor, card.currency) } ?: 0L
    }
    return FiCalculator.build(trend.months, invested, savings, emergency, Money(overdue), settings)
}

internal fun emergencyGoal(planning: PlanningState) =
    planning.goals.firstOrNull { g -> EMERGENCY_WORDS.any { g.name.contains(it, ignoreCase = true) } }

/** The status for this screen, recomputed when the ledger, holdings, goals or settings change. */
@Composable
internal fun rememberFiStatus(vm: MainViewModel, state: AppState.Ready): FiStatus? {
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val planning by vm.planning.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val starts = state.monthStarts
    val settings = state.settings.fiSettings
    return remember(snapshot, holdings, planning, starts, settings) {
        val gains = accountGains(holdings, snapshot.rates, stockPrices(snapshot.autoPriceRows))
        fiStatus(snapshot, holdings, planning, gains, starts, settings)
    }
}

// ------------------------------------------------------------------ Insights card

/** FI number, progress, next milestone and the projected date. [onOpen] adds a link to the full screen. */
@Composable
internal fun FiCard(status: FiStatus, settings: FiSettings, onOpen: (() -> Unit)?) {
    val locale = currentLocale()
    SectionCard(
        title = stringResource(R.string.fi_title),
        icon = Icons.Filled.Flag,
        action = onOpen?.let { stringResource(R.string.fi_see_details) },
        onAction = onOpen,
        info = { Text(stringResource(R.string.fi_number_basis, money(status.yearlySpending), settings.multiplier, status.basedOnMonths)) },
    ) {
        HeroAmount(stringResource(R.string.fi_progress, tenths(status.progressTenths, locale)))
        Spacer(Modifier.height(4.dp))
        BudgetProgress(status.progressPercent.toLong(), BudgetWarning.NONE)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.fi_invested_of, money(status.invested), money(status.fiNumber)), style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        val next = status.next
        Text(
            if (next == null) stringResource(R.string.fi_all_reached)
            else stringResource(R.string.fi_next, milestoneTitle(next.kind), next.percent),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        )
        ProjectionLines(status)
    }
}

@Composable
private fun ProjectionLines(status: FiStatus) {
    val p = status.projection
    val months = p.months
    when {
        months == 0 -> Muted(stringResource(R.string.fi_reached_now))
        months == null -> Muted(stringResource(R.string.fi_no_date))
        else -> {
            val year = YearMonth.now(CAIRO).plusMonths(months.toLong()).year
            Text(stringResource(R.string.fi_projected, year.toString(), duration(months)), style = MaterialTheme.typography.bodyMedium)
        }
    }
    val sooner = p.monthsSooner
    val withMore = p.monthsWithMore
    if (months != 0 && withMore != null && (sooner == null || sooner > 0)) {
        // With no date today, any date with the extra saving is the gain; otherwise show the months saved.
        Muted(stringResource(R.string.fi_save_more, FiSettings.EXTRA_SAVING_PERCENT, duration(sooner ?: withMore)))
    }
}

@Composable
private fun duration(months: Int): String =
    if (months < 12) stringResource(R.string.fi_in_months, months)
    else stringResource(R.string.fi_in_years, (months + 6) / 12)

// ------------------------------------------------------------------ full screen

/** More > Financial freedom (and from the Insights card): the card, the milestones, the savings-rate line and settings. */
@Composable
fun FreedomScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val status = rememberFiStatus(vm, state)
    val settings = state.settings.fiSettings
    SubScreen(stringResource(R.string.fi_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (status == null) {
                item { EmptyState(stringResource(R.string.fi_needs_data)) }
            } else {
                item { FiCard(status, settings, null) }
                item { MilestonesCard(status, vm) }
                item { SavingsRateCard(status, settings) }
            }
            item { FiSettingsCard(vm, state) }
            item { Muted(stringResource(R.string.fi_note)) }
        }
    }
}

@Composable
private fun MilestonesCard(status: FiStatus, vm: MainViewModel) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val goalName = emergencyGoal(planning)?.name
    SectionCard(title = stringResource(R.string.fi_milestones), icon = Icons.Filled.EmojiEvents, info = {
        status.milestones.forEach { m ->
            Text(milestoneTitle(m.kind), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
            milestoneHint(m.kind, goalName)?.let { Muted(it) }
            val current = m.current
            val target = m.target
            if (current != null && target != null) Muted(stringResource(R.string.fi_amount_of, money(current), money(target)))
        }
    }) {
        Muted(stringResource(R.string.fi_milestones_count, status.reachedCount, status.milestones.size))
        status.milestones.forEach { m -> MilestoneRow(m, isNext = m.kind == status.next?.kind) }
    }
}

@Composable
private fun milestoneHint(kind: MilestoneKind, emergencyGoalName: String?): String? = when (kind) {
    MilestoneKind.EMERGENCY_FUND -> emergencyGoalName?.let { stringResource(R.string.fi_ms_emergency_goal, it) }
        ?: stringResource(R.string.fi_ms_emergency_default)
    MilestoneKind.NO_CARD_DEBT -> stringResource(R.string.fi_ms_no_card_debt_hint)
    MilestoneKind.ONE_YEAR_INVESTED -> null
    MilestoneKind.QUARTER_FI -> stringResource(R.string.fi_ms_quarter_hint)
    MilestoneKind.HALF_FI -> stringResource(R.string.fi_ms_half_hint)
    MilestoneKind.FULL_FI -> stringResource(R.string.fi_ms_full_hint)
}

/** One milestone with its state in a tag. Only the next one shows its bar and amounts; the rest are behind the "i". */
@Composable
private fun MilestoneRow(m: Milestone, isNext: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(milestoneTitle(m.kind), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isNext) FontWeight.SemiBold else FontWeight.Normal)
            Spacer(Modifier.width(8.dp))
            when {
                m.reached -> StatusTag(stringResource(R.string.fi_reached), Tone.GOOD)
                m.target != null -> StatusTag(wholePercent(m.percent, currentLocale()), Tone.NEUTRAL)
                else -> StatusTag(stringResource(R.string.fi_not_yet), Tone.NEUTRAL)
            }
        }
        val current = m.current
        val target = m.target
        if (isNext && current != null && target != null) {
            Spacer(Modifier.height(4.dp))
            BudgetProgress(m.percent.toLong(), BudgetWarning.NONE)
            Muted(stringResource(R.string.fi_amount_of, money(current), money(target)))
        }
    }
}

@Composable
private fun milestoneTitle(kind: MilestoneKind): String = stringResource(
    when (kind) {
        MilestoneKind.EMERGENCY_FUND -> R.string.fi_ms_emergency
        MilestoneKind.NO_CARD_DEBT -> R.string.fi_ms_no_card_debt
        MilestoneKind.ONE_YEAR_INVESTED -> R.string.fi_ms_one_year
        MilestoneKind.QUARTER_FI -> R.string.fi_ms_quarter
        MilestoneKind.HALF_FI -> R.string.fi_ms_half
        MilestoneKind.FULL_FI -> R.string.fi_ms_full
    },
)

/** Twelve bars of monthly savings rate, with the target as a line when one is set. Negative months show no bar. */
@Composable
internal fun SavingsRateCard(status: FiStatus, settings: FiSettings) {
    val locale = currentLocale()
    val fmt = remember(locale) { Fmt.dateFormat("MMMMM", locale) }
    val spokenFmt = remember(locale) { Fmt.dateFormat("MMMM yyyy", locale) }
    val color = LocalFinanceColors.current.transfer
    val grid = MaterialTheme.colorScheme.outlineVariant
    val target = settings.savingsRateTarget
    val noIncome = stringResource(R.string.fi_no_income)
    SectionCard(title = stringResource(R.string.fi_savings_rate), icon = Icons.Filled.Savings,
        info = { Text(stringResource(R.string.fi_savings_rate_helper)) }) {
        val maxTenths = (status.savingsRates.mapNotNull { it.rateTenths }.maxOrNull() ?: 0L)
            .coerceAtLeast((target ?: 0) * 10L).coerceIn(100L, 1000L)
        val barArea = 90.dp
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(barArea), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                status.savingsRates.forEach { pt ->
                    val rate = pt.rateTenths
                    val spoken = pt.month.format(spokenFmt) + ": " + (rate?.let { tenths(it, locale) } ?: noIncome)
                    Box(
                        Modifier.weight(1f).height(barArea).clearAndSetSemantics { contentDescription = spoken },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        val fraction = ((rate ?: 0L).coerceIn(0L, maxTenths).toFloat() / maxTenths)
                        if (fraction > 0f) {
                            Box(
                                Modifier.width(12.dp).height(barArea * fraction).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                    .background(if (pt.inProgress) color.copy(alpha = 0.45f) else color),
                            )
                        }
                    }
                }
            }
            if (target != null) {
                val offset = barArea * (1f - (target * 10f / maxTenths).coerceIn(0f, 1f))
                Box(Modifier.fillMaxWidth().padding(top = offset).height(2.dp).background(MaterialTheme.colorScheme.onSurfaceVariant))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(grid))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            status.savingsRates.forEach { pt ->
                Text(pt.month.format(fmt), Modifier.weight(1f).clearAndSetSemantics { },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Spacer(Modifier.height(8.dp))
        status.averageSavingsRateTenths?.let { Text(stringResource(R.string.fi_avg_rate, tenths(it, locale)), style = MaterialTheme.typography.bodyMedium) }
        target?.let {
            Text(stringResource(R.string.fi_target_rate, wholePercent(it, locale)) + " · " + stringResource(R.string.fi_target_line),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Multiplier, assumed real return and savings-rate target, each with − and + like the budget month start day. */
@Composable
private fun FiSettingsCard(vm: MainViewModel, state: AppState.Ready) {
    val locale = currentLocale()
    val s = state.settings
    fun save(multiplier: Int = s.fiMultiplier, bps: Int = s.fiRealReturnBps, target: Int = s.savingsRateTarget) =
        vm.setFiSettings(multiplier, bps, target)
    var editing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.fi_settings)
    SectionCard(title = title, icon = Icons.Filled.Tune, action = stringResource(R.string.edit), onAction = { editing = true }) {
        Text(stringResource(R.string.fi_multiplier, s.fiMultiplier), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.fi_return, tenths(s.fiRealReturnBps / 10L, locale)), style = MaterialTheme.typography.bodyMedium)
        Text(if (s.savingsRateTarget == 0) stringResource(R.string.fi_target_none)
            else stringResource(R.string.fi_target, wholePercent(s.savingsRateTarget, locale)), style = MaterialTheme.typography.bodyMedium)
    }
    if (editing) DetailsSheet(title, onDismiss = { editing = false }) {
        Stepper(
            stringResource(R.string.fi_multiplier, s.fiMultiplier),
            stringResource(R.string.fi_multiplier_less), s.fiMultiplier > FiSettings.MULTIPLIERS.first, { save(multiplier = s.fiMultiplier - 1) },
            stringResource(R.string.fi_multiplier_more), s.fiMultiplier < FiSettings.MULTIPLIERS.last, { save(multiplier = s.fiMultiplier + 1) },
        )
        Stepper(
            stringResource(R.string.fi_return, tenths(s.fiRealReturnBps / 10L, locale)),
            stringResource(R.string.fi_return_less), s.fiRealReturnBps > FiSettings.REAL_RETURNS_BPS.first, { save(bps = s.fiRealReturnBps - 50) },
            stringResource(R.string.fi_return_more), s.fiRealReturnBps < FiSettings.REAL_RETURNS_BPS.last, { save(bps = s.fiRealReturnBps + 50) },
        )
        Stepper(
            if (s.savingsRateTarget == 0) stringResource(R.string.fi_target_none)
            else stringResource(R.string.fi_target, wholePercent(s.savingsRateTarget, locale)),
            stringResource(R.string.fi_target_less), s.savingsRateTarget > 0, { save(target = s.savingsRateTarget - 5) },
            stringResource(R.string.fi_target_more), s.savingsRateTarget < 90, { save(target = s.savingsRateTarget + 5) },
        )
        Muted(stringResource(R.string.fi_settings_hint))
    }
}

@Composable
internal fun Stepper(
    label: String,
    lessLabel: String, canLess: Boolean, onLess: () -> Unit,
    moreLabel: String, canMore: Boolean, onMore: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onLess, enabled = canLess) { Icon(Icons.Filled.Remove, contentDescription = lessLabel) }
        IconButton(onClick = onMore, enabled = canMore) { Icon(Icons.Filled.Add, contentDescription = moreLabel) }
    }
}

/** "12.5%" from tenths of a percent. */
private fun tenths(value: Long, locale: Locale): String = NumberFormat.getPercentInstance(locale).apply {
    minimumFractionDigits = 0
    maximumFractionDigits = 1
}.format(value / 1000.0)

private fun wholePercent(value: Int, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(value / 100.0)
