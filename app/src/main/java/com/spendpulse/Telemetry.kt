package com.spendpulse

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * App health for the admin page: is it installed, which build, does it have the access it
 * needs, and did it crash. Never money: no amounts, merchants, banks, accounts or messages.
 *
 * It writes to the developer's Firebase Firestore over its REST API, so no Google Services
 * plugin or SDK is needed. Until PROJECT_ID and API_KEY are filled in it does nothing.
 * The Firebase web API key is not a secret; the Firestore rules (firestore.rules) decide
 * what anyone can do with it: phones may only write their own health record, and only the
 * admin can read.
 */
object Telemetry {
    // ── Fill these two from Firebase console → Project settings → General ──
    const val PROJECT_ID = ""
    const val API_KEY = ""

    private const val PREFS = "telemetry"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = prefs(ctx).getBoolean("on", true)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("on", on).apply()

    /** Optional name the user gives so the developer knows whose phone it is. */
    fun name(ctx: Context): String = prefs(ctx).getString("name", "") ?: ""
    fun setName(ctx: Context, n: String) = prefs(ctx).edit().putString("name", n.trim().take(40)).apply()

    private fun installId(ctx: Context): String {
        val p = prefs(ctx)
        p.getString("id", null)?.let { return it }
        val id = UUID.randomUUID().toString()
        p.edit().putString("id", id).putLong("first", System.currentTimeMillis()).apply()
        return id
    }

    private fun build(ctx: Context): Long = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    } catch (_: Throwable) { 0 }

    private fun iso(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))

    private fun str(v: String) = JSONObject().put("stringValue", v)
    private fun int(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun bool(v: Boolean) = JSONObject().put("booleanValue", v)
    private fun time(ms: Long) = JSONObject().put("timestampValue", iso(ms))

    /** Called off the main thread, once per app start. Never throws. */
    fun report(ctx: Context, paymentCount: Int) {
        if (PROJECT_ID.isBlank() || API_KEY.isBlank() || !enabled(ctx)) return
        try {
            val id = installId(ctx)
            val sms = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
            val listener = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            val fields = JSONObject()
                .put("name", str(name(ctx)))
                .put("build", int(build(ctx)))
                .put("model", str("${Build.MANUFACTURER} ${Build.MODEL}".take(60)))
                .put("android", str("${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
                .put("firstSeen", time(prefs(ctx).getLong("first", System.currentTimeMillis())))
                .put("lastSeen", time(System.currentTimeMillis()))
                .put("sms", bool(sms))
                .put("notifications", bool(listener))
                .put("payments", int(paymentCount.toLong()))
            send("PATCH", "devices/$id", JSONObject().put("fields", fields))

            // A crash saved by CrashLog is sent once, on the next start.
            val crash = CrashLog.read(ctx)
            val sentHash = prefs(ctx).getInt("crashSent", 0)
            if (crash != null && crash.hashCode() != sentHash) {
                val c = JSONObject()
                    .put("device", str(id))
                    .put("build", int(build(ctx)))
                    .put("model", str("${Build.MANUFACTURER} ${Build.MODEL}".take(60)))
                    .put("android", str("${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
                    .put("time", time(CrashLog.file(ctx).lastModified()))
                    .put("report", str(crash.take(15_000)))
                if (send("POST", "crashes", JSONObject().put("fields", c)))
                    prefs(ctx).edit().putInt("crashSent", crash.hashCode()).apply()
            }
        } catch (_: Throwable) {
            // health reporting must never affect the app
        }
    }

    private fun send(method: String, path: String, body: JSONObject): Boolean {
        val url = URL(
            "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/$path?key=$API_KEY"
        )
        val c = url.openConnection() as HttpURLConnection
        return try {
            // HttpURLConnection has no PATCH; Google APIs accept POST with this override.
            c.requestMethod = "POST"
            if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            c.responseCode in 200..299
        } finally { c.disconnect() }
    }
}
