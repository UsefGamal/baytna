package com.baytna.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.WavingHand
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

/** The few things worth knowing on day one. Everything else is explained on its own page, behind the "i". */
val tourSteps: List<TourStep> = listOf(
    TourStep(Icons.Filled.WavingHand, R.string.tour_welcome_title, R.string.tour_welcome_body),
    TourStep(Icons.Filled.Home, R.string.tour_home_title, R.string.tour_home_body, "home"),
    TourStep(Icons.Filled.Add, R.string.tour_add_title, R.string.tour_add_body, Routes.editTransaction()),
    TourStep(Icons.Filled.PieChart, R.string.tour_budgets_title, R.string.tour_budgets_body, "budgets"),
    TourStep(Icons.Filled.MoreHoriz, R.string.tour_more_title, R.string.tour_more_body, "more"),
    TourStep(Icons.Filled.Cloud, R.string.tour_cloud_title, R.string.tour_cloud_body, "cloud"),
)

/**
 * Full-screen, swipeable introduction. Shown once after setup and replayable from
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
