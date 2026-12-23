package com.spendpulse.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.SmsAlertFloor
import com.spendpulse.security.Access
import kotlin.math.ceil
import kotlin.math.roundToInt

private fun floorNote(bank: String) = when (bank) {
    "HDFC Bank" -> "UPI, from 1 Jan 2027"
    "ICICI Bank" -> "All electronic payments, from 7 Jan 2027"
    "Canara Bank" -> "Money going out, from 1 Jan 2027"
    else -> "Banks must text only above this"
}

/** Settings: what each bank will still text about, with an amount to try against it. */
@Composable
fun SmsLimitsGroup(vm: MainViewModel) {
    val ctx = LocalContext.current
    val cards by vm.cards.collectAsStateWithLifecycle()
    val banks = cards.map { it.bank }.filter { it != "Other" }.distinct()
        .ifEmpty { listOf("HDFC Bank", "ICICI Bank", "Canara Bank") }
    var open by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableFloatStateOf(150f) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val listening = remember(tick) { Access.notifications(ctx) }
    val days = ceil((SmsAlertFloor.effectiveFrom - System.currentTimeMillis()) / 86_400_000.0).toInt()
    val turn by animateFloatAsState(if (open) 90f else 0f, spring(dampingRatio = .6f), label = "arrow")

    SettingsGroup("Bank SMS limits", "Which payments your bank texts you about", Art.BELL, Pastel.YELLOW, 1) {
        Row(
            Modifier.fillMaxWidth().pressable { open = !open }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when {
                    days > 1 -> "New rule in $days days"
                    days == 1 -> "New rule starts tomorrow"
                    else -> "New rule is in force"
                },
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall
            )
            Text("\u2192", Modifier.graphicsLayer { rotationZ = turn }, fontWeight = FontWeight.Bold)
        }
        AnimatedVisibility(
            open,
            enter = expandVertically(spring(dampingRatio = .8f)) + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                banks.forEachIndexed { i, bank -> BankLimitRow(bank, amount.roundToInt() * 100L, i) }
                Column {
                    Text("Try a payment of " + rupees(amount.roundToInt() * 100L), style = MaterialTheme.typography.titleSmall)
                    Slider(amount, { amount = (it / 10).roundToInt() * 10f }, valueRange = 10f..1000f)
                }
                if (listening) Text(
                    "Notification access is on, so UPI app alerts are read too.",
                    style = MaterialTheme.typography.bodySmall
                ) else ActionRow("Turn on notification access") {
                    ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
        }
    }
}

@Composable
private fun BankLimitRow(bank: String, amountPaise: Long, index: Int) {
    val floor = SmsAlertFloor.forBank(bank)
    val texted = amountPaise > floor
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) { v.animateTo(1f, tween(600, index * 110, FastOutSlowInEasing)) }

    Column(Modifier.graphicsLayer { alpha = v.value; translationY = (1f - v.value) * 24.dp.toPx() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(bankColor(bank), CircleShape))
            Text(bank, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
            Text("above " + rupees((floor * v.value).toLong()), fontWeight = FontWeight.ExtraBold)
        }
        Box(
            Modifier.padding(vertical = 6.dp).fillMaxWidth().height(8.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            // The bar's full width is the RBI's Rs 500.
            Box(
                Modifier.fillMaxWidth(floor / SmsAlertFloor.DEFAULT_PAISE.toFloat() * v.value)
                    .fillMaxHeight().background(bankColor(bank))
            )
        }
        Row {
            Text(floorNote(bank), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            AnimatedContent(texted, label = "sms") { yes ->
                Text(
                    if (yes) "SMS comes" else "SMS may not come",
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    color = if (yes) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
