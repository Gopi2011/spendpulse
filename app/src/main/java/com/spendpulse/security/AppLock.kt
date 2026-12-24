package com.spendpulse.security

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** App-lock PIN stored as a salted PBKDF2 hash (never the PIN itself). */
class AppLock(ctx: Context) {
    private val p = ctx.getSharedPreferences("lock", Context.MODE_PRIVATE)

    val hasPin: Boolean get() = p.contains("hash")
    /** Digits in the stored PIN. A PIN made before PINs became 4 digits has no length saved and was 6. */
    val pinLength: Int get() = p.getInt("len", LEGACY_PIN_LENGTH)
    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) { p.edit().putBoolean("onboarded", v).apply() }
    var biometricEnabled: Boolean
        get() = p.getBoolean("bio", false)
        set(v) { p.edit().putBoolean("bio", v).apply() }
    /** "fp" or "face" — which mark the lock screen shows. Null until the user or the device decides. */
    var biometricKind: String?
        get() = p.getString("biokind", null)
        set(v) { p.edit().putString("biokind", v).apply() }

    /** Kept on disk, so closing the app does not skip the wait. */
    val blockedUntil: Long get() = p.getLong("blocked", 0L)

    /** Counts a wrong PIN. True when that was one too many and the wait has started. */
    fun recordFailure(): Boolean {
        val fails = p.getInt("fails", 0) + 1
        if (fails < MAX_FAILS) { p.edit().putInt("fails", fails).apply(); return false }
        p.edit().putInt("fails", 0).putLong("blocked", System.currentTimeMillis() + WAIT_MS).apply()
        return true
    }

    fun clearFailures() { p.edit().remove("fails").remove("blocked").apply() }

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p.edit()
            .putInt("len", pin.length)
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .apply()
    }

    fun verify(pin: String): Boolean {
        val salt = Base64.decode(p.getString("salt", null) ?: return false, Base64.NO_WRAP)
        val want = Base64.decode(p.getString("hash", null) ?: return false, Base64.NO_WRAP)
        return MessageDigest.isEqual(want, hash(pin, salt))
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 60_000, 256)).encoded

    companion object {
        /** Length of a new PIN: short enough to remember. */
        const val PIN_LENGTH = 4
        /** What every PIN made before the change is, so those people can still unlock. */
        const val LEGACY_PIN_LENGTH = 6
        const val MAX_FAILS = 5
        const val WAIT_MS = 30_000L
    }
}
