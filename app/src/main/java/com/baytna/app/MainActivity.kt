package com.baytna.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baytna.app.data.prefs.Settings
import com.baytna.app.data.prefs.ThemeMode
import com.baytna.app.ui.BaytnaRoot
import com.baytna.app.ui.lock.AppLock
import com.baytna.app.ui.lock.LockScreen
import com.baytna.app.ui.theme.BaytnaTheme

class MainActivity : AppCompatActivity() {
    /** Starts locked on every fresh launch; [onStart] locks again after [AppLock.LOCK_AFTER_MS] in the background. */
    private var locked by mutableStateOf(true)
    private var backgroundAt = 0L

    /** Transaction type the quick-add widget asked for, until the app has opened the editor. */
    private var quickAdd by mutableStateOf<String?>(null)

    /** Opens the captured-transactions inbox (after sharing an alert into the app, or tapping its notification). */
    private var reviewCaptured by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null) {
            locked = savedInstanceState.getBoolean(KEY_LOCKED, true)
            backgroundAt = savedInstanceState.getLong(KEY_BACKGROUND_AT, 0L)
        }
        val container = (application as BaytnaApp).container
        if (savedInstanceState == null) {
            quickAdd = quickAddType(intent)
            handleCapture(intent)
        }
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: Settings()
            val dark = when (s.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(s.appLock) {
                // Keep balances out of the recent-apps preview while the lock is on.
                if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!s.appLock)
            }
            BaytnaTheme(darkTheme = dark, palette = s.palette) {
                when {
                    // Settings not read yet: show nothing, so nothing flashes before the lock.
                    settings == null -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                    // A phone whose screen lock was removed cannot be asked, so it is let in rather than locked out.
                    s.appLock && locked && AppLock.isAvailable(this) -> LockScreen { AppLock.prompt(this) { locked = false } }
                    else -> BaytnaRoot(container, quickAdd, { quickAdd = null }, reviewCaptured) { reviewCaptured = false }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        quickAddType(intent)?.let { quickAdd = it }
        handleCapture(intent)
    }

    private fun handleCapture(intent: Intent?) {
        when (intent?.action) {
            ACTION_REVIEW_CAPTURED -> reviewCaptured = true
            ACTION_OPEN_ROUTE -> intent.getStringExtra(EXTRA_ROUTE)?.let { com.baytna.app.ui.OpenRoute.pending.value = it }
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("image/") == true) {
                    // A portfolio screenshot: the import screen reads it on the phone and keeps nothing.
                    val uri = sharedImage(intent)
                    if (uri != null) com.baytna.app.capture.ScreenshotImport.pending.value = uri
                    return
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
                val container = (application as BaytnaApp).container
                lifecycleScope.launch {
                    val id = runCatching { container.capture.capture(text, com.baytna.app.data.repo.CaptureChannel.SHARE) }.getOrNull()
                    if (id == null) {
                        android.widget.Toast.makeText(this@MainActivity, R.string.capture_not_read, android.widget.Toast.LENGTH_LONG).show()
                    }
                    reviewCaptured = true
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val now = SystemClock.elapsedRealtime()
        // now < backgroundAt means the phone restarted.
        if (backgroundAt != 0L && (now - backgroundAt > AppLock.LOCK_AFTER_MS || now < backgroundAt)) locked = true
        backgroundAt = 0L
    }

    override fun onStop() {
        super.onStop()
        backgroundAt = SystemClock.elapsedRealtime()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LOCKED, locked)
        outState.putLong(KEY_BACKGROUND_AT, if (backgroundAt == 0L) SystemClock.elapsedRealtime() else backgroundAt)
    }

    @Suppress("DEPRECATION")
    private fun sharedImage(intent: Intent): android.net.Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    private fun quickAddType(intent: Intent?): String? =
        if (intent?.action == ACTION_QUICK_ADD) intent.getStringExtra(EXTRA_TYPE) ?: "EXPENSE" else null

    companion object {
        const val ACTION_QUICK_ADD = "com.baytna.app.action.QUICK_ADD"
        const val ACTION_REVIEW_CAPTURED = "com.baytna.app.action.REVIEW_CAPTURED"
        const val EXTRA_TYPE = "type"
        const val ACTION_OPEN_ROUTE = "com.baytna.app.action.OPEN_ROUTE"
        const val EXTRA_ROUTE = "route"
        private const val KEY_LOCKED = "app_locked"
        private const val KEY_BACKGROUND_AT = "background_at"
    }
}
