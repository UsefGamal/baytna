package com.baytna.app.capture

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.baytna.app.BaytnaApp
import com.baytna.app.MainActivity
import com.baytna.app.R
import com.baytna.app.data.repo.CaptureChannel
import com.baytna.app.data.repo.CaptureRepository
import com.baytna.app.notify.hideOnLockScreen
import com.baytna.app.ui.Fmt
import com.baytna.app.ui.HIDDEN_AMOUNT
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Phone-side plumbing for auto-capture: permissions, the "to review" notification, and the inbox scan. */
object Capture {
    const val CHANNEL = "capture"
    private const val NOTIFICATION_ID = 7301

    /** False in the sideload build, which leaves the SMS permissions out of its manifest (see app/build.gradle.kts). */
    fun smsSupported(context: Context): Boolean = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().contains(Manifest.permission.RECEIVE_SMS)
    }.getOrDefault(false)

    fun hasSmsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    fun canReadSms(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** False in the sideload build, which leaves the notification listener out of its manifest. */
    fun notificationCaptureSupported(context: Context): Boolean = runCatching {
        context.packageManager.getServiceInfo(ComponentName(context, CaptureListener::class.java), 0)
    }.isSuccess

    fun hasNotificationAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, CaptureListener::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun notificationAccessIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    /** Captures in the background and, when a new draft was made, posts one "to review" notification. */
    fun captureAsync(context: Context, text: String, channel: CaptureChannel, sender: String?, packageName: String?, receivedAt: Long, done: () -> Unit = {}) {
        val app = context.applicationContext as BaytnaApp
        app.container.appScope.launch {
            try {
                val id = runCatching { app.container.capture.capture(text, channel, sender, packageName, receivedAt) }.getOrNull()
                if (id != null) app.container.capture.get(id)?.let { d ->
                    val hide = app.container.settings.settings.first().hideAmounts
                    if (d.kind == com.baytna.app.data.repo.DraftKind.BROKER_FILL.name) notifyNew(context, hide, null, d.symbol ?: "Thndr")
                    else notifyNew(context, hide, Money(d.amountMinor), d.counterparty)
                }
            } finally {
                done()
            }
        }
    }

    /**
     * Reads the last [days] days of SMS from supported banks and wallets into drafts. Needs READ_SMS. Messages already
     * captured are skipped. Returns how many drafts were made.
     */
    suspend fun scanInbox(context: Context, repo: CaptureRepository, days: Int = 7): Int {
        if (!canReadSms(context)) return 0
        val since = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        var made = 0
        val rows = mutableListOf<Triple<String, String, Long>>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext() && rows.size < 500) {
                val address = c.getString(0) ?: continue
                val body = c.getString(1) ?: continue
                rows += Triple(address, body, c.getLong(2))
            }
        }
        for ((address, body, date) in rows) {
            if (repo.capture(body, CaptureChannel.SMS, sender = address, receivedAt = date) != null) made++
        }
        return made
    }

    @SuppressLint("MissingPermission") // checked just below
    private fun notifyNew(base: Context, hide: Boolean, amount: Money?, counterparty: String?) {
        // Before Android 13 only this context knows the language chosen in the app.
        val context = ContextCompat.getContextForLanguage(base)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.capture_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_REVIEW_CAPTURED)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val locale = context.resources.configuration.locales[0]
        val shown = amount?.let { if (hide) Fmt.withCurrency(context, HIDDEN_AMOUNT, CurrencyCode.BASE.name) else Fmt.money(context, it, locale) }
        val text = when {
            shown == null -> context.getString(R.string.capture_notification_fill, counterparty.orEmpty())
            counterparty.isNullOrBlank() -> shown
            else -> context.getString(R.string.capture_notification_at, shown, counterparty)
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.capture_notification_title))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .hideOnLockScreen(context, CHANNEL)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        } catch (e: SecurityException) {
            // Notifications were turned off: the draft still waits in the app.
        }
    }
}

/** New SMS from supported banks and wallets become drafts. Other messages are not read or stored. */
class SmsCaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // A long alert arrives in parts: join the parts of each sender.
        val bySender = messages.filterNotNull().groupBy { it.originatingAddress.orEmpty() }
        val pending = goAsync()
        var left = bySender.size
        if (left == 0) { pending.finish(); return }
        for ((sender, parts) in bySender) {
            val body = parts.joinToString("") { it.messageBody.orEmpty() }
            val at = parts.first().timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
            Capture.captureAsync(context, body, CaptureChannel.SMS, sender, null, at) {
                synchronized(this) { left--; if (left == 0) pending.finish() }
            }
        }
    }
}

/**
 * Reads notifications from bank and wallet apps (and SMS apps, by sender name) only when the user turns on
 * notification access for Baytna. Notifications from any other app are ignored without being stored.
 */
class CaptureListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT))
            ?.toString() ?: return
        val messagingApp = MESSAGING_HINTS.any { pkg.contains(it) }
        val sender = if (messagingApp) title else null
        val broker = com.baytna.domain.capture.InvestAlerts.isBroker(pkg, "")
        if (!messagingApp && !broker && com.baytna.domain.capture.AlertParser.sourceFor(null, pkg) == null) return
        Capture.captureAsync(this, text, CaptureChannel.NOTIFICATION, sender, if (messagingApp) null else pkg, sbn.postTime)
    }

    private companion object {
        val MESSAGING_HINTS = listOf("messaging", ".mms", ".sms", "android.messages")
    }
}
