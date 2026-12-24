package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class QuickArt { MIC, BILL, QR, TYPE }

/** A round button with a small drawing that keeps moving, so each way of adding reads at a glance. */
@Composable
fun QuickBubble(art: QuickArt, label: String, tone: Pastel, modifier: Modifier, onClick: () -> Unit) {
    val t by rememberInfiniteTransition(label = "quick")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "t")
    Column(
        modifier.pressable(onClick), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val ink = MaterialTheme.colorScheme.onSurface
        Box(Modifier.size(72.dp).clip(CircleShape).background(tone.color), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(40.dp)) { drawQuick(art, t, ink) }
        }
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
    }
}

private fun DrawScope.drawQuick(art: QuickArt, t: Float, ink: Color) {
    val w = size.width
    fun at(x: Float, y: Float) = Offset(w * x, w * y)
    fun box(x: Float, y: Float, bw: Float, bh: Float, r: Float, c: Color) =
        drawRoundRect(c, at(x, y), Size(w * bw, w * bh), CornerRadius(w * r, w * r))
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, c: Color = ink) =
        drawLine(c, at(x1, y1), at(x2, y2), w * .07f, StrokeCap.Round)
    val scan = .18f + .64f * (1f - kotlin.math.abs(2f * t - 1f))
    when (art) {
        QuickArt.MIC -> {
            // Two rings that spread out, like sound.
            for (k in 0..1) {
                val p = (t + k * .5f) % 1f
                drawCircle(ink.copy(alpha = .35f * (1f - p)), w * (.22f + .28f * p), at(.5f, .42f), style = Stroke(w * .04f))
            }
            box(.37f, .12f, .26f, .46f, .13f, ink)
            drawArc(ink, 0f, 180f, false, at(.26f, .22f), Size(w * .48f, w * .48f), style = Stroke(w * .07f, cap = StrokeCap.Round))
            line(.5f, .70f, .5f, .86f); line(.36f, .88f, .64f, .88f)
        }
        QuickArt.BILL -> {
            box(.2f, .08f, .6f, .84f, .08f, ink.copy(alpha = .14f))
            line(.32f, .28f, .68f, .28f); line(.32f, .46f, .60f, .46f); line(.32f, .64f, .68f, .64f)
            line(.1f, scan, .9f, scan, Color(0xFFE5484D))
        }
        QuickArt.TYPE -> {
            // A pencil writing on a line.
            val x = .2f + .3f * (1f - kotlin.math.abs(2f * t - 1f))
            line(x, .68f, x + .36f, .18f); line(x + .12f, .76f, x + .48f, .26f)
            line(x + .36f, .18f, x + .48f, .26f); line(x, .68f, x - .02f, .84f); line(x - .02f, .84f, x + .12f, .76f)
            line(.1f, .93f, .9f, .93f)
        }
        QuickArt.QR -> {
            listOf(.2f to .2f, .56f to .2f, .2f to .56f).forEach { (x, y) -> box(x, y, .24f, .24f, .05f, ink) }
            box(.56f, .56f, .1f, .1f, .02f, ink); box(.70f, .70f, .1f, .1f, .02f, ink)
            listOf(.06f to 1f, .94f to -1f).forEach { (x, dx) ->
                listOf(.06f to 1f, .94f to -1f).forEach { (y, dy) -> line(x, y, x + .14f * dx, y); line(x, y, x, y + .14f * dy) }
            }
            line(.08f, scan, .92f, scan, Color(0xFFE5484D))
        }
    }
}
