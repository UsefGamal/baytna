package com.baytna.app.ui.screens

import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.prefs.AppPalette
import com.baytna.app.data.prefs.ThemeMode
import com.baytna.app.ui.AppState
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.currentLocale
import com.baytna.app.ui.lock.AppLock
import com.baytna.app.ui.lock.findFragmentActivity
import com.baytna.domain.time.CAIRO
import com.baytna.domain.time.MAX_MONTH_START_DAY
import com.baytna.domain.time.MonthStarts
import com.baytna.domain.time.Period
import com.baytna.domain.time.budgetMonthOf
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** More > Settings: everything that is set once and rarely touched, so More stays a list of places to go. */
@Composable
fun SettingsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val context = LocalContext.current
    val language = currentLocale().language
    SubScreen(stringResource(R.string.settings_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    // The month in progress with its real dates, so the example never differs from the month selectors.
                    val example = budgetMonthOf(LocalDate.now(CAIRO), state.monthStarts)
                    Text(
                        if (day == 1) stringResource(R.string.month_start_hint_calendar)
                        else stringResource(R.string.month_start_hint, Fmt.monthTitle(example, currentLocale()),
                            Fmt.periodRange(Period.month(example, state.monthStarts), currentLocale())),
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
                RemindersCard(vm, state)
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
        }
    }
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
