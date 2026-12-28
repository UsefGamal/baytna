package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.AccountEntity
import com.baytna.app.data.db.MemberEntity
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.EmptyWindow
import com.baytna.app.ui.house.MishmishHead
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.house.PortraitWindow
import com.baytna.app.ui.money
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.invest.PriceSource
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.Money
import java.time.LocalDate

/**
 * Family: who lives here, the accounts, Mishmish's switch, then every page that is neither a tab nor on the Roof.
 * What the Roof lists is one row here, so no page is listed twice.
 */
@Composable
fun FamilyScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val planning by vm.planning.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val today = today()

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        item(key = "people") {
            Portraits(snapshot.members, state.me.id, onSettings = { nav.navigate("settings") },
                onMember = { nav.navigate("members") }, onInvite = { nav.navigate("cloud") })
        }
        item(key = "accounts") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GroupTitle(stringResource(R.string.accounts), Modifier.weight(1f))
                    TextButton(onClick = { nav.navigate("accounts") }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.see_all)) }
                }
                val accounts = snapshot.accounts.filter { it.isActive }
                accounts.forEachIndexed { i, a ->
                    BalanceRow(snapshot, a, today, last = i == accounts.lastIndex) { nav.navigate(Routes.account(a.id)) }
                }
            }
        }
        item(key = "cat") { CatSwitch(state.settings.catQuestions) { vm.setCatQuestions(it) } }
        item(key = "money") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                GroupTitle(stringResource(R.string.family_money), Modifier.padding(bottom = 4.dp))
                FactRow(Ph.House, stringResource(R.string.family_rooms), null) { nav.navigateTabRoute("budgets") }
                val waiting = planning.dueBy(today.plusDays(3)).size + unpaidRounds(extras, today) +
                    extras.debts.count { extras.debtStatus(it, today).overdue }
                FactRow(Ph.Plant, stringResource(R.string.family_roof),
                    if (waiting > 0) stringResource(R.string.more_due, waiting) else null, waiting = waiting > 0) { nav.navigateTabRoute("savings") }
                FactRow(Ph.ChartBar, stringResource(R.string.reports), null) { nav.navigate("reports") }
                FactRow(Ph.ChartPie, stringResource(R.string.tab_insights), null) { nav.navigateTabRoute("insights") }
                FactRow(Ph.Money, stringResource(R.string.salary_title), null) { nav.navigate("salary-day") }
                FactRow(Ph.ChartLine, stringResource(R.string.forecast_title), null) { nav.navigate("forecast") }
                val drafts = extras.drafts.size
                FactRow(Ph.ChatText, stringResource(R.string.captured_title),
                    if (drafts > 0) stringResource(R.string.more_to_review, drafts) else null, waiting = drafts > 0) { nav.navigate("captured") }
                FactRow(Ph.Repeat, stringResource(R.string.subscriptions), null) { nav.navigate("subscriptions") }
                val oldPrices = snapshot.prices.count { it.source == PriceSource.AUTO && it.stale }
                FactRow(Ph.CurrencyCircleDollar, stringResource(R.string.rates_title),
                    if (oldPrices > 0) stringResource(R.string.more_old, oldPrices) else null, waiting = oldPrices > 0) { nav.navigate("rates") }
                FactRow(Ph.Flag, stringResource(R.string.fi_title), null, last = true) { nav.navigate("freedom") }
            }
        }
        item(key = "house") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
                GroupTitle(stringResource(R.string.household), Modifier.padding(bottom = 4.dp))
                FactRow(Ph.SquaresFour, stringResource(R.string.categories), null) { nav.navigate("categories") }
                FactRow(Ph.ClockCounterClockwise, stringResource(R.string.activity), null) { nav.navigate("activity") }
                val linked = state.settings.linkedHouseholdId == snapshot.household.id
                FactRow(Ph.Cloud, stringResource(R.string.cloud_title), when {
                    !linked -> stringResource(R.string.state_off)
                    state.pendingSync > 0 -> stringResource(R.string.sync_waiting, state.pendingSync)
                    else -> stringResource(R.string.sync_up_to_date)
                }) { nav.navigate("cloud") }
                FactRow(Ph.FloppyDisk, stringResource(R.string.data_title), null) { nav.navigate("data") }
                FactRow(Ph.Question, stringResource(R.string.tour_title), null, last = true) { nav.navigate("tour") }
                Spacer(Modifier.height(12.dp))
                Muted(stringResource(R.string.about_line))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val PortraitWidth = 92.dp

