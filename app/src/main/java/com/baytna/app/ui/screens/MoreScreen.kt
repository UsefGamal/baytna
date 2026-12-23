package com.baytna.app.ui.screens

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.TextButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import java.time.ZoneOffset
import java.time.Instant
import java.time.LocalDate
import com.baytna.app.ui.MonthSelector
import com.baytna.domain.time.budgetMonthOf
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.MonthStarts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.prefs.AppPalette
import com.baytna.app.data.prefs.ThemeMode
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.lock.AppLock
import com.baytna.app.ui.lock.findFragmentActivity
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.Fmt
import com.baytna.domain.time.MAX_MONTH_START_DAY
import com.baytna.domain.time.Period
import java.time.YearMonth
import android.widget.Toast

@Composable
fun MoreScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val context = LocalContext.current
    val language = currentLocale().language
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setReminders(granted)
        if (!granted) Toast.makeText(context, R.string.reminders_denied, Toast.LENGTH_LONG).show()
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard(title = stringResource(R.string.sync_and_backup)) {
                val linked = state.settings.linkedHouseholdId == state.snapshot.household.id
                Text(
                    when {
                        !linked -> stringResource(R.string.sync_off, state.pendingSync)
                        state.pendingSync > 0 -> stringResource(R.string.sync_waiting, state.pendingSync)
                        else -> stringResource(R.string.sync_up_to_date)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                NavRow(Icons.Filled.Cloud, stringResource(R.string.cloud_title)) { nav.navigate("cloud") }
                NavRow(Icons.Filled.Backup, stringResource(R.string.data_title)) { nav.navigate("data") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_month)) {
                NavRow(Icons.Filled.Payments, stringResource(R.string.salary_title)) { nav.navigate("salary-day") }
                NavRow(Icons.Filled.Timeline, stringResource(R.string.forecast_title)) { nav.navigate("forecast") }
                NavRow(Icons.Filled.Sms, stringResource(R.string.captured_title)) { nav.navigate("captured") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_bills)) {
                NavRow(Icons.Filled.Autorenew, stringResource(R.string.recurring)) { nav.navigate("recurring") }
                NavRow(Icons.Filled.Subscriptions, stringResource(R.string.subscriptions)) { nav.navigate("subscriptions") }
                NavRow(Icons.Filled.DateRange, stringResource(R.string.yearly_title)) { nav.navigate("yearly") }
                NavRow(Icons.Filled.Handshake, stringResource(R.string.debts_title)) { nav.navigate("debts") }
                NavRow(Icons.Filled.Groups, stringResource(R.string.gameya_title)) { nav.navigate("gameyas") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.more_savings)) {
                NavRow(Icons.Filled.PieChart, stringResource(R.string.plan_title)) { nav.navigate("savings-plan") }
                NavRow(Icons.Filled.Savings, stringResource(R.string.savings_goals)) { nav.navigate("savings") }
                NavRow(Icons.AutoMirrored.Filled.TrendingUp, stringResource(R.string.investments_title)) { nav.navigate("investments") }
                NavRow(Icons.Filled.Flag, stringResource(R.string.fi_title)) { nav.navigate("freedom") }
                NavRow(Icons.Filled.CurrencyExchange, stringResource(R.string.rates_title)) { nav.navigate("rates") }
                NavRow(Icons.Filled.VolunteerActivism, stringResource(R.string.zakat_title)) { nav.navigate("zakat") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.records)) {
                NavRow(Icons.Filled.Assessment, stringResource(R.string.reports)) { nav.navigate("reports") }
                NavRow(Icons.Filled.History, stringResource(R.string.activity)) { nav.navigate("activity") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.household)) {
                NavRow(Icons.Filled.AccountBalanceWallet, stringResource(R.string.accounts)) { nav.navigate("accounts") }
                NavRow(Icons.Filled.Category, stringResource(R.string.categories)) { nav.navigate("categories") }
                NavRow(Icons.Filled.Group, stringResource(R.string.members)) { nav.navigate("members") }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.this_phone_belongs_to)) {
                ChipRow {
                    state.snapshot.members.forEach { m ->
                        FilterChip(m.id == state.me.id, { vm.setCurrentMember(m.id) }, label = { Text(m.displayName) })
                    }
                }
                Text(stringResource(R.string.this_phone_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = stringResource(R.string.budget_month)) {
                val day = state.monthStarts.usualDay
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (day == 1) stringResource(R.string.month_starts_calendar) else stringResource(R.string.month_starts_on_day, day),
                        style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { vm.setMonthStartDay(day - 1) }, enabled = day > 1) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.month_start_earlier))
                    }
                    IconButton(onClick = { vm.setMonthStartDay(day + 1) }, enabled = day < MAX_MONTH_START_DAY) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.month_start_later))
                    }
                }
                val example = YearMonth.of(2026, 12)
                Text(
                    if (day == 1) stringResource(R.string.month_start_hint_calendar)
                    else stringResource(R.string.month_start_hint, Fmt.monthTitle(example, currentLocale()),
                        Fmt.periodRange(Period.month(example, MonthStarts(day)), currentLocale())),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleMonthStart(state.monthStarts, vm::setMonthStart)
            }
        }
        item {
            SectionCard(title = stringResource(R.string.app_lock)) {
                SwitchRow(stringResource(R.string.app_lock_hint), state.settings.appLock, { on ->
                    val activity = context.findFragmentActivity()
                    when {
                        activity == null -> Unit
                        !AppLock.isAvailable(context) ->
                            Toast.makeText(context, R.string.app_lock_unavailable, Toast.LENGTH_LONG).show()
                        // Ask once before changing it, so someone holding an unlocked phone cannot just switch it off.
                        else -> AppLock.prompt(activity) { vm.setAppLock(on) }
                    }
                }, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            SectionCard(title = stringResource(R.string.reminders)) {
                SwitchRow(stringResource(R.string.reminders_hint), state.settings.remindersEnabled, { on ->
                    if (on && android.os.Build.VERSION.SDK_INT >= 33 && !vm.container.reminders.hasPermission()) {
                        permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        vm.setReminders(on)
                    }
                }, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            SectionCard(title = stringResource(R.string.appearance)) {
                val mode = state.settings.themeMode
                ChipRow {
                    FilterChip(mode == ThemeMode.SYSTEM, { vm.setTheme(ThemeMode.SYSTEM) }, label = { Text(stringResource(R.string.theme_system)) })
                    FilterChip(mode == ThemeMode.LIGHT, { vm.setTheme(ThemeMode.LIGHT) }, label = { Text(stringResource(R.string.theme_light)) })
                    FilterChip(mode == ThemeMode.DARK, { vm.setTheme(ThemeMode.DARK) }, label = { Text(stringResource(R.string.theme_dark)) })
                }
                Text(stringResource(R.string.color_theme), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val palette = state.settings.palette
                ChipRow {
                    FilterChip(palette == AppPalette.EVERGREEN, { vm.setPalette(AppPalette.EVERGREEN) }, label = { Text(stringResource(R.string.palette_evergreen)) })
                    FilterChip(palette == AppPalette.NILE, { vm.setPalette(AppPalette.NILE) }, label = { Text(stringResource(R.string.palette_nile)) })
                    FilterChip(palette == AppPalette.FRESH, { vm.setPalette(AppPalette.FRESH) }, label = { Text(stringResource(R.string.palette_fresh)) })
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.language)) {
                ChipRow {
                    FilterChip(language != "ar", { AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("en")) },
                        label = { Text("English") })
                    FilterChip(language == "ar", { AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags("ar")) },
                        label = { Text("العربية") })
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.tour_help)) {
                NavRow(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.tour_title)) { nav.navigate("tour") }
                Text(stringResource(R.string.tour_more_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Text(stringResource(R.string.about_line), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun NavRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Picks a budget month and gives it its own start date, for a salary that comes on a different day each month. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleMonthStart(starts: MonthStarts, onSet: (YearMonth, LocalDate?) -> Unit) {
    val locale = currentLocale()
    var month by rememberSaveable { mutableStateOf(budgetMonthOf(LocalDate.now(CAIRO), starts)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val start = starts.startOf(month)

    Text(stringResource(R.string.month_own_start_title), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.month_own_start_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    MonthSelector(month, { month = it }, starts = starts)
    OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.month_own_start_button, Fmt.dayHeader(start, locale)))
    }
    if (month in starts.dates) {
        TextButton(onClick = { onSet(month, null) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.month_own_start_reset))
        }
    }
    if (starts.dates.isNotEmpty()) {
        Text(
            stringResource(R.string.month_own_start_list, starts.dates.keys.sorted().joinToString(" · ") { Fmt.monthTitle(it, locale) }),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (picking) {
        val allowed = remember(starts, month) { starts.allowedStarts(month) }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcDate(utcTimeMillis) in allowed
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let(::utcDate)?.takeIf { it in allowed }?.let { onSet(month, it) }
                    picking = false
                }) { Text(stringResource(R.string.set_date)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(pickerState) }
    }
}

/** The date picker reports days as UTC midnights. */
private fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
