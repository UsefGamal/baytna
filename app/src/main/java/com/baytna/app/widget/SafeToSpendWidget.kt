package com.baytna.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.baytna.app.BaytnaApp
import com.baytna.app.MainActivity
import com.baytna.app.R
import com.baytna.app.data.repo.toAllocation
import com.baytna.app.ui.Fmt
import com.baytna.domain.finance.BudgetMath
import com.baytna.domain.finance.CashFlowCalculator
import com.baytna.domain.finance.SafeToSpendCalculator
import com.baytna.domain.money.Money
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import com.baytna.app.data.db.monthStarts
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Home-screen widget with the Home budget card's "Safe to spend" line: what is left in this budget month's limits,
 * split evenly over the days left. Same numbers as Home (spendable ledger only). When amounts are hidden in the app,
 * the widget shows a mask too, so nothing private sits on the home screen. Tapping it opens Baytna (app lock applies).
 */
class SafeToSpendWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val container = (context.applicationContext as BaytnaApp).container
        container.appScope.launch {
            try { render(context, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        private const val MASK = "••••"

        /** Redraws every placed copy; cheap no-op when none is on the home screen. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SafeToSpendWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private suspend fun render(base: Context, manager: AppWidgetManager, ids: IntArray) {
            // Before Android 13 only this context knows the language chosen in the app.
            val context = ContextCompat.getContextForLanguage(base)
            val container = (context.applicationContext as BaytnaApp).container
            val hidden = container.settings.settings.first().hideAmounts
            val locale = context.resources.configuration.locales[0]
            val today = LocalDate.now(CAIRO)
            val safe = runCatching {
                val repo = container.repository
                val h = repo.currentHousehold() ?: return@runCatching null
                val starts = h.monthStarts()
                val month = budgetMonthOf(today, starts)
                val period = Period.month(month, starts)
                val (budget, allocations) = repo.budgetWithAllocations(h.id, month) ?: return@runCatching null
                val snapshot = repo.observeSnapshot().first() ?: return@runCatching null
                val spending = CashFlowCalculator.spendingByCategory(snapshot.spendableLedgerIn(period))
                val report = BudgetMath.report(Money(budget.planningIncomeMinor), allocations.map { it.toAllocation() }, spending)
                SafeToSpendCalculator.of(report, period, today)
            }.getOrNull()

            val views = RemoteViews(context.packageName, R.layout.widget_safe_to_spend)
            if (safe == null) {
                views.setTextViewText(R.id.widget_safe_value, context.getString(R.string.widget_safe_no_budget))
                views.setViewVisibility(R.id.widget_safe_days, View.GONE)
            } else {
                val amount = if (hidden) MASK else Fmt.money(context, safe.perDay, locale)
                views.setTextViewText(R.id.widget_safe_value, context.getString(R.string.safe_to_spend_value, amount))
                views.setTextViewText(R.id.widget_safe_days, context.getString(R.string.safe_to_spend_days, safe.daysLeft))
                views.setViewVisibility(R.id.widget_safe_days, View.VISIBLE)
            }
            views.setOnClickPendingIntent(R.id.widget_root, open(context))
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun open(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, 3, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
