package com.baytna.app.ui.screens

import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.navigation.NavController
import com.baytna.app.R
import com.baytna.app.data.prefs.AppPalette
import com.baytna.app.data.prefs.ThemeMode
import com.baytna.app.ui.AppState
import com.baytna.app.ui.DetailsSheet
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.InfoButton
import com.baytna.app.ui.MainViewModel
import com.baytna.app.ui.MonthSelector
import com.baytna.app.ui.SectionCard
import com.baytna.app.ui.StatusTag
import com.baytna.app.ui.SwitchRow
import com.baytna.app.ui.Tone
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

private enum class Setting { OWNER, MONTH, THEME, COLORS, LANGUAGE }

/**
 * More > Settings: everything that is set once and rarely touched. Each row shows the current choice; tapping it opens
 * the choices with what they mean.
 */
@Composable
fun SettingsScreen(vm: MainViewModel, state: AppState.Ready, nav: NavController) {
    val context = LocalContext.current
    val arabic = currentLocale().language == "ar"
    var open by remember { mutableStateOf<Setting?>(null) }
    val day = state.monthStarts.usualDay
    SubScreen(stringResource(R.string.settings_title), nav) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(title = stringResource(R.string.household)) {
                    NavRow(Icons.Filled.CalendarMonth, stringResource(R.string.budget_month),
                        fact = if (day == 1) stringResource(R.string.month_starts_calendar) else stringResource(R.string.month_starts_on_day, day),
                    ) { open = Setting.MONTH }
                }
            }
            item {
                SectionCard(title = stringResource(R.string.this_phone)) {
                    NavRow(Icons.Filled.Person, stringResource(R.string.this_phone_belongs_to), fact = state.me.displayName) { open = Setting.OWNER }
                    SwitchSetting(Icons.Filled.Fingerprint, stringResource(R.string.app_lock), stringResource(R.string.app_lock_hint), state.settings.appLock) { on ->
                        val activity = context.findFragmentActivity()
                        when {
                            activity == null -> Unit
                            !AppLock.isAvailable(context) ->
                                Toast.makeText(context, R.string.app_lock_unavailable, Toast.LENGTH_LONG).show()
                            // Ask once before changing it, so someone holding an unlocked phone cannot just switch it off.
                            else -> AppLock.prompt(activity) { vm.setAppLock(on) }
                        }
                    }
                    RemindersSetting(vm, state)
                }
            }
            item {
                SectionCard(title = stringResource(R.string.appearance)) {
                    NavRow(Icons.Filled.DarkMode, stringResource(R.string.settings_mode), fact = stringResource(themeLabel(state.settings.themeMode))) { open = Setting.THEME }
                    NavRow(Icons.Filled.Palette, stringResource(R.string.color_theme), fact = stringResource(paletteLabel(state.settings.palette))) { open = Setting.COLORS }
                    NavRow(Icons.Filled.Language, stringResource(R.string.language), fact = if (arabic) "العربية" else "English") { open = Setting.LANGUAGE }
                }
            }
        }
    }
    val close = { open = null }
    when (open) {
        null -> Unit
        Setting.OWNER -> DetailsSheet(stringResource(R.string.this_phone_belongs_to), close) {
            FlowChips {
                state.snapshot.members.forEach { m ->
                    FilterChip(m.id == state.me.id, { vm.setCurrentMember(m.id) }, label = { Text(m.displayName) })
                }
            }
            Muted(stringResource(R.string.this_phone_hint))
        }
        Setting.MONTH -> DetailsSheet(stringResource(R.string.budget_month), close) { BudgetMonthSetting(vm, state) }
        Setting.THEME -> DetailsSheet(stringResource(R.string.settings_mode), close) {
            FlowChips {
                ThemeMode.entries.forEach { m ->
                    FilterChip(state.settings.themeMode == m, { vm.setTheme(m) }, label = { Text(stringResource(themeLabel(m))) })
                }
            }
        }
        Setting.COLORS -> DetailsSheet(stringResource(R.string.color_theme), close) {
            FlowChips {
                AppPalette.entries.forEach { p ->
                    FilterChip(state.settings.palette == p, { vm.setPalette(p) }, label = { Text(stringResource(paletteLabel(p))) })
                }
            }
        }
        Setting.LANGUAGE -> DetailsSheet(stringResource(R.string.language), close) {
            FlowChips {
                listOf("en" to "English", "ar" to "العربية").forEach { (tag, name) ->
                    FilterChip(arabic == (tag == "ar"), { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                        label = { Text(name) })
                }
            }
        }
    }
}

private fun themeLabel(m: ThemeMode) = when (m) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

private fun paletteLabel(p: AppPalette) = when (p) {
    AppPalette.HOUSE -> R.string.palette_house
    AppPalette.EVERGREEN -> R.string.palette_evergreen
    AppPalette.NILE -> R.string.palette_nile
    AppPalette.FRESH -> R.string.palette_fresh
}

/** An on/off setting: the switch covers the whole row, and [hint] sits behind the "i". */
/** A row that opens a page. [fact] is a line under the name; [tag] is a short state below it, so long names never wrap. */
@Composable
internal fun NavRow(icon: ImageVector, label: String, fact: String? = null, tag: String? = null, tone: Tone = Tone.WARN, onClick: () -> Unit) {
    val line: (@Composable () -> Unit)? = if (fact == null && tag == null) null else {
        {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (fact != null) Text(fact)
                if (tag != null) StatusTag(tag, tone)
            }
        }
    }
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = line,
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
internal fun SwitchSetting(icon: ImageVector, label: String, hint: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        SwitchRow(label, on, onChange, Modifier.weight(1f))
        InfoButton(label) { Text(hint) }
    }
}

/** The usual start day of a budget month, and a different date for one month. Shared by both phones. */
@Composable
internal fun BudgetMonthSetting(vm: MainViewModel, state: AppState.Ready) {
    val day = state.monthStarts.usualDay
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (day == 1) stringResource(R.string.month_starts_calendar) else stringResource(R.string.month_starts_on_day, day),
            style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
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
    Muted(
        if (day == 1) stringResource(R.string.month_start_hint_calendar)
        else stringResource(R.string.month_start_hint, Fmt.monthTitle(example, currentLocale()),
            Fmt.periodRange(Period.month(example, state.monthStarts), currentLocale())),
    )
    Spacer(Modifier.height(16.dp))
    SingleMonthStart(state.monthStarts, vm::setMonthStart)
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
