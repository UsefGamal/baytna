package com.baytna.app.notify

import com.baytna.app.data.db.monthStarts
import com.baytna.domain.time.MonthStarts
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baytna.app.BaytnaApp
import com.baytna.app.MainActivity
import com.baytna.app.R
import com.baytna.app.data.repo.cardStatus
import com.baytna.app.data.prefs.Settings
import com.baytna.app.data.prefs.SettingsStore
import com.baytna.app.data.repo.HouseholdForecast
import com.baytna.app.data.repo.HouseholdSnapshot
import com.baytna.app.data.repo.salaryChecklist
import com.baytna.app.ui.ExtrasState
import com.baytna.app.ui.PlanningState
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.plan
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.data.repo.terms
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.HIDDEN_AMOUNT
import com.baytna.app.ui.displayName
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.invest.CertificateSchedule
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.ReminderSchedule
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/** One reminder to show; [key] makes sure the same reminder is shown only once. */
data class Reminder(
    val key: String, val title: String, val text: String, val route: String? = null, val topic: ReminderTopic = ReminderTopic.BILLS,
)

/** Each topic is its own notification channel, so one can be silenced in the phone's settings without losing the rest. */
enum class ReminderTopic(val channel: String, val label: Int) {
    BILLS("reminders_bills", R.string.channel_bills),
    BUDGETS("reminders_budgets", R.string.channel_budgets),
    REVIEWS("reminders_reviews", R.string.channel_reviews),
    PLANNING("reminders_planning", R.string.channel_planning),
}

/**
 * Daily local reminders: recurring items due today or tomorrow (or overdue), budget categories that reached 90% or
 * went over, cards, debts, gam'eya rounds, certificates about to mature, and the week, month and quarter reviews.
 * Everything is computed from Room on the phone; nothing is sent to a server.
 */
