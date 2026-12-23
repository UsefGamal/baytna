package com.baytna.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.LocalHideAmounts
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.colorValue
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.displayName
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.app.ui.warningColor
import com.baytna.domain.finance.AdvancedInsightsCalculator
import com.baytna.domain.finance.BudgetInsights
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.MonthReviewCalculator
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SavingsGoalInsightsCalculator
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import kotlinx.coroutines.launch
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

private enum class ReviewPage { HEADLINE, CATEGORIES, BUDGET, DAYS, GOALS }

/**
 * Month in review: a short story of the budget month, one idea per page, opened from the recap notification or
 * from Insights. Pages without data (no budget, no goals) are left out rather than shown empty.
 */
@Composable
fun MonthReviewScreen(vm: MainViewModel, state: AppState.Ready, monthArg: String, nav: NavController) {
    val snapshot = state.snapshot
    val starts = state.monthStarts
    val month = remember(monthArg) { runCatching { YearMonth.parse(monthArg) }.getOrElse { YearMonth.now(CAIRO).minusMonths(1) } }
    val period = remember(month, starts) { Period.month(month, starts) }
    val today = LocalDate.now(CAIRO)
    val all = remember(snapshot, month, starts) {
        AdvancedInsightsCalculator.build(snapshot.spendableLedger, month, starts, System.currentTimeMillis(),
            snapshot.members.map { it.id }, savingsAccountIds = snapshot.savingsAccountIds)
    }
    val averages = remember(all, month) { MonthReviewCalculator.averages(all.trend, month) }
    val days = remember(snapshot, period) { MonthReviewCalculator.days(snapshot.spendableLedger, period, today) }
    val report by produceState<com.baytna.domain.finance.BudgetReport?>(null, snapshot, month) {
        value = vm.repo.budgetWithAllocations(snapshot.household.id, month)?.let { (b, a) ->
            BudgetMath.report(Money(b.planningIncomeMinor), a.map { it.toAllocation() },
                CashFlowCalculator.spendingByCategory(snapshot.spendableLedgerIn(period)))
        }
    }
    val planning by vm.planning.collectAsState()
    val holdings by vm.holdings.collectAsState()
    val goals = remember(planning, snapshot, period, holdings) {
        if (planning.goals.isEmpty()) null
        else SavingsGoalInsightsCalculator.build(
            planning.goalInputs(snapshot.ledger, accountGains(holdings, snapshot.rates, com.baytna.app.data.repo.stockPrices(snapshot.autoPriceRows))),
            period.startDate, period.endDateInclusive, today, starts,
        )
    }
    val pages = buildList {
        add(ReviewPage.HEADLINE)
        if (all.categoryTrends.rows.any { it.current.isPositive }) add(ReviewPage.CATEGORIES)
        if (BudgetInsights.hasActiveBudget(report)) add(ReviewPage.BUDGET)
        if (days.days.isNotEmpty()) add(ReviewPage.DAYS)
        if (goals != null) add(ReviewPage.GOALS)
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val layer = rememberGraphicsLayer()
    var asking by remember { mutableStateOf(false) }
    var includeAmounts by rememberSaveable { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    val shareTitle = stringResource(R.string.review_share)
    LaunchedEffect(capturing) {
        if (!capturing) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val bitmap = layer.toImageBitmap().asAndroidBitmap()
        capturing = false
        shareImage(context, bitmap, shareTitle)
    }
    val locale = currentLocale()
    val background = MaterialTheme.colorScheme.surface

    Column(Modifier.fillMaxSize().background(background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            pages.indices.forEach { i ->
                Box(Modifier.weight(1f).height(4.dp).background(
                    if (i <= pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    RoundedCornerShape(2.dp)))
            }
            Spacer(Modifier.width(8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.review_title, Fmt.monthTitle(month, locale)), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { asking = true }) { Icon(Icons.Filled.Share, stringResource(R.string.review_share)) }
            IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
        }
        val hide = LocalHideAmounts.current || (capturing && !includeAmounts)
        Box(
            Modifier.weight(1f).fillMaxWidth().drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            }.background(background),
        ) {
            CompositionLocalProvider(LocalHideAmounts provides hide) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (pages[index]) {
                            ReviewPage.HEADLINE -> HeadlinePage(all.summary.income, all.summary.expenses, all.summary.netSavingsMovement, averages)
                            ReviewPage.CATEGORIES -> CategoriesPage(state, all.categoryTrends)
                            ReviewPage.BUDGET -> report?.let { BudgetPage(state, it) }
                            ReviewPage.DAYS -> DaysPage(days, locale)
                            ReviewPage.GOALS -> goals?.let { g ->
                                Text(stringResource(R.string.review_goals_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                SavingsGoalsCard(g, planning.goals.associate { it.id to it.name }) { id -> nav.navigate("goal/$id") }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                enabled = pager.currentPage > 0, modifier = Modifier.weight(1f).height(48.dp),
            ) { Text(stringResource(R.string.review_back)) }
            val last = pager.currentPage == pages.lastIndex
            Button(
                onClick = { if (last) nav.popBackStack() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                modifier = Modifier.weight(2f).height(48.dp),
            ) { Text(stringResource(if (last) R.string.review_done else R.string.review_next)) }
        }
    }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.review_share_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.review_share_body), style = MaterialTheme.typography.bodyMedium)
                    SwitchRow(stringResource(R.string.review_share_amounts), includeAmounts, onCheckedChange = { includeAmounts = it })
                }
            },
            confirmButton = { TextButton(onClick = { asking = false; capturing = true }) { Text(stringResource(R.string.review_share)) } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun shareImage(context: Context, bitmap: android.graphics.Bitmap, title: String) {
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "month-review.png")
    file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".receipts", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun HeadlinePage(income: Money, expenses: Money, saved: Money, avg: com.baytna.domain.finance.MonthAverages?) {
    val finance = LocalFinanceColors.current
    val change = avg?.let { MonthReviewCalculator.changePercent(expenses, it.expenses) }
    val headline = when {
        change == null -> stringResource(R.string.review_spent_headline, money(expenses))
        change <= -3 -> stringResource(R.string.review_spent_below, -change)
        change >= 3 -> stringResource(R.string.review_spent_above, change)
        else -> stringResource(R.string.review_spent_same)
    }
    Text(headline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    val bars = listOf(
        Triple(stringResource(R.string.income), income to avg?.income, finance.income),
        Triple(stringResource(R.string.expenses), expenses to avg?.expenses, finance.warning),
        Triple(stringResource(R.string.review_saved), saved to avg?.savedNet, MaterialTheme.colorScheme.primary),
    )
    val top = bars.maxOf { (_, v, _) -> maxOf(v.first.minor, v.second?.minor ?: 0L) }.coerceAtLeast(1)
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().height(240.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { (label, values, color) ->
            val (value, average) = values
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val grown = animatedFraction(value.minor.coerceAtLeast(0).toFloat() / top)
                Canvas(Modifier.fillMaxWidth().height(170.dp)) {
                    val h = size.height * grown
                    drawRoundRect(color, topLeft = Offset(0f, size.height - h), size = Size(size.width, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()))
                    average?.let {
                        val y = size.height - size.height * (it.minor.coerceAtLeast(0).toFloat() / top)
                        drawLine(ink, Offset(-4.dp.toPx(), y), Offset(size.width + 4.dp.toPx(), y), strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(money(value), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
    if (avg != null) {
        Text(stringResource(R.string.review_average_hint, avg.months), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CategoriesPage(state: AppState.Ready, trends: com.baytna.domain.finance.CategoryTrends) {
    val rows = trends.rows.filter { it.current.isPositive }.sortedByDescending { it.current.minor }.take(5)
    val top = rows.maxOf { it.current.minor }.coerceAtLeast(1)
    val uncategorized = stringResource(R.string.uncategorized)
    Text(stringResource(R.string.review_where_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    if (trends.hasPreviousData) {
        trends.rows.filter { it.previous.isPositive || it.current.isPositive }.maxByOrNull { kotlin.math.abs(it.difference.minor) }
            ?.takeIf { it.difference.minor != 0L }?.let { mover ->
                val name = mover.categoryId?.let { state.snapshot.categoriesById[it] }?.displayName() ?: uncategorized
                val text = if (mover.difference.isPositive) stringResource(R.string.review_mover_up, name, money(mover.difference))
                    else stringResource(R.string.review_mover_down, name, money(-mover.difference))
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
    }
    SectionCard {
        rows.forEach { row ->
            val cat = row.categoryId?.let { state.snapshot.categoriesById[it] }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(cat?.displayName() ?: uncategorized, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(money(row.current), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.fillMaxWidth(animatedFraction(row.current.minor.toFloat() / top)).height(8.dp).padding(top = 2.dp)
                .background(cat?.colorValue() ?: MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
            val change = row.changePercent
            Text(
                listOfNotNull(row.share?.let { stringResource(R.string.review_share_of_spending, it) },
                    when {
                        !trends.hasPreviousData -> null
                        change == null -> stringResource(R.string.review_new)
                        change > 0 -> "+" + Fmt.percent(change.toLong(), currentLocale())
                        change < 0 -> "−" + Fmt.percent(-change.toLong(), currentLocale())
                        else -> "±" + Fmt.percent(0, currentLocale())
                    }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BudgetPage(state: AppState.Ready, report: com.baytna.domain.finance.BudgetReport) {
    val finance = LocalFinanceColors.current
    val uncategorized = stringResource(R.string.uncategorized)
    Text(stringResource(R.string.review_budget_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    SectionCard {
        report.lines.filter { it.available.isPositive }.sortedByDescending { it.percentUsed }.forEach { line ->
            val name = line.allocation.categoryId?.let { state.snapshot.categoriesById[it] }?.displayName() ?: uncategorized
            val (label, color) = when (line.warning) {
                BudgetWarning.OVER_100 -> stringResource(R.string.review_budget_over, money(-line.remaining)) to finance.expense
                BudgetWarning.NONE -> stringResource(R.string.review_budget_inside, line.percentUsed) to finance.income
                else -> stringResource(R.string.review_budget_close, line.percentUsed) to finance.warning
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.SemiBold)
            }
            MarkerBar(line.percentUsed / 100f, marker = null, fill = warningColor(line.warning),
                track = MaterialTheme.colorScheme.surfaceContainerHigh, markerColor = Color.Transparent)
            Text(stringResource(R.string.review_budget_amounts, money(line.actual), money(line.available)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DaysPage(days: com.baytna.domain.finance.MonthDays, locale: java.util.Locale) {
    val headline = buildList {
        days.costliestWeekday?.let { add(stringResource(R.string.review_costliest_day, it.getDisplayName(TextStyle.FULL, locale))) }
        add(stringResource(R.string.review_no_spend_days, days.noSpendDays))
    }.joinToString(" ")
    Text(headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    val scale = listOf(0.0f, 0.25f, 0.45f, 0.7f, 1.0f)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val ink = MaterialTheme.colorScheme.onSurface
    val first = days.days.first().date
    val lead = (first.dayOfWeek.value - DayOfWeek.SATURDAY.value + 7) % 7
    val cells: List<com.baytna.domain.finance.DaySpend?> = List(lead) { null } + days.days
    SectionCard(Modifier.clearAndSetSemantics { contentDescription = headline }) {
        Row(Modifier.fillMaxWidth()) {
            (0 until 7).forEach { i ->
                Text(DayOfWeek.SATURDAY.plus(i.toLong()).getDisplayName(TextStyle.SHORT, locale), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val shade = scale[d.level]
                            val fill = if (d.level == 0) Color.Transparent else primary.copy(alpha = 0.15f + 0.85f * shade)
                            Box(
                                Modifier.fillMaxSize().background(fill, RoundedCornerShape(8.dp)).then(
                                    if (d.level == 0) Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(8.dp))
                                    else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (d.level == 0) "✓" else d.date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium,
                                    color = if (d.level >= 3) onPrimary else ink, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.review_less), style = MaterialTheme.typography.labelSmall)
            scale.drop(1).forEach { s -> Box(Modifier.size(width = 16.dp, height = 12.dp).background(primary.copy(alpha = 0.15f + 0.85f * s), RoundedCornerShape(3.dp))) }
            Text(stringResource(R.string.review_more), style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.review_no_spend_key), style = MaterialTheme.typography.labelSmall)
        }
    }
}
