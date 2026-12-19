package com.spendpulse.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The face-unlock mark: four corner brackets around a simple face.
 * Material has no Face-ID style glyph, so it is drawn here, stroked like the rest of the icon set.
 * Icon() tints the whole vector, so the stroke colour below only has to be opaque.
 */
val FaceUnlockMark: ImageVector by lazy { buildFaceMark() }

private inline fun ImageVector.Builder.stroked(width: Float, body: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = body
    )
}

private fun buildFaceMark(): ImageVector = ImageVector.Builder(
    name = "FaceUnlock",
    defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f
).apply {
    // top-left bracket
    stroked(1.7f) {
        moveTo(3f, 9f); verticalLineTo(6.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, 3.5f, -3.5f)
        horizontalLineTo(9f)
    }
    // top-right
    stroked(1.7f) {
        moveTo(15f, 3f); horizontalLineTo(17.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, 3.5f, 3.5f)
        verticalLineTo(9f)
    }
    // bottom-right
    stroked(1.7f) {
        moveTo(21f, 15f); verticalLineTo(17.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, -3.5f, 3.5f)
        horizontalLineTo(15f)
    }
    // bottom-left
    stroked(1.7f) {
        moveTo(9f, 21f); horizontalLineTo(6.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, -3.5f, -3.5f)
        verticalLineTo(15f)
    }
    // eyes
    stroked(1.9f) { moveTo(8.6f, 9.4f); verticalLineTo(11.6f) }
    stroked(1.9f) { moveTo(15.4f, 9.4f); verticalLineTo(11.6f) }
    // nose
    stroked(1.7f) {
        moveTo(12f, 9.2f); verticalLineTo(13.1f)
        arcToRelative(1f, 1f, 0f, false, true, -1f, 1f)
        horizontalLineTo(10.4f)
    }
    // mouth
    stroked(1.7f) {
        moveTo(8.4f, 16.1f)
        curveToRelative(0.95f, 0.95f, 2.2f, 1.45f, 3.6f, 1.45f)
        curveToRelative(1.4f, 0f, 2.65f, -0.5f, 3.6f, -1.45f)
    }
}.build()
