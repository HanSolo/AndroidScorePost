package eu.hansolo.scorepost

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.Movable
import eu.hansolo.scorepost.core.Offset
import eu.hansolo.scorepost.core.Snapped
import eu.hansolo.scorepost.core.Snapping
import eu.hansolo.scorepost.core.movableAt
import eu.hansolo.scorepost.core.offset
import eu.hansolo.scorepost.core.setOffset

private const val GRID_STEP: Double = 0.05

/** A drag in progress: the item and where it is right now. */
private data class Drag(val item: Movable, val snapped: Snapped, val scene: Scene, val down: Boolean)

/** The preview while arranging: dragging moves the item under the finger, the photo stays where it is. */
@Composable
fun MovePreview(scene: Scene, inputs: Inputs, target: Target, grid: Boolean, safeZone: Boolean, model: LibraryViewModel,
                content: Library, league: LeagueEntry, editor: EditorViewModel) {
    val format: CanvasFormat = scene.post.format
    // Starts over as soon as the stored position has arrived in a new scene
    val drag: MutableState<Drag?> = remember(scene) { mutableStateOf<Drag?>(null) }
    val shown: Scene = drag.value?.scene ?: scene
    val outline: Color = MaterialTheme.colorScheme.primary

    Canvas(
        Modifier.aspectRatio(format.width.toFloat() / format.height)
            .pointerInput(scene, grid, safeZone) {
                var item: Movable? = null
                var rawX = 0.0
                var rawY = 0.0
                fun finish() {
                    val last: Drag = drag.value ?: return
                    drag.value = last.copy(down = false)
                    model.edit { it.setOffset(league.id, target.kind, format, last.item.name, last.snapped.offset) }
                }
                detectDragGestures(
                    onDragStart  = { position ->
                        val factor: Double = format.width.toDouble() / size.width
                        item = scene.post.movableAt(position.x * factor, position.y * factor, 24.dp.toPx() * factor)
                        item?.let {
                            val start: Offset = content.offset(league.id, target.kind, format, it.name)
                            rawX = start.dx
                            rawY = start.dy
                        }
                    },
                    onDragEnd    = { finish() },
                    onDragCancel = { finish() },
                    onDrag       = { change, amount ->
                        val moved: Movable? = item
                        if (moved != null) {
                            change.consume()
                            rawX += amount.x / size.width
                            rawY += amount.y / size.height
                            val snapped: Snapped = Snapping.snap(moved, Offset(rawX, rawY),
                                scene.post.movables.filter { it.name != moved.name }, format, if (grid) GRID_STEP else null, safeZone)
                            val changed: Library = content.setOffset(league.id, target.kind, format, moved.name, snapped.offset)
                            val redrawn: Scene = editor.recompose(scene, changed, league, target,
                                                                  inputs.homeScore, inputs.awayScore, inputs.format)
                            drag.value = Drag(moved, snapped, redrawn, true)
                        }
                    }
                )
            }
    ) {
        val scaleX: Float = size.width / format.width
        val scaleY: Float = size.height / format.height
        drawIntoCanvas { canvas ->
            val native: android.graphics.Canvas = canvas.nativeCanvas
            native.save()
            native.scale(scaleX, scaleY)
            PostRenderer.draw(native, shown, inputs.transform)
            native.restore()
        }
        if (safeZone) drawSafeZone(format)
        if (grid) {
            val faint = Color.White.copy(alpha = 0.25f)
            val cell: Float = (size.width * GRID_STEP).toFloat()
            var x: Float = cell
            while (x < size.width - 1) {
                drawLine(faint, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height))
                x += cell
            }
            var y: Float = cell
            while (y < size.height - 1) {
                drawLine(faint, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y))
                y += cell
            }
        }
        // Frames show what can be grabbed; guides show what the dragged item snapped to
        shown.post.movables.forEach { movable: Movable ->
            drawRect(outline.copy(alpha = 0.7f),
                     topLeft = androidx.compose.ui.geometry.Offset(movable.box.x.toFloat() * scaleX, movable.box.y.toFloat() * scaleY),
                     size    = androidx.compose.ui.geometry.Size(movable.box.width.toFloat() * scaleX, movable.box.height.toFloat() * scaleY),
                     style   = Stroke(1.dp.toPx()))
        }
        drag.value?.takeIf { it.down }?.snapped?.let { snapped: Snapped ->
            snapped.linesX.forEach { line: Double ->
                val x: Float = line.toFloat() * size.width
                drawLine(Color.Cyan, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 2.dp.toPx())
            }
            snapped.linesY.forEach { line: Double ->
                val y: Float = line.toFloat() * size.height
                drawLine(Color.Cyan, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 2.dp.toPx())
            }
        }
    }
}
