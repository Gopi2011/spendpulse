package com.spendpulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.PlanItem

/** A category's icon on its colour; a sub category's on a pale wash of the same colour. */
@Composable
private fun PlanIcon(icon: ImageVector, color: Color, small: Boolean) {
    val size = if (small) 30.dp else 38.dp
    Box(
        Modifier.size(size).clip(CircleShape).background(if (small) color.copy(alpha = .18f) else color),
        Alignment.Center
    ) { Icon(icon, null, Modifier.size(size * .58f), tint = if (small) color else Color.White) }
}

private fun planSubIcon(info: CategoryInfo, sub: String?): ImageVector =
    info.subs.firstOrNull { it.name == sub }?.icon ?: info.icon

/** The plan card's category part: each category's total, then each of its sub categories. */
@Composable
internal fun PlanCategoryGroups(items: List<PlanItem>, paid: Map<String, Long>) {
    items.filter { it.category != null }.groupBy { it.category!! }.forEach { (category, group) ->
        val info = categoryInfo(category)
        val color = Color(info.color)
        val budget = group.sumOf { it.paise }
        val used = group.sumOf { paid[it.name] ?: 0L }
        val over = MaterialTheme.colorScheme.error
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.background.copy(alpha = .7f)).padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanIcon(info.icon, color, small = false)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(category, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text("${rupees(used)} of ${rupees(budget)}", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    if (used > budget) "${rupees(used - budget)} over" else "${rupees(budget - used)} left",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (used > budget) over else MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(6.dp))
            FillBar(used.toFloat() / budget.coerceAtLeast(1), if (used > budget) over else color)
            // A category set on its own is already shown by the line above.
            if (group.any { it.sub != null }) group.sortedBy { it.sub == null }.forEach { item ->
                val spent = paid[item.name] ?: 0L
                val tint = if (spent > item.paise) over else color
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlanIcon(planSubIcon(info, item.sub), color, small = true)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(item.sub ?: "Rest of $category", fontSize = 13.sp, maxLines = 1)
                            Text("${rupees(spent)} of ${rupees(item.paise)}", fontSize = 12.sp, color = if (spent > item.paise) over else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(4.dp))
                        FillBar(spent.toFloat() / item.paise.coerceAtLeast(1), tint)
                    }
                }
            }
        }
    }
}

/** The editor's category part: one amount for each category or sub category picked. */
@Composable
internal fun PlanCategoryRows(rows: MutableList<PlanRow>) {
    rows.filter { it.category != null }.groupBy { it.category!! }.forEach { (category, group) ->
        val info = categoryInfo(category)
        val color = Color(info.color)
        val alone = group.size == 1 && group[0].sub == null
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanIcon(info.icon, color, small = false)
                Text(category, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Medium, maxLines = 1)
                if (alone) AmountField(group[0], rows)
                else Text(
                    rupees(group.sumOf { (it.amount.toLongOrNull() ?: 0L) * 100 }),
                    Modifier.padding(end = 16.dp), fontWeight = FontWeight.SemiBold
                )
            }
            if (!alone) group.forEach { row ->
                key(row) {
                    Row(Modifier.padding(start = 18.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlanIcon(planSubIcon(info, row.sub), color, small = true)
                        Text(row.sub ?: "Rest of $category", Modifier.weight(1f).padding(start = 8.dp), fontSize = 14.sp, maxLines = 1)
                        AmountField(row, rows)
                    }
                }
            }
        }
    }
}

@Composable
private fun AmountField(row: PlanRow, rows: MutableList<PlanRow>) {
    OutlinedTextField(
        row.amount, { row.amount = it.filter(Char::isDigit) }, Modifier.width(110.dp), singleLine = true,
        shape = RoundedCornerShape(14.dp), placeholder = { Text("\u20b9") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
    TextButton({ rows.remove(row) }) { Text("\u2715") }
}

/** Every category; tapping one shows the whole category and its sub categories to pick from. */
@Composable
internal fun PlanCategoryPicker(rows: List<PlanRow>, onPick: (String, String?) -> Unit, onClose: () -> Unit) {
    val all by CategoryStore.all.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    val taken = rows.filter { it.category != null }.map { it.category to it.sub }.toSet()
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose) { Text("Close") } },
        title = { Text("Pick a category") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(all.filter { it != "Income" }) { name ->
                    val info = categoryInfo(name)
                    val color = Color(info.color)
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { open = if (open == name) null else name }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlanIcon(info.icon, color, small = false)
                            Text(name, Modifier.padding(start = 12.dp), fontWeight = FontWeight.Medium)
                        }
                        if (open == name) (listOf<String?>(null) + info.subs.map { it.name }).filter { (name to it) !in taken }.forEach { sub ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(name, sub) }.padding(start = 26.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlanIcon(planSubIcon(info, sub), color, small = true)
                                Text(sub ?: "Whole category", Modifier.padding(start = 10.dp))
                            }
                        }
                    }
                }
            }
        }
    )
}
