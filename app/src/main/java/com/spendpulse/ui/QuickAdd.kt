package com.spendpulse.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import android.widget.ImageView
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.PendingLabels
import com.spendpulse.parser.BillGuess
import com.spendpulse.parser.QuickAdd
import com.spendpulse.parser.QuickAddParser
import com.spendpulse.parser.UpiTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Lets the Quick Settings tile ask the app to open "Add cash" the next time it is on screen. */
object QuickAddBus {
    val openCash = MutableStateFlow(false)
}

/**
 * Speech → a cash spend. Uses Android's own voice box (no microphone permission of our own),
 * then reads the first result with QuickAddParser. The caller gets amount, merchant and a
 * guessed category to confirm.
 */
@Composable
fun rememberVoiceAdd(onResult: (QuickAdd) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val said = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        val add = said?.let { QuickAddParser.parseVoice(it) }
        if (add != null) onResult(add)
        else if (said != null) Toast.makeText(ctx, "Didn't catch an amount in \u201c$said\u201d", Toast.LENGTH_SHORT).show()
    }
    return {
        try {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say the amount and where, e.g. \u201c120 auto\u201d")
            ExternalTask.starting()
            launcher.launch(i)
        } catch (_: Throwable) {
            Toast.makeText(ctx, "Voice input isn't available on this phone", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Bill photo → text → a cash spend. The phone's camera app takes a full-size photo (no camera
 * permission of our own), BillReader reads it on the phone, and the caller gets the total, shop
 * and date to confirm.
 */
@Composable
fun rememberBillScan(onResult: (BillGuess) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val deliver by rememberUpdatedState(onResult)
    fun say(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        // Some camera apps report "cancelled" even after saving, so the saved photo decides.
        if (!BillReader.hasPhoto(ctx)) {
            if (taken) say("The camera didn't save the photo, try again")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                say(if (BillReader.isReady(ctx)) "Reading the bill\u2026" else "Getting the bill reader ready. Only needed once, uses internet\u2026")
                val bill = BillReader.read(ctx)
                if (bill.amountPaise == null) say("Couldn't find the total. Type it, or scan again closer and flat.")
                deliver(bill)
            } catch (e: CancellationException) {
                throw e
            } catch (_: BillReader.NotReady) {
                say("The bill reader is still downloading. Check your internet and scan again in a minute.")
            } catch (_: Throwable) {
                say("Couldn't read the bill, try again")
            } finally {
                BillReader.clear(ctx)
            }
        }
    }
    return {
        try {
            BillReader.prepare(ctx)
            val photo = BillReader.newPhoto(ctx)
            ExternalTask.starting()
            launcher.launch(photo)
        } catch (_: Throwable) {
            say("Couldn't open the camera on this phone")
        }
    }
}

/** Opens Google's QR scanner (its own UI, no camera permission) and returns a UPI payee. */
fun scanUpi(ctx: Context, onResult: (UpiTarget) -> Unit) {
    try {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        ExternalTask.starting()
        GmsBarcodeScanning.getClient(ctx, options).startScan()
            .addOnSuccessListener { bc ->
                val target = bc.rawValue?.let { QuickAddParser.parseUpiQr(it) }
                if (target != null) onResult(target)
                else Toast.makeText(ctx, "That isn't a UPI payment QR", Toast.LENGTH_SHORT).show()
            }
            .addOnCanceledListener { }
            .addOnFailureListener { Toast.makeText(ctx, "Scanner needs Google Play services", Toast.LENGTH_SHORT).show() }
    } catch (_: Throwable) {
        Toast.makeText(ctx, "QR scanning isn't available on this phone", Toast.LENGTH_SHORT).show()
    }
}

/** The UPI app Scan & pay picks first. Null means the first one installed. */
internal object UpiChoice {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
    fun get(ctx: Context): String? = prefs(ctx).getString("default_upi", null)
    fun set(ctx: Context, pkg: String?) = prefs(ctx).edit().putString("default_upi", pkg).apply()
}

/** Also named in the manifest's <queries>, so Android lets us see them. */
private val knownUpiApps = listOf(
    "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp"
)

internal data class UpiApp(val pkg: String, val label: String)

/** The installed apps that can take a UPI payment. */
internal fun upiApps(ctx: Context): List<UpiApp> {
    val pm = ctx.packageManager
    val answering = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")), 0)
        .map { UpiApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
    // Well-known UPI apps are listed when installed, even if they don't answer the lookup.
    val known = knownUpiApps.mapNotNull { pkg ->
        runCatching { UpiApp(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()) }.getOrNull()
    }
    return (answering + known)
        .distinctBy { it.pkg }
        .sortedBy { it.label }
}

/**
 * Copies the payee's UPI ID and opens the UPI app on its own home screen. No payment link is
 * handed over: UPI apps often refuse one from another app when the payee is a person or a plain
 * shop sticker.
 */
private fun copyIdAndOpen(ctx: Context, vpa: String, app: UpiApp?) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("UPI ID", vpa))
    val open = app?.let { ctx.packageManager.getLaunchIntentForPackage(it.pkg) }
    val opened = open != null && runCatching { ctx.startActivity(open) }.isSuccess
    Toast.makeText(
        ctx,
        if (opened) "UPI ID copied. Paste it, or scan the QR again."
        else "UPI ID copied. Open your UPI app to pay.",
        Toast.LENGTH_LONG
    ).show()
}

