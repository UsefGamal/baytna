package com.baytna.app.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.baytna.app.R
import com.baytna.app.ui.AppState
import com.baytna.app.ui.MainViewModel

/** Turns reminders on or off, asking Android for the notification permission first when it is needed. */
@Composable
internal fun rememberReminderSwitch(vm: MainViewModel): (Boolean) -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setReminders(granted)
        if (!granted) Toast.makeText(context, R.string.reminders_denied, Toast.LENGTH_LONG).show()
    }
    return { on ->
        when {
            !on || vm.container.reminders.hasPermission() -> vm.setReminders(on)
            Build.VERSION.SDK_INT >= 33 -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> openNotificationSettings(context)
        }
    }
}

/** The phone's page for Baytna's notifications, where each topic has its own switch. */
private fun openNotificationSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
}

/** Settings: the switch, a warning while the phone blocks notifications, and the way to each topic's own switch. */
@Composable
internal fun RemindersSetting(vm: MainViewModel, state: AppState.Ready) {
    val context = LocalContext.current
    val turn = rememberReminderSwitch(vm)
    val on = state.settings.remindersEnabled
    var allowed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(on) {
        // Read again on return from the phone's settings.
        allowed = vm.container.reminders.hasPermission()
        onPauseOrDispose { }
    }
    SwitchSetting(Icons.Filled.Notifications, stringResource(R.string.reminders), stringResource(R.string.reminders_hint), on, turn)
    if (on) {
        if (!allowed) {
            Text(stringResource(R.string.reminders_blocked), Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        TextButton(onClick = { openNotificationSettings(context) }, Modifier.padding(start = 48.dp)) {
            Text(stringResource(if (allowed) R.string.reminders_topics else R.string.reminders_allow))
        }
    }
}

/** Home's one-time offer: reminders are off until someone turns them on, and the switch is easy to miss. */
@Composable
internal fun ReminderOffer(vm: MainViewModel) {
    val turn = rememberReminderSwitch(vm)
    Text(stringResource(R.string.reminder_offer_title), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.reminder_offer_text), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { turn(true) }) { Text(stringResource(R.string.reminder_offer_on)) }
        TextButton(onClick = { vm.dismissReminderOffer() }) { Text(stringResource(R.string.reminder_offer_later)) }
    }
}
