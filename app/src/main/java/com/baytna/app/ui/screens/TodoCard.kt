package com.baytna.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.IconBadge
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.Tone
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.money
import com.baytna.app.ui.theme.LocalFinanceColors
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SalaryChecklist
import java.time.LocalDate

/**
 * Everything on Home that waits for someone, in one card: the salary's open steps, captured transactions to review,
 * bills due within three days, and the offer to turn reminders on. Not shown when there is nothing to do.
 */
@Composable
internal fun TodoCard(
    vm: MainViewModel, state: AppState.Ready, nav: NavController, salary: SalaryChecklist?, drafts: Int,
    due: List<RecurringRuleEntity>, today: LocalDate, offerReminders: Boolean, onConfirm: (RecurringRuleEntity) -> Unit,
) {
    val rows = buildList<@Composable () -> Unit> {
        if (salary != null) add {
            val steps = stringResource(R.string.salary_progress, salary.doneCount, salary.steps.size)
            TodoRow(
                Icons.Filled.Payments, stringResource(R.string.home_get_ready, Fmt.monthTitle(salary.arrival.month, currentLocale())),
                nextStepText(salary)?.let { stringResource(it) } ?: steps, onClick = { nav.navigate("salary-day") },
            ) { StatusTag(stringResource(R.string.count_of_total, salary.doneCount, salary.steps.size), Tone.NEUTRAL) }
        }
        if (drafts > 0) add {
            TodoRow(Icons.Filled.NotificationsActive, stringResource(R.string.capture_home_banner, drafts), stringResource(R.string.capture_home_hint),
                onClick = { nav.navigate("captured") })
        }
        due.take(MAX_DUE).forEach { r ->
            add {
                val date = LocalDate.parse(r.nextDueDate)
                val late = date.isBefore(today)
                val whenText = when {
                    late -> stringResource(R.string.overdue_since, dateText(date))
                    date == today -> stringResource(R.string.today)
                    else -> dateText(date)
                }
                TodoRow(
                    Icons.Filled.EventAvailable, r.name, money(Money(r.amountMinor), whole = true) + " · " + whenText,
                    textColor = if (late) LocalFinanceColors.current.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { nav.navigate("recurring") },
                ) { TextButton(onClick = { onConfirm(r) }) { Text(stringResource(R.string.confirm_post)) } }
            }
        }
        if (offerReminders) add { Column(Modifier.padding(vertical = 8.dp)) { ReminderOffer(vm) } }
    }
    SectionCard(
        title = stringResource(R.string.todo_title), icon = Icons.Filled.Checklist,
        action = stringResource(R.string.see_all).takeIf { due.size > MAX_DUE }, onAction = { nav.navigate("recurring") },
    ) {
        rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            row()
        }
    }
}

private const val MAX_DUE = 3

/** One thing to do. Tapping the row opens its page; [trailing] replaces the arrow with a direct action. */
@Composable
private fun TodoRow(
    icon: ImageVector, title: String, text: String, textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall, color = textColor)
        }
        if (trailing != null) trailing() else {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
