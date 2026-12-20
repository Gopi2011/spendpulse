package com.spendpulse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.Emi
import com.spendpulse.data.EmiMath
import com.spendpulse.data.Txn
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Spread a big one-off charge over months. This month then shows the instalment, not the whole buy. */
@Composable
fun EmiDialog(t: Txn, vm: MainViewModel, onDone: () -> Unit) {
    val cats by CategoryStore.all.collectAsState()
    var months by remember { mutableIntStateOf(6) }
    var category by remember { mutableStateOf(if (t.category == "Other") "Bills" else t.category) }
    val monthly = t.amountPaise / months

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Pay in instalments") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${rupees(t.amountPaise)} to ${payeeName(t)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Over how many months?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                listOf(3, 6, 9, 12, 18, 24).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m ->
                            FilterChip(selected = m == months, onClick = { months = m }, shape = CircleShape, label = { Text("$m") })
                        }
                    }
                }
                Text(
                    "${rupees(monthly)} a month",
                    fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp)
                )
                Text("Count it under", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                cats.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c ->
                            FilterChip(selected = c == category, onClick = { category = c }, shape = CircleShape, label = { Text(c) })
                        }
                    }
                }
                Text(
                    "This month will show ${rupees(monthly)} instead of the full amount, and the next ${months - 1} months show the same. If your bank auto-debits the EMI, that won't be counted twice.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        },
        confirmButton = { Button({ vm.startEmi(t, months, category); onDone() }, shape = CircleShape) { Text("Split into $months") } },
        dismissButton = { TextButton(onDone) { Text("Cancel") } }
    )
}

/** The EMIs running now: what each costs a month, how far along, and what's left. */
@Composable
fun EmisCard(vm: MainViewModel, d: Dashboard) {
    val emis by vm.emis.collectAsStateWithLifecycle()
    if (emis.isEmpty()) return
    val cal = Calendar.getInstance()
    val nowY = cal.get(Calendar.YEAR); val nowMo = cal.get(Calendar.MONTH)
    val monthName = DateFormat.getDateInstance(DateFormat.MEDIUM)

    val activeMonthly = emis.filter { EmiMath.elapsed(it.startYear, it.startMonth, it.months, nowY, nowMo) in 1..it.months }
        .sumOf { it.monthlyPaise }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("EMIs running", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (activeMonthly > 0) Text("${rupees(activeMonthly)}/mo", fontWeight = FontWeight.Bold)
            }
            emis.forEach { e ->
                val done = EmiMath.elapsed(e.startYear, e.startMonth, e.months, nowY, nowMo)
                val left = (e.months - done).coerceAtLeast(0)
                Column(Modifier.padding(top = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(e.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("${rupees(e.monthlyPaise)}/mo", style = MaterialTheme.typography.bodyMedium)
                    }
                    LinearProgressIndicator(
                        progress = { (done.toFloat() / e.months.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    val nextLabel = if (left > 0) {
                        val c = Calendar.getInstance().apply { set(e.startYear, e.startMonth, 1); add(Calendar.MONTH, done) }
                        " \u00b7 next in " + java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(c.time)
                    } else ""
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(
                            if (left > 0) "Paid $done of ${e.months} \u00b7 $left left$nextLabel" else "Finished \u2713",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (left > 0) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF4FE0A8)
                        )
                        TextButton({ vm.cancelEmi(e) }) { Text("Remove", style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
            Text(
                "Each EMI adds its monthly share to this month, so your total stays real.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}
