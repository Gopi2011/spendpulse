package com.spendpulse.ui

import android.text.format.DateUtils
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendpulse.data.Notice
import com.spendpulse.data.NoticeStore
import com.spendpulse.data.NoticeType

private fun artOf(type: NoticeType) = when (type) {
    NoticeType.PAID -> Art.WALLET
    NoticeType.RECEIVED -> Art.COINS
    NoticeType.BUDGET -> Art.BELL
    NoticeType.DUE -> Art.BILL
    NoticeType.REVIEW -> Art.RECEIPT
    NoticeType.CATEGORY -> Art.BASKET
}

@Composable
internal fun NoticesScreen(onOpen: (Notice) -> Unit) {
    val list by NoticeStore.items.collectAsState()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Notifications", Modifier.enter(0), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) }
        if (list.isEmpty()) item {
            Text("Nothing yet. New payments, budget alerts and due bills show up here.", style = MaterialTheme.typography.bodyMedium)
        } else item {
            Row(Modifier.fillMaxWidth(), Arrangement.End) {
                TextButton(onClick = { NoticeStore.markAllRead() }, enabled = list.any { !it.read }) { Text("Mark all read") }
                TextButton(onClick = { NoticeStore.clear() }) { Text("Clear") }
            }
        }
        items(list, key = { it.key }) { n ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .pressable { NoticeStore.markRead(n.key); onOpen(n) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ArtView(artOf(n.type), Modifier.size(40.dp), float = false)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        Notice.render(n.title, ::rupees), style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (n.read) FontWeight.Normal else FontWeight.SemiBold
                    )
                    Text(Notice.render(n.body, ::rupees), style = MaterialTheme.typography.bodySmall)
                    Text(
                        DateUtils.getRelativeTimeSpanString(n.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!n.read) Box(Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

/** One switch per kind, on Profile. */
@Composable
internal fun NoticeSwitches() {
    PastelCard(Pastel.BLUE, Modifier.fillMaxWidth()) {
        Text("Notifications", style = MaterialTheme.typography.titleMedium)
        NoticeType.entries.forEach { type ->
            var on by remember { mutableStateOf(NoticeStore.enabled(type)) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(type.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(on, { on = it; NoticeStore.setEnabled(type, it) })
            }
        }
    }
}
