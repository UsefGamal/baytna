package com.baytna.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.plan
import com.baytna.app.data.repo.stockPrices
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.ExtrasState
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.Mishmish
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.emptyPot
import com.baytna.app.ui.house.plant
import com.baytna.app.ui.house.roofView
import com.baytna.app.ui.shortAmount
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.money.Money
import com.baytna.domain.planning.Gameyas
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.LocalDate

/** One pot on the roof: a savings goal, as tall as it is full. */
private data class Pot(val id: String, val name: String, val saved: Money, val percent: Long, val reached: Boolean)

/** Rounds of every gam'eya that are due and not paid yet. */
internal fun unpaidRounds(extras: ExtrasState, today: LocalDate): Int = extras.gameyas.sumOf { g ->
    runCatching { Gameyas.status(g.plan(), Gameyas.decodeRounds(g.paidRounds), g.payoutReceived, today).unpaidDue.size }.getOrDefault(0)
}

/** The Roof: savings goals as plants, then what is put aside, invested, due and owed, one line each. */
@Composable
fun RoofScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val today = today()
    val shares = remember(snapshot.autoPriceRows) { stockPrices(snapshot.autoPriceRows) }
    val pots = remember(planning, holdings, snapshot, today, state.monthStarts) {
        val gains = accountGains(holdings, snapshot.rates, shares)
        planning.goals.map { g ->
            val p = planning.progress(g, today, snapshot.ledger, gains, state.monthStarts)
            Pot(g.id, g.name, p.current, p.percent, p.reached)
        }
    }
    val addGoal = { nav.navigate("new-goal") }

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        item(key = "plants") { RoofGarden(pots, onAdd = addGoal) { nav.navigate("goal/$it") } }
        item(key = "rows") {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                val plan = snapshot.household.savingsPlan
                val moved = remember(snapshot, today, state.monthStarts) {
                    val period = Period.month(budgetMonthOf(today, state.monthStarts), state.monthStarts)
                    CashFlowCalculator.movedToSavings(snapshot.ledgerIn(period), snapshot.savingsAccountIds)
                }
                RoofRow(Ph.PiggyBank, stringResource(R.string.roof_plan),
                    if (plan.isSet) stringResource(R.string.spent_of_limit, shortAmount(moved), shortAmount(plan.monthly)) else stringResource(R.string.more_none_yet),
                ) { nav.navigate("savings-plan") }

                val active = holdings.filter { it.isActiveHolding() }
                val worth = remember(holdings, snapshot) { summarize(holdings, snapshot.rates, shares).total }
                RoofRow(Ph.Coins, stringResource(R.string.investments_title),
                    if (active.isEmpty()) stringResource(R.string.more_none_yet) else shortAmount(worth)) { nav.navigate("investments") }

                val due = planning.dueBy(today.plusDays(3)).size
                RoofRow(Ph.Receipt, stringResource(R.string.roof_bills),
                    if (due > 0) stringResource(R.string.more_due, due) else stringResource(R.string.more_none_due), waiting = due > 0) { nav.navigate("recurring") }

                val cost = remember(planning, state.monthStarts, today) { planning.yearlyPlan(today, state.monthStarts).costs.minByOrNull { it.dueDate } }
                val costName = cost?.let { c -> planning.yearlyCosts.firstOrNull { it.id == c.id }?.name }
                RoofRow(Ph.CalendarDots, stringResource(R.string.yearly_title),
                    if (costName == null) stringResource(R.string.more_none_yet) else stringResource(R.string.roof_next, costName), waiting = cost?.isDue == true) { nav.navigate("yearly") }

                val rounds = unpaidRounds(extras, today)
                RoofRow(Ph.UsersThree, stringResource(R.string.gameya_title), when {
                    rounds > 0 -> stringResource(R.string.more_due, rounds)
                    extras.gameyas.isEmpty() -> stringResource(R.string.more_none_yet)
                    else -> stringResource(R.string.more_none_due)
                }, waiting = rounds > 0) { nav.navigate("gameyas") }

                val debts = extras.debts.map { extras.debtStatus(it, today) }
                val late = debts.count { it.overdue }
                val open = debts.count { !it.settled }
                RoofRow(Ph.Handshake, stringResource(R.string.debts_title), when {
                    late > 0 -> stringResource(R.string.more_late, late)
                    open > 0 -> stringResource(R.string.roof_open, open)
                    else -> stringResource(R.string.more_none_yet)
                }, waiting = late > 0) { nav.navigate("debts") }

                RoofRow(Ph.HandCoins, stringResource(R.string.zakat_title), null, last = true) { nav.navigate("zakat") }
                Spacer(Modifier.height(12.dp))
                Muted(stringResource(R.string.savings_note))
            }
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

