package com.baytna.app

import android.content.Context
import com.baytna.app.data.backup.Backups
import com.baytna.app.data.db.BaytnaDatabase
import com.baytna.app.data.prefs.SettingsStore
import com.baytna.app.data.repo.BaytnaRepository
import com.baytna.app.data.repo.CaptureRepository
import com.baytna.app.data.repo.DebtRepository
import com.baytna.app.data.prefs.PrefsCaptureHints
import com.baytna.app.data.sync.AndroidHouseholdKeys
import com.baytna.app.data.sync.FirebaseCloud
import com.baytna.app.data.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.baytna.app.notify.Reminders
import java.time.YearMonth
import com.baytna.domain.time.CAIRO

/** Manual dependency container. Small enough that a DI framework is not needed yet. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = BaytnaDatabase.build(context)
    val settings = SettingsStore(context)
    val repository = BaytnaRepository(database, actor = { settings.settings.first().currentMemberId })
    val debts = DebtRepository(database, repository)
    val invest = com.baytna.app.data.repo.InvestRepository(database, repository)
    /** API keys come from GitHub Actions secrets at build time (never from git); without one the keyless limits apply. */
    val prices = com.baytna.app.data.repo.PriceRepository(
        database, repository,
        stocks = com.baytna.app.data.prices.YahooStockFetcher(),
        tickers = { invest.tickers(it) },
        fetcher = com.baytna.app.data.prices.HttpPriceFetcher(BuildConfig.GOLDPRICE_DEV_KEY),
    )
    val capture = CaptureRepository(database)
    val captureHints = PrefsCaptureHints(context)
    val reminders = Reminders(context, repository, settings, debts, invest)
    val backups = Backups(database)
    val receipts = com.baytna.app.data.repo.ReceiptStore(context, database)

    private val firebase = FirebaseCloud.createOrNull(context)
    val sync = SyncManager(context, database, settings, firebase, firebase, appScope, AndroidHouseholdKeys(context))

    /** Month selected on Home/Transactions/Budgets/Insights, shared across tabs. */
    val selectedMonth = MutableStateFlow(YearMonth.now(CAIRO))
}
