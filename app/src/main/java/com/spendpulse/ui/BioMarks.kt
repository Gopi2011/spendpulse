package com.spendpulse.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.unit.dp

/**
 * The face-unlock mark: four corner brackets around a simple face.
 * Material has no Face-ID style glyph, so it is drawn here, stroked like the rest of the icon set.
 * Tinted by Icon(), so the stroke colour below only has to be opaque.
 */
val FaceUnlockMark: ImageVector by lazy { buildFaceMark() }

private fun buildFaceMark(): ImageVector {
    val b = ImageVector.Builder(
        name = "FaceUnlock",
        defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f
    )

    fun stroke(w: Float = 1.7f, body: PathBuilder.() -> Unit) {
        b.addPath(
            pathData = PathBuilder().apply(body).getNodes(),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = w,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }

    // top-left bracket
    stroke {
        moveTo(3f, 9f); verticalLineTo(6.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, 3.5f, -3.5f)
        horizontalLineTo(9f)
    }
    // top-right
    stroke {
        moveTo(15f, 3f); horizontalLineTo(17.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, 3.5f, 3.5f)
        verticalLineTo(9f)
    }
    // bottom-right
    stroke {
        moveTo(21f, 15f); verticalLineTo(17.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, -3.5f, 3.5f)
        horizontalLineTo(15f)
    }
    // bottom-left
    stroke {
        moveTo(9f, 21f); horizontalLineTo(6.5f)
        arcToRelative(3.5f, 3.5f, 0f, false, true, -3.5f, -3.5f)
        verticalLineTo(15f)
    }
    // eyes
    stroke(1.9f) { moveTo(8.6f, 9.4f); verticalLineTo(11.6f) }
    stroke(1.9f) { moveTo(15.4f, 9.4f); verticalLineTo(11.6f) }
    // nose
    stroke { moveTo(12f, 9.2f); verticalLineTo(13.1f); arcToRelative(1f, 1f, 0f, false, true, -1f, 1f); horizontalLineTo(10.4f) }
    // mouth
    stroke {
        moveTo(8.4f, 16.1f)
        curveToRelative(0.95f, 0.95f, 2.2f, 1.45f, 3.6f, 1.45f)
        curveToRelative(1.4f, 0f, 2.65f, -0.5f, 3.6f, -1.45f)
    }

    return b.build()
}
