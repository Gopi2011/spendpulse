package com.spendpulse.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Remembers that the guide was shown once, so it opens by itself only on the first run. */
object SetupGuideSeen {
    private const val PREFS = "setup_guide"
    fun get(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("seen", false)
    fun set(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("seen", true).apply()
}

private data class GuideStep(val title: String, val body: String, val picture: @Composable () -> Unit)

/**
 * A step-by-step guide, with a small drawing of each screen, for the permissions Android
 * hides from apps installed outside the Play Store. Android 13+ greys out notification
 * access and Android 15 greys out SMS until "Allow restricted settings" is tapped in the
 * app-info menu, which few people find on their own.
 */
@Composable
fun SetupGuide(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    val steps = listOf(
        GuideStep(
            "1 · Open SpendPulse's app info",
            "Tap the button below. Android opens the App info page for SpendPulse."
        ) { PhoneSketch { AppInfoSketch(highlightMenu = false) } },
        GuideStep(
            "2 · Tap ⋮, then Allow restricted settings",
            "The three dots are at the top right. If you don't see that option, your phone " +
                "isn't blocking anything: skip to step 3."
        ) { PhoneSketch { AppInfoSketch(highlightMenu = true) } },
        GuideStep(
            "3 · Permissions → SMS → Allow",
            "On the same page open Permissions, then SMS, and choose Allow. SpendPulse reads " +
                "only bank and UPI messages, and nothing leaves your phone."
        ) { PhoneSketch { PermissionSketch() } },
        GuideStep(
            "4 · Turn on notification access",
            "This catches GPay, PhonePe and Paytm payments that send no SMS. Find SpendPulse " +
                "in the list and switch it on."
        ) { PhoneSketch { ListenerSketch() } },
    )
    val s = steps[step]

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(s.title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    step,
                    transitionSpec = {
                        val way = if (targetState > initialState) 1 else -1
                        (slideInHorizontally { way * it } + fadeIn()).togetherWith(slideOutHorizontally { -way * it } + fadeOut())
                    },
                    label = "step"
                ) { n ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        steps[n].picture()
                        Spacer(Modifier.height(14.dp))
                        Text(steps[n].body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.indices.forEach { i ->
                        Box(
                            Modifier.size(if (i == step) 18.dp else 6.dp, 6.dp).background(
                                if (i == step) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .3f),
                                CircleShape
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                0, 2 -> Button({
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    step++
                }) { Text("Open app info") }
                3 -> Button({
                    ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    onClose()
                }) { Text("Open notification access") }
                else -> Button({ step++ }) { Text("Next") }
            }
        },
        dismissButton = {
            Row {
                if (step > 0) TextButton({ step-- }) { Text("Back") }
                TextButton(onClose) { Text("Later") }
            }
        }
    )
}

@Composable
private fun PhoneSketch(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .width(170.dp)
            .height(210.dp)
            .border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f), RoundedCornerShape(18.dp))
            .padding(10.dp),
        content = content
    )
}

private val Hi = Color(0xFFFF9A3D)

@Composable
private fun SketchRow(text: String, highlight: Boolean = false, trailing: String = "") {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .then(if (highlight) Modifier.border(1.5.dp, Hi, RoundedCornerShape(6.dp)) else Modifier)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically
    ) {
        Text(text, fontSize = 10.sp, fontWeight = if (highlight) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
        if (trailing.isNotEmpty()) Text(trailing, fontSize = 10.sp, color = if (highlight) Hi else Color.Unspecified)
    }
}

@Composable
private fun ColumnScope.AppInfoSketch(highlightMenu: Boolean) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text("App info", fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Text(
            "⋮", fontSize = 16.sp, fontWeight = FontWeight.Medium,
            color = if (highlightMenu) Hi else Color.Unspecified,
            modifier = if (highlightMenu) Modifier.border(1.5.dp, Hi, CircleShape).padding(horizontal = 6.dp) else Modifier
        )
    }
    if (highlightMenu) {
        Spacer(Modifier.height(4.dp))
        Column(Modifier.fillMaxWidth().padding(start = 40.dp)) {
            SketchRow("Uninstall for all users")
            SketchRow("Allow restricted settings", highlight = true)
        }
    } else {
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(34.dp).background(Hi.copy(alpha = .8f), RoundedCornerShape(9.dp)).align(Alignment.CenterHorizontally))
        Text("SpendPulse", fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
        Spacer(Modifier.height(6.dp))
        SketchRow("Notifications")
        SketchRow("Permissions")
        SketchRow("Storage & cache")
    }
}

@Composable
private fun ColumnScope.PermissionSketch() {
    Text("SMS permission", fontSize = 11.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(8.dp))
    SketchRow("Allow", highlight = true, trailing = "●")
    SketchRow("Don't allow", trailing = "○")
}

@Composable
private fun ColumnScope.ListenerSketch() {
    Text("Notification read, reply & control", fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 2)
    Spacer(Modifier.height(8.dp))
    SketchRow("Android Auto", trailing = "off")
    SketchRow("SpendPulse", highlight = true, trailing = "ON")
    SketchRow("Wear OS", trailing = "off")
}
