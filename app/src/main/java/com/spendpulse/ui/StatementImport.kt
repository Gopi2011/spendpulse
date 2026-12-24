package com.spendpulse.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

/** Pick a statement, unlock it if the bank locked it, look at what was found, then add it. */
@Composable
fun StatementImport(vm: MainViewModel, onMessage: (String) -> Unit) {
    var file by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<StatementPreview?>(null) }
    var password by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }

    fun read(uri: Uri, pass: String) {
        onMessage("Reading\u2026")
        vm.readStatement(uri, pass) { found ->
            onMessage(
                when {
                    found.failed -> "Could not open that file."
                    found.needPassword || found.rows.isNotEmpty() -> ""
                    found.pdf -> "No payments could be read from this PDF. Try the CSV file from your bank."
                    else -> "Could not read that file. Export it as CSV from your bank, with its column headings."
                }
            )
            preview = if (found.needPassword || found.rows.isNotEmpty()) found else null
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { file = uri; password = ""; tried = false; read(uri, "") }
    }
    ActionRow("Import a bank statement (PDF or CSV)") {
        onMessage("")
        // Some file pickers label CSV as text/plain or give it no type at all.
        ExternalTask.starting()
        pick.launch(arrayOf("application/pdf", "text/csv", "text/comma-separated-values", "text/plain", "*/*"))
    }

    val found = preview ?: return
    fun close() { preview = null; password = "" }

    if (found.needPassword) AlertDialog(
        onDismissRequest = ::close,
        title = { Text("This PDF is locked") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Banks describe the password in the email that carried the statement. It is used once and not saved.")
                OutlinedTextField(password, { password = it }, label = { Text("PDF password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
                if (tried) Text("That password did not open it.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton({ tried = true; val f = file; preview = null; if (f != null) read(f, password) }) { Text("Open") } },
        dismissButton = { TextButton(::close) { Text("Cancel") } }
    ) else AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Found ${found.rows.size} payments") },
        text = {
            val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PastelCard(Pastel.GREEN, Modifier.fillMaxWidth()) {
                    Text("Money out " + rupees(found.rows.filter { it.isDebit }.sumOf { it.amountPaise }), fontWeight = FontWeight.Medium)
                    Text("Money in " + rupees(found.rows.filterNot { it.isDebit }.sumOf { it.amountPaise }), fontWeight = FontWeight.Medium)
                }
                found.rows.take(5).forEach { r ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(r.description, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dates.format(Date(r.timestamp)), fontSize = 11.sp)
                        }
                        Text((if (r.isDebit) "\u2212" else "+") + rupees(r.amountPaise), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (found.rows.size > 5) Text("and ${found.rows.size - 5} more", fontSize = 12.sp)
                if (found.unsure > 0) Text("${found.unsure} rows could not be read for certain and will be left out.",
                    color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button({ val rows = found.rows; close(); onMessage("Adding\u2026"); vm.importStatement(rows, onMessage) }) { Text("Add them") }
        },
        dismissButton = { TextButton(::close) { Text("Cancel") } }
    )
}