/** The members at their windows, and an unbuilt window to invite the next one. A large family scrolls sideways. */
@Composable
private fun Portraits(members: List<MemberEntity>, meId: String, onSettings: () -> Unit, onMember: () -> Unit, onInvite: () -> Unit) {
    val house = LocalHouseColors.current
    Column(Modifier.fillMaxWidth().background(house.wall).padding(bottom = 16.dp)) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.family_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = house.onWall)
            IconButton(onClick = onSettings) { Icon(Ph.GearSix, stringResource(R.string.settings_title), Modifier.size(28.dp), tint = house.onWall) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth).padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            ) {
                members.forEachIndexed { i, m ->
                    Column(
                        Modifier.width(PortraitWidth).clickable(onClickLabel = stringResource(R.string.members), role = Role.Button, onClick = onMember),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PortraitWindow(m.displayName, i, Modifier.fillMaxWidth().clearAndSetSemantics { })
                        PortraitName(m.displayName)
                        if (m.id == meId) {
                            Text(stringResource(R.string.this_phone), color = house.onWall, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                }
                val label = stringResource(R.string.family_invite_label)
                Column(
                    Modifier.width(PortraitWidth).clickable(role = Role.Button, onClick = onInvite).clearAndSetSemantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EmptyWindow(Ph.Plus, house.onWall, Modifier.fillMaxWidth())
                    PortraitName(stringResource(R.string.invite))
                }
            }
        }
    }
}

@Composable
private fun PortraitName(name: String) {
    Text(name, Modifier.padding(top = 6.dp), color = LocalHouseColors.current.onWall, style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** What a balance row says: a credit card that owes shows the amount owed, without a minus. */
internal data class BalanceFact(val amount: Money, val owed: Boolean)

internal fun balanceFact(type: AccountType, balance: Money): BalanceFact =
    if (type == AccountType.CREDIT_CARD && balance.isNegative) BalanceFact(-balance, owed = true) else BalanceFact(balance, owed = false)

/** One account and its own balance. Balances are never added up. */
@Composable
private fun BalanceRow(snapshot: HouseholdSnapshot, account: AccountEntity, today: LocalDate, last: Boolean, onOpen: () -> Unit) {
    val fact = balanceFact(account.type, snapshot.balances[account.id] ?: Money.ZERO)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open_account), role = Role.Button, onClick = onOpen)
            .heightIn(min = 52.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(accountIcon(account.type), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(if (fact.owed) stringResource(R.string.family_owed, account.name) else account.name,
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val status = snapshot.cardStatus(account, today)
            if (status != null && (status.statementDue.isPositive || status.isOverdue)) {
                Text(dueLabel(status), style = MaterialTheme.typography.bodySmall, color = dueColor(status), fontWeight = FontWeight.Medium)
            }
        }
        Text(money(fact.amount, currency = account.currency, whole = true), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = if (fact.amount.isNegative) LocalFinanceColors.current.expense else MaterialTheme.colorScheme.onSurface)
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Mishmish's own switch. Off, he sleeps, and Home only says how many things are waiting. */
@Composable
private fun CatSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val house = LocalHouseColors.current
    // At night the page is the sky itself, so the card takes the next tone to stay visible.
    val card = if (house.sky == MaterialTheme.colorScheme.background) house.skyline else house.sky
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange).heightIn(min = 84.dp).padding(start = 14.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MishmishHead(if (on) CatMood.HAPPY else CatMood.ASLEEP, Modifier.align(Alignment.Bottom).width(76.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(stringResource(R.string.cat_setting), color = house.onSky, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(if (on) R.string.cat_setting_short else R.string.cat_setting_off), color = house.onSky, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = on, onCheckedChange = null)
    }
}
