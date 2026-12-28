package com.baytna.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.baytna.domain.time.clampStartDay
import com.baytna.domain.zakat.ZakatDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The app's color palette. The House is the default; the others keep their colors on every page except Home. */
enum class AppPalette { HOUSE, EVERGREEN, NILE, FRESH }

data class Settings(
    /** Which household member is using this phone. Set from the cloud membership once the phone is linked. */
    val currentMemberId: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val palette: AppPalette = AppPalette.HOUSE,
    /** The household this phone syncs with the cloud, once sync is turned on or the phone joined one. */
    val linkedHouseholdId: String? = null,
    val lastSyncAt: Long? = null,
    /** Daily reminders for due recurring items and budgets close to their limit. */
    val remindersEnabled: Boolean = false,
    /** Mishmish the cat asks about one waiting thing at a time on Home. Off: it only says how many are waiting. */
    val catQuestions: Boolean = true,
    /** "Not now" was tapped on Home's offer to turn reminders on. */
    val reminderOfferDismissed: Boolean = false,
    /**
     * Day of the month a budget month starts (1 = calendar months). 25 makes "December" run 25 Nov to 24 Dec.
     * The household row is the source of truth; screens read it through [com.baytna.app.ui.AppState.Ready.settings].
     * The stored value is only the old per-phone setting, copied to the household once.
     */
    val monthStartDay: Int = 1,
    /** Privacy mode: every money amount shows as •••• until the eye button on Home is tapped again. */
    val hideAmounts: Boolean = false,
    /** App lock: fingerprint, face or the phone's screen lock is asked when Baytna opens or comes back after a minute. */
    val appLock: Boolean = false,
    /** The app tour was finished or skipped on this phone, so it no longer opens by itself. */
    val tourSeen: Boolean = false,
    /** Fetch dollar, euro, riyal and gold prices once a day (only one phone of the household needs to). */
    val autoPrices: Boolean = true,
    /** Only fetch prices on Wi-Fi. */
    val pricesWifiOnly: Boolean = false,
    /** Financial freedom: FI number = yearly spending × this (20-40, default 30). */
    val fiMultiplier: Int = com.baytna.domain.invest.FiSettings.DEFAULT_MULTIPLIER,
    /** Financial freedom: assumed yearly return above inflation, in basis points (default 500 = 5%). */
    val fiRealReturnBps: Int = com.baytna.domain.invest.FiSettings.DEFAULT_REAL_RETURN_BPS,
    /** Financial freedom: savings-rate target in whole percent; 0 = none. */
    val savingsRateTarget: Int = 0,
    /** Salary day checklist: steps ticked by hand on this phone, as "2027-01:INVEST". */
    val salaryStepsMarked: Set<String> = emptySet(),
    /** Balance forecast: the account that pays gam'eyas, debts and savings; null = the one the salary goes into. */
    val forecastAccountId: String? = null,
    /** Zakat calculator: ids of accounts, holdings and debts switched off on this phone. */
    val zakatExcluded: Set<String> = emptySet(),
    /** Zakat calculator: count certificates by 10% of their interest instead of 2.5% of their value. */
    val zakatCertificateInterest: Boolean = false,
    /** Zakat calculator: the Hijri day zakat falls due, or null until it is set. */
    val zakatDay: ZakatDay? = null,
) {
    val fiSettings: com.baytna.domain.invest.FiSettings get() = com.baytna.domain.invest.FiSettings(
        fiMultiplier, fiRealReturnBps, savingsRateTarget.takeIf { it > 0 },
    )
}

private val Context.dataStore by preferencesDataStore(name = "baytna_settings")

