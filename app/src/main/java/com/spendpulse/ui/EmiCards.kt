package com.spendpulse.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendpulse.data.CategoryStore
import com.spendpulse.data.EmiMath
import com.spendpulse.data.EmiPart
import com.spendpulse.data.EmiPlan
import com.spendpulse.data.Txn
import com.spendpulse.parser.EmiSchedule
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Night = Color(0xFF14201C)
private val Lime = Color(0xFFC3E59C)
private val Muted = Color(0xFFAABEB6)
private val Amber = Color(0xFFF2A33A)
private val choices = listOf(3, 6, 9, 12, 18, 24)

/** One month of the split: its name, how it stands against today, and what falls in it. */
private class Month(val name: String, val longName: String, val current: Boolean, val past: Boolean, val part: EmiPart) {
    val paise: Long get() = part.paise
}

private fun monthsOf(t: Txn, parts: List<EmiPart>): List<Month> {
    val now = Calendar.getInstance()
    val today = now.get(Calendar.YEAR) * 12 + now.get(Calendar.MONTH)
    val short = SimpleDateFormat("MMM", Locale.getDefault())
    val long = SimpleDateFormat("MMM yyyy", Locale.getDefault())
    return parts.mapIndexed { i, part ->
        val cal = Calendar.getInstance().apply {
            timeInMillis = t.timestamp
            set(Calendar.DAY_OF_MONTH, 1)
            // A bank's schedule brings its own months; otherwise they run on from the purchase.
            val own = part.date
            if (own != null) set(own.year, own.monthValue - 1, 1) else add(Calendar.MONTH, i)
        }
        val at = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
        val date = Date(cal.timeInMillis)
        Month(short.format(date), long.format(date), at == today, at < today, part)
    }
}

/**
 * Spread a big one-off charge over months. This month then shows the instalment, not the whole buy.
 * A sheet from the bottom shows what each month will take before anything is changed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmiDialog(t: Txn, vm: MainViewModel, onDone: () -> Unit) {
    // Splitting changes the payment underneath; the sheet keeps showing it as it was.
    val bought = remember { t }
    val cats by CategoryStore.all.collectAsState()
    var months by remember { mutableIntStateOf(6) }
    var category by remember { mutableStateOf(if (bought.category == "Other") "Bills" else bought.category) }
    var split by remember { mutableStateOf(false) }
    var rate by remember { mutableStateOf("") }
    var fee by remember { mutableStateOf("") }
    var gst by remember { mutableStateOf("18") }
    var bank by remember { mutableStateOf<EmiSchedule?>(null) }
    val plan = remember(months, rate, fee, gst, bank) {
        val base = bank?.parts ?: EmiMath.schedule(bought.amountPaise, months, percent(rate))
        monthsOf(bought, EmiMath.withCharges(base, paiseOf(fee), percent(gst)))
    }
    // Without interest or charges the sheet stays as simple as it was.
    val costs = plan.any { it.part.interest > 0 || it.part.extra > 0 }

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            if (split) EmiSaved(bought, plan, category, onDone) else {
                Text("Pay in instalments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${rupees(bought.amountPaise)} to ${payeeName(bought)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MonthlyCard(plan.first().paise, plan.size)
                EmiPdfFill(vm, bought, bank) { found ->
                    bank = found
                    if (found != null) {
                        rate = plainNumber(EmiMath.rateOf(found.parts))
                        fee = if (found.feePaise > 0) plainNumber(found.feePaise / 100.0) else ""
                    } else { rate = ""; fee = "" }
                }
                if (bank == null) MonthPicker(months) { months = it }
                CostFields(rate, { rate = it }, fee, { fee = it }, gst, { gst = it }, rateFixed = bank != null)
                if (costs) { MonthRows(plan); CostSummary(plan) } else MonthTiles(plan)
                Text("Count it under", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.forEach { c -> CategoryPick(c, c == category) { category = c } }
                }
                Text(
                    "Each month shows its instalment instead of the full amount. If your bank auto-debits the EMI, that won't be counted twice.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
                Button(
                    { vm.startEmi(bought, plan.map { it.part }, category); split = true },
                    Modifier.fillMaxWidth().padding(top = 14.dp).height(54.dp).bouncy(), shape = CircleShape
                ) { Text("Split into ${plan.size}", fontWeight = FontWeight.Medium) }
                TextButton(onDone, Modifier.fillMaxWidth()) { Text("Cancel") }
            }
        }
    }
}

private fun percent(s: String): Double = (s.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
private fun paiseOf(s: String): Long = Math.round((s.toDoubleOrNull() ?: 0.0) * 100)
private fun plainNumber(d: Double): String = if (d <= 0) "" else java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()

/** What one instalment is made of, for the details of a payment. Empty when there is no interest. */
internal fun emiMakeUp(t: Txn): String {
    val at = t.utr?.split(':') ?: return ""
    if (at.size != 3 || at[0] != "emi") return ""
    val month = at[2].toIntOrNull() ?: return ""
    val part = EmiPlan.all.value.firstOrNull { it.id == at[1] }?.parts?.getOrNull(month) ?: return ""
    return if (part.interest > 0) "${rupees2(part.principal)} is for the purchase and ${rupees2(part.interest)} is interest. " else ""
}

