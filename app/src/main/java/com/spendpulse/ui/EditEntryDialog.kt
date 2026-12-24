package com.spendpulse.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.spendpulse.data.Txn
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/** "199" or "199.50": paise are shown only when there are some. */
fun paiseToInput(paise: Long): String =
    if (paise % 100 == 0L) "${paise / 100}" else String.format(java.util.Locale.US, "%.2f", paise / 100.0)

/** The picker gives a day in UTC; this puts that day on [at], keeping the time of day. */
private fun onDay(at: Long, pickedUtc: Long): Long {
    val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = pickedUtc }
    return Calendar.getInstance().apply {
        timeInMillis = at
        set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Spent or Received, with a pill that slides to the chosen side. */
@Composable
private fun DirectionSwitch(debit: Boolean, onChange: (Boolean) -> Unit) {
    val tone by animateColorAsState(if (debit) Pastel.PEACH.color else Pastel.GREEN.color, tween(250), label = "tone")
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)
    ) {
        val half = maxWidth / 2
        val x by animateDpAsState(
            if (debit) 0.dp else half,
            spring(dampingRatio = .65f, stiffness = Spring.StiffnessMediumLow), label = "pill"
        )
        Box(Modifier.offset(x = x).width(half).fillMaxHeight().background(tone, CircleShape))
        Row(Modifier.fillMaxSize()) {
            listOf(true to "Spent", false to "Received").forEach { (value, label) ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable { onChange(value) },
                    contentAlignment = Alignment.Center
                ) { Text(label, fontWeight = if (debit == value) FontWeight.Medium else FontWeight.Normal) }
            }
        }
    }
}

/** Corrects the amount, date or direction of a saved payment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditEntryDialog(t: Txn, onSave: (Long, Boolean, Long) -> Unit, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(paiseToInput(t.amountPaise)) }
    var debit by remember { mutableStateOf(t.isDebit) }
    var at by remember { mutableLongStateOf(t.timestamp) }
    var picking by remember { mutableStateOf(false) }
    val paise = amount.toDoubleOrNull()?.let { Math.round(it * 100) } ?: 0L

    FeatureSheet(Art.RECEIPT, "Edit entry", "Fix what was read wrongly.", onDismiss) {
        // The new figure rolls into place as it is typed.
        Text(
            (if (debit) "\u2212" else "+") + rupees(rolling(paise)),
            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            amount, { amount = it.filter { c -> c.isDigit() || c == '.' }.take(10) },
            Modifier.fillMaxWidth(), label = { Text("Amount (\u20B9)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        Spacer(Modifier.height(12.dp))
        DirectionSwitch(debit) { debit = it }
        Spacer(Modifier.height(4.dp))
        ActionRow(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))) { picking = true }
        Spacer(Modifier.height(14.dp))
        SheetButton("Save", enabled = paise > 0) { onSave(paise, debit, at); onDismiss() }
    }

    if (picking) {
        // The picker works in UTC, so shift by the offset or an early-morning payment shows the day before.
        val picker = rememberDatePickerState(initialSelectedDateMillis = at + TimeZone.getDefault().getOffset(at))
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({ picker.selectedDateMillis?.let { at = onDay(at, it) }; picking = false }) { Text("OK") }
            },
            dismissButton = { TextButton({ picking = false }) { Text("Cancel") } }
        ) { DatePicker(state = picker) }
    }
}
