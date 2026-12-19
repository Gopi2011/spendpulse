package com.spendpulse.ui

import android.Manifest
import android.content.ComponentName
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spendpulse.SpendApp
import com.spendpulse.data.SmsImporter
import com.spendpulse.receiver.SpendNotificationListener
import com.spendpulse.security.AppLock
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private lateinit var lock: AppLock
    private var locked by mutableStateOf(false)
    private var onboarded by mutableStateOf(true)
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hides app content in recents and blocks screenshots. Remove this line if you want screenshots.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            if (res[Manifest.permission.READ_SMS] == true) importOldMessagesOnce()
        }.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS, Manifest.permission.POST_NOTIFICATIONS))
        importOldMessagesOnce() // no-op unless permission was already granted

        lock = AppLock(applicationContext)
        onboarded = lock.onboarded
        locked = lock.hasPin

        setContent {
            SpendTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        !onboarded -> PinSetupScreen(lock, this, allowSkip = true) { onboarded = true; locked = false }
                        locked -> LockScreen(lock, this) { locked = false }
                        else -> AppRoot(viewModel(), lock, this) { locked = true }
                    }
                }
            }
        }
    }

    /** First run: read the last 90 days of bank SMS so totals are correct from day one. */
    private fun importOldMessagesOnce() {
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (prefs.getBoolean("old_sms_imported", false)) return
        lifecycleScope.launch {
            val n = SmsImporter.run(applicationContext, (application as SpendApp).repo, System.currentTimeMillis() - 90L * 86_400_000L)
            if (n >= 0) prefs.edit().putBoolean("old_sms_imported", true).apply()
        }
    }

    override fun onStop() { super.onStop(); stoppedAt = System.currentTimeMillis() }

    override fun onStart() {
        super.onStart()
        if (lock.hasPin && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > LOCK_AFTER_MS) locked = true
        // Some phones silently unbind the listener; ask the system to reconnect it.
        try {
            NotificationListenerService.requestRebind(ComponentName(this, SpendNotificationListener::class.java))
        } catch (_: Exception) {}
    }

    companion object { const val LOCK_AFTER_MS = 30_000L }
}
