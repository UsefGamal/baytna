package com.baytna.app.notify

import com.baytna.app.data.db.monthStarts
import com.baytna.domain.time.MonthStarts
import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.baytna.app.data.prefs.SettingsStore
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.plan
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.data.repo.toLedgerEntries
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.displayName
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.model.BudgetWarning
import com.baytna.domain.model.TransactionType
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** One reminder to show; [key] makes sure the same reminder is shown only once. */
data class Reminder(val key: String, val title: String, val text: String, val route: String? = null)

/**
 * Daily local reminders: recurring items due today or tomorrow (or overdue), and budget categories that reached
 * 90% or went over. Everything is computed from Room on the phone; nothing is sent to a server.
 */
class Reminders(
    private val context: Context,
    private val repo: BaytnaRepository,
    private val settings: SettingsStore,
    private val debts: com.baytna.app.data.repo.DebtRepository? = null,
) {
    fun hasPermission(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Turns the daily check on or off. Safe to call repeatedly. */
    fun schedule(enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val now = ZonedDateTime.now(CAIRO)
        var next = now.toLocalDate().atTime(LocalTime.of(9, 0)).atZone(CAIRO)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Works out today's reminders. Pure apart from reading Room, so it is unit tested. */
    suspend fun compute(today: LocalDate = LocalDate.now(CAIRO)): List<Reminder> {
        val h = repo.currentHousehold() ?: return emptyList()
        val out = mutableListOf<Reminder>()
        val locale = context.resources.configuration.locales[0]

        for (r in repo.dueRecurring(h.id, today.plusDays(1))) {
            val due = LocalDate.parse(r.nextDueDate)
            val amount = Fmt.money(context, Money(r.amountMinor), locale)
            val title = when {
                due.isBefore(today) -> context.getString(R.string.reminder_overdue, r.name)
                due == today -> context.getString(R.string.reminder_due_today, r.name)
                else -> context.getString(R.string.reminder_due_tomorrow, r.name)
            }
            val text = context.getString(
                if (r.type == TransactionType.INCOME) R.string.reminder_expected_income else R.string.reminder_expected_payment, amount,
            )
            out += Reminder("rec:${r.id}:${r.nextDueDate}", title, text)
        }

        val starts = h.monthStarts()
        val month = budgetMonthOf(today, starts)
        repo.budgetWithAllocations(h.id, month)?.let { (budget, allocations) ->
            val period = Period.month(month, starts)
            val spending = CashFlowCalculator.spendingByCategory(
                repo.allTransactions(h.id).filter { it.deletedAt == null && period.contains(it.occurredAt) }.flatMap { it.toLedgerEntries() },
            )
            val report = BudgetMath.report(Money(budget.planningIncomeMinor), allocations.map { it.toAllocation() }, spending)
            val categories = repo.categoriesById(h.id)
            for (line in report.lines) {
                val level = when (line.warning) {
                    BudgetWarning.OVER_100 -> 100
                    BudgetWarning.AT_90 -> 90
                    else -> continue
                }
                val name = line.allocation.categoryId?.let { categories[it] }?.displayName(context) ?: continue
                val title = if (level == 100) context.getString(R.string.reminder_budget_over, name)
                else context.getString(R.string.reminder_budget_90, name, line.percentUsed.toString())
                val text = context.getString(R.string.reminder_budget_left, Fmt.money(context, line.remaining, locale))
                out += Reminder("bud:$month:${line.allocation.id}:$level", title, text)
            }
        }
        recap(h.id, today, starts, locale)?.let { out += it }
        weekCheckIn(h.id, today, locale)?.let { out += it }
        quarterReview(today, starts)?.let { out += it }
        out += cardPayments(today, locale)
        debts?.let { out += debtReminders(it, h.id, today, locale) }
        return out
    }

    /**
     * Debts due within two days (once) and late ones (once a week), gam'eya rounds due today or tomorrow that are not
     * marked paid, and our gam'eya turn until the payout is marked received.
     */
    private suspend fun debtReminders(
        debts: com.baytna.app.data.repo.DebtRepository, householdId: String, today: LocalDate, locale: java.util.Locale,
    ): List<Reminder> {
        val out = mutableListOf<Reminder>()
        for ((d, paid) in debts.activeDebts(householdId)) {
            val due = d.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val status = com.baytna.domain.planning.Debts.status(Money(d.amountMinor), listOf(paid), due, today)
            if (!com.baytna.domain.planning.Debts.needsReminder(status)) continue
            val days = status.daysToDue ?: continue
            val amount = Fmt.money(context, status.remaining, locale)
            val title = context.getString(
                if (d.direction == com.baytna.domain.planning.DebtDirection.LENT) R.string.reminder_debt_owes_you else R.string.reminder_debt_you_owe,
                d.personName, amount,
            )
            val text = when {
                days < 0 -> context.getString(R.string.reminder_debt_late, (-days).toInt())
                days == 0L -> context.getString(R.string.reminder_debt_due_today)
                else -> context.getString(R.string.reminder_debt_due_in, days.toInt())
            }
            val key = if (days < 0) "debt:${d.id}:late:${-days / 7}" else "debt:${d.id}:due:${d.dueDate}"
            out += Reminder(key, title, text)
        }
        for (g in debts.activeGameyas(householdId)) {
            val plan = runCatching { g.plan() }.getOrNull() ?: continue
            val status = com.baytna.domain.planning.Gameyas.status(
                plan, com.baytna.domain.planning.Gameyas.decodeRounds(g.paidRounds), g.payoutReceived, today.plusDays(1),
            )
            val contribution = Fmt.money(context, Money(g.contributionMinor), locale)
            for (round in status.unpaidDue) {
                val date = com.baytna.domain.planning.Gameyas.roundDate(plan, round)
                if (date.isBefore(today.minusDays(3))) continue
                out += Reminder(
                    "gam:${g.id}:round:$round",
                    context.getString(R.string.reminder_gameya_round, g.name, round),
                    context.getString(R.string.reminder_gameya_pay, contribution),
                )
            }
            if (!g.payoutReceived && !status.myTurnDate.isAfter(today.plusDays(1))) {
                out += Reminder(
                    "gam:${g.id}:turn",
                    context.getString(R.string.reminder_gameya_turn, g.name),
                    context.getString(R.string.reminder_gameya_collect, Fmt.money(context, status.payout, locale)),
                )
            }
        }
        return out
    }

    /**
     * Credit cards with a payment to make: 7, 3 and 1 day before the due date, on the day, and once the day after
     * if the statement is still unpaid. Each step has its own key, so each is shown once.
     */
    private suspend fun cardPayments(today: LocalDate, locale: java.util.Locale): List<Reminder> {
        val snapshot = repo.observeSnapshot().first() ?: return emptyList()
        return snapshot.accounts.filter { it.isActive && it.type == com.baytna.domain.model.AccountType.CREDIT_CARD }.mapNotNull { card ->
            val status = snapshot.cardStatus(card, today) ?: return@mapNotNull null
            if (status.isOverdue) {
                return@mapNotNull Reminder(
                    "card:${card.id}:${status.nextDue.minusMonths(1)}:late",
                    context.getString(R.string.reminder_card_overdue, card.name),
                    context.getString(R.string.reminder_card_owed, Fmt.money(context, status.overdue, locale, currency = card.currency)),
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
                " " + context.getString(R.string.reminder_card_minimum, Fmt.money(context, status.minimum, locale, currency = card.currency)) else ""
            Reminder(
                "card:${card.id}:${status.nextDue}:$step",
                if (step == 0) context.getString(R.string.reminder_card_due_today, card.name)
                else context.getString(R.string.reminder_card_due_in, card.name, status.daysLeft),
                context.getString(R.string.reminder_card_owed, Fmt.money(context, due, locale, currency = card.currency)) + minimum,
            )
        }
    }

    /**
     * Short recap of the budget month that just ended, offered on the first three days of the new one so a
     * missed daily run still delivers it. Skipped when that month had no spending.
     */
    /** In the first three days of a new budget quarter (January, April, July, October budget months), the quarter review. */
    private fun quarterReview(today: LocalDate, starts: MonthStarts): Reminder? {
        val month = budgetMonthOf(today, starts)
        if ((month.monthValue - 1) % 3 != 0) return null
        if (today.isAfter(Period.month(month, starts).startDate.plusDays(2))) return null
        val span = com.baytna.domain.finance.ReviewSpan.quarterOf(month).previous()
        return Reminder("quarter:${span.id}", context.getString(R.string.period_notify_title, span.quarter!!, span.year),
            context.getString(R.string.period_notify_text), route = com.baytna.app.ui.Routes.period(span))
    }

    /** Saturday's check-in on the week that ended yesterday (Saturday to Friday). Skipped for a week with no entries. */
    private suspend fun weekCheckIn(householdId: String, today: LocalDate, locale: java.util.Locale): Reminder? {
        if (today.dayOfWeek != java.time.DayOfWeek.SATURDAY) return null
        val snapshot = repo.observeSnapshot().first() ?: return null
        if (snapshot.household.id != householdId) return null
        val week = com.baytna.domain.finance.Weeks.lastComplete(today)
        val summary = com.baytna.domain.finance.WeekCalculator.summarize(snapshot.spendableLedger, week)
        if (!summary.hasEntries) return null
        val spent = Fmt.money(context, summary.spent, locale)
        val diff = summary.underUsual
        val text = when {
            diff == null -> context.getString(R.string.week_spent, spent)
            diff.minor >= 0 -> context.getString(R.string.week_under_usual_text, spent, Fmt.money(context, diff, locale))
            else -> context.getString(R.string.week_over_usual_text, spent, Fmt.money(context, -diff, locale))
        }
        return Reminder("week:${week.startDate}", context.getString(R.string.week_check_in), text)
    }

    private suspend fun recap(householdId: String, today: LocalDate, starts: MonthStarts, locale: java.util.Locale): Reminder? {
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
        val parts = mutableListOf(context.getString(R.string.recap_spent, Fmt.money(context, total, locale)))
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
            route = com.baytna.app.ui.Routes.review(last))
    }

    /** Shows reminders not shown before. Returns how many were posted. */
    @SuppressLint("MissingPermission") // checked by hasPermission() above the notify calls
    suspend fun run(today: LocalDate = LocalDate.now(CAIRO)): Int {
        if (!settings.settings.first().remindersEnabled || !hasPermission()) return 0
        val all = compute(today)
        val sent = settings.sentReminders.first()
        val fresh = all.filter { it.key !in sent }
        if (fresh.isEmpty()) return 0
        ensureChannel()
        val nm = NotificationManagerCompat.from(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        for (r in fresh) {
            val n = NotificationCompat.Builder(context, CHANNEL)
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
                .build()
            try {
                nm.notify(r.key.hashCode(), n)
            } catch (e: SecurityException) {
                return 0
            }
        }
        // Keep only keys that can still come back, so the set stays small.
        settings.setSentReminders((sent + fresh.map { it.key }).filter { k -> all.any { it.key == k } }.toSet())
        return fresh.size
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminders_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    companion object {
        const val CHANNEL = "reminders"
        const val WORK = "baytna-reminders"
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as BaytnaApp).container.reminders.run()
        return Result.success()
    }
}
