package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.baytna.app.R
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.domain.finance.WeekSummary
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * Saturday-to-Monday card on Home: last week against a usual week, and spending per day. It answers "am I on
 * pace?" while there is still a whole week ahead to act on it.
 */
@Composable
fun WeekCheckInCard(summary: WeekSummary, partial: Boolean = false) {
    val locale = currentLocale()
    val onCard = MaterialTheme.colorScheme.onPrimary
    val soft = onCard.copy(alpha = 0.82f)
    val fmt = DateTimeFormatter.ofPattern("d MMM", locale)
    val range = fmt.format(summary.week.startDate) + " – " + fmt.format(summary.week.endDateInclusive)
    SectionCard(container = MaterialTheme.colorScheme.primary) {
        Text(stringResource(R.string.week_check_in_range, range), style = MaterialTheme.typography.labelLarge, color = soft)
        Spacer(Modifier.height(4.dp))
        if (!summary.hasEntries) {
            Text(stringResource(if (partial) R.string.week_no_entries_yet else R.string.week_no_entries), style = MaterialTheme.typography.titleMedium, color = onCard)
            return@SectionCard
        }
        // A week still in progress is not compared yet: half a week is always "under" a usual one.
        val diff = if (partial) null else summary.underUsual
        val headline = when {
            diff == null -> stringResource(R.string.week_spent, money(summary.spent))
            diff.minor >= 0 -> stringResource(R.string.week_under_usual, money(diff))
            else -> stringResource(R.string.week_over_usual, money(-diff))
        }
        Text(headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = onCard)
        summary.usualWeek?.let { usual ->
            Spacer(Modifier.height(10.dp))
            val top = maxOf(usual.minor, summary.spent.minor).coerceAtLeast(1)
            MarkerBar(
                fraction = summary.spent.minor.toFloat() / top,
                marker = usual.minor.toFloat() / top,
                fill = onCard.copy(alpha = 0.9f), track = onCard.copy(alpha = 0.22f), markerColor = onCard,
            )
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.week_spent_label, money(summary.spent)), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = soft)
                Text(stringResource(R.string.week_usual_label, money(usual)), style = MaterialTheme.typography.bodySmall, color = soft)
            }
        }
        Spacer(Modifier.height(12.dp))
        DayColumns(summary, onCard, soft, locale)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.week_logged_days, summary.loggedDays), style = MaterialTheme.typography.bodySmall, color = soft)
    }
}

@Composable
private fun DayColumns(summary: WeekSummary, onCard: Color, soft: Color, locale: java.util.Locale) {
    val days = (0 until 7).map { summary.week.startDate.plusDays(it.toLong()).dayOfWeek }
    val max = summary.daily.maxOf { it.minor }.coerceAtLeast(1)
    val peak = summary.peakDay
    val description = peak?.let { stringResource(R.string.week_bars_description, days[it].getDisplayName(TextStyle.FULL, locale)) } ?: ""
    Row(
        Modifier.fillMaxWidth().height(72.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEachIndexed { i, day ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                val value = summary.daily[i].minor.coerceAtLeast(0)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (value > 0) {
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight(animatedFraction(value.toFloat() / max))
                                .background(if (i == peak) onCard else onCard.copy(alpha = 0.55f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp)),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(day.getDisplayName(TextStyle.SHORT, locale), style = MaterialTheme.typography.labelSmall, color = soft, maxLines = 1)
            }
        }
    }
}

/** A bar filled to [fraction] with a thin upright line at [marker] (a usual week, or where pace says you'd be today). */
@Composable
fun MarkerBar(fraction: Float, marker: Float?, fill: Color, track: Color, markerColor: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    val grown = animatedFraction(fraction)
    Layout(
        content = {
            Box(Modifier.fillMaxWidth().height(10.dp).background(track, shape))
            Box(Modifier.fillMaxWidth(grown).height(10.dp).background(fill, shape))
            Box(Modifier.width(3.dp).height(18.dp).background(markerColor, RoundedCornerShape(2.dp)))
        },
        modifier = modifier.fillMaxWidth().height(18.dp),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(w, placeables[2].height) {
            placeables[0].placeRelative(0, 4)
            placeables[1].placeRelative(0, 4)
            if (marker != null) {
                val x = (marker.coerceIn(0f, 1f) * w).toInt() - placeables[2].width / 2
                placeables[2].placeRelative(x.coerceIn(0, w - placeables[2].width), 0)
            }
        }
    }
}
