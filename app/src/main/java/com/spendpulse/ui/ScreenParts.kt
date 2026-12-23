package com.spendpulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendpulse.data.Txn

/** A settings group on its own colour, with a 3D picture that drops in beside the title. */
@Composable
fun SettingsGroup(title: String, hint: String, art: Art, tone: Pastel, order: Int, content: @Composable ColumnScope.() -> Unit) {
    PastelCard(tone, Modifier.fillMaxWidth().enter(order)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(hint, style = MaterialTheme.typography.bodySmall)
            }
            ArtView(art, Modifier.size(64.dp), delayMs = order * 150)
        }
        Column(
            Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.background.copy(alpha = .75f)).padding(12.dp),
            content = content
        )
    }
}

/** A full-width action that sinks when pressed, with an arrow. */
@Composable
fun ActionRow(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .then(if (enabled) Modifier.pressable(onClick) else Modifier)
            .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("\u2192", fontWeight = FontWeight.Bold)
    }
}

/** Total of what the list below is showing. */
@Composable
fun ActivitySummary(shown: List<Txn>, filter: TxnFilter) {
    // Transfers between the user's own accounts are listed but never added to either total.
    val counted = shown.filter { !it.excluded }
    val spent = counted.filter { it.isDebit }.sumOf { it.amountPaise }
    val income = counted.filter { !it.isDebit }.sumOf { it.amountPaise }
    val main = if (filter == TxnFilter.INCOME) income else spent
    PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().enter()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (filter == TxnFilter.INCOME) "Income in this list" else "Spent in this list", style = MaterialTheme.typography.titleSmall)
                Text(rupees(rolling(main)), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                if (filter == TxnFilter.ALL) Text(
                    "Income " + rupees(rolling(income)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                )
                Text(if (shown.size == 1) "1 transaction" else "${shown.size} transactions", style = MaterialTheme.typography.bodySmall)
            }
            ArtView(Art.RECEIPT, Modifier.size(84.dp))
        }
    }
}
