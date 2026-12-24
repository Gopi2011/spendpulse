package com.spendpulse.ui

/**
 * Set just before the app opens the camera, voice box, a file picker or the QR scanner. Coming
 * back from one of those is not "leaving the app", so the lock waits longer: otherwise a slow
 * photo locked the screen and threw away the result.
 */
object ExternalTask {
    const val GRACE_MS = 5 * 60_000L
    private var started = false

    fun starting() { started = true }

    /** True once, for the return from that task. */
    fun consume(): Boolean = started.also { started = false }
}