class SettingsStore(private val context: Context) {
    private val memberKey = stringPreferencesKey("current_member_id")
    private val themeKey = stringPreferencesKey("theme_mode")
    private val paletteKey = stringPreferencesKey("palette_house") // a new key, so every phone starts on the redesign
    private val linkedKey = stringPreferencesKey("linked_household_id")
    private val lastSyncKey = longPreferencesKey("last_sync_at")
    private val remindersKey = booleanPreferencesKey("reminders_enabled")
    private val monthStartKey = intPreferencesKey("month_start_day")
    private val hideAmountsKey = booleanPreferencesKey("hide_amounts")
    private val appLockKey = booleanPreferencesKey("app_lock")
    private val tourSeenKey = booleanPreferencesKey("tour_seen")
    private val autoPricesKey = booleanPreferencesKey("auto_prices")
    private val pricesWifiKey = booleanPreferencesKey("prices_wifi_only")
    private val fiMultiplierKey = intPreferencesKey("fi_multiplier")
    private val fiReturnKey = intPreferencesKey("fi_real_return_bps")
    private val savingsTargetKey = intPreferencesKey("savings_rate_target")
    private val salaryStepsKey = stringSetPreferencesKey("salary_steps_marked")
    private val forecastAccountKey = stringPreferencesKey("forecast_account_id")
    private val zakatExcludedKey = stringSetPreferencesKey("zakat_excluded")
    private val zakatInterestKey = booleanPreferencesKey("zakat_certificate_interest")
    private val zakatDayKey = stringPreferencesKey("zakat_day")
    private val sentRemindersKey = stringSetPreferencesKey("sent_reminders")
    private val reminderOfferKey = booleanPreferencesKey("reminder_offer_dismissed")
    private val catQuestionsKey = booleanPreferencesKey("cat_questions")
    private val reminderRunKey = stringPreferencesKey("last_reminder_run")
    private val doneStepsKey = stringSetPreferencesKey("done_one_time_steps")

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            currentMemberId = p[memberKey],
            themeMode = p[themeKey]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            palette = p[paletteKey]?.let { runCatching { AppPalette.valueOf(it) }.getOrNull() } ?: AppPalette.HOUSE,
            linkedHouseholdId = p[linkedKey],
            lastSyncAt = p[lastSyncKey],
            remindersEnabled = p[remindersKey] ?: false,
            reminderOfferDismissed = p[reminderOfferKey] ?: false,
            catQuestions = p[catQuestionsKey] ?: true,
            monthStartDay = clampStartDay(p[monthStartKey] ?: 1),
            hideAmounts = p[hideAmountsKey] ?: false,
            appLock = p[appLockKey] ?: false,
            tourSeen = p[tourSeenKey] ?: false,
            autoPrices = p[autoPricesKey] ?: true,
            pricesWifiOnly = p[pricesWifiKey] ?: false,
            fiMultiplier = (p[fiMultiplierKey] ?: com.baytna.domain.invest.FiSettings.DEFAULT_MULTIPLIER)
                .coerceIn(com.baytna.domain.invest.FiSettings.MULTIPLIERS),
            fiRealReturnBps = (p[fiReturnKey] ?: com.baytna.domain.invest.FiSettings.DEFAULT_REAL_RETURN_BPS)
                .coerceIn(com.baytna.domain.invest.FiSettings.REAL_RETURNS_BPS),
            savingsRateTarget = (p[savingsTargetKey] ?: 0).coerceIn(0, 90),
            salaryStepsMarked = p[salaryStepsKey] ?: emptySet(),
            forecastAccountId = p[forecastAccountKey],
            zakatExcluded = p[zakatExcludedKey].orEmpty(),
            zakatCertificateInterest = p[zakatInterestKey] ?: false,
            zakatDay = ZakatDay.decode(p[zakatDayKey]),
        )
    }

    /** One-time upgrade steps this phone has already run. */
    suspend fun isStepDone(step: String): Boolean = context.dataStore.data.first()[doneStepsKey].orEmpty().contains(step)

    suspend fun markStepDone(step: String) {
        context.dataStore.edit { it[doneStepsKey] = it[doneStepsKey].orEmpty() + step }
    }

    suspend fun setCurrentMember(id: String) {
        context.dataStore.edit { it[memberKey] = id }
    }

    suspend fun setAutoPrices(on: Boolean) {
        context.dataStore.edit { it[autoPricesKey] = on }
    }

    suspend fun setPricesWifiOnly(on: Boolean) {
        context.dataStore.edit { it[pricesWifiKey] = on }
    }

    suspend fun setFiSettings(multiplier: Int, realReturnBps: Int, savingsRateTarget: Int) {
        context.dataStore.edit {
            it[fiMultiplierKey] = multiplier.coerceIn(com.baytna.domain.invest.FiSettings.MULTIPLIERS)
            it[fiReturnKey] = realReturnBps.coerceIn(com.baytna.domain.invest.FiSettings.REAL_RETURNS_BPS)
            it[savingsTargetKey] = savingsRateTarget.coerceIn(0, 90)
        }
    }

    /** Ticks or unticks a salary day step for [month]; ticks from other months are dropped. */
    suspend fun markSalaryStep(month: java.time.YearMonth, step: com.baytna.domain.planning.SalaryStep, done: Boolean) {
        context.dataStore.edit { p ->
            val kept = p[salaryStepsKey].orEmpty().filter { it.startsWith("$month:") }.toSet()
            val key = "$month:${step.name}"
            p[salaryStepsKey] = if (done) kept + key else kept - key
        }
    }

    suspend fun setZakatCounted(id: String, counted: Boolean) {
        context.dataStore.edit { it[zakatExcludedKey] = it[zakatExcludedKey].orEmpty().let { off -> if (counted) off - id else off + id } }
    }

    suspend fun setZakatCertificateInterest(on: Boolean) {
        context.dataStore.edit { it[zakatInterestKey] = on }
    }

    suspend fun setZakatDay(day: ZakatDay) {
        context.dataStore.edit { it[zakatDayKey] = day.encode() }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[themeKey] = mode.name }
    }

    suspend fun setPalette(palette: AppPalette) {
        context.dataStore.edit { it[paletteKey] = palette.name }
    }

    suspend fun setLinkedHousehold(id: String?) {
        context.dataStore.edit { prefs ->
            if (id == null) {
                prefs.remove(linkedKey)
            } else {
                prefs[linkedKey] = id
            }
        }
    }

    suspend fun setLastSyncAt(at: Long) {
        context.dataStore.edit { it[lastSyncKey] = at }
    }

    suspend fun dismissReminderOffer() {
        context.dataStore.edit { it[reminderOfferKey] = true }
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        context.dataStore.edit { it[remindersKey] = enabled }
    }

    suspend fun setMonthStartDay(day: Int) {
        context.dataStore.edit { it[monthStartKey] = clampStartDay(day) }
    }

    suspend fun setCatQuestions(on: Boolean) {
        context.dataStore.edit { it[catQuestionsKey] = on }
    }

    suspend fun setHideAmounts(hide: Boolean) {
        context.dataStore.edit { it[hideAmountsKey] = hide }
    }

    suspend fun setAppLock(on: Boolean) {
        context.dataStore.edit { it[appLockKey] = on }
    }

    suspend fun setForecastAccount(id: String) {
        context.dataStore.edit { it[forecastAccountKey] = id }
    }

    suspend fun setTourSeen() {
        context.dataStore.edit { it[tourSeenKey] = true }
    }

    /** Reminder keys already shown, so each reminder appears once. */
    val sentReminders: Flow<Set<String>> = context.dataStore.data.map { it[sentRemindersKey] ?: emptySet() }

    /** The last day the reminder check ran, so a morning the phone was off is caught up later that day. */
    val lastReminderRun: Flow<java.time.LocalDate?> = context.dataStore.data.map { p ->
        p[reminderRunKey]?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
    }

    suspend fun setLastReminderRun(day: java.time.LocalDate) {
        context.dataStore.edit { it[reminderRunKey] = day.toString() }
    }

    suspend fun setSentReminders(keys: Set<String>) {
        context.dataStore.edit { it[sentRemindersKey] = keys }
    }
}
