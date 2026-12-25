package com.spendpulse.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendpulse.data.MoneyPlan
import com.spendpulse.data.MonthCycle

private fun appPrefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

private fun photoFile(ctx: Context) = File(ctx.filesDir, "profile_photo")

/** Shared, so the home header shows a new picture as soon as it is picked. */
internal object ProfilePhoto {
    var version by mutableIntStateOf(0)
    fun file(ctx: Context): File? = photoFile(ctx).takeIf { it.exists() }
}

/** Keeps a private copy of the picked picture; false if it could not be read. */
private fun savePhoto(ctx: Context, uri: Uri): Boolean = runCatching {
    val temp = File(ctx.filesDir, "profile_photo.tmp")
    ctx.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
    temp.renameTo(photoFile(ctx))
}.getOrDefault(false)

/** The top of the Profile screen: who it is and the income the plan works from. */
@Composable
internal fun ProfileHeader() {
    val ctx = LocalContext.current
    val plan by MoneyPlan.plan.collectAsState()
    var name by remember { mutableStateOf(appPrefs(ctx).getString("user_name", "").orEmpty()) }
    var editing by remember { mutableStateOf(false) }
    val version = ProfilePhoto.version
    val photo = remember(version) { ProfilePhoto.file(ctx) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (withContext(Dispatchers.IO) { savePhoto(ctx, uri) }) ProfilePhoto.version++
        }
    }
    val choose = {
        ExternalTask.starting()
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val pop = remember { Animatable(.6f) }
    LaunchedEffect(version) { pop.snapTo(.6f); pop.animateTo(1f, spring(dampingRatio = .45f)) }
    PastelCard(Pastel.GREEN, Modifier.fillMaxWidth().enter(1)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(60.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(CircleShape).background(MaterialTheme.colorScheme.onSurface).clickable(onClick = choose),
                contentAlignment = Alignment.Center
            ) {
                if (photo != null) key(version) {
                    AsyncImage(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else Text(
                    name.take(1).uppercase().ifEmpty { "\u20B9" }, fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.surface
                )
            }
            Column(Modifier.weight(1f)) {
                Text(name.ifEmpty { "Add your name" }, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (plan.incomePaise > 0) "Monthly income ${rupees(plan.incomePaise)}" else "Income is read from your bank messages",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            FilledTonalButton(onClick = { editing = true }) { Text("Edit") }
        }
    }
    if (editing) {
        var newName by remember { mutableStateOf(name) }
        var income by remember { mutableStateOf(if (plan.incomePaise > 0) (plan.incomePaise / 100).toString() else "") }
        ProfileSheet("Edit profile", "Stays on this phone", { editing = false }) {
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = choose) { Text(if (photo == null) "Add photo" else "Change photo") }
                if (photo != null) TextButton(onClick = { photoFile(ctx).delete(); ProfilePhoto.version++ }) { Text("Remove photo") }
            }
            OutlinedTextField(
                newName, { newName = it.take(30) }, Modifier.fillMaxWidth(),
                label = { Text("Your name") }, singleLine = true
            )
            OutlinedTextField(
                income, { income = it.filter(Char::isDigit).take(9) }, Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text("Monthly income (\u20B9)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            Button(
                onClick = {
                    name = newName.trim()
                    appPrefs(ctx).edit().putString("user_name", name).apply()
                    MoneyPlan.save(plan.copy(incomePaise = (income.toLongOrNull() ?: 0L) * 100))
                    editing = false
                },
                Modifier.fillMaxWidth().padding(top = 14.dp)
            ) { Text("Save") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileSheet(title: String, hint: String, onDone: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 14.dp))
            content()
        }
    }
}

@Composable
private fun ProfileTile(
    tone: Pastel, art: Art, title: String, value: String, index: Int, modifier: Modifier,
    onClick: () -> Unit, corner: @Composable () -> Unit = {}
) {
    PastelCard(tone, modifier.enter(index).height(148.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
            ArtView(art, Modifier.size(48.dp))
            corner()
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2)
    }
}

/** Four choices people change often, as tiles. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickChoices() {
    val ctx = LocalContext.current
    var hide by remember { mutableStateOf(AmountMask.hideOnOpen) }
    var upi by remember { mutableStateOf(UpiChoice.get(ctx)) }
    val apps = remember { upiApps(ctx) }
    val cycle by MonthCycle.settings.collectAsState()
    var pickDay by remember { mutableStateOf(false) }
    var pickApp by remember { mutableStateOf(false) }
    var calendar by remember { mutableStateOf(false) }
    val carry = cycle.carryFrom != null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileTile(
                Pastel.YELLOW, Art.COINS, "Month starts on",
                when {
                    cycle.auto && !cycle.salarySeen -> "Auto, waiting for salary"
                    cycle.auto -> "Auto, day ${cycle.startDay}"
                    cycle.startDay == 1 -> "1st of month"
                    else -> "Day ${cycle.startDay}, salary day"
                },
                1, Modifier.weight(1f), { pickDay = true }
            )
            ProfileTile(
                Pastel.BLUE, Art.WALLET, "Carry forward", "Keep leftover money",
                2, Modifier.weight(1f), { MonthCycle.setCarry(ctx, !carry) }
            ) { Switch(carry, { MonthCycle.setCarry(ctx, it) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileTile(
                Pastel.LILAC, Art.LOCK, "Hide on open", "Amounts start hidden",
                3, Modifier.weight(1f), { hide = !hide; AmountMask.hideOnOpen = hide }
            ) { Switch(hide, { hide = it; AmountMask.hideOnOpen = it }) }
            ProfileTile(
                Pastel.PINK, Art.RECEIPT, "Default UPI app",
                apps.firstOrNull { it.pkg == upi }?.label ?: "Ask every time",
                4, Modifier.weight(1f), { pickApp = true }
            )
        }
    }

    if (pickDay) ProfileSheet("Month starts on", "Pick your salary day", { pickDay = false }) {
        FilterChip(
            selected = cycle.auto, shape = CircleShape,
            onClick = { MonthCycle.setAuto(ctx); pickDay = false },
            label = { Text("Automatic, when salary is credited") }
        )
        TextButton(onClick = { pickDay = false; calendar = true }) { Text("Pick the date from a calendar") }
    }

    if (calendar) {
        // Only the day of the month is kept. It opens on the current choice.
        val now = java.time.LocalDate.now()
        val shown = MonthCycle.start(0, now, cycle.startDay)
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = shown.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { calendar = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let {
                        val day = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).dayOfMonth
                        MonthCycle.setStartDay(ctx, day)
                    }
                    calendar = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { calendar = false }) { Text("Cancel") } }
        ) { DatePicker(state = picker) }
    }

    if (pickApp) ProfileSheet("Default UPI app", "Picked first in Scan & pay", { pickApp = false }) {
        (listOf<UpiApp?>(null) + apps).forEach { a ->
            val on = a?.pkg == upi
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .pressable { upi = a?.pkg; UpiChoice.set(ctx, upi); pickApp = false }
                    .padding(16.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically
            ) {
                Text(a?.label ?: "Ask every time")
                RadioButton(selected = on, onClick = null)
            }
        }
        if (apps.isEmpty()) Text("No UPI app found on this phone.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
    }
}
