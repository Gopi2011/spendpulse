package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.spendpulse.R

/** Small chunky objects, rendered in 3D and shipped as small pictures. */
enum class Art { WALLET, CUP, BAG, CAR, HOUSE, COINS, FILM, RECEIPT, LOCK, BELL, PALETTE, FOLDER, BASKET, BILL, MEDKIT, FOOD }

fun artFor(category: String): Art {
    val c = category.lowercase()
    fun has(vararg k: String) = k.any { c.contains(it) }
    return when {
        has("coffee") -> Art.CUP
        has("food", "dining", "restaurant") -> Art.FOOD
        has("grocer") -> Art.BASKET
        has("shop", "cloth") -> Art.BAG
        has("health", "medical") -> Art.MEDKIT
        has("travel", "transport", "fuel", "cab", "trip") -> Art.CAR
        has("bill", "utilit") -> Art.BILL
        has("rent", "home") -> Art.HOUSE
        has("entertain", "movie", "music", "fun", "subscri") -> Art.FILM
        has("total", "overall", "saving", "invest", "emi", "income") -> Art.COINS
        else -> Art.RECEIPT
    }
}

/** The object, floating gently. [float] off for small list icons. */
@Composable
fun ArtView(art: Art, modifier: Modifier = Modifier, float: Boolean = true, delayMs: Int = 0) {
    // Each new object falls into place and settles with a bounce.
    val drop = remember(art) { Animatable(if (float) 0f else 1f) }
    LaunchedEffect(art) {
        if (float) {
            kotlinx.coroutines.delay(delayMs.toLong())
            drop.animateTo(1f, spring(dampingRatio = .55f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val hearts = if (float && art == Art.CUP) {
        rememberInfiniteTransition(label = "hearts").animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "heart")
    } else null
    val bob = if (float) {
        val t = rememberInfiniteTransition(label = "float")
        t.animateFloat(
            -1f, 1f,
            infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bob"
        )
    } else null
    val picture = when (art) {
        Art.WALLET -> R.drawable.art_wallet
        Art.CUP -> R.drawable.art_cup
        Art.FOOD -> R.drawable.art_food
        Art.BAG -> R.drawable.art_bag
        Art.CAR -> R.drawable.art_car
        Art.HOUSE -> R.drawable.art_house
        Art.COINS -> R.drawable.art_coins
        Art.FILM -> R.drawable.art_film
        Art.RECEIPT -> R.drawable.art_receipt
        Art.LOCK -> R.drawable.art_lock
        Art.BELL -> R.drawable.art_bell
        Art.PALETTE -> R.drawable.art_palette
        Art.FOLDER -> R.drawable.art_folder
        Art.BASKET -> R.drawable.art_basket
        Art.BILL -> R.drawable.art_bill
        Art.MEDKIT -> R.drawable.art_medkit
    }
    Box(modifier.graphicsLayer {
        val b = bob?.value ?: 0f
        val p = drop.value
        alpha = (p * 2f).coerceIn(0f, 1f)
        translationY = b * 3.dp.toPx() - (1f - p) * size.height * .7f
        rotationZ = b * 2.5f - (1f - p) * 25f
        scaleX = .4f + .6f * p
        scaleY = .4f + .6f * p
    }) {
        Image(painterResource(picture), contentDescription = null, Modifier.fillMaxSize())
        if (hearts != null) Canvas(Modifier.fillMaxSize()) {
            val u = size.minDimension / 100f
            val t = hearts.value
            for (k in 0..1) {
                val q = (t + k * .5f) % 1f
                val x = 36f + k * 20f
                val y = 24f - 24f * q
                val c = Color(0xFFF2729B).copy(alpha = 1f - q)
                dot(u, x - 3f, y, 3.6f, c)
                dot(u, x + 3f, y, 3.6f, c)
                shape(u, c, x - 6.4f, y + 1.4f, x + 6.4f, y + 1.4f, x, y + 8.5f)
            }
        }
    }
}

private fun DrawScope.dot(u: Float, x: Float, y: Float, r: Float, color: Color) =
    drawCircle(color, r * u, Offset(x * u, y * u))

private fun DrawScope.shape(u: Float, color: Color, vararg p: Float) {
    val path = Path()
    path.moveTo(p[0] * u, p[1] * u)
    var i = 2
    while (i < p.size) { path.lineTo(p[i] * u, p[i + 1] * u); i += 2 }
    path.close()
    drawPath(path, color)
}
