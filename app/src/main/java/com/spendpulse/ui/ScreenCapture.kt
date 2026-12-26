package com.spendpulse.ui

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Screenshots, screen recording and the recent-apps picture are blocked unless the person allows
 * them in Settings. The choice belongs to this phone, so a backup does not carry it over.
 */
object ScreenCapture {
    private const val KEY = "allow_screen_capture"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun allowed(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY, false)

    fun set(activity: Activity, allow: Boolean) {
        prefs(activity).edit().putBoolean(KEY, allow).apply()
        apply(activity)
    }

    fun apply(activity: Activity) {
        val secure = WindowManager.LayoutParams.FLAG_SECURE
        if (allowed(activity)) activity.window.clearFlags(secure) else activity.window.addFlags(secure)
    }
}

/** The switch for it, in Settings under Security. */
@Composable
fun ScreenCaptureSwitch(activity: Activity) {
    var on by remember { mutableStateOf(ScreenCapture.allowed(activity)) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Allow screenshots and recording")
            Text(
                if (on) "Your amounts can be seen in recordings, screen sharing and recent apps. Turn this off when you finish."
                else "Blocked now, to keep your money details private.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(on, { on = it; ScreenCapture.set(activity, it) })
    }
}