private const val ROOF_CELLS = 3
private val PlantArea = 190.dp
private val Sill = 9.dp

/**
 * The evening sky, a pot per goal and Mishmish between them. More than three goals scroll sideways; with fewer, an
 * empty pot waits for the next one.
 */
@Composable
private fun RoofGarden(pots: List<Pot>, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val house = LocalHouseColors.current
    Column(Modifier.fillMaxWidth().background(house.dusk)) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.roof_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = house.onSky)
            IconButton(onClick = onAdd) { Icon(Ph.Plus, stringResource(R.string.add_goal), Modifier.size(24.dp), tint = house.onSky) }
        }
        Text(
            // Goals only: the balances of accounts are never added up.
            if (pots.isEmpty()) stringResource(R.string.roof_empty) else stringResource(R.string.roof_growing, shortAmount(Money(pots.sumOf { it.saved.minor }))),
            Modifier.padding(horizontal = 20.dp), color = house.onSky, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge,
        )
        BoxWithConstraints(Modifier.fillMaxWidth().drawBehind { roofView(house, PlantArea.toPx(), Sill.toPx()) }) {
            val cell = maxOf(maxWidth / ROOF_CELLS, 112.dp)
            val cells = maxOf(pots.size, minOf(pots.size + 1, ROOF_CELLS))
            Box(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)) {
                Row {
                    pots.forEachIndexed { i, pot -> PotCell(pot, i, cell) { onOpen(pot.id) } }
                    if (pots.size < ROOF_CELLS) EmptyPotCell(cell, onAdd)
                }
                val cat = 58.dp
                Mishmish(CatMood.HAPPY, Modifier.offset(x = cell * minOf(cells, 2) - cat / 2, y = PlantArea + 4.dp - cat * (306f / 280f)).width(cat))
            }
        }
    }
}

@Composable
private fun PotCell(pot: Pot, index: Int, width: Dp, onClick: () -> Unit) {
    val house = LocalHouseColors.current
    val grown = animatedFraction(pot.percent / 100f)
    val color = listOf(HouseTokens.Red, HouseTokens.Shutter, HouseTokens.Clay)[index % 3]
    Column(
        Modifier.width(width).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.width(width).height(PlantArea)) { plant(grown, color, flower = pot.reached) }
        Spacer(Modifier.height(Sill))
        Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(pot.name, style = MaterialTheme.typography.labelLarge, color = house.onWall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp))
            Text(shortAmount(pot.saved), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = house.onWall, maxLines = 1,
                softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 18.sp))
            Text(if (pot.reached) stringResource(R.string.goal_reached) else stringResource(R.string.roof_there, Fmt.percent(pot.percent, currentLocale())),
                style = MaterialTheme.typography.labelMedium, color = house.onWall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun EmptyPotCell(width: Dp, onAdd: () -> Unit) {
    val house = LocalHouseColors.current
    Column(Modifier.width(width).clickable(role = Role.Button, onClick = onAdd), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.width(width).height(PlantArea)) { emptyPot() }
        Spacer(Modifier.height(Sill))
        Text(stringResource(R.string.add_goal), Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 14.dp),
            style = MaterialTheme.typography.labelLarge, color = house.onWall, textAlign = TextAlign.Center)
    }
}

/** A page under the roof, with the one thing worth knowing before opening it. [waiting] facts stand out. */
@Composable
private fun RoofRow(icon: ImageVector, label: String, fact: String?, waiting: Boolean = false, last: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (fact != null) {
            Text(fact, Modifier.widthIn(max = 170.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (waiting) FontWeight.SemiBold else FontWeight.Normal,
                color = if (waiting) LocalFinanceColors.current.warning else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
