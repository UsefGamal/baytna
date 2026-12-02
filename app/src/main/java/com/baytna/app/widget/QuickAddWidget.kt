package com.baytna.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.baytna.app.MainActivity
import com.baytna.app.R

/**
 * Home-screen widget with two buttons that open the transaction editor as an expense or an income.
 * It shows no balances, and the app lock still applies when Baytna opens.
 */
class QuickAddWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick_add).apply {
            setOnClickPendingIntent(R.id.widget_add_expense, open(context, "EXPENSE", 1))
            setOnClickPendingIntent(R.id.widget_add_income, open(context, "INCOME", 2))
        }
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    private fun open(context: Context, type: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_QUICK_ADD)
            .putExtra(MainActivity.EXTRA_TYPE, type)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
