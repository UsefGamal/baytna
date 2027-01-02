package com.baytna.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baytna.app.R
import com.baytna.app.data.repo.isRecurringTransactionId
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.house.WalkLine
import com.baytna.app.ui.house.WallScene
import com.baytna.app.ui.shortAmount
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.finance.BudgetReport
import com.baytna.domain.finance.SpendingRate
import com.baytna.domain.finance.SpendingRates
import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.time.Period
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The rates of [report]'s limits; payments recorded from Recurring are bills and stay out of the daily amount. */
internal fun spendingRates(report: BudgetReport, entries: List<LedgerEntry>, period: Period, today: LocalDate) =
    SpendingRates(report, entries, period, today) { isRecurringTransactionId(it.id) }

@Composable
internal fun shortDay(date: LocalDate): String = Fmt.dateFormat("d MMM", currentLocale()).format(date)

/** Mishmish on the wall, and the same in words: when the money ends, and the daily amount that reaches the door. */
@Composable
internal fun SpendingWall(rate: SpendingRate, period: Period, today: LocalDate) {
    val length = ChronoUnit.DAYS.between(period.startDate, period.endDateInclusive).toFloat().coerceAtLeast(1f)
    fun part(day: LocalDate) = ChronoUnit.DAYS.between(period.startDate, day) / length
    val colors = LocalFinanceColors.current
    val ends = rate.runsOutOn
    WallScene(
        today = part(today), end = if (rate.usedUp) part(today) else ends?.let { part(it) },
        speech = if (rate.perDay.isPositive) stringResource(R.string.safe_to_spend_value, shortAmount(rate.perDay)) else null,
        todayLabel = stringResource(R.string.today),
        endLabel = if (rate.usedUp) stringResource(R.string.rate_used_up) else ends?.let { shortDay(it) },
        endColor = if (rate.usedUp) HouseTokens.RedText else HouseTokens.AmberText,
        lastLabel = shortDay(period.endDateInclusive),
        modifier = Modifier.padding(top = 10.dp),
    )
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(
            when {
                rate.usedUp -> stringResource(R.string.wall_used_up)
                ends != null -> stringResource(R.string.wall_ends, shortDay(ends))
                else -> stringResource(R.string.wall_reaches)
            },
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            color = if (rate.usedUp) colors.expense else if (ends != null) colors.warning else colors.income,
        )
        when {
            rate.usedUp -> if (rate.remaining.isNegative) Text(stringResource(R.string.budget_over_by, shortAmount(-rate.remaining)), style = MaterialTheme.typography.bodyMedium)
            else -> Text(stringResource(if (ends != null) R.string.wall_keep_to else R.string.wall_up_to, shortAmount(rate.keepTo)), style = MaterialTheme.typography.bodyMedium)
        }
        if (rate.leftOut.isPositive) Muted(stringResource(R.string.rate_left_out, shortAmount(rate.leftOut)))
    }
}

/** One limit: its name and when it ends, Mishmish's line, and the two daily amounts. */
@Composable
internal fun RateRow(name: String, rate: SpendingRate, modifier: Modifier = Modifier) {
    val colors = LocalFinanceColors.current
    val ends = rate.runsOutOn
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            RateStatus(
                when {
                    rate.usedUp -> stringResource(R.string.rate_used_up)
                    ends != null -> stringResource(R.string.rate_runs_out, shortDay(ends))
                    else -> stringResource(R.string.rate_lasts)
                },
                if (rate.usedUp) colors.expense else if (ends != null) colors.warning else colors.income,
            )
        }
        val ratio = if (rate.usedUp) null else rate.perDay.minor.toFloat() / rate.keepTo.minor.coerceAtLeast(1)
        WalkLine(ratio, rate.tooFast)
        Muted(
            when {
                rate.usedUp -> stringResource(R.string.safe_to_spend_value, shortAmount(rate.perDay))
                ends != null -> stringResource(R.string.rate_keep_to, shortAmount(rate.perDay), shortAmount(rate.keepTo))
                else -> stringResource(R.string.rate_up_to, shortAmount(rate.perDay), shortAmount(rate.keepTo))
            },
        )
    }
}

@Composable
private fun RateStatus(text: String, color: Color) =
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.End)
