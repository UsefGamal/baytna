package com.baytna.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.db.RecurringRuleEntity
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.Routes
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.house.CatMood
import com.baytna.app.ui.house.FrontDoor
import com.baytna.app.ui.house.Mishmish
import com.baytna.app.ui.money
import com.baytna.app.ui.navigateTabRoute
import com.baytna.app.ui.shortAmount
import com.baytna.app.ui.theme.LocalHouseColors
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.planning.SalaryChecklist
import java.time.LocalDate

/** One thing waiting for someone, as Mishmish asks it. [key] remembers "Not yet" until the app is opened again. */
internal class CatQuestion(
    val key: String, val title: String, val text: String?, val yes: String, val no: String,
    val onYes: () -> Unit, val onNo: (() -> Unit)? = null,
)

/** The whole budget is being spent too fast: [perDay] a day ends it on [runsOutOn], [keepTo] a day reaches [end]. */
internal data class PaceWarning(val perDay: Money, val runsOutOn: LocalDate, val keepTo: Money, val end: LocalDate)

/**
 * Everything on Home that waits for someone, most urgent first: an account about to run short, card payments and bills
 * due within three days, the salary's open steps, a budget that would run out early, captured transactions, and the offer to turn reminders on.
 */
@Composable
internal fun catQuestions(
    vm: MainViewModel, state: AppState.Ready, nav: NavController, salary: SalaryChecklist?, drafts: Int,
    due: List<RecurringRuleEntity>, today: LocalDate, offerReminders: Boolean, pace: PaceWarning?, onConfirm: (RecurringRuleEntity) -> Unit,
): List<CatQuestion> {
    val later = stringResource(R.string.reminder_offer_later)
    val open = stringResource(R.string.cat_show)
    val notYet = stringResource(R.string.cat_not_yet)
    val turnReminders = rememberReminderSwitch(vm)
    val questions = mutableListOf<CatQuestion>()
    val (account, forecast) = rememberHomeForecast(vm, state)
    val short = forecast?.firstBelowZero
    if (account != null && short != null) {
        questions += CatQuestion("short", stringResource(R.string.cat_short, account.name),
            stringResource(R.string.forecast_short, dateText(short.date), money(-forecast.lowest.balance, whole = true)), open, later,
            onYes = { nav.navigate("forecast") })
    }
    state.snapshot.accounts.filter { it.isActive }.forEach { card ->
        val status = state.snapshot.cardStatus(card, today) ?: return@forEach
        if (!status.isOverdue && !(status.statementDue.isPositive && status.daysLeft <= SOON_DAYS)) return@forEach
        questions += CatQuestion("card-${card.id}", stringResource(R.string.cat_pay, card.name),
            dueLabel(status) + " · " + money(status.statementDue, currency = card.currency, whole = true), open, notYet,
            onYes = { nav.navigate(Routes.account(card.id)) })
    }
    due.sortedBy { it.nextDueDate }.forEach { r ->
        val date = LocalDate.parse(r.nextDueDate)
        val whenText = when {
            date.isBefore(today) -> stringResource(R.string.overdue_since, dateText(date))
            date == today -> stringResource(R.string.today)
            else -> dateText(date)
        }
        val title = when (r.type) {
            TransactionType.INCOME -> R.string.cat_arrived
            TransactionType.TRANSFER -> R.string.cat_moved
            else -> R.string.cat_paid
        }
        questions += CatQuestion("due-${r.id}-${r.nextDueDate}", stringResource(title, r.name),
            money(Money(r.amountMinor), whole = true) + " · " + whenText, stringResource(R.string.cat_yes), notYet, onYes = { onConfirm(r) })
    }
    if (salary != null) {
        questions += CatQuestion("salary", stringResource(R.string.home_get_ready, Fmt.monthTitle(salary.arrival.month, currentLocale())),
            nextStepText(salary)?.let { stringResource(it) } ?: stringResource(R.string.salary_progress, salary.doneCount, salary.steps.size),
            open, later, onYes = { nav.navigate("salary-day") })
    }
    if (pace != null) {
        questions += CatQuestion("pace", stringResource(R.string.cat_slow_down),
            stringResource(R.string.cat_slow_down_text, shortAmount(pace.perDay), shortDay(pace.runsOutOn), shortAmount(pace.keepTo), shortDay(pace.end)),
            stringResource(R.string.cat_show_where), later, onYes = { nav.navigateTabRoute("budgets") })
    }
    if (drafts > 0) {
        questions += CatQuestion("drafts", stringResource(R.string.capture_home_banner, drafts), null, open, later, onYes = { nav.navigate("captured") })
    }
    if (offerReminders) {
        questions += CatQuestion("reminders", stringResource(R.string.reminder_offer_title), null, stringResource(R.string.reminder_offer_on), later,
            onYes = { turnReminders(true) }, onNo = { vm.dismissReminderOffer() })
    }
    return questions
}

internal const val SOON_DAYS = 3

/**
 * The ground floor: Mishmish at the front door with one question. "Not yet" moves to the next one until the app is
 * opened again. With nothing to ask, or with the questions switched off, the cat sleeps; what is waiting is still
 * counted, so nothing gets lost quietly.
 */
@Composable
internal fun GroundFloor(questions: List<CatQuestion>, asking: Boolean, next: RecurringRuleEntity?) {
    val colors = LocalHouseColors.current
    var skipped by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var opened by rememberSaveable { mutableStateOf(false) }
    val left = questions.filter { it.key !in skipped }
    val question = left.firstOrNull().takeIf { asking || opened }
    Column {
        Row(
            // Above the street, so the paws stand on it.
            Modifier.zIndex(1f).padding(horizontal = 16.dp).fillMaxWidth().background(colors.ground).padding(top = 12.dp, end = 10.dp).height(IntrinsicSize.Min),
        ) {
            Box(Modifier.width(140.dp).fillMaxHeight().heightIn(min = 180.dp), contentAlignment = Alignment.BottomCenter) {
                FrontDoor(colors, Modifier.width(112.dp).fillMaxHeight())
                Mishmish(if (question == null) CatMood.ASLEEP else CatMood.LOOKING, Modifier.width(126.dp).offset(y = 8.dp))
            }
            Column(
                Modifier.weight(1f).padding(bottom = 12.dp).align(Alignment.CenterVertically)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 4.dp))
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                when {
                    question != null -> {
                        Words(question.title, question.text)
                        Button(onClick = question.onYes, Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp)) { Text(question.yes) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { question.onNo?.invoke() ?: run { skipped = skipped + question.key } },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) { Text(question.no) }
                            if (questions.size > 1) {
                                Text(stringResource(R.string.count_of_total, questions.indexOf(question) + 1, questions.size),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    questions.isEmpty() -> {
                        Words(stringResource(R.string.cat_quiet),
                            next?.let { stringResource(R.string.cat_next, it.name, dateText(LocalDate.parse(it.nextDueDate))) })
                        Box(Modifier.height(8.dp))
                    }
                    else -> {
                        Words(pluralStringResource(R.plurals.cat_waiting, questions.size, questions.size), null)
                        TextButton(onClick = { skipped = emptyList(); opened = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
                            Text(stringResource(R.string.cat_show))
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(12.dp).background(colors.street))
    }
}

@Composable
private fun Words(title: String, text: String?) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
