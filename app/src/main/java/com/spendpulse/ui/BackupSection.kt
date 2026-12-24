package com.spendpulse.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.spendpulse.data.Backup
import com.spendpulse.data.BackupCodec
import com.spendpulse.data.Snapshot
import kotlinx.coroutines.launch

/** Starts the app afresh, so restored settings are read from disk again. */
private fun restart(ctx: Context) {
    val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
    ctx.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    Runtime.getRuntime().exit(0)
}

/** Back up to a password-protected file, and restore from one. */
@Composable
fun BackupSection() {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var saveTo by remember { mutableStateOf<Uri?>(null) }
    var openFrom by remember { mutableStateOf<Uri?>(null) }
    var found by remember { mutableStateOf<Snapshot?>(null) }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) { password = ""; again = ""; message = ""; busy = false; done = false; saveTo = uri }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { password = ""; message = ""; busy = false; wrong = false; openFrom = uri }
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BackupTile("Back up", "Save a locked copy", Art.LOCK, Pastel.GREEN, Modifier.weight(1f)) {
            ExternalTask.starting(); create.launch("SpendPulse backup.spbackup")
        }
        BackupTile("Restore", "Bring a copy back", Art.FOLDER, Pastel.LILAC, Modifier.weight(1f)) {
            ExternalTask.starting(); pick.launch(arrayOf("*/*"))
        }
    }
    AnimatedVisibility(message.isNotBlank()) {
        Text(
            message, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp)
        )
    }

    // The picker makes the file before the password is asked, so closing early must remove it.
    fun closeSave() {
        if (!busy && !done) saveTo?.let { try { DocumentsContract.deleteDocument(ctx.contentResolver, it) } catch (_: Exception) {} }
        saveTo = null
    }

    saveTo?.let { uri ->
        val ok = password.length >= BackupCodec.MIN_PASSWORD && password == again
        FeatureSheet(
            Art.LOCK, "Protect the backup",
            "Use at least ${BackupCodec.MIN_PASSWORD} characters. If you forget it, the backup cannot be opened.",
            { closeSave() }
        ) {
            AnimatedContent(if (done) 2 else if (busy) 1 else 0, label = "saving") { stage ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (stage) {
                        2 -> {
                            DoneTick()
                            Text("Backup saved", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                            SheetButton("Done") { closeSave() }
                        }
                        1 -> {
                            CircularProgressIndicator()
                            Text("Locking your data\u2026", Modifier.padding(top = 12.dp))
                        }
                        else -> {
                            SecretField("Password", password) { password = it }
                            // Grows towards the shortest password that is accepted.
                            FillBar(password.length / BackupCodec.MIN_PASSWORD.toFloat(), MaterialTheme.colorScheme.tertiary, Modifier.padding(vertical = 8.dp))
                            SecretField("Password again", again) { again = it }
                            Spacer(Modifier.height(14.dp))
                            SheetButton("Save backup", enabled = ok) {
                                busy = true
                                scope.launch {
                                    val saved = Backup.save(ctx, uri, password)
                                    busy = false
                                    done = saved
                                    message = if (saved) "Backup saved." else "Could not save the backup."
                                    if (!saved) closeSave()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    openFrom?.let { uri ->
        FeatureSheet(Art.FOLDER, "Open the backup", "Enter the password you chose for it.", { openFrom = null }) {
            SecretField("Password", password) { password = it; wrong = false }
            AnimatedVisibility(wrong) {
                Text(
                    "Wrong password, or not a SpendPulse backup.", Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.height(14.dp))
            if (busy) CircularProgressIndicator()
            else SheetButton("Open", enabled = password.isNotEmpty()) {
                busy = true
                scope.launch {
                    val snapshot = Backup.read(ctx, uri, password)
                    busy = false
                    if (openFrom == null) return@launch      // closed while it was opening
                    if (snapshot == null) wrong = true else { found = snapshot; openFrom = null }
                }
            }
        }
    }

    found?.let { snapshot ->
        FeatureSheet(
            Art.COINS, "Replace your data?",
            "Everything saved on this phone now will be replaced, and the app will restart.",
            { found = null }
        ) {
            Text(
                "${rolling(snapshot.txns.size.toLong())}",
                style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold
            )
            Text("payments in this backup", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            SheetButton("Replace and restart") {
                found = null
                message = "Restoring\u2026"
                scope.launch {
                    if (Backup.restore(ctx, snapshot)) restart(ctx) else message = "Could not restore that backup."
                }
            }
            TextButton({ found = null }) { Text("Cancel") }
        }
    }
}

@Composable
private fun BackupTile(title: String, hint: String, art: Art, tone: Pastel, modifier: Modifier, onClick: () -> Unit) {
    PastelCard(tone, modifier, onClick = onClick) {
        ArtView(art, Modifier.size(52.dp))
        Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        Text(hint, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SecretField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation()
    )
}
