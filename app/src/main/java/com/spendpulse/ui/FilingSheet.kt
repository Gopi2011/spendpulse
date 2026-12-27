package com.spendpulse.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendpulse.data.FilingPlan
import com.spendpulse.data.FilingUndo
import com.spendpulse.data.Reach
import com.spendpulse.data.Txn

private fun payments(n: Int) = if (n == 1) "1 payment" else "$n payments"

/**
 * Asks which payments a new category or sub-category is for. A new category can be given its
 * sub-category here too, so changing both asks only once.
 */
@Composable
fun FilingSheet(
    t: Txn, category: String, pickedSub: String?, vm: MainViewModel,
    onFiled: (FilingUndo?) -> Unit, onDismiss: () -> Unit
) {
    var sub by remember { mutableStateOf(pickedSub) }
    var reach by remember { mutableStateOf(Reach.ONE) }
    var includeOwn by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val plan by produceState<FilingPlan?>(null, t.id) { value = vm.filingPlan(t) }
    val newCategory = category != t.category
    val from = if (newCategory) t.category else t.subCategory ?: t.category
    val to = if (newCategory) listOfNotNull(category, sub).joinToString(" \u00b7 ") else sub ?: "$category, no sub-category"

    FeatureSheet(artFor(category), "Change which payments?", "${payeeName(t)}: $from \u2192 $to", onDismiss) {
        val info = categoryInfo(category)
        if (newCategory && info.subs.isNotEmpty()) {
            Text("Sub-category, if you want one", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge)
            LazyRow(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
                items(info.subs.size) { i ->
                    val s = info.subs[i]
                    SubTile(s, info.name == "Subscriptions", selected = s.name == sub, color = Color(info.color)) {
                        sub = if (s.name == sub) null else s.name
                    }
                }
            }
        }
        fun count(r: Reach) = plan?.hits(category, sub, r, includeOwn)?.size ?: 1
        ReachRow("Only this one", "The rest stay the same", "1", reach == Reach.ONE) { reach = Reach.ONE }
        ReachRow("This and upcoming", "Old ones stay the same", "${count(Reach.UPCOMING)} + new", reach == Reach.UPCOMING) { reach = Reach.UPCOMING }
        ReachRow("This and past", "New ones are not changed", "${count(Reach.PAST)}", reach == Reach.PAST) { reach = Reach.PAST }
        ReachRow("All payments", "Past and upcoming", "${count(Reach.ALL)} + new", reach == Reach.ALL) { reach = Reach.ALL }

        val own = plan?.keptOwn(category, sub, reach) ?: 0
        if (own > 0) Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(includeOwn, role = Role.Checkbox) { includeOwn = it },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(includeOwn, null, Modifier.padding(end = 10.dp))
            Text("Also change ${payments(own)} you set as \u201COnly this one\u201D", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(14.dp))
        SheetButton(
            "Change " + payments(count(reach)) + if (reach.covers) " and new ones" else "",
            enabled = plan != null && !saving
        ) {
            saving = true
            vm.file(t, category, sub, reach, includeOwn) { onFiled(it); onDismiss() }
        }
    }
}

@Composable
private fun ReachRow(title: String, hint: String, count: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(shape)
            .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = .18f) else MaterialTheme.colorScheme.surfaceVariant)
            .border(BorderStroke(1.5.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent), shape)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(count, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Shown under the categories after a change, until the payment is closed. */
@Composable
fun FilingUndoBar(u: FilingUndo, onUndo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Changed " + payments(u.before.size), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onUndo) { Text("Undo") }
    }
}
