package com.spendpulse.ui

import android.Manifest
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Typeface
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spendpulse.CrashLog
import com.spendpulse.SpendApp
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.SmsImporter
import com.spendpulse.receiver.SpendNotificationListener
import com.spendpulse.security.AppLock
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private lateinit var lock: AppLock
    private var locked by mutableStateOf(false)
    private var onboarded by mutableStateOf(true)
    private var askSignIn by mutableStateOf(false)
    /** What to do once the unlock animation has covered the screen. Null when none is running. */
    private var reveal by mutableStateOf<(() -> Unit)?>(null)
    private var revealing by mutableStateOf(false)
    private var stoppedAt = 0L
    private var importing = false

    // Registered as a field, which is the supported point in the lifecycle to do it.
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.READ_SMS] == true) importOldMessagesOnce()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If the last run died, show the stack trace instead of starting up again.
        // Built from plain Android views on purpose: it still works if Compose is what broke.
        CrashLog.read(this)?.let { report -> showCrashReport(report); return }

        // Hides app content in recents and blocks screenshots. Remove this line if you want screenshots.
        try {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } catch (_: Throwable) {
        }

        ThemePref.load(applicationContext)
        AmountMask.load(applicationContext)
        clearRepeatedRowsOnce()
        MerchantIcons.load(applicationContext)
        CategoryStore.load(applicationContext)
        lock = AppLock(applicationContext)
        onboarded = lock.onboarded
        locked = lock.hasPin
        askSignIn = com.spendpulse.auth.Account.shouldAsk(applicationContext)

        setContent {
            SpendTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // Asked for once the first frame is up, so a denied dialog cannot stall startup.
                    LaunchedEffect(Unit) {
                        try {
                            permissions.launch(
                                arrayOf(
                                    Manifest.permission.RECEIVE_SMS,
                                    Manifest.permission.READ_SMS,
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            )
                        } catch (_: Throwable) {
                        }
                        importOldMessagesOnce()
                    }
                    Box(Modifier.fillMaxSize()) {
                        AnimatedContent(
                            targetState = when { askSignIn -> 3; !onboarded -> 0; locked -> 1; else -> 2 },
                            transitionSpec = {
                                (fadeIn(tween(350)) + scaleIn(tween(350), initialScale = .92f)).togetherWith(fadeOut(tween(180)))
                            },
                            label = "gate"
                        ) { gate ->
                            when (gate) {
                                3 -> SignInScreen(
                                    this@MainActivity,
                                    // Straight into Home only when no PIN screen comes next.
                                    onSignedIn = { if (onboarded && !locked) open { askSignIn = false } else askSignIn = false },
                                    onSkip = { askSignIn = false }
                                )
                                0 -> PinSetupScreen(lock, this@MainActivity, allowSkip = true) { open { onboarded = true; locked = false } }
                                1 -> LockScreen(lock, this@MainActivity) { open { locked = false } }
                                else -> AppRoot(viewModel(), lock, this@MainActivity) { locked = true }
                            }
                        }
                        if (revealing) UnlockReveal(
                            onCovered = { reveal?.invoke(); reveal = null },
                            onFinished = { revealing = false }
                        )
                    }
                }
            }
        }
        handleQuickAdd(intent)
        handleDues(intent)
    }

    /** Runs the unlock animation, and [enter] once it has covered the screen. */
    private fun open(enter: () -> Unit) {
        if (revealing) return
        reveal = enter
        revealing = true
    }

    /** Sign-out, or "Sign in" from Profile: back to the sign-in screen. */
    fun showSignIn() { askSignIn = true }

    fun signOut() {
        lifecycleScope.launch {
            com.spendpulse.auth.Account.signOut(this@MainActivity)
            showSignIn()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQuickAdd(intent)
        handleDues(intent)
    }

    /** A reminder notification opens the Upcoming screen. */
    private fun handleDues(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_DUES, false) == true) {
            intent.removeExtra(EXTRA_DUES)
            DuesBus.open.value = true
        }
    }

    /** The Quick Settings tile opens the app straight to Add cash. */
    private fun handleQuickAdd(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_QUICK_ADD, false) == true) {
            // Removed so that turning the phone does not open the sheet again.
            intent.removeExtra(EXTRA_QUICK_ADD)
            com.spendpulse.ui.QuickAddBus.openCash.value = true
        }
    }

    private fun showCrashReport(report: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(36, 56, 36, 36)
        }
        root.addView(TextView(this).apply {
            text = "SpendPulse stopped last time. Send this to Claude."
            setTextColor(Color.BLACK)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(Button(this).apply {
            text = "Share this report"
            setOnClickListener {
                try {
                    startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "SpendPulse crash")
                                putExtra(Intent.EXTRA_TEXT, report)
                            },
                            "Send the crash report"
                        )
                    )
                } catch (_: Throwable) {
                }
            }
        })
        root.addView(Button(this).apply {
            text = "Clear and start the app"
            setOnClickListener { CrashLog.clear(this@MainActivity); recreate() }
        })
        root.addView(ScrollView(this).apply {
            addView(TextView(this@MainActivity).apply {
                text = report
                setTextColor(Color.BLACK)
                textSize = 10f
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    /** First run: read the last 90 days of bank SMS so totals are correct from day one. */
    private fun importOldMessagesOnce() {
        try {
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                com.spendpulse.data.BalanceStore.scanOnce(applicationContext)
                com.spendpulse.data.SimStore.scanOnce(applicationContext)
            }
            lifecycleScope.launch {
                try { com.spendpulse.data.EmiFetcher.scan(applicationContext) } catch (_: Exception) {}
            }
            val prefs = getSharedPreferences("app", MODE_PRIVATE)
            // Start-up and the permission result both land here, and the saved flag is only set
            // once a read finishes, so without `importing` a second read ran alongside the first.
            if (prefs.getBoolean("old_sms_imported", false) || importing) return
            importing = true
            lifecycleScope.launch {
                try {
                    val n = SmsImporter.run(applicationContext, (application as SpendApp).repo, System.currentTimeMillis() - 90L * 86_400_000L)
                    if (n >= 0) prefs.edit().putBoolean("old_sms_imported", true).apply()
                } finally {
                    importing = false
                }
            }
        } catch (_: Throwable) {
            importing = false
        }
    }

    /** One time: removes copies of an inbox message that an earlier build saved twice. */
    private fun clearRepeatedRowsOnce() {
        try {
            val prefs = getSharedPreferences("app", MODE_PRIVATE)
            if (prefs.getBoolean("inbox_repeats_cleared", false)) return
            lifecycleScope.launch {
                try {
                    (application as SpendApp).repo.removeRepeatedInboxRows()
                    prefs.edit().putBoolean("inbox_repeats_cleared", true).apply()
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    override fun onStop() { super.onStop(); stoppedAt = System.currentTimeMillis() }

    override fun onStart() {
        super.onStart()
        if (!::lock.isInitialized) return          // the crash screen is showing
        val grace = if (ExternalTask.consume()) ExternalTask.GRACE_MS else LOCK_AFTER_MS
        if (lock.hasPin && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > grace) locked = true
        // Some phones silently unbind the listener; ask the system to reconnect it.
        try {
            NotificationListenerService.requestRebind(ComponentName(this, SpendNotificationListener::class.java))
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val LOCK_AFTER_MS = 30_000L
        const val EXTRA_QUICK_ADD = "quick_add_cash"
        const val EXTRA_DUES = "open_dues"
    }
}
