package com.spendpulse.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendpulse.data.MoneyPlan

/** The top of the Profile screen: the income the plan works from. */
@Composable
internal fun ProfileHeader() {
    val plan by MoneyPlan.plan.collectAsState()
    PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().enter(1)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("My money", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (plan.incomePaise > 0) "Monthly income ${rupees(plan.incomePaise)}" else "Income is read from your bank messages",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            ArtView(Art.WALLET, Modifier.size(64.dp))
        }
    }
}

/** Two choices people change often: hiding amounts and the app Scan & pay opens. */
@Composable
internal fun QuickChoices() {
    val ctx = LocalContext.current
    var hide by remember { mutableStateOf(AmountMask.hideOnOpen) }
    var upi by remember { mutableStateOf(UpiChoice.get(ctx)) }
    val apps = remember { upiApps(ctx) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PastelCard(Pastel.LILAC, Modifier.fillMaxWidth().enter(2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hide on open", style = MaterialTheme.typography.titleSmall)
                    Text("Amounts start hidden each time the app starts", style = MaterialTheme.typography.bodySmall)
                }
                Switch(hide, { hide = it; AmountMask.hideOnOpen = it })
            }
        }
        if (apps.isNotEmpty()) PastelCard(Pastel.PINK, Modifier.fillMaxWidth().enter(3)) {
            Text("Default UPI app", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("Picked first in Scan & pay", style = MaterialTheme.typography.bodySmall)
            apps.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a ->
                        FilterChip(
                            selected = upi == a.pkg, shape = CircleShape,
                            onClick = {
                                upi = if (upi == a.pkg) null else a.pkg
                                UpiChoice.set(ctx, upi)
                            },
                            label = { Text(a.label, maxLines = 1) }
                        )
                    }
                }
            }
        }
    }
}
