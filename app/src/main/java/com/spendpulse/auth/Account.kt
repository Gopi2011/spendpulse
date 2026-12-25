package com.spendpulse.auth

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Who is signed in. Signing in only identifies the person: payments are never uploaded.
 * A build made without google-services.json has no Firebase, and then none of this shows.
 */
object Account {
    private const val FILE = "account"

    fun available(ctx: Context): Boolean = runCatching { FirebaseApp.getApps(ctx).isNotEmpty() }.getOrDefault(false)

    private fun auth(ctx: Context): FirebaseAuth? = if (available(ctx)) FirebaseAuth.getInstance() else null

    fun email(ctx: Context): String? = auth(ctx)?.currentUser?.let { it.email ?: it.displayName ?: "Signed in" }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** True until the person signs in or chooses to skip. */
    fun shouldAsk(ctx: Context): Boolean = available(ctx) && email(ctx) == null && !prefs(ctx).getBoolean("skipped", false)

    fun skip(ctx: Context) { prefs(ctx).edit().putBoolean("skipped", true).apply() }

    /** Brings the sign-in screen back, for someone who skipped it. */
    fun askAgain(ctx: Context) { prefs(ctx).edit().remove("skipped").apply() }

    /** Null on success, otherwise what to tell the person. An empty string: they closed the sheet. */
    suspend fun google(activity: Activity): String? = attempt {
        val id = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        check(id != 0) { "Google sign-in is not set up in this build." }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(activity.getString(id)).build())
            .build()
        val got = CredentialManager.create(activity).getCredential(activity, request).credential
        check(got is CustomCredential && got.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Google sign-in did not return an account."
        }
        val token = GoogleIdTokenCredential.createFrom(got.data).idToken
        FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
    }

    suspend fun signIn(email: String, password: String): String? = attempt {
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun signUp(email: String, password: String): String? = attempt {
        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun resetPassword(email: String): String? = attempt {
        FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun signOut(ctx: Context) {
        auth(ctx)?.signOut()
        // So the next Google sign-in asks which account, instead of silently using the last one.
        runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
        askAgain(ctx)
    }

    private suspend fun attempt(block: suspend () -> Unit): String? = try {
        block(); null
    } catch (_: GetCredentialCancellationException) {
        ""
    } catch (_: FirebaseNetworkException) {
        "No internet. Check your connection and try again."
    } catch (_: FirebaseAuthWeakPasswordException) {
        "Use a password of at least 6 characters."
    } catch (_: FirebaseAuthUserCollisionException) {
        "That email already has an account. Sign in instead."
    } catch (_: FirebaseAuthInvalidCredentialsException) {
        "Wrong email or password."
    } catch (e: Exception) {
        e.localizedMessage ?: "Could not sign in. Try again."
    }

    private suspend fun <T> Task<T>.await(): T = suspendCoroutine { c ->
        addOnCompleteListener { done ->
            if (done.isSuccessful) c.resume(done.result) else c.resumeWithException(done.exception ?: IllegalStateException())
        }
    }
}
