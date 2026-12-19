package com.spendpulse.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

fun canUseBiometric(ctx: Context): Boolean =
    BiometricManager.from(ctx).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit) {
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Unlock SpendPulse")
        .setNegativeButtonText("Use PIN")
        .setAllowedAuthenticators(BIOMETRIC_STRONG)
        .build()
    BiometricPrompt(
        activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }
    ).authenticate(info)
}

/** Which biometric hardware this phone actually has, so the lock screen can show the right mark. */
enum class BioKind { FINGERPRINT, FACE }

fun deviceBioKinds(ctx: Context): Set<BioKind> {
    val pm = ctx.packageManager
    val out = mutableSetOf<BioKind>()
    if (pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)) out += BioKind.FINGERPRINT
    if (android.os.Build.VERSION.SDK_INT >= 29 &&
        pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FACE)) out += BioKind.FACE
    return out
}
