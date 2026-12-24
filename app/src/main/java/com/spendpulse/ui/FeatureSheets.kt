package com.spendpulse.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The bottom sheet the newer features share: the object drops in, then the title and content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureSheet(
    art: Art, title: String, hint: String, onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
                .padding(horizontal = 20.dp).padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArtView(art, Modifier.size(84.dp), delayMs = 120)
            Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                hint, Modifier.padding(top = 4.dp, bottom = 16.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            content()
        }
    }
}

/** A circle that pops in and a tick that draws itself. */
@Composable
fun DoneTick(modifier: Modifier = Modifier) {
    val pop = remember { Animatable(0f) }
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessMediumLow))
        draw.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
    }
    val fill = Pastel.GREEN.color
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.size(88.dp)) {
        drawCircle(fill, size.minDimension / 2f * pop.value, Offset(size.width / 2f, size.height / 2f))
        val tick = Path().apply {
            moveTo(size.width * .28f, size.height * .52f)
            lineTo(size.width * .44f, size.height * .67f)
            lineTo(size.width * .73f, size.height * .36f)
        }
        val measure = PathMeasure().apply { setPath(tick, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * draw.value, part, true)
        if (draw.value > 0f) drawPath(part, ink, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** The big rounded button these sheets end with. */
@Composable
fun SheetButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(52.dp).bouncy(), enabled = enabled, shape = CircleShape) {
        Text(label, fontWeight = FontWeight.Medium)
    }
}
