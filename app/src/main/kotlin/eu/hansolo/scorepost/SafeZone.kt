package eu.hansolo.scorepost

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.CanvasFormat

/** A guide on top of the preview, never part of the saved image: dims what Instagram may cut off or cover. */
fun DrawScope.drawSafeZone(format: CanvasFormat) {
    val window = format.safeWindow ?: return
    val left: Float   = window.x.toFloat() * size.width
    val top: Float    = window.y.toFloat() * size.height
    val right: Float  = left + window.width.toFloat() * size.width
    val bottom: Float = top + window.height.toFloat() * size.height
    val shade = Color.Black.copy(alpha = 0.45f)
    val dashes: PathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    fun edge(from: Offset, to: Offset) = drawLine(Color.Red, from, to, 1.5.dp.toPx(), pathEffect = dashes)

    if (window.width < 0.999) {
        drawRect(shade, Offset.Zero, Size(left, size.height))
        drawRect(shade, Offset(right, 0f), Size(size.width - right, size.height))
        edge(Offset(left, 0f), Offset(left, size.height))
        edge(Offset(right, 0f), Offset(right, size.height))
    } else {
        drawRect(shade, Offset.Zero, Size(size.width, top))
        drawRect(shade, Offset(0f, bottom), Size(size.width, size.height - bottom))
        edge(Offset(0f, top), Offset(size.width, top))
        edge(Offset(0f, bottom), Offset(size.width, bottom))
    }
}
