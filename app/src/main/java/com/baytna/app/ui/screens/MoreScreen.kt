package com.baytna.app.ui.screens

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
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard

@Composable
fun MoreScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard(title = stringResource(R.string.sync_and_backup)) {
                val linked = state.settings.linkedHouseholdId == state.snapshot.household.id
                Text(
                    when {
                        !linked -> stringResource(R.string.sync_off, state.pendingSync)
                        state.pendingSync > 0 -> stringResource(R.string.sync_waiting, state.pendingSync)
                        else -> stringResource(R.string.sync_up_to_date)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                NavRow(Icons.Filled.Cloud, stringResource(R.string.cloud_title)) { nav.navigate("cloud") }
                NavRow(Icons.Filled.Backup, stringResource(R.string.data_title)) { nav.navigate("data") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_month)) {
                NavRow(Icons.Filled.Payments, stringResource(R.string.salary_title)) { nav.navigate("salary-day") }
                NavRow(Icons.Filled.Timeline, stringResource(R.string.forecast_title)) { nav.navigate("forecast") }
                NavRow(Icons.Filled.Sms, stringResource(R.string.captured_title)) { nav.navigate("captured") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_bills)) {
                NavRow(Icons.Filled.Autorenew, stringResource(R.string.recurring)) { nav.navigate("recurring") }
                NavRow(Icons.Filled.Subscriptions, stringResource(R.string.subscriptions)) { nav.navigate("subscriptions") }
                NavRow(Icons.Filled.DateRange, stringResource(R.string.yearly_title)) { nav.navigate("yearly") }
                NavRow(Icons.Filled.Handshake, stringResource(R.string.debts_title)) { nav.navigate("debts") }
                NavRow(Icons.Filled.Groups, stringResource(R.string.gameya_title)) { nav.navigate("gameyas") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_savings)) {
                NavRow(Icons.Filled.PieChart, stringResource(R.string.plan_title)) { nav.navigate("savings-plan") }
                NavRow(Icons.Filled.Savings, stringResource(R.string.savings_goals)) { nav.navigate("savings") }
                NavRow(Icons.AutoMirrored.Filled.TrendingUp, stringResource(R.string.investments_title)) { nav.navigate("investments") }
                NavRow(Icons.Filled.Flag, stringResource(R.string.fi_title)) { nav.navigate("freedom") }
                NavRow(Icons.Filled.CurrencyExchange, stringResource(R.string.rates_title)) { nav.navigate("rates") }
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
                NavRow(Icons.Filled.AccountBalanceWallet, stringResource(R.string.accounts)) { nav.navigate("accounts") }
                NavRow(Icons.Filled.Category, stringResource(R.string.categories)) { nav.navigate("categories") }
                NavRow(Icons.Filled.Group, stringResource(R.string.members)) { nav.navigate("members") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_app)) {
                NavRow(Icons.Filled.Settings, stringResource(R.string.settings_title)) { nav.navigate("settings") }
                NavRow(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.tour_title)) { nav.navigate("tour") }
                Text(stringResource(R.string.tour_more_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Text(stringResource(R.string.about_line), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun NavRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
