package com.baytna.app.data.prices

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baytna.app.BaytnaApp
import com.baytna.app.data.repo.RefreshOutcome
import com.baytna.domain.invest.PriceSchedule
import com.baytna.domain.time.CAIRO
import kotlinx.coroutines.flow.first
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Schedules the daily price fetch (around 2 PM Cairo) on this phone. */
object PriceScheduler {
    private const val DAILY = "baytna-prices-daily"
    private const val CATCH_UP = "baytna-prices-now"

    private fun constraints(wifiOnly: Boolean) = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .build()

    /** Turns the daily fetch on or off, and runs one soon so a fresh install or a long-closed app catches up. */
    fun schedule(context: Context, enabled: Boolean, wifiOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(DAILY)
            wm.cancelUniqueWork(CATCH_UP)
            return
        }
        val delay = PriceSchedule.delayToNextRun(ZonedDateTime.now(CAIRO))
        val daily = PeriodicWorkRequestBuilder<PriceWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints(wifiOnly))
            .setInitialDelay(delay.toMinutes(), TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.UPDATE, daily)
        // Does nothing when prices are under 20 hours old, so it is cheap to run on every app start.
        val now = OneTimeWorkRequestBuilder<PriceWorker>()
            .setConstraints(constraints(wifiOnly))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniqueWork(CATCH_UP, ExistingWorkPolicy.KEEP, now)
    }
}

/**
 * Syncs first (the other phone may already have fetched today), then fetches prices only if they are still old.
 * Retries a few times when no source answers.
 */
class PriceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as BaytnaApp).container
        if (!container.settings.settings.first().autoPrices) return Result.success()
        container.sync.runSync()
        return when (container.prices.refresh(force = false).outcome) {
            RefreshOutcome.FAILED -> if (runAttemptCount < 3) Result.retry() else Result.success()
            else -> Result.success()
        }
    }
}