class Reminders(
    private val appContext: Context,
    private val repo: BaytnaRepository,
    private val settings: SettingsStore,
    private val debts: com.baytna.app.data.repo.DebtRepository? = null,
    private val invest: com.baytna.app.data.repo.InvestRepository? = null,
) {
    /** The language chosen in the app. Before Android 13 the application context only knows the phone's language. */
    private val context: Context get() = ContextCompat.getContextForLanguage(appContext)

    /** The daily run and turning reminders on can overlap; one at a time, so nothing is shown twice. */
    private val running = Mutex()

    /** False while the phone blocks Baytna's notifications, whether by the Android 13 permission or in its settings. */
    fun hasPermission(): Boolean = NotificationManagerCompat.from(appContext).areNotificationsEnabled()

    /**
     * Turns the daily check on or off. Called on every app start and after every run: each time the next run is set
     * from the clock, because a plain 24-hour repeat starts later each day the phone delays it.
     */
    suspend fun schedule(enabled: Boolean) {
        val wm = WorkManager.getInstance(appContext)
        if (!enabled) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val next = ReminderSchedule.nextRun(ZonedDateTime.now(CAIRO), settings.lastReminderRun.first())
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
            .setNextScheduleTimeOverride(next.toInstant().toEpochMilli())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** The amount as text, or the mask while amounts are hidden in the app. */
    private fun amount(money: Money, locale: java.util.Locale, hide: Boolean, currency: String = CurrencyCode.BASE.name): String =
        if (hide) Fmt.withCurrency(context, HIDDEN_AMOUNT, currency) else Fmt.money(context, money, locale, currency = currency)

    /**
     * Works out today's reminders. Pure apart from reading Room, so it is unit tested. [prefs] are this
     * phone's settings; hidden amounts are masked here too, so privacy mode covers notifications.
     */
    suspend fun compute(today: LocalDate = LocalDate.now(CAIRO), prefs: Settings = Settings()): List<Reminder> {
        val hide = prefs.hideAmounts
        val h = repo.currentHousehold() ?: return emptyList()
        val out = mutableListOf<Reminder>()
        val locale = context.resources.configuration.locales[0]

        for (r in repo.dueRecurring(h.id, today.plusDays(1))) {
            val due = LocalDate.parse(r.nextDueDate)
            val amount = amount(Money(r.amountMinor), locale, hide)
            val title = when {
                due.isBefore(today) -> context.getString(R.string.reminder_overdue, r.name)
                due == today -> context.getString(R.string.reminder_due_today, r.name)
                else -> context.getString(R.string.reminder_due_tomorrow, r.name)
            }
            val text = context.getString(
                if (r.type == TransactionType.INCOME) R.string.reminder_expected_income else R.string.reminder_expected_payment, amount,
            )
            out += Reminder("rec:${r.id}:${r.nextDueDate}:${dueStep(due, today)}", title, text, route = "recurring")
        }

        val starts = h.monthStarts()
        val month = budgetMonthOf(today, starts)
        val snapshot = repo.observeSnapshot().first()?.takeIf { it.household.id == h.id }
        if (snapshot != null) repo.budgetWithAllocations(h.id, month)?.let { (budget, allocations) ->
            // The same ledger as Home and Budgets, so the percentage matches what the screen shows.
            val spending = snapshot.spendableLedgerIn(Period.month(month, starts))
            val report = BudgetMath.report(Money(budget.planningIncomeMinor), allocations.map { it.toAllocation() }, spending)
            val categories = repo.categoriesById(h.id)
            for (line in report.lines) {
                val level = when (line.warning) {
                    BudgetWarning.OVER_100 -> 100
                    BudgetWarning.AT_90 -> 90
                    else -> continue
                }
                val category = line.allocation.categoryId?.let { categories[it] }?.displayName(context) ?: continue
                val account = line.allocation.accountId?.let { snapshot.accountsById[it]?.name }
                    ?: context.getString(R.string.limit_other_accounts).takeIf { line.otherAccounts }
                val name = listOfNotNull(category, account).joinToString(" · ")
                val title = if (level == 100) context.getString(R.string.reminder_budget_over, name)
                else context.getString(R.string.reminder_budget_90, name, line.percentUsed.toString())
                val text = if (line.remaining.isNegative) context.getString(R.string.reminder_budget_over_by, amount(-line.remaining, locale, hide))
                else context.getString(R.string.reminder_budget_left, amount(line.remaining, locale, hide))
                out += Reminder("bud:$month:${line.allocation.id}:$level", title, text, route = "budgets", topic = ReminderTopic.BUDGETS)
            }
        }
        recap(h.id, today, starts, locale, hide)?.let { out += it }
        weekCheckIn(h.id, today, locale, hide)?.let { out += it }
        snapshot?.let { quarterReview(it, today, starts) }?.let { out += it }
        out += cardPayments(today, locale, hide)
        debts?.let { out += debtReminders(it, h.id, today, locale, hide) }
        invest?.let { out += certificates(it, h.id, today, locale, hide) }
        if (snapshot != null) out += planningReminders(snapshot, today, locale, prefs)
        return out
    }

    /** Part of a key: a new step (tomorrow, today, each week late up to a month) is a new reminder. */
    private fun dueStep(due: LocalDate, today: LocalDate): String {
        val late = ChronoUnit.DAYS.between(due, today)
        return when {
            late < 0 -> "soon"
            late == 0L -> "today"
            else -> "late${(late / 7).coerceAtMost(4)}"
        }
    }

    /** Salary day steps, yearly costs coming up, an account running short before salary, and the zakat day. */
    private suspend fun planningReminders(
        snapshot: HouseholdSnapshot, today: LocalDate, locale: java.util.Locale, prefs: Settings,
    ): List<Reminder> {
        val hide = prefs.hideAmounts
        val id = snapshot.household.id
        val starts = snapshot.household.monthStarts()
        val planning = PlanningState(
            repo.observeGoals(id).first(), repo.observeContributions(id).first(), repo.observeRecurring(id).first(), emptyList(),
        )
        val dayMonth = Fmt.dateFormat("d MMMM", locale)
        fun planned(key: String, title: String, text: String, route: String) = Reminder(key, title, text, route, ReminderTopic.PLANNING)
        val out = mutableListOf<Reminder>()

        val history = invest?.observePortfolioHistory(id)?.first().orEmpty()
        snapshot.salaryChecklist(starts, today, history, prefs.salaryStepsMarked)?.takeIf { it.isCurrent(today) }?.let { list ->
            // Once when the salary arrives, and once more if steps are still open after five days.
            val step = if (ChronoUnit.DAYS.between(list.arrival.date, today) < 5) 0 else 5
            out += planned(
                "salary:${list.arrival.month}:$step",
                context.getString(R.string.salary_home_title, Fmt.monthTitle(list.arrival.month, locale)),
                context.getString(R.string.salary_progress, list.doneCount, list.steps.size),
                "salary-day",
            )
        }

        val names = planning.yearlyCosts.associate { it.id to it.name }
        val billNames = planning.rules.filter { it.isActive && it.deletedAt == null }.map { it.name.trim().lowercase() }.toSet()
        for (cost in planning.yearlyPlan(today, starts).costs) {
            val name = names[cost.id] ?: continue
            val step = when (ChronoUnit.DAYS.between(today, cost.dueDate)) {
                in Long.MIN_VALUE..0L -> 0
                in 1L..7L -> 7
                in 8L..30L -> 30
                else -> continue
            }
            // A cost with a recurring bill of the same name is already announced as that bill when it falls due.
            if (step == 0 && name.trim().lowercase() in billNames) continue
            // A month ahead only matters while money is still missing.
            if (step == 30 && cost.ready) continue
            out += planned(
                "yearly:${cost.id}:${cost.dueDate}:$step",
                if (step == 0) context.getString(R.string.reminder_yearly_due, name)
                else context.getString(R.string.reminder_yearly_soon, name, cost.dueDate.format(dayMonth)),
                if (cost.ready) context.getString(R.string.reminder_yearly_ready, amount(cost.cost, locale, hide))
                else context.getString(R.string.reminder_yearly_left, amount(cost.remaining, locale, hide), amount(cost.cost, locale, hide)),
                "yearly/${cost.id}",
            )
        }

        val extras = ExtrasState(
            debts?.observeDebts(id)?.first().orEmpty(), debts?.observePayments(id)?.first().orEmpty(), debts?.observeGameyas(id)?.first().orEmpty(),
        )
        val household = HouseholdForecast(snapshot, planning, extras, today, prefs.forecastAccountId)
        val account = household.accounts.firstOrNull { it.id == household.mainAccountId }
        val forecast = account?.let { household.of(it.id) }
        val short = forecast?.firstBelowZero
        if (account != null && forecast != null && short != null) {
            // Once per salary, not every morning until it arrives.
            out += planned(
                "short:${account.id}:${household.nextSalary}",
                context.getString(R.string.reminder_short_title, account.name),
                context.getString(R.string.forecast_short, short.date.format(dayMonth), amount(-forecast.lowest.balance, locale, hide)),
                "forecast",
            )
        }

        prefs.zakatDay?.let { day ->
            val step = when (day.daysLeft(today)) {
                0L -> 0
                in 1L..7L -> 7
                in 8L..30L -> 30
                else -> return@let
            }
            val date = day.next(today)
            out += planned(
                "zakat:$date:$step",
                if (step == 0) context.getString(R.string.reminder_zakat_today)
                else context.getString(R.string.reminder_zakat_soon, date.format(dayMonth)),
                context.getString(R.string.reminder_zakat_text),
                "zakat",
            )
        }
        return out
    }

    /** Certificates 30 and 7 days before they mature, and once they have, while there is time to choose what comes next. */
    private suspend fun certificates(
        invest: com.baytna.app.data.repo.InvestRepository, householdId: String, today: LocalDate, locale: java.util.Locale, hide: Boolean,
    ): List<Reminder> = invest.activeCertificates(householdId).mapNotNull { c ->
        val maturity = CertificateSchedule.maturity(c.terms() ?: return@mapNotNull null)
        val step = when (ChronoUnit.DAYS.between(today, maturity)) {
            in -14L..0L -> 0
            in 1L..7L -> 7
            in 8L..30L -> 30
            else -> return@mapNotNull null
        }
        Reminder(
            "cert:${c.id}:$maturity:$step",
            if (step == 0) context.getString(R.string.reminder_certificate_now, c.name)
            else context.getString(R.string.reminder_certificate_soon, c.name, maturity.format(Fmt.dateFormat("d MMMM", locale))),
            context.getString(R.string.reminder_certificate_text, amount(Money(c.principalMinor), locale, hide)),
            route = "holding/${c.id}", topic = ReminderTopic.PLANNING,
        )
    }

    /**
     * Debts due within two days, on the day, and late ones (once a week), gam'eya rounds due today or tomorrow that are not
     * marked paid, and our gam'eya turn until the payout is marked received.
     */
    private suspend fun debtReminders(
        debts: com.baytna.app.data.repo.DebtRepository, householdId: String, today: LocalDate, locale: java.util.Locale,
        hide: Boolean,
    ): List<Reminder> {
        val out = mutableListOf<Reminder>()
        for ((d, paid) in debts.activeDebts(householdId)) {
            val due = d.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val status = com.baytna.domain.planning.Debts.status(Money(d.amountMinor), listOf(paid), due, today)
            if (!com.baytna.domain.planning.Debts.needsReminder(status)) continue
            val days = status.daysToDue ?: continue
            val amount = amount(status.remaining, locale, hide)
            val title = context.getString(
                if (d.direction == com.baytna.domain.planning.DebtDirection.LENT) R.string.reminder_debt_owes_you else R.string.reminder_debt_you_owe,
                d.personName, amount,
            )
            val text = when {
                days < 0 -> context.getString(R.string.reminder_debt_late, (-days).toInt())
                days == 0L -> context.getString(R.string.reminder_debt_due_today)
                else -> context.getString(R.string.reminder_debt_due_in, days.toInt())
            }
            val key = if (days < 0) "debt:${d.id}:late:${-days / 7}" else "debt:${d.id}:due:${d.dueDate}:${dueStep(due!!, today)}"
            out += Reminder(key, title, text, route = "debt/${d.id}")
        }
        for (g in debts.activeGameyas(householdId)) {
            val plan = runCatching { g.plan() }.getOrNull() ?: continue
            val status = com.baytna.domain.planning.Gameyas.status(
                plan, com.baytna.domain.planning.Gameyas.decodeRounds(g.paidRounds), g.payoutReceived, today.plusDays(1),
            )
            val contribution = amount(Money(g.contributionMinor), locale, hide)
            for (round in status.unpaidDue) {
                val date = com.baytna.domain.planning.Gameyas.roundDate(plan, round)
                if (date.isBefore(today.minusDays(3))) continue
                out += Reminder(
                    "gam:${g.id}:round:$round:${dueStep(date, today)}",
                    context.getString(R.string.reminder_gameya_round, g.name, round),
                    context.getString(
                        when {
                            date.isAfter(today) -> R.string.reminder_gameya_pay_tomorrow
                            date == today -> R.string.reminder_gameya_pay_today
                            else -> R.string.reminder_gameya_pay_late
                        },
                        contribution,
                    ),
                    route = "gameya/${g.id}",
                )
            }
            if (!g.payoutReceived && !status.myTurnDate.isAfter(today.plusDays(1))) {
                out += Reminder(
                    "gam:${g.id}:turn",
                    context.getString(R.string.reminder_gameya_turn, g.name),
                    context.getString(R.string.reminder_gameya_collect, amount(status.payout, locale, hide)),
                    route = "gameya/${g.id}",
                )
            }
        }
        return out
    }

    /**
     * Credit cards with a payment to make: 7, 3 and 1 day before the due date, on the day, and once the day after
     * if the statement is still unpaid. Each step has its own key, so each is shown once.
     */
    private suspend fun cardPayments(today: LocalDate, locale: java.util.Locale, hide: Boolean): List<Reminder> {
        val snapshot = repo.observeSnapshot().first() ?: return emptyList()
        return snapshot.accounts.filter { it.isActive && it.type == com.baytna.domain.model.AccountType.CREDIT_CARD }.mapNotNull { card ->
            val status = snapshot.cardStatus(card, today) ?: return@mapNotNull null
            if (status.isOverdue) {
                return@mapNotNull Reminder(
                    "card:${card.id}:${status.nextDue.minusMonths(1)}:late",
                    context.getString(R.string.reminder_card_overdue, card.name),
                    context.getString(R.string.reminder_card_owed, amount(status.overdue, locale, hide, card.currency)),
                    route = com.baytna.app.ui.Routes.account(card.id),
                )
            }
            val due = status.statementDue.takeIf { it.isPositive } ?: return@mapNotNull null
            val step = when (status.daysLeft) {
                0 -> 0
                1 -> 1
                in 2..3 -> 3
                in 4..7 -> 7
                else -> return@mapNotNull null
            }
            val minimum = if (status.minimum.isPositive && status.minimum < due)
                " " + context.getString(R.string.reminder_card_minimum, amount(status.minimum, locale, hide, card.currency)) else ""
            Reminder(
                "card:${card.id}:${status.nextDue}:$step",
                if (step == 0) context.getString(R.string.reminder_card_due_today, card.name)
                else context.getString(R.string.reminder_card_due_in, card.name, status.daysLeft),
                context.getString(R.string.reminder_card_owed, amount(due, locale, hide, card.currency)) + minimum,
                route = com.baytna.app.ui.Routes.account(card.id),
            )
        }
    }

    /**
     * In the first three days of a new budget quarter (January, April, July, October budget months), the quarter
     * review. Skipped for a quarter with no entries.
     */
    private fun quarterReview(snapshot: HouseholdSnapshot, today: LocalDate, starts: MonthStarts): Reminder? {
        val month = budgetMonthOf(today, starts)
        if ((month.monthValue - 1) % 3 != 0) return null
        if (today.isAfter(Period.month(month, starts).startDate.plusDays(2))) return null
        val span = com.baytna.domain.finance.ReviewSpan.quarterOf(month).previous()
        if (snapshot.spendableLedgerIn(span.period(starts)).isEmpty()) return null
        return Reminder("quarter:${span.id}", context.getString(R.string.period_notify_title, span.quarter!!, span.year),
            context.getString(R.string.period_notify_text), route = com.baytna.app.ui.Routes.period(span), topic = ReminderTopic.REVIEWS)
    }

    /**
     * The check-in on the week that ended on Friday, shown once. Normally Saturday; Sunday and Monday cover a phone
     * that was off, the same days the card is on Home. Skipped for a week with no entries.
     */
    private suspend fun weekCheckIn(householdId: String, today: LocalDate, locale: java.util.Locale, hide: Boolean): Reminder? {
        if (!com.baytna.domain.finance.Weeks.isCheckInDay(today)) return null
        val snapshot = repo.observeSnapshot().first() ?: return null
        if (snapshot.household.id != householdId) return null
        val week = com.baytna.domain.finance.Weeks.lastComplete(today)
        val summary = com.baytna.domain.finance.WeekCalculator.summarize(snapshot.spendableLedger, week)
        if (!summary.hasEntries) return null
        val spent = amount(summary.spent, locale, hide)
        val diff = summary.underUsual
        val text = when {
            diff == null -> context.getString(R.string.week_spent_last, spent)
            diff.minor >= 0 -> context.getString(R.string.week_under_usual_text, spent, amount(diff, locale, hide))
            else -> context.getString(R.string.week_over_usual_text, spent, amount(-diff, locale, hide))
        }
        return Reminder("week:${week.startDate}", context.getString(R.string.week_check_in), text, topic = ReminderTopic.REVIEWS)
    }

    /**
     * Short recap of the budget month that just ended, offered on the first three days of the new one so a
     * missed daily run still delivers it. Skipped when that month had no spending.
     */
    private suspend fun recap(householdId: String, today: LocalDate, starts: MonthStarts, locale: java.util.Locale, hide: Boolean): Reminder? {
        val month = budgetMonthOf(today, starts)
        val start = Period.month(month, starts).startDate
        if (today.isAfter(start.plusDays(2))) return null
        val snapshot = repo.observeSnapshot().first() ?: return null
        if (snapshot.household.id != householdId) return null
        val last = month.minusMonths(1)
        fun spent(ym: java.time.YearMonth): Pair<Money, Map<String?, Money>> {
            val byCategory = CashFlowCalculator.spendingByCategory(snapshot.spendableLedgerIn(Period.month(ym, starts)))
            return Money(byCategory.values.sumOf { it.minor }) to byCategory
        }
        val (total, byCategory) = spent(last)
        if (total.minor <= 0) return null
        val (before, _) = spent(last.minusMonths(1))
        val parts = mutableListOf(context.getString(R.string.recap_spent, amount(total, locale, hide)))
        if (before.minor > 0) {
            val change = ((total.minor - before.minor) * 100 / before.minor).toInt()
            parts += when {
                change >= 5 -> context.getString(R.string.recap_more, change)
                change <= -5 -> context.getString(R.string.recap_less, -change)
                else -> context.getString(R.string.recap_same)
            }
        }
        val categories = snapshot.categories.associateBy { it.id }
        byCategory.entries.filter { it.key != null && it.value.minor > 0 }.maxByOrNull { it.value.minor }
            ?.let { top -> categories[top.key]?.displayName(context) }
            ?.let { parts += context.getString(R.string.recap_top, it) }
        return Reminder("recap:$last", context.getString(R.string.recap_title, Fmt.monthTitle(last, locale)), parts.joinToString(" "),
            route = com.baytna.app.ui.Routes.review(last), topic = ReminderTopic.REVIEWS)
    }

    /** Shows reminders not shown before. Returns how many were posted. */
    @SuppressLint("MissingPermission") // checked by hasPermission() above the notify calls
    suspend fun run(today: LocalDate = LocalDate.now(CAIRO)): Int = running.withLock {
        val prefs = settings.settings.first()
        if (!prefs.remindersEnabled) return 0
        settings.setLastReminderRun(today)
        if (!hasPermission()) return 0
        val all = compute(today, prefs)
        val sent = settings.sentReminders.first()
        val fresh = all.filter { it.key !in sent }
        if (fresh.isEmpty()) return 0
        ensureChannels()
        val nm = NotificationManagerCompat.from(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Several at once arrive as one group with one sound, not one buzz each.
        val grouped = fresh.size > 1
        for (r in fresh) {
            val n = NotificationCompat.Builder(context, r.topic.channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(r.title)
                .setContentText(r.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
                .setContentIntent(r.route?.let { route ->
                    PendingIntent.getActivity(
                        context, r.key.hashCode(),
                        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_ROUTE)
                            .putExtra(MainActivity.EXTRA_ROUTE, route)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                } ?: open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .hideOnLockScreen(context, r.topic.channel)
                .apply { if (grouped) setGroup(GROUP).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY) }
                .build()
            try {
                nm.notify(r.key.hashCode(), n)
            } catch (e: SecurityException) {
                return 0
            }
        }
        if (grouped) {
            val title = context.resources.getQuantityString(R.plurals.reminder_group_title, fresh.size, fresh.size)
            val lines = NotificationCompat.InboxStyle().setBigContentTitle(title)
            fresh.forEach { lines.addLine(it.title) }
            // The summary makes the sound, so it goes on the most pressing topic of the day.
            val channel = fresh.minOf { it.topic }.channel
            nm.notify(
                GROUP.hashCode(),
                NotificationCompat.Builder(context, channel)
                    .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(fresh.joinToString(" · ") { it.title })
                    .setStyle(lines).setContentIntent(open).setAutoCancel(true)
                    .hideOnLockScreen(context, channel)
                    .setGroup(GROUP).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                    .build(),
            )
        }
        // Keep only keys that can still come back, so the set stays small.
        settings.setSentReminders((sent + fresh.map { it.key }).filter { k -> all.any { it.key == k } }.toSet())
        return fresh.size
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        for (t in ReminderTopic.entries) {
            nm.createNotificationChannel(NotificationChannel(t.channel, context.getString(t.label), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    companion object {
        /** The single channel every reminder used before topics had their own. */
        private const val OLD_CHANNEL = "reminders"
        private const val GROUP = "baytna-reminders"
        const val WORK = "baytna-reminders"
    }
}

/** On a locked screen only the app's name and a neutral line show; the names and amounts wait for the unlock. */
internal fun NotificationCompat.Builder.hideOnLockScreen(context: Context, channel: String): NotificationCompat.Builder =
    setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
        NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name)).setContentText(context.getString(R.string.reminder_private)).build(),
    )

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as BaytnaApp).container
        // Sync first, so a bill the other phone already paid is not announced. Offline, today's local data has to do.
        withTimeoutOrNull(SYNC_WAIT_MS) { container.sync.runSync() }
        container.reminders.run()
        if (container.settings.settings.first().remindersEnabled) container.reminders.schedule(true)
        return Result.success()
    }

    private companion object {
        const val SYNC_WAIT_MS = 20_000L
    }
}
