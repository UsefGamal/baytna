package com.baytna.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.Tone
import com.baytna.domain.invest.PriceSource
import com.baytna.domain.planning.Gameyas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.plan
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard

/** Everything that is not a tab: the most used pages as tiles, then the rest in groups. Rows say what is waiting there. */
@Composable
fun MoreScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val holdings by vm.holdings.collectAsStateWithLifecycle()
    val today = today()
    val due = planning.dueBy(today.plusDays(3)).size
    val nextCost = remember(planning, state.monthStarts, today) {
        planning.yearlyPlan(today, state.monthStarts).costs.minByOrNull { it.dueDate }
    }
    val lateDebts = extras.debts.count { extras.debtStatus(it, today).overdue }
    val unpaidRounds = extras.gameyas.sumOf { g ->
        runCatching { Gameyas.status(g.plan(), Gameyas.decodeRounds(g.paidRounds), g.payoutReceived, today).unpaidDue.size }.getOrDefault(0)
    }
    val oldPrices = state.snapshot.prices.count { it.source == PriceSource.AUTO && it.stale }
    val accounts = state.snapshot.accounts.count { it.isActive }
    val invested = holdings.count { it.closedAt == null }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TileRow {
                    NavTile(Icons.Filled.Autorenew, stringResource(R.string.recurring),
                        if (due > 0) stringResource(R.string.more_due, due) else stringResource(R.string.more_none_due),
                        if (due > 0) Tone.WARN else Tone.NEUTRAL) { nav.navigate("recurring") }
                    NavTile(Icons.Filled.AccountBalanceWallet, stringResource(R.string.accounts),
                        countText(accounts)) { nav.navigate("accounts") }
                }
                TileRow {
                    NavTile(Icons.Filled.Savings, stringResource(R.string.savings_goals),
                        countText(planning.goals.size)) { nav.navigate("savings") }
                    NavTile(Icons.AutoMirrored.Filled.TrendingUp, stringResource(R.string.investments_title),
                        countText(invested)) { nav.navigate("investments") }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_month)) {
                NavRow(Ph.ChartBar, stringResource(R.string.tab_budgets)) { nav.navigateTabRoute("budgets") }
                NavRow(Icons.Filled.Payments, stringResource(R.string.salary_title)) { nav.navigate("salary-day") }
                NavRow(Icons.Filled.Timeline, stringResource(R.string.forecast_title)) { nav.navigate("forecast") }
                NavRow(Icons.Filled.Sms, stringResource(R.string.captured_title),
                    tag = extras.drafts.size.takeIf { it > 0 }?.let { stringResource(R.string.more_to_review, it) }) { nav.navigate("captured") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_bills)) {
                NavRow(Icons.Filled.Subscriptions, stringResource(R.string.subscriptions)) { nav.navigate("subscriptions") }
                NavRow(Icons.Filled.DateRange, stringResource(R.string.yearly_title),
                    fact = nextCost?.let { c ->
                        stringResource(R.string.more_next, planning.yearlyCosts.firstOrNull { it.id == c.id }?.name.orEmpty(), dateText(c.dueDate))
                    },
                    tag = if (nextCost?.isDue == true) stringResource(R.string.yearly_tag_due) else null) { nav.navigate("yearly") }
                NavRow(Icons.Filled.Handshake, stringResource(R.string.debts_title),
                    tag = lateDebts.takeIf { it > 0 }?.let { stringResource(R.string.more_late, it) }, tone = Tone.BAD) { nav.navigate("debts") }
                NavRow(Icons.Filled.Groups, stringResource(R.string.gameya_title),
                    tag = unpaidRounds.takeIf { it > 0 }?.let { stringResource(R.string.more_due, it) }) { nav.navigate("gameyas") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_savings)) {
                NavRow(Icons.Filled.PieChart, stringResource(R.string.plan_title)) { nav.navigate("savings-plan") }
                NavRow(Icons.Filled.Flag, stringResource(R.string.fi_title)) { nav.navigate("freedom") }
                NavRow(Icons.Filled.CurrencyExchange, stringResource(R.string.rates_title),
                    tag = oldPrices.takeIf { it > 0 }?.let { stringResource(R.string.more_old, it) }) { nav.navigate("rates") }
                NavRow(Icons.Filled.VolunteerActivism, stringResource(R.string.zakat_title)) { nav.navigate("zakat") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.records)) {
                NavRow(Icons.Filled.Assessment, stringResource(R.string.reports)) { nav.navigate("reports") }
                NavRow(Icons.Filled.History, stringResource(R.string.activity)) { nav.navigate("activity") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.household)) {
                NavRow(Icons.Filled.Category, stringResource(R.string.categories)) { nav.navigate("categories") }
                NavRow(Icons.Filled.Group, stringResource(R.string.members),
                    fact = state.snapshot.members.joinToString(" · ") { it.displayName }) { nav.navigate("members") }
            }
        }
        item {
            val linked = state.settings.linkedHouseholdId == state.snapshot.household.id
            SectionCard(title = stringResource(R.string.more_app)) {
                NavRow(Icons.Filled.Settings, stringResource(R.string.settings_title)) { nav.navigate("settings") }
                NavRow(
                    Icons.Filled.Cloud, stringResource(R.string.cloud_title),
                    fact = if (linked && state.pendingSync > 0) stringResource(R.string.sync_waiting, state.pendingSync) else null,
                    tag = when {
                        !linked -> stringResource(R.string.state_off)
                        state.pendingSync > 0 -> null
                        else -> stringResource(R.string.sync_up_to_date)
                    },
                    tone = if (linked) Tone.GOOD else Tone.NEUTRAL,
                ) { nav.navigate("cloud") }
                NavRow(Icons.Filled.Backup, stringResource(R.string.data_title)) { nav.navigate("data") }
                NavRow(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.tour_title)) { nav.navigate("tour") }
            }
        }
        item {
            Text(stringResource(R.string.about_line), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun countText(n: Int): String = if (n == 0) stringResource(R.string.more_none_yet) else stringResource(R.string.more_count, n)

/** Two tiles of the same height, however their text wraps. */
@Composable
private fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun RowScope.NavTile(icon: ImageVector, label: String, fact: String, tone: Tone = Tone.NEUTRAL, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.weight(1f).fillMaxHeight(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (tone == Tone.NEUTRAL) Muted(fact) else StatusTag(fact, tone)
        }
    }
}

/** A row that opens a page. [fact] is a line under the name; [tag] is a short state below it, so long names never wrap. */
@Composable
internal fun NavRow(icon: ImageVector, label: String, fact: String? = null, tag: String? = null, tone: Tone = Tone.WARN, onClick: () -> Unit) {
    val line: (@Composable () -> Unit)? = if (fact == null && tag == null) null else {
        {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (fact != null) Text(fact)
                if (tag != null) StatusTag(tag, tone)
            }
        }
    }
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = line,
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
