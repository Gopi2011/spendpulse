package com.spendpulse.ui

import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The pastel grounds. Each has a deep twin for dark mode, so ink on top stays readable. */
enum class Pastel(private val light: Long, private val dark: Long) {
    GREEN(0xFFC3E59C, 0xFF24401F),
    BLUE(0xFFC5E0FF, 0xFF182F4D),
    PEACH(0xFFFFD0B0, 0xFF4A2B1B),
    PINK(0xFFFFCEDA, 0xFF46212D),
    YELLOW(0xFFFFE6A8, 0xFF42340F),
    LILAC(0xFFE2D8FF, 0xFF2F2750);

    val color: Color
        @Composable get() = if (this == GREEN && ThemePref.mode.hero != null) MaterialTheme.colorScheme.primaryContainer else Color(if (MaterialTheme.colorScheme.background.luminance() < .5f) dark else light)
}

fun pastelFor(category: String): Pastel = when (artFor(category)) {
    Art.CUP, Art.FOOD -> Pastel.PEACH
    Art.BAG -> Pastel.PINK
    Art.CAR -> Pastel.BLUE
    Art.HOUSE, Art.BASKET -> Pastel.GREEN
    Art.MEDKIT -> Pastel.PINK
    Art.BILL -> Pastel.YELLOW
    Art.COINS -> Pastel.YELLOW
    else -> Pastel.LILAC
}

@Composable
fun PastelCard(
    tone: Pastel,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .then(if (onClick != null) Modifier.pressable(onClick) else Modifier)
            .clip(shape).background(tone.color).padding(18.dp),
        content = content
    )
}

/** A bar that fills with a spring. */
@Composable
fun FillBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val f by animateFloatAsState(
        if (go) fraction.coerceIn(0f, 1f) else 0f,
        spring(dampingRatio = .8f, stiffness = Spring.StiffnessVeryLow), label = "fill"
    )
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))) {
        Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(color, CircleShape))
    }
}

/** The green wallet card at the top of Home. */
@Composable
fun BalanceCard(
    title: String,
    amount: String,
    note: String?,
    fraction: Float?,
    over: Boolean,
    inLabel: String,
    inValue: String,
    outLabel: String,
    outValue: String
) {
    val ink = MaterialTheme.colorScheme.onSurface
    PastelCard(Pastel.GREEN, Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(amount, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (note != null) Text(
                    note, style = MaterialTheme.typography.bodySmall,
                    color = if (over) MaterialTheme.colorScheme.error else ink.copy(alpha = .7f)
                )
            }
            Box {
                ArtView(Art.WALLET, Modifier.size(if (LocalConfiguration.current.screenWidthDp < 360) 76.dp else 100.dp))
                FlyingCoin(Modifier.align(Alignment.TopStart))
            }
        }
        Spacer(Modifier.height(12.dp))
        if (fraction != null) FillBar(fraction, if (over) MaterialTheme.colorScheme.error else ink)
        else HorizontalDivider(color = ink.copy(alpha = .12f))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            FlowStat(Arrow.DOWN_LEFT, inLabel, inValue, Modifier.weight(1f))
            FlowStat(Arrow.UP_RIGHT, outLabel, outValue, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FlowStat(arrow: Arrow, label: String, value: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ArrowMark(arrow = arrow)
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
            Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

/** A line that draws itself from left to right. */
@Composable
fun Spark(values: List<Long>, color: Color, modifier: Modifier) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val p by animateFloatAsState(if (go) 1f else 0f, tween(1100), label = "spark")
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(1L).toFloat()
        val step = size.width / (values.size - 1)
        val pts = values.mapIndexed { i, v -> Offset(i * step, size.height - 4.dp.toPx() - (v / max) * (size.height - 8.dp.toPx())) }
        val n = (p * (pts.size - 1)).toInt()
        val part = p * (pts.size - 1) - n
        val path = Path().apply { moveTo(pts[0].x, pts[0].y) }
        var end = pts[0]
        for (i in 1..n) { end = pts[i]; path.lineTo(end.x, end.y) }
        if (n < pts.size - 1) {
            end = Offset(pts[n].x + (pts[n + 1].x - pts[n].x) * part, pts[n].y + (pts[n + 1].y - pts[n].y) * part)
            path.lineTo(end.x, end.y)
        }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, 3.5.dp.toPx(), end)
    }
}

