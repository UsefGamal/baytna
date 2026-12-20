package com.baytna.app

import android.app.Application
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class BaytnaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.sync.start()
        container.appScope.launch {
            // Only touch WorkManager when reminders were turned on.
            val s = container.settings.settings.first()
            if (s.remindersEnabled) container.reminders.schedule(true)
            com.baytna.app.data.prices.PriceScheduler.schedule(this@BaytnaApp, s.autoPrices, s.pricesWifiOnly)
        }
        // Keeps the safe-to-spend widget in step with new entries (on this phone or synced) and the hide-amounts switch.
        container.appScope.launch {
            combine(container.repository.observeSnapshot(), container.settings.settings.map { it.hideAmounts }) { a, b -> a to b }
                .debounce(1_000)
                .collect { runCatching { com.baytna.app.widget.SafeToSpendWidget.refresh(this@BaytnaApp) } }
        }
    }
}
