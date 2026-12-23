package com.spendpulse.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.PendingLabels
import com.spendpulse.parser.BillGuess
import com.spendpulse.parser.QuickAdd
import com.spendpulse.parser.QuickAddParser
import com.spendpulse.parser.UpiTarget
import kotlinx.coroutines.flow.MutableStateFlow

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
            launcher.launch(i)
        } catch (_: Throwable) {
            Toast.makeText(ctx, "Voice input isn't available on this phone", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Bill photo → text → a cash spend. The camera app returns a thumbnail (no camera permission
 * of our own), ML Kit reads the text on-device, and QuickAddParser pulls out the total, shop
 * and date for the caller to confirm.
 */
@Composable
fun rememberBillScan(onResult: (BillGuess) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp == null) return@rememberLauncherForActivityResult
        try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { onResult(QuickAddParser.parseBill(it.text)) }
                .addOnFailureListener { Toast.makeText(ctx, "Couldn't read the bill, try again", Toast.LENGTH_SHORT).show() }
        } catch (_: Throwable) {
            Toast.makeText(ctx, "Bill reading isn't available on this phone", Toast.LENGTH_SHORT).show()
        }
    }
    return { try { launcher.launch(null) } catch (_: Throwable) {} }
}

/** Opens Google's QR scanner (its own UI, no camera permission) and returns a UPI payee. */
fun scanUpi(ctx: Context, onResult: (UpiTarget) -> Unit) {
    try {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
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

private data class UpiApp(val pkg: String, val label: String)

/** The installed apps that can take a UPI payment. */
private fun upiApps(ctx: Context): List<UpiApp> {
    val pm = ctx.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")), 0)
        .map { UpiApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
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
 * After a QR is scanned: pick a category and note, then pay in the UPI app. The choice is parked by handle so
 * the incoming payment alert comes back already labelled.
 */
@Composable
fun ScanPayDialog(target: UpiTarget, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val cats by CategoryStore.all.collectAsState()
    val apps = remember { upiApps(ctx) }
    var app by remember { mutableStateOf(apps.firstOrNull()) }
    var category by remember { mutableStateOf("Other") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pay ${target.name ?: target.vpa}") },
        text = {
            Column(Modifier.enter()) {
                Text(target.vpa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                target.amountPaise?.let {
                    Text(
                        "QR amount: \u20b9" + String.format(java.util.Locale.US, "%.2f", it / 100.0),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp)
                    )
                }
                if (apps.size > 1) {
                    Text("Open in", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        apps.forEach { a ->
                            FilterChip(selected = a == app, onClick = { app = a }, shape = CircleShape, label = { Text(a.label) })
                        }
                    }
                }
                Text("Category", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                // One scrolling line: there are too many categories to stack in a dialog.
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cats.forEach { c ->
                        FilterChip(selected = c == category, onClick = { category = c }, shape = CircleShape, label = { Text(c) })
                    }
                }
                OutlinedTextField(
                    note, { note = it }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("Note (optional)") }, singleLine = true
                )
                Text(
                    "We'll remember this so the payment lands under $category by itself.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    PendingLabels.set(target.vpa, category, note)
                    copyIdAndOpen(ctx, target.vpa, app)
                    onDismiss()
                },
                shape = CircleShape
            ) { Text("Copy ID & open app") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

/** The three no-typing ways to add a payment, shown as a row under the cash/budget/export row. */
@Composable
fun QuickCaptureRow(onVoice: (QuickAdd) -> Unit, onBill: (BillGuess) -> Unit, onScanPay: (UpiTarget) -> Unit) {
    val ctx = LocalContext.current
    val voice = rememberVoiceAdd(onVoice)
    val bill = rememberBillScan(onBill)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QuickTile(QuickArt.MIC, "Say it", Pastel.LILAC, Modifier.weight(1f), voice)
        QuickTile(QuickArt.BILL, "Scan bill", Pastel.YELLOW, Modifier.weight(1f), bill)
        QuickTile(QuickArt.QR, "Scan & pay", Pastel.GREEN, Modifier.weight(1f)) { scanUpi(ctx, onScanPay) }
    }
}
