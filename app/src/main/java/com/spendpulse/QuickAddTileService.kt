package com.spendpulse

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import com.spendpulse.ui.MainActivity

/**
 * A Quick Settings tile. Tapping it in the phone's pull-down panel opens SpendPulse straight
 * to Add cash, so a cash spend takes two taps without hunting for the app.
 */
class QuickAddTileService : TileService() {
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_QUICK_ADD, true)
        // Android 14 requires a PendingIntent here; older versions take the Intent directly.
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }
}
