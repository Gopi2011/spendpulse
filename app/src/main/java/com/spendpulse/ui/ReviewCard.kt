package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendpulse.data.Payee
import com.spendpulse.data.ReviewInbox
import com.spendpulse.data.ReviewItem
import java.text.DateFormat
import java.util.Date

/** Home card for messages the app was unsure about. Draws nothing when there are none. */
@Composable
fun ReviewCard(vm: MainViewModel) {
    val waiting by ReviewInbox.items.collectAsState()
    var open by remember { mutableStateOf(false) }

    if (waiting.isNotEmpty()) PastelCard(Pastel.YELLOW, Modifier.fillMaxWidth().enter(), onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CountBadge(waiting.size)
                    Text(
                        if (waiting.size == 1) "message to check" else "messages to check",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium
                    )
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tap to add or ignore", Modifier.padding(end = 10.dp), style = MaterialTheme.typography.bodySmall)
                    ArrowMark(size = 26.dp)
                }
            }
            ArtView(Art.BELL, Modifier.size(60.dp))
        }
    }

    // Kept open after the last one is answered, to say that everything is done.
    if (open) FeatureSheet(
        Art.BELL, "Check these", "Messages SpendPulse was not sure about.", { open = false }
    ) {
        if (waiting.isEmpty()) {
            DoneTick()
            Text("All checked", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
            SheetButton("Done") { open = false }
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(waiting, key = { it.id }) { item ->
                    Box(Modifier.animateItem()) { ReviewRow(item, vm) }
                }
            }
            TextButton({ ReviewInbox.clear() }) { Text("Ignore all") }
        }
    }
}

/** The number, breathing gently so the card is noticed without shouting. */
@Composable
private fun CountBadge(count: Int) {
    val beat = rememberInfiniteTransition(label = "badge").animateFloat(
        1f, 1.12f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "beat"
    )
    Box(
        Modifier.size(34.dp).graphicsLayer { scaleX = beat.value; scaleY = beat.value }
            .background(MaterialTheme.colorScheme.onSurface, CircleShape),
        contentAlignment = Alignment.Center
    ) { Text("$count", color = MaterialTheme.colorScheme.surface, fontWeight = FontWeight.Medium) }
}

@Composable
private fun ReviewRow(item: ReviewItem, vm: MainViewModel) {
    val merged = item.reason == ReviewInbox.MERGED
    var added by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // With no name in the message, who sent it says more than "Unknown".
            val name = if (Payee.isNamed(item.merchant)) item.merchant else item.bank?.let { "From $it" } ?: item.merchant
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text((if (item.isDebit) "\u2212" else "+") + rupees(item.paise), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.at)),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            if (merged) "Taken as the same payment as one already saved" else "Not counted: it read as failed or not yet paid",
            Modifier.padding(top = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ ReviewInbox.remove(item.id) }, Modifier.weight(1f).bouncy(), enabled = !added, shape = CircleShape) {
                Text("Ignore")
            }
            // Disabled after the first tap, so a quick second tap cannot add it twice.
            Button({ added = true; vm.addReviewed(item) }, Modifier.weight(1.4f).bouncy(), enabled = !added, shape = CircleShape) {
                Text(if (merged) "Add separately" else "It was paid")
            }
        }
    }
}
