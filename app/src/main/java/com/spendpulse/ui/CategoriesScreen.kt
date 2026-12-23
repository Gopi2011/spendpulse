package com.spendpulse.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spendpulse.data.CategoryStore

/** How a category looks: built-in ones from the catalog, the user's own from what they picked. */
@Composable
fun categoryInfo(name: String): CategoryInfo {
    val custom by CategoryStore.custom.collectAsState()
    val base = categoryCatalog[name]
    val own = custom[name]
    return CategoryInfo(
        name = name,
        hint = base?.hint ?: "Your own category",
        color = own?.color ?: base?.color ?: pickableColors.first(),
        icon = own?.icon?.let { pickableIcons[it] } ?: base?.icon ?: Icons.Filled.Label,
        subs = base?.subs.orEmpty() + own?.subs.orEmpty().map { SubCategory(it, Icons.Filled.Label) }
    )
}

/** One sub-category: an icon (or the service's mark) with its name under it. */
@Composable
fun SubTile(sub: SubCategory, brand: Boolean, selected: Boolean, order: Int = 0, color: Color = MaterialTheme.colorScheme.onSurface, spent: Long = 0, onClick: () -> Unit) {
    // The colour glides to the new one the moment the category is recoloured.
    val tint by animateColorAsState(color, tween(500), label = "subTint")
    // A slow wave along the row: each icon rises a moment after the one before it.
    val wave = rememberInfiniteTransition(label = "wave")
        .animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "phase")
    Column(
        Modifier.width(76.dp).pressable(onClick).clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .18f) else Color.Transparent)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val domain = if (brand && MerchantIcons.enabled) brandDomains[sub.name] else null
        val fallback: @Composable () -> Unit = {
            if (brand && sub.name in brandDomains) Text(sub.name.take(1), fontWeight = FontWeight.ExtraBold, color = tint)
            else Icon(sub.icon, null, Modifier.size(24.dp), tint = tint)
        }
        Box(
            Modifier.pop(order)
                .graphicsLayer { translationY = kotlin.math.sin(wave.value - order * .7f) * 3.dp.toPx() }
                .size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                .background(tint.copy(alpha = if (selected) .34f else .14f)),
            contentAlignment = Alignment.Center
        ) {
            if (domain == null) fallback()
            else coil.compose.SubcomposeAsyncImage(
                model = "https://icons.duckduckgo.com/ip3/$domain.ico",
                contentDescription = null,
                modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)),
                loading = { fallback() }, error = { fallback() }
            )
        }
        Text(
            sub.name, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (spent > 0) Text(rupees(spent), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = tint, maxLines = 1)
    }
}

@Composable
fun CategoriesScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val all by CategoryStore.all.collectAsState()
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    // Live: a new payment alert changes these totals while the screen is open.
    val d by vm.state.collectAsStateWithLifecycle()
    val spends = remember(d.txns) { d.txns.filter { it.isDebit && !it.excluded } }
    val byCategory = remember(spends) { spends.groupBy { it.category } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.enter(0), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack) { Icon(Icons.Filled.ArrowBack, "Back") }
                    Text("Categories", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                }
            }
            item {
                OutlinedTextField(
                    search, { search = it }, Modifier.fillMaxWidth().enter(1), shape = CircleShape, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    placeholder = { Text("Search, e.g. coffee or Netflix") }
                )
            }
            itemsIndexed(all, key = { _, n -> n }) { i, name ->
                val info = categoryInfo(name)
                val q = search.trim()
                val nameHit = q.isEmpty() || name.contains(q, true) || info.hint.contains(q, true)
                val subs = if (nameHit) info.subs else info.subs.filter { it.name.contains(q, true) }
                if (nameHit || subs.isNotEmpty()) CategoryCard(info, subs, byCategory[name].orEmpty(), if (i < 6) i else 0, { editing = name }, onOpen)
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
        FloatingActionButton(
            { creating = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp), shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary
        ) { Icon(Icons.Filled.Add, "Add category") }
    }
    if (creating) CategoryDialog(null, vm) { creating = false }
    editing?.let { CategoryDialog(it, vm) { editing = null } }
}

