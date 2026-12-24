package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.spendpulse.security.AppLock
import com.spendpulse.security.BioKind
import com.spendpulse.security.canUseBiometric
import com.spendpulse.security.deviceBioKinds
import com.spendpulse.security.promptBiometric

@Composable
fun PinDots(filled: Int, total: Int = AppLock.PIN_LENGTH) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(total) { i ->
            val full = i < filled
            val pop by animateFloatAsState(if (full) 1.25f else 1f, spring(dampingRatio = .4f), label = "dot")
            Box(
                Modifier.size(16.dp)
                    .graphicsLayer { scaleX = pop; scaleY = pop }
                    .background(if (full) on else Color.Transparent, CircleShape)
                    .border(2.dp, if (full) on else off, CircleShape)
            )
        }
    }
}

@Composable
fun PinPad(size: Dp = 72.dp, onDigit: (Char) -> Unit, onDelete: () -> Unit) {
    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) Spacer(Modifier.size(size))
                    else FilledTonalButton(
                        onClick = { if (k == "⌫") onDelete() else onDigit(k[0]) },
                        modifier = Modifier.size(size).bouncy(), shape = CircleShape,
                        contentPadding = PaddingValues(0.dp)
                    ) { Text(k, style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
    }
}

@Composable
fun LockScreen(lock: AppLock, activity: FragmentActivity, onUnlock: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var fails by remember { mutableIntStateOf(0) }   // restarts the shake on each wrong try
    val pinLength = remember { lock.pinLength }
    val bio = lock.biometricEnabled && canUseBiometric(activity)
    var kindKey by remember { mutableStateOf(lock.biometricKind) }
    val have = remember { deviceBioKinds(activity) }
    val kind = when (kindKey) {
        "face" -> BioKind.FACE
        "fp" -> BioKind.FINGERPRINT
        else -> if (BioKind.FINGERPRINT in have || have.isEmpty()) BioKind.FINGERPRINT else BioKind.FACE
    }

    LaunchedEffect(Unit) { if (bio) promptBiometric(activity, onUnlock) }

    fun digit(c: Char) {
        if (System.currentTimeMillis() < lock.blockedUntil) { error = "Too many attempts. Wait 30 seconds."; return }
        if (pin.length >= pinLength) return
        pin += c
        if (pin.length == pinLength) {
            if (lock.verify(pin)) { lock.clearFailures(); onUnlock() }
            else {
                pin = ""; fails++
                error = if (lock.recordFailure()) "Too many attempts. Wait 30 seconds." else "Wrong PIN"
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        AppLogo(Modifier.enter(0).size(108.dp))
        Spacer(Modifier.height(16.dp))
        Text("Welcome back", style = MaterialTheme.typography.headlineLarge)
        Text("Enter your $pinLength-digit PIN", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (bio) {
            Spacer(Modifier.height(20.dp))
            BreathingBiometric(kind) { promptBiometric(activity, onUnlock) }
            Text(
                if (kind == BioKind.FACE) "Look at your phone to unlock" else "Touch to unlock",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = {
                val next = if (kind == BioKind.FACE) "fp" else "face"
                lock.biometricKind = next; kindKey = next
            }) {
                Text(
                    if (kind == BioKind.FACE) "Use fingerprint instead" else "Use face unlock instead",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        val shake = remember { Animatable(0f) }
        LaunchedEffect(error, fails) {
            if (error != null) {
                for (x in listOf(14f, -12f, 9f, -6f, 0f)) { shake.animateTo(x, tween(55)) }
            }
        }
        Box(Modifier.graphicsLayer { translationX = shake.value.dp.toPx() }) { PinDots(pin.length, pinLength) }
        Text(error ?: " ", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
        PinPad(size = 62.dp, onDigit = ::digit) { pin = pin.dropLast(1) }
    }
}

/** First-run setup, or Settings > Change PIN (allowSkip = false). */
@Composable
fun PinSetupScreen(lock: AppLock, activity: FragmentActivity, allowSkip: Boolean, onDone: () -> Unit) {
    // 0 create, 1 confirm, 2 offer biometric, 3 enter the current PIN before changing it
    var stage by remember { mutableIntStateOf(if (!allowSkip && lock.hasPin) 3 else 0) }
    var first by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun digit(c: Char) {
        val length = if (stage == 3) lock.pinLength else AppLock.PIN_LENGTH
        if (pin.length >= length) return
        if (stage == 3 && System.currentTimeMillis() < lock.blockedUntil) {
            error = "Too many attempts. Wait 30 seconds."; return
        }
        pin += c
        if (pin.length < length) return
        if (stage == 3) {
            if (lock.verify(pin)) { lock.clearFailures(); stage = 0; error = null }
            else error = if (lock.recordFailure()) "Too many attempts. Wait 30 seconds." else "Wrong PIN"
            pin = ""
        }
        else if (stage == 0) { first = pin; pin = ""; stage = 1; error = null }
        else if (pin == first) {
            lock.setPin(pin); lock.onboarded = true
            if (canUseBiometric(activity)) stage = 2 else onDone()
        } else { pin = ""; stage = 0; first = ""; error = "PINs did not match. Start again." }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        if (stage != 2) {
            AppLogo(Modifier.size(76.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                when (stage) {
                    3 -> "Enter your current PIN"
                    0 -> "Create a ${AppLock.PIN_LENGTH}-digit PIN"
                    else -> "Confirm your PIN"
                },
                style = MaterialTheme.typography.headlineSmall
            )
            Text("It locks the app and protects your spending data.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(24.dp))
            PinDots(pin.length, if (stage == 3) lock.pinLength else AppLock.PIN_LENGTH)
            Text(error ?: " ", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 12.dp))
            PinPad(onDigit = ::digit) { pin = pin.dropLast(1) }
            if (allowSkip && stage == 0) TextButton(onClick = { lock.onboarded = true; onDone() }) { Text("Skip for now") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Filled.Fingerprint, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Icon(FaceUnlockMark, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Text("Unlock with fingerprint or face?", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { promptBiometric(activity) { lock.biometricEnabled = true; onDone() } }) { Text("Turn on") }
            TextButton(onClick = onDone) { Text("Not now") }
        }
    }
}

/** Marigold unlock target: a circle with breathing rings for a fingerprint, a rounded
 *  square with a sweeping scan line for a face. The app's only looping motion. */
@Composable
fun BreathingBiometric(kind: BioKind, onClick: () -> Unit) {
    val face = kind == BioKind.FACE
    val shape = if (face) RoundedCornerShape(34.dp) else CircleShape
    val target = if (face) 112.dp else 96.dp
    val loop = rememberInfiniteTransition(label = "bio")

    Box(Modifier.size(146.dp), contentAlignment = Alignment.Center) {
        listOf(0, 1300).forEach { offset ->
            val t by loop.animateFloat(
                initialValue = 0f, targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(2600, easing = LinearEasing),
                    initialStartOffset = StartOffset(offset)
                ),
                label = "pulse"
            )
            Box(
                Modifier.size(target)
                    .graphicsLayer { scaleX = 1f + t * .45f; scaleY = 1f + t * .45f; alpha = (1f - t) * .6f }
                    .border(2.dp, MaterialTheme.colorScheme.primary, shape)
            )
        }
        FilledIconButton(
            onClick = onClick, modifier = Modifier.size(target), shape = shape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            if (face) {
                Box(Modifier.fillMaxSize().clip(shape), contentAlignment = Alignment.Center) {
                    Icon(FaceUnlockMark, "Unlock with face", Modifier.size(58.dp))
                    val scan by loop.animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            tween(2400, easing = FastOutSlowInEasing), RepeatMode.Restart
                        ),
                        label = "scan"
                    )
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(2.dp)
                            .graphicsLayer {
                                translationY = (scan * 2f - 1f) * 38.dp.toPx()
                                alpha = if (scan < .12f || scan > .88f) 0f else .5f
                            }
                            .background(MaterialTheme.colorScheme.onPrimary, RoundedCornerShape(2.dp))
                    )
                }
            } else {
                Icon(Icons.Filled.Fingerprint, "Unlock with fingerprint", Modifier.size(54.dp))
            }
        }
    }
}