/**
 * After a QR is scanned: pick a category and note, then pay in the UPI app. The choice is parked by
 * handle so the incoming payment alert comes back already labelled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanPayDialog(target: UpiTarget, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val cats by CategoryStore.all.collectAsState()
    val apps = remember { upiApps(ctx) }
    var app by remember { mutableStateOf(apps.firstOrNull { it.pkg == UpiChoice.get(ctx) } ?: apps.singleOrNull()) }
    var category by remember { mutableStateOf("Other") }
    var note by remember { mutableStateOf("") }
    val name = target.name ?: target.vpa

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().enter().clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val ink = MaterialTheme.colorScheme.onPrimaryContainer
                PayeeMark(name)
                Text(name, color = ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (target.name != null) Text(target.vpa, color = ink, style = MaterialTheme.typography.bodySmall)
                Text(
                    target.amountPaise?.let { "QR amount: \u20b9" + String.format(java.util.Locale.US, "%.2f", it / 100.0) }
                        ?: "Enter the amount in your UPI app",
                    color = ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)
                )
            }
            Text("Category", style = MaterialTheme.typography.labelLarge)
            // Four to a row, scrolling down: nothing moves sideways.
            Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
                cats.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { c ->
                            val info = categoryInfo(c)
                            PickTile(c, c == category, Modifier.weight(1f), { category = c }) {
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape).background(Color(info.color)),
                                    contentAlignment = Alignment.Center
                                ) { Icon(info.icon, null, tint = Color.White) }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (apps.isNotEmpty()) {
                Text("Pay with", style = MaterialTheme.typography.labelLarge)
                apps.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { a ->
                            PickTile(a.label, a == app, Modifier.weight(1f), { app = a }) { AppIcon(a.pkg) }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            OutlinedTextField(
                note, { note = it }, Modifier.fillMaxWidth(),
                label = { Text("Note (optional)") }, singleLine = true, shape = RoundedCornerShape(18.dp)
            )
            Button(
                onClick = {
                    PendingLabels.set(target.vpa, category, note)
                    copyIdAndOpen(ctx, target.vpa, app)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = CircleShape,
                enabled = apps.isEmpty() || app != null
            ) { Text(app?.let { "Copy ID & open ${it.label}" } ?: if (apps.isEmpty()) "Copy UPI ID" else "Choose a UPI app", fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** The payee's first letter, with a ring that keeps spreading out from it. */
@Composable
private fun PayeeMark(name: String) {
    val t by rememberInfiniteTransition(label = "payee").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800)), label = "payeeRing"
    )
    val ring = MaterialTheme.colorScheme.primary
    Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(64.dp).graphicsLayer { scaleX = 1f + .45f * t; scaleY = 1f + .45f * t; alpha = 1f - t }
                .border(3.dp, ring, CircleShape)
        )
        Box(Modifier.size(64.dp).clip(CircleShape).background(ring), contentAlignment = Alignment.Center) {
            Text(
                name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** An icon over its name; the chosen one is outlined. */
@Composable
private fun PickTile(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        modifier.padding(3.dp).clip(RoundedCornerShape(20.dp))
            .border(2.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Text(
            label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.padding(top = 5.dp)
        )
    }
}

/** The app's own icon, as installed on this phone right now. */
@Composable
private fun AppIcon(pkg: String) {
    val ctx = LocalContext.current
    AndroidView(
        factory = { ImageView(it) },
        update = { view -> view.setImageDrawable(runCatching { ctx.packageManager.getApplicationIcon(pkg) }.getOrNull()) },
        modifier = Modifier.size(44.dp)
    )
}

/** What the + button opens: three no-typing ways to add a payment, and typing it in. */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
fun QuickFan(open: Boolean, vm: MainViewModel, onDismiss: () -> Unit, onManual: () -> Unit) {
    val ctx = LocalContext.current
    // A voice phrase or a scanned bill opens the Add cash sheet already filled in.
    var prefill by remember { mutableStateOf<Triple<String, String, Long?>?>(null) }
    var payTarget by remember { mutableStateOf<UpiTarget?>(null) }
    // Kept outside the fan, so the result still arrives after the fan has closed.
    val voice = rememberVoiceAdd { q -> prefill = Triple(paiseToInput(q.amountPaise), q.merchant, null) }
    val bill = rememberBillScan { b ->
        // The bill's own date, unless it was plainly misread: not in the future, not over a year old.
        val now = System.currentTimeMillis()
        val date = b.dateMillis?.takeIf { it <= now + 86_400_000L && it >= now - 366L * 86_400_000L }
        prefill = Triple(b.amountPaise?.let { paiseToInput(it) } ?: "", b.merchant ?: "", date)
    }
    fun pick(action: () -> Unit) { onDismiss(); action() }

    BackHandler(enabled = open) { onDismiss() }
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f))
                .clickable(remember { MutableInteractionSource() }, indication = null) { onDismiss() }
        ) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom
            ) {
                // The middle two sit higher, so the four read as a fan around the + button.
                val rise = Modifier.animateEnterExit(enter = slideInVertically { it } + scaleIn(), exit = scaleOut())
                QuickBubble(QuickArt.MIC, "Say it", Pastel.LILAC, rise) { pick(voice) }
                QuickBubble(QuickArt.BILL, "Scan bill", Pastel.YELLOW, rise.padding(bottom = 44.dp)) { pick(bill) }
                QuickBubble(QuickArt.QR, "Scan & pay", Pastel.GREEN, rise.padding(bottom = 44.dp)) {
                    pick { scanUpi(ctx) { payTarget = it } }
                }
                QuickBubble(QuickArt.TYPE, "Type it", Pastel.BLUE, rise) { pick(onManual) }
            }
        }
    }
    prefill?.let { (amt, who, day) ->
        AddCashDialog({ prefill = null }, { a, w, at, c, s -> vm.addCash(a, w, at, c, s); prefill = null }, amt, who, day)
    }
    payTarget?.let { t -> ScanPayDialog(t) { payTarget = null } }
}
