package com.spendpulse.security

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.spendpulse.receiver.SpendNotificationListener

/**
 * Whether the two permissions automatic tracking needs are on right now. One place, so the
 * home card, the small-payments warning and the health report can never disagree.
 */
object Access {
    /** Both halves of the SMS permission: receiving new messages and reading the inbox. */
    fun sms(ctx: Context): Boolean =
        granted(ctx, Manifest.permission.RECEIVE_SMS) && granted(ctx, Manifest.permission.READ_SMS)

    /** Which half of the SMS permission is missing, for the home card: "receive on, read off". */
    fun smsDetail(ctx: Context): String =
        "receive " + onOff(granted(ctx, Manifest.permission.RECEIVE_SMS)) +
            ", read " + onOff(granted(ctx, Manifest.permission.READ_SMS))

    /** What each of the two notification-access checks answers, for the home card. */
    fun notificationsDetail(ctx: Context): String {
        var system = "n/a"
        if (Build.VERSION.SDK_INT >= 27) {
            system = try {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                onOff(nm != null && nm.isNotificationListenerAccessGranted(ComponentName(ctx, SpendNotificationListener::class.java)))
            } catch (_: Throwable) { "error" }
        }
        val list = try {
            onOff(NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName))
        } catch (_: Throwable) { "error" }
        return "system $system, list $list"
    }

    private fun onOff(b: Boolean) = if (b) "on" else "off"

    /**
     * Notification access. Android's own answer for this exact listener where it has one
     * (Android 8.1+), falling back to the list of enabled listeners. Either saying yes counts,
     * because some phones are slow to update one of them after Settings closes.
     */
    fun notifications(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 27) {
            try {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                val me = ComponentName(ctx, SpendNotificationListener::class.java)
                if (nm != null && nm.isNotificationListenerAccessGranted(me)) return true
            } catch (_: Throwable) {
            }
        }
        return try {
            NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
        } catch (_: Throwable) { false }
    }

    private fun granted(ctx: Context, permission: String) =
        ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
}