@Composable
private fun CategoryCard(info: CategoryInfo, subs: List<SubCategory>, payments: List<com.spendpulse.data.Txn>, order: Int, onEdit: () -> Unit, onOpen: (String) -> Unit) {
    val tint by animateColorAsState(Color(info.color), tween(500), label = "tint")
    val total = rolling(payments.sumOf { it.amountPaise })
    val bySub = payments.groupBy { it.subCategory }
    Column(
        Modifier.fillMaxWidth().enter(order).clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = .18f), tint.copy(alpha = .06f))))
            .padding(vertical = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).pop(0).background(tint, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(info.icon, null, tint = Color.White) }
            Column(Modifier.weight(1f).pressable { onOpen(info.name) }.padding(horizontal = 12.dp)) {
                Text(info.name, style = MaterialTheme.typography.titleMedium)
                Text(info.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (total > 0) Text(rupees(total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            IconButton(onEdit) { Icon(Icons.Filled.Edit, "Edit ${info.name}", Modifier.size(20.dp)) }
        }
        if (subs.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.padding(top = 4.dp)) {
            itemsIndexed(subs, key = { _, s -> s.name }) { i, s ->
                SubTile(s, info.name == "Subscriptions", selected = false, order = if (i < 6) i else 0, color = tint, spent = bySub[s.name].orEmpty().sumOf { it.amountPaise }) { onOpen(s.name) }
            }
        }
    }
}

/** A new category ([name] null), or a change of look and sub-categories to one there is. */
@Composable
private fun CategoryDialog(name: String?, vm: MainViewModel, onDone: () -> Unit) {
    val info = name?.let { categoryInfo(it) }
    var newName by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(info?.color ?: pickableColors.first()) }
    var icon by remember { mutableStateOf<String?>(null) }
    var sub by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val removable = name != null && name !in CategoryStore.builtIn

    if (confirmDelete && name != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete $name?") },
            text = { Text("Its payments move to Other and its budget is removed.") },
            confirmButton = { TextButton({ vm.deleteCategory(name); onDone() }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(name?.let { "Edit $it" } ?: "New category") },
        text = {
            Column {
                val live by animateColorAsState(Color(color), tween(350), label = "live")
                Box(
                    Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp).size(64.dp)
                        .background(live.copy(alpha = .18f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) { Icon(icon?.let { pickableIcons[it] } ?: info?.icon ?: Icons.Filled.Label, null, Modifier.size(34.dp), tint = live) }
                if (name == null) OutlinedTextField(
                    newName, { newName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Category name") }
                ) else OutlinedTextField(
                    sub, { sub = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Add a sub-category (optional)") }
                )
                Text("Colour", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pickableColors.forEach { c ->
                        Box(
                            Modifier.size(34.dp).pressable { color = c }.clip(CircleShape).background(Color(c))
                                .border(if (c == color) 3.dp else 0.dp, if (c == color) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        )
                    }
                }
                Text("Icon", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pickableIcons.forEach { (key, image) ->
                        val on = if (icon != null) icon == key else info?.icon == image
                        Box(
                            Modifier.size(44.dp).pressable { icon = key }.clip(RoundedCornerShape(12.dp))
                                .background(if (on) Color(color).copy(alpha = .2f) else MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) { Icon(image, key, tint = if (on) Color(color) else MaterialTheme.colorScheme.onSurface) }
                    }
                }
                if (removable) TextButton({ confirmDelete = true }) { Text("Delete category") }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name != null || newName.isNotBlank(),
                onClick = {
                    val target = name ?: CategoryStore.add(newName)
                    // A name that already exists is left looking as it did.
                    val isNew = name == null && !target.equals(newName.trim(), true)
                    if (!isNew) CategoryStore.style(target, color, icon)
                    if (name != null) CategoryStore.addSub(target, sub, info?.subs.orEmpty().map { it.name })
                    onDone()
                }
            ) { Text(if (name == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onDone) { Text("Cancel") } }
    )
}
