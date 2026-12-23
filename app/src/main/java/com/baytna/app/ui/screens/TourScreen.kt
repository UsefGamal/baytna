package com.baytna.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.baytna.app.R
import com.baytna.app.ui.Routes
import kotlinx.coroutines.launch

/** One page of the app tour. [route] is where "Show me" goes; null when there is nothing to open. */
data class TourStep(val icon: ImageVector, val title: Int, val body: Int, val route: String? = null)

/** Every page and setting, in the order a new member meets them. Kept in sync with the More screen. */
val tourSteps: List<TourStep> = listOf(
    TourStep(Icons.Filled.WavingHand, R.string.tour_welcome_title, R.string.tour_welcome_body),
    TourStep(Icons.Filled.Tab, R.string.tour_tabs_title, R.string.tour_tabs_body),
    TourStep(Icons.Filled.Home, R.string.tour_home_title, R.string.tour_home_body, "home"),
    TourStep(Icons.Filled.VisibilityOff, R.string.tour_hide_title, R.string.tour_hide_body, "home"),
    TourStep(Icons.Filled.Add, R.string.tour_add_title, R.string.tour_add_body, Routes.editTransaction()),
    TourStep(Icons.AutoMirrored.Filled.CallSplit, R.string.tour_split_title, R.string.tour_split_body, Routes.editTransaction()),
    TourStep(Icons.Filled.PhotoCamera, R.string.tour_receipts_title, R.string.tour_receipts_body, Routes.editTransaction()),
    TourStep(Icons.AutoMirrored.Filled.ReceiptLong, R.string.tour_tx_title, R.string.tour_tx_body, "transactions"),
    TourStep(Icons.Filled.PieChart, R.string.tour_budgets_title, R.string.tour_budgets_body, "budgets"),
    TourStep(Icons.Filled.Insights, R.string.tour_insights_title, R.string.tour_insights_body, "insights"),
    TourStep(Icons.Filled.Assessment, R.string.tour_reports_title, R.string.tour_reports_body, "reports"),
    TourStep(Icons.Filled.AccountBalanceWallet, R.string.tour_accounts_title, R.string.tour_accounts_body, "accounts"),
    TourStep(Icons.Filled.CurrencyExchange, R.string.tour_fx_title, R.string.tour_fx_body, "rates"),
    TourStep(Icons.Filled.Autorenew, R.string.tour_recurring_title, R.string.tour_recurring_body, "recurring"),
    TourStep(Icons.Filled.Savings, R.string.tour_goals_title, R.string.tour_goals_body, "savings"),
    TourStep(Icons.Filled.EventAvailable, R.string.tour_plan_title, R.string.tour_plan_body, "savings-plan"),
    TourStep(Icons.Filled.Handshake, R.string.tour_debts_title, R.string.tour_debts_body, "debts"),
    TourStep(Icons.Filled.Groups, R.string.tour_gameya_title, R.string.tour_gameya_body, "gameyas"),
    TourStep(Icons.Filled.Sms, R.string.tour_capture_title, R.string.tour_capture_body, "captured"),
    TourStep(Icons.Filled.Group, R.string.tour_members_title, R.string.tour_members_body, "members"),
    TourStep(Icons.Filled.Cloud, R.string.tour_cloud_title, R.string.tour_cloud_body, "cloud"),
    TourStep(Icons.Filled.Backup, R.string.tour_data_title, R.string.tour_data_body, "data"),
    TourStep(Icons.Filled.Settings, R.string.tour_settings_title, R.string.tour_settings_body, "settings"),
    TourStep(Icons.Filled.Palette, R.string.tour_theme_title, R.string.tour_theme_body, "settings"),
    TourStep(Icons.Filled.Widgets, R.string.tour_widget_title, R.string.tour_widget_body),
    TourStep(Icons.Filled.CheckCircle, R.string.tour_end_title, R.string.tour_end_body),
)

/**
 * Full-screen, swipeable walk through every page and setting. Shown once after setup and replayable from
 * More > App tour. [onFinish] runs on Skip, Done or back; [onOpen] leaves the tour for a step's screen.
 */
@Composable
fun TourScreen(onFinish: () -> Unit, onOpen: (String) -> Unit) {
    val pager = rememberPagerState { tourSteps.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == tourSteps.lastIndex
    BackHandler {
        if (pager.currentPage > 0) scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } else onFinish()
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tour_step_of, pager.currentPage + 1, tourSteps.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (!last) TextButton(onClick = onFinish) { Text(stringResource(R.string.tour_skip)) }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                val step = tourSteps[page]
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(step.icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(stringResource(step.title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(step.body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    step.route?.let { route ->
                        Spacer(Modifier.height(20.dp))
                        OutlinedButton(onClick = { onOpen(route) }) { Text(stringResource(R.string.tour_open)) }
                    }
                }
            }
            Dots(pager.currentPage, tourSteps.size)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                    enabled = pager.currentPage > 0,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.tour_back)) }
                Button(
                    onClick = { if (last) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (last) R.string.tour_done else R.string.tour_next)) }
            }
        }
    }
}

@Composable
private fun Dots(current: Int, count: Int) {
    val label = stringResource(R.string.tour_step_of, current + 1, count)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).semantics { stateDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { i ->
            Box(
                Modifier.size(if (i == current) 8.dp else 6.dp).background(
                    if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    CircleShape,
                ),
            )
        }
    }
}