/** One of the two small cards under the balance. */
@Composable
fun MiniCard(
    tone: Pastel, title: String, amount: String, foot: String,
    modifier: Modifier, onClick: () -> Unit, bottom: @Composable ColumnScope.() -> Unit
) {
    PastelCard(tone, modifier.height(188.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)), onClick) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            ArrowMark(size = 26.dp, arrow = Arrow.UP_RIGHT)
        }
        Spacer(Modifier.height(8.dp))
        Text(amount, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(foot, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        bottom()
    }
}

class RhythmDay(val day: Int, val weekday: String, val total: Long, val count: Int, val date: Int = day)

/** The days shown together with [day], counted from 1. The last week reaches back so it is always full. */
fun weekOf(day: Int, days: Int): IntRange {
    val week = (day - 1).coerceIn(0, days - 1) / 7
    val start = (week * 7).coerceAtMost((days - 7).coerceAtLeast(0))
    return start + 1..(start + 7).coerceAtMost(days)
}

/**
 * A week of spending as tall pills. Tap a day; the arrows move a week at a time.
 * With [wholeWeek] on, no single day stands out: the card is about all seven.
 */
@Composable
fun RhythmCard(
    days: List<RhythmDay>,
    today: Int?,
    selected: Int,
    title: String,
    amount: String,
    foot: String,
    art: Art,
    wholeWeek: Boolean = false,
    onWeek: (Int) -> Unit,
    onSelect: (Int) -> Unit
) {
    if (days.isEmpty()) return
    val week = weekOf(selected, days.size)
    val shown = days.subList(week.first - 1, week.last)
    val max = shown.maxOf { it.total }.coerceAtLeast(1L).toFloat()
    val strong = MaterialTheme.colorScheme.secondary
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.background

    PastelCard(Pastel.BLUE, Modifier.fillMaxWidth()) {
        Text("YOUR DAILY RHYTHM", fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(amount, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                Text(foot, style = MaterialTheme.typography.bodySmall)
            }
            ArtView(art, Modifier.size(84.dp))
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            shown.forEachIndexed { index, d -> key(d.day) {
                val on = wholeWeek || d.day == selected
                val pill by animateColorAsState(if (on && !wholeWeek) paper.copy(alpha = .65f) else Color.Transparent, label = "pill")
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(pill)
                        .clickable { onSelect(d.day) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(if (d.total > 0) shortRupees(d.total) else "", fontSize = 9.sp, maxLines = 1,
                        softWrap = false, color = ink)
                    Box(Modifier.height(106.dp), contentAlignment = Alignment.BottomCenter) {
                        var go by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { kotlinx.coroutines.delay(index * 90L); go = true }
                        val h by animateFloatAsState(
                            if (go && d.total > 0) (d.total / max).coerceAtLeast(.08f) else .05f,
                            spring(dampingRatio = .4f, stiffness = Spring.StiffnessLow), label = "bar"
                        )
                        Box(
                            Modifier.width(22.dp).height(96.dp * h.coerceIn(0f, 1.1f)).clip(CircleShape)
                                .background(if (d.total == 0L) ink.copy(alpha = .14f) else if (on) strong else strong.copy(alpha = .6f))
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(d.weekday, fontSize = 10.sp, color = ink.copy(alpha = .6f))
                    Box(
                        Modifier.size(24.dp).background(if (d.day == today) ink else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Text("${d.date}", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (d.day == today) paper else ink) }
                }
            } }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundKey(Arrow.LEFT, week.first > 1) { onWeek((shown.first().day - 1).coerceAtLeast(1)) }
            Text("${shown.first().date} \u2013 ${shown.last().date} \u00b7 " + rupees(shown.sumOf { it.total }), style = MaterialTheme.typography.labelLarge)
            RoundKey(Arrow.RIGHT, week.last < days.size) { onWeek((shown.last().day + 7).coerceAtMost(days.size)) }
        }
    }
}

/** A bar's amount in a few characters: 340, 2.4k, 1.2L. */
private fun shortRupees(paise: Long): String {
    val r = paise / 100.0
    fun one(v: Double) = String.format(java.util.Locale.US, "%.1f", v).removeSuffix(".0")
    return when {
        r >= 100_000 -> one(r / 100_000) + "L"
        r >= 1_000 -> one(r / 1_000) + "k"
        else -> Math.round(r).toString()
    }
}

@Composable
private fun RoundKey(arrow: Arrow, enabled: Boolean, onClick: () -> Unit) {
    ArrowMark(
        Modifier.clip(CircleShape).clickable(enabled = enabled, onClick = onClick), size = 34.dp,
        arrow = arrow, enabled = enabled, description = if (arrow == Arrow.LEFT) "Previous week" else "Next week"
    )
}

/** A category as a pastel pocket with its object. */
@Composable
fun PocketTile(
    name: String, category: String, amount: String, foot: String, fraction: Float?, over: Boolean,
    modifier: Modifier, onClick: () -> Unit, order: Int = 0
) {
    PastelCard(pastelFor(category), modifier.height(192.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)), onClick) {
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        ArtView(artFor(category), Modifier.size(70.dp).align(Alignment.End), delayMs = order * 40)
        Spacer(Modifier.weight(1f))
        Text(amount, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(foot, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
        if (fraction != null) {
            Spacer(Modifier.height(6.dp))
            FillBar(fraction, if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** App mark and name, with one round button on the right. */
@Composable
fun BrandBar(onNotices: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppLogo(Modifier.size(36.dp))
        Text("SpendPulse", Modifier.padding(start = 10.dp).weight(1f), fontSize = 21.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground)
        val notices by com.spendpulse.data.NoticeStore.items.collectAsState()
        val unread = notices.count { !it.read }
        Box(Modifier.padding(end = 14.dp).size(40.dp)) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onNotices),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Notifications, "Notifications", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface) }
            if (unread > 0) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).size(18.dp)
                    .clip(CircleShape).background(MaterialTheme.colorScheme.error),
                contentAlignment = Alignment.Center
            ) {
                // Its own line height: the theme's is taller than the circle and pushes the number off centre.
                Text(if (unread > 9) "9+" else "$unread", fontSize = 10.sp, lineHeight = 10.sp, maxLines = 1,
                    softWrap = false, color = MaterialTheme.colorScheme.onError)
            }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val version = ProfilePhoto.version
        val photo = remember(version) { ProfilePhoto.file(ctx) }
        // Soft waves leave the profile photo, two of them half a turn apart.
        val wave = if (photo == null) null else rememberInfiniteTransition(label = "profile")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearOutSlowInEasing)), label = "wave")
        val waveColor = MaterialTheme.colorScheme.secondary
        Box(
            Modifier.size(40.dp).drawBehind {
                val t = wave?.value ?: return@drawBehind
                for (p in listOf(t, (t + .5f) % 1f)) drawCircle(
                    waveColor.copy(alpha = 1f - p), size.minDimension / 2 * (1f + .35f * p), style = Stroke(2.dp.toPx())
                )
            }.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onSettings),
            contentAlignment = Alignment.Center
        ) {
            if (photo != null) key(version) {
                coil.compose.AsyncImage(
                    photo, "Profile", Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
            } else Icon(Icons.Filled.Person, "Profile", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Four tabs with Add in the middle. The chosen tab's icon rides in a bubble that slides above the bar. */
@Composable
fun FloatingBar(items: List<Pair<String, ImageVector>>, selected: Int, open: Boolean, onSelect: (Int) -> Unit, onAdd: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < .5f
    val barColor = if (dark) c.surfaceVariant else Color(0xFF14201C)
    val quiet = if (dark) c.onSurfaceVariant else Color(0xFF96A8A0)
    val lime = Color(0xFFC3E59C)
    val ink = Color(0xFF14201C)
    // The + turns into a cross while its choices are open, and spins a little on every tab change.
    val turn by animateFloatAsState(
        (if (selected < items.size) selected * 90f else 0f) + if (open) 135f else 0f,
        spring(dampingRatio = .6f, stiffness = Spring.StiffnessLow), label = "add"
    )
    Box(Modifier.fillMaxWidth().background(c.background).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
        // Taller than the bar itself, to leave room for the bubble standing above it.
        BoxWithConstraints(Modifier.fillMaxWidth().height(88.dp)) {
            val plus = 64.dp
            val slot = (maxWidth - plus) / items.size
            fun centre(i: Int) = slot * i + slot / 2 + if (i >= items.size / 2) plus else 0.dp
            Surface(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(26.dp), color = barColor, shadowElevation = 6.dp
            ) {}
            val shown = selected < items.size
            val target = if (shown) centre(selected) else centre(0)
            val x by animateDpAsState(target, spring(dampingRatio = .65f, stiffness = Spring.StiffnessMediumLow), label = "bubble")
            // It sinks into the bar while travelling and comes back up as it arrives.
            val dip = (kotlin.math.abs((x - target).value) / slot.value).coerceIn(0f, 1f) * 10f
            if (shown) Box(
                Modifier.offset(x = x - 28.dp, y = dip.dp).size(56.dp).clip(CircleShape).background(c.background),
                contentAlignment = Alignment.Center
            ) {
                val near = items.indices.minByOrNull { kotlin.math.abs((centre(it) - x).value) } ?: 0
                Box(Modifier.size(46.dp).clip(CircleShape).background(lime), Alignment.Center) {
                    Icon(items[near].second, null, Modifier.size(24.dp), tint = ink)
                }
            }
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected
                // The bar's own icon steps out of the way as the bubble passes over it.
                val away = if (shown) (kotlin.math.abs((x - centre(i)).value) / slot.value - .3f).coerceIn(0f, 1f) else 1f
                val color by animateColorAsState(if (on) lime else quiet, label = "tabColor")
                Column(
                    Modifier.offset(x = centre(i) - slot / 2, y = 24.dp).width(slot).height(64.dp)
                        .clip(RoundedCornerShape(22.dp)).clickable { onSelect(i) }.padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom
                ) {
                    Icon(icon, label, Modifier.size(22.dp).graphicsLayer { alpha = (away * 2f).coerceAtMost(1f) }, tint = color)
                    Spacer(Modifier.height(4.dp))
                    Text(label, fontSize = with(LocalDensity.current) { 10.dp.toSp() },
                        lineHeight = with(LocalDensity.current) { 14.dp.toSp() }, maxLines = 1, softWrap = false,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = color)
                }
            }
            Box(
                Modifier.offset(x = maxWidth / 2 - 26.dp, y = 30.dp).size(52.dp).pressable { onAdd() }
                    .clip(CircleShape).background(c.primary),
                contentAlignment = Alignment.Center
            ) { Text("+", Modifier.graphicsLayer { rotationZ = turn }, fontSize = 28.sp, color = c.onPrimary) }
        }
    }
}

/** One coin that arcs from the wallet towards the amount, spinning as it goes. */
@Composable
private fun FlyingCoin(modifier: Modifier) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(600)
        t.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    val p = t.value
    if (p > 0f && p < 1f) Canvas(
        modifier.size(24.dp).graphicsLayer {
            translationX = -120.dp.toPx() * p
            translationY = (10.dp.toPx() * p) - 50.dp.toPx() * 4f * p * (1f - p)
            rotationY = 720f * p
        }
    ) {
        drawCircle(Color(0xFFD98E12))
        drawCircle(Color(0xFFFFC53D), size.minDimension * .42f)
        drawCircle(Color(0xFFFFDA7A), size.minDimension * .22f)
    }
}

/** The app's mark, in the version that belongs to the look in use (light or dark). */
@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Image(
        painterResource(if (dark) com.spendpulse.R.drawable.logo_dark else com.spendpulse.R.drawable.logo_light),
        contentDescription = null, modifier = modifier
    )
}