/** Fills the sheet from the schedule PDF a bank gives, so nothing has to be typed. */
@Composable
private fun EmiPdfFill(vm: MainViewModel, t: Txn, found: EmiSchedule?, onFound: (EmiSchedule?) -> Unit) {
    var file by remember { mutableStateOf<Uri?>(null) }
    var locked by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    fun read(uri: Uri, pass: String) {
        message = "Reading\u2026"
        vm.readEmiPdf(uri, pass) { r ->
            locked = r.needPassword
            message = if (r.needPassword || r.found != null) "" else "No EMI schedule could be read from that file. You can type the details below."
            if (r.found != null) onFound(r.found)
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { file = uri; password = ""; tried = false; read(uri, "") }
    }

    if (found == null) OutlinedButton(
        { ExternalTask.starting(); pick.launch(arrayOf("application/pdf")) },
        Modifier.fillMaxWidth().padding(top = 12.dp).height(48.dp).bouncy(), shape = CircleShape
    ) {
        Icon(Icons.Filled.Description, null, Modifier.size(18.dp))
        Text("Fill from your bank's EMI PDF", Modifier.padding(start = 8.dp), fontWeight = FontWeight.Medium)
    } else Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(18.dp)).background(Lime.copy(alpha = .35f))
            .padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Filled from your bank's PDF", fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(found.merchant, "${found.parts.size} months").joinToString(" \u00b7 "),
                style = MaterialTheme.typography.bodySmall
            )
        }
        TextButton({ onFound(null) }) { Text("Clear") }
    }
    if (found != null && kotlin.math.abs(found.principal - t.amountPaise) > 100) Text(
        "This PDF is for ${rupees(found.principal)}, but this payment is ${rupees(t.amountPaise)}. Check that it is the right one.",
        Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
    )
    if (message.isNotEmpty()) Text(message, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)

    if (locked) AlertDialog(
        onDismissRequest = { locked = false },
        title = { Text("This PDF is locked") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your bank tells you the password in the email or app that gave you the PDF. It is used once and not saved.")
                OutlinedTextField(password, { password = it }, label = { Text("PDF password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
                if (tried) Text("That password did not open it.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton({ tried = true; locked = false; file?.let { read(it, password) } }) { Text("Open") } },
        dismissButton = { TextButton({ locked = false }) { Text("Cancel") } }
    )
}

/** Interest, fee and GST. All may be left empty for a plan that costs nothing extra. */
@Composable
private fun CostFields(
    rate: String, onRate: (String) -> Unit, fee: String, onFee: (String) -> Unit,
    gst: String, onGst: (String) -> Unit, rateFixed: Boolean
) {
    Text("Interest and charges", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CostField("Interest", rate, onRate, Modifier.weight(1f), suffix = "%", enabled = !rateFixed)
        CostField("Fee", fee, onFee, Modifier.weight(1f), prefix = "\u20b9")
        CostField("GST", gst, onGst, Modifier.weight(1f), suffix = "%")
    }
    Text(
        "Interest is for a year. GST is added to the interest and the fee.",
        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun CostField(
    label: String, value: String, onValue: (String) -> Unit, modifier: Modifier,
    prefix: String? = null, suffix: String? = null, enabled: Boolean = true
) = OutlinedTextField(
    value, { v -> onValue(v.filter { it.isDigit() || it == '.' }.take(8)) }, modifier, enabled = enabled,
    label = { Text(label, maxLines = 1) }, prefix = prefix?.let { { Text(it) } }, suffix = suffix?.let { { Text(it) } },
    singleLine = true, shape = RoundedCornerShape(18.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
)

/** Each month with a bar showing how much of it pays for the purchase and how much is interest. */
@Composable
private fun MonthRows(plan: List<Month>) {
    var all by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Key(MaterialTheme.colorScheme.primary, "Purchase")
        Key(Amber, "Interest")
    }
    (if (all) plan else plan.take(6)).forEach { m ->
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(18.dp))
                .background(if (m.current) Lime.copy(alpha = .35f) else MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(m.longName, fontWeight = FontWeight.Medium)
                Text(rupees2(m.paise), fontWeight = FontWeight.SemiBold)
            }
            val interest = if (m.paise > 0) m.part.interest.toFloat() / m.paise else 0f
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) {
                if (interest > 0f) {
                    Spacer(Modifier.weight((1f - interest).coerceAtLeast(.001f)))
                    Box(Modifier.weight(interest).fillMaxHeight().background(Amber))
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(rupees2(m.part.principal), style = MaterialTheme.typography.bodySmall)
                Text(rupees2(m.part.interest) + " interest", style = MaterialTheme.typography.bodySmall)
            }
            if (m.part.extra > 0) Text(
                "+ ${rupees2(m.part.extra)} " + if (m == plan.first()) "fee and GST" else "GST",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (plan.size > 6) TextButton({ all = !all }, Modifier.fillMaxWidth()) {
        Text(if (all) "Show less" else "Show all ${plan.size} months")
    }
}

@Composable
private fun Key(color: Color, name: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
    Text(name, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall)
}

/** What the plan costs in all, and how much of that is over the price. */
@Composable
private fun CostSummary(plan: List<Month>) {
    val price = plan.sumOf { it.part.principal }
    val interest = plan.sumOf { it.part.interest }
    val extra = plan.sumOf { it.part.extra }
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(26.dp)).background(Night).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SumLine("Purchase", price)
        SumLine("Interest", interest)
        if (extra > 0) SumLine("Fee and GST", extra)
        SumLine("You pay in total", price + interest + extra, strong = true)
        Text("${rupees2(interest + extra)} more than the price", color = Lime, fontSize = 13.sp)
    }
}

@Composable
private fun SumLine(name: String, paise: Long, strong: Boolean = false) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Text(name, color = if (strong) Color.White else Muted, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    Text(rupees2(paise), color = Color.White, fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal)
}

/** The monthly figure, rolling to its new value, beside a ring cut into one piece a month. */
@Composable
private fun MonthlyCard(paise: Long, months: Int) {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(months) {
        drawn.snapTo(0f)
        drawn.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(26.dp)).background(Night).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Each month", color = Muted, fontSize = 13.sp)
            Text(rupees(rolling(paise)), color = Lime, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("for $months months", color = Muted, fontSize = 13.sp)
        }
        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 8.dp.toPx()
                val at = Offset(w / 2, w / 2)
                val box = Size(size.width - w, size.height - w)
                val gap = minOf(8f, 100f / months)
                drawArc(Color(0xFF374B44), 0f, 360f, false, at, box, style = Stroke(w))
                for (k in 0 until months) if (k.toFloat() / months <= drawn.value) {
                    drawArc(Lime, -90f + 360f * k / months, 360f / months - gap, false, at, box, style = Stroke(w))
                }
            }
            Text("$months", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The month choices, with one marker that slides to the chosen one. */
@Composable
private fun MonthPicker(months: Int, onPick: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp)) {
        val slot = maxWidth / choices.size
        val x by animateDpAsState(
            slot * choices.indexOf(months), spring(dampingRatio = .65f, stiffness = Spring.StiffnessMediumLow), label = "months"
        )
        choices.indices.forEach { i ->
            Box(Modifier.offset(x = slot * i).width(slot).fillMaxHeight().padding(horizontal = 3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
        }
        Box(Modifier.offset(x = x).width(slot).fillMaxHeight().padding(horizontal = 3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        choices.forEachIndexed { i, m ->
            Box(Modifier.offset(x = slot * i).width(slot).fillMaxHeight().clip(CircleShape).clickable { onPick(m) }, Alignment.Center) {
                Text(
                    "$m", fontWeight = FontWeight.SemiBold,
                    color = if (m == months) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** The first year of instalments as tiles that drop into place one after another. */
@Composable
private fun MonthTiles(plan: List<Month>) {
    val shown = remember(plan.size) { Animatable(0f) }
    LaunchedEffect(plan.size) { shown.animateTo(1f, tween(700, easing = LinearEasing)) }
    plan.take(12).chunked(4).forEachIndexed { line, row ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEachIndexed { i, m ->
                val k = line * 4 + i
                Column(
                    Modifier.weight(1f).graphicsLayer {
                        val p = ((shown.value * 2f) - k * .08f).coerceIn(0f, 1f)
                        alpha = p
                        translationY = (p - 1f) * 24.dp.toPx()
                    }.clip(RoundedCornerShape(14.dp))
                        .background(if (m.current) Lime.copy(alpha = .35f) else MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(m.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(rupees(m.paise), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (plan.size > 12) Text(
        "+ ${plan.size - 12} more months", Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center,
        fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun CategoryPick(name: String, on: Boolean, onClick: () -> Unit) {
    val info = categoryInfo(name)
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(48.dp).border(3.dp, if (on) Lime else Color.Transparent, CircleShape).padding(5.dp)
                .clip(CircleShape).background(Color(info.color)),
            contentAlignment = Alignment.Center
        ) { Icon(info.icon, null, Modifier.size(20.dp), tint = Color.White) }
        Text(name, fontSize = 11.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
    }
}

/** Shown once split: a tick, then each month rising into the list. */
@Composable
private fun EmiSaved(t: Txn, plan: List<Month>, category: String, onDone: () -> Unit) {
    val tick = remember { Animatable(0f) }
    val rows = remember { Animatable(0f) }
    LaunchedEffect(Unit) { tick.animateTo(1f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessMediumLow)) }
    LaunchedEffect(Unit) { rows.animateTo(1f, tween(1200, delayMillis = 200, easing = LinearEasing)) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).graphicsLayer { scaleX = tick.value; scaleY = tick.value }
                .clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Check, null, Modifier.size(46.dp), tint = MaterialTheme.colorScheme.onPrimary) }
        Text(
            "Split into ${plan.size} instalments", Modifier.padding(top = 14.dp),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
        )
        Text(
            "${payeeName(t)} \u00b7 ${rupees(t.amountPaise)} \u00b7 counted under $category",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
    Spacer(Modifier.height(8.dp))
    plan.take(6).forEachIndexed { i, m ->
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer {
                val p = ((rows.value * 2f) - i * .18f).coerceIn(0f, 1f)
                alpha = p
                translationY = (1f - p) * 30.dp.toPx()
            }.clip(RoundedCornerShape(18.dp))
                .background(if (m.current) Lime.copy(alpha = .35f) else MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(m.longName, fontWeight = FontWeight.Medium)
                Text(
                    when { m.current -> "Counted this month"; m.past -> "Earlier month"; else -> "Upcoming" },
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(rupees(m.paise), fontWeight = FontWeight.SemiBold)
        }
    }
    if (plan.size > 6) Text(
        "+ ${plan.size - 6} more months", Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center,
        fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary
    )
    Button(onDone, Modifier.fillMaxWidth().padding(top = 16.dp).height(54.dp), shape = CircleShape) {
        Text("Done", fontWeight = FontWeight.Medium)
    }
}
