package com.spendpulse.ui

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.spendpulse.auth.Account
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The first screen until the person signs in or skips. */
@Composable
fun SignInScreen(activity: Activity, onSignedIn: () -> Unit, onSkip: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }
    // Not saveable: a password is never written to the saved state.
    var password by remember { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun attempt(action: suspend () -> String?) {
        if (busy) return
        busy = true; message = null
        scope.launch {
            val problem = action()
            busy = false
            if (problem == null) onSignedIn() else message = problem.ifEmpty { null }
        }
    }

    fun submit() {
        if (email.isBlank() || password.isEmpty()) { message = "Enter your email and password."; return }
        attempt { if (creating) Account.signUp(email, password) else Account.signIn(email, password) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OrbitLogo(gather = busy)
        Text(
            "SpendPulse", style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary
        )
        Text(
            if (creating) "Create your account" else "Sign in to continue",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        TextField(
            email, { email = it }, Modifier.fillMaxWidth().enter(1), singleLine = true,
            placeholder = { Text("Email") }, leadingIcon = { Icon(Icons.Filled.Email, null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = RoundedCornerShape(16.dp), colors = fieldColors()
        )
        Spacer(Modifier.height(10.dp))
        TextField(
            password, { password = it }, Modifier.fillMaxWidth().enter(2), singleLine = true,
            placeholder = { Text("Password") }, leadingIcon = { Icon(Icons.Filled.Lock, null) },
            trailingIcon = {
                IconButton(onClick = { show = !show }) {
                    Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show password")
                }
            },
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = RoundedCornerShape(16.dp), colors = fieldColors()
        )
        if (!creating) TextButton(
            onClick = {
                if (email.isBlank()) message = "Enter your email first."
                else attempt { Account.resetPassword(email) ?: "If that email has an account, a reset link is on its way." }
            },
            modifier = Modifier.align(Alignment.End)
        ) { Text("Forgot password?") } else Spacer(Modifier.height(14.dp))
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("If ")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
        }
        Button(
            onClick = ::submit, enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp).enter(3), shape = RoundedCornerShape(16.dp)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text(if (creating) "Sign Up" else "Sign In", fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f))
            Text("OR", Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.labelSmall)
            HorizontalDivider(Modifier.weight(1f))
        }
        OutlinedButton(
            onClick = { attempt { Account.google(activity) } }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp).enter(4), shape = RoundedCornerShape(16.dp)
        ) {
            Text("G", fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            Text("Continue with Google")
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (creating) "Already have an account?" else "Don't have an account?", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { creating = !creating; message = null }) { Text(if (creating) "Sign In" else "Sign Up") }
        }
        TextButton(onClick = { Account.skip(ctx); onSkip() }, enabled = !busy) {
            Text("Skip for now", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "Signing in only identifies you. Your payments stay on this phone.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent
)

/** The logo with the things money goes on circling it. They gather into it while signing in. */
@Composable
private fun OrbitLogo(gather: Boolean) {
    val loop = rememberInfiniteTransition(label = "orbit")
    val turn by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    val arrive = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val spread by animateFloatAsState(if (gather) 0f else 1f, tween(450), label = "gather")
    val halo = MaterialTheme.colorScheme.primaryContainer
    val icons = listOf(Art.CUP, Art.BASKET, Art.HOUSE, Art.WALLET, Art.COINS, Art.RECEIPT)

    Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(172.dp).background(halo.copy(alpha = .18f), CircleShape))
        Box(Modifier.size(128.dp).background(halo.copy(alpha = .25f), CircleShape))
        AppLogo(Modifier.size(84.dp))
        icons.forEachIndexed { i, art ->
            ArtView(
                art,
                Modifier.size(42.dp).graphicsLayer {
                    val angle = (turn + i.toFloat() / icons.size) * 2f * PI.toFloat()
                    val radius = 94.dp.toPx() * arrive.value * spread
                    translationX = cos(angle) * radius
                    translationY = sin(angle) * radius
                    alpha = arrive.value * spread
                },
                float = false
            )
        }
    }
}

/** On Profile, for someone who skipped: the way back to sign-in. Signed in, the profile card shows the email. */
@Composable
internal fun AccountRow() {
    val ctx = LocalContext.current
    if (!Account.available(ctx) || Account.email(ctx) != null) return
    val activity = ctx.findMainActivity() ?: return

    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Not signed in", style = MaterialTheme.typography.titleSmall)
                Text("Sign in with Google or email", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { Account.askAgain(ctx); activity.showSignIn() }) { Text("Sign in") }
        }
    }
}
