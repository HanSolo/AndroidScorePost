package eu.hansolo.scorepost

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.Box
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.Movable
import eu.hansolo.scorepost.core.Offset
import eu.hansolo.scorepost.core.Snapped
import eu.hansolo.scorepost.core.movableLabel
import eu.hansolo.scorepost.core.setOffsets
import eu.hansolo.scorepost.core.offsets
import eu.hansolo.scorepost.core.movableAt
import eu.hansolo.scorepost.core.dragged
import eu.hansolo.scorepost.core.Dragged
import eu.hansolo.scorepost.core.nudged
import eu.hansolo.scorepost.core.resetOffsets
import eu.hansolo.scorepost.core.tappedMovable
import kotlin.math.abs
import androidx.compose.ui.geometry.Offset as Point
import androidx.compose.ui.geometry.Size as Extent

/** A drag in progress: the item and where it is right now. */
private data class Drag(val offsets: Map<String, Offset>, val snapped: Snapped, val scene: Scene, val down: Boolean)

/** Taps this soon (ms) after a drag are ignored. */
private const val TAP_PAUSE: Long = 400L

private val FRAME: Color = Color(0xFFFF9500)

/**
 * The preview while arranging. A tap picks an item (again for the one below it), dragging anywhere moves the
 * selection, a double tap puts it back, or everything if nothing is picked. The photo stays where it is.
 */
@Composable
fun MovePreview(scene: Scene, inputs: Inputs, target: Target, model: LibraryViewModel, content: Library,
                league: LeagueEntry, editor: EditorViewModel) {
    val format: CanvasFormat = scene.post.format
    val grid: Boolean = editor.grid
    val step: Double = editor.gridStep
    val safeZone: Boolean = editor.safeZone
    val haptic = LocalHapticFeedback.current
    // Starts over as soon as the stored position has arrived in a new scene
    val drag: MutableState<Drag?> = remember(scene) { mutableStateOf<Drag?>(null) }
    val shown: Scene = drag.value?.scene ?: scene
    // When a drag last moved; kept across new scenes. A tap right after it belongs to that drag (mouse up)
    val dragMovedAt: LongArray = remember { longArrayOf(-TAP_PAUSE) }
    val names: List<String> = scene.post.movables.map { it.name }
    val chosen: Set<String> = editor.selection(league.id, target.kind, names)

    Canvas(
        Modifier.aspectRatio(format.width.toFloat() / format.height)
            .pointerInput(scene, target) {
                detectTapGestures(
                    onTap       = tap@{ position: Point ->
                        // It must not take the dragged item out of the selection
                        if (SystemClock.uptimeMillis() - dragMovedAt[0] < TAP_PAUSE) return@tap
                        val factor: Double = format.width.toDouble() / size.width
                        val x: Double = position.x * factor
                        val y: Double = position.y * factor
                        val reach: Double = 20.dp.toPx() * factor
                        if (editor.multiSelect) {
                            // The smallest one under the finger; a tap on nothing keeps the selection
                            scene.post.movableAt(x, y, reach)?.let {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                editor.toggleSelection(league.id, target.kind, it.name)
                            }
                        } else {
                            val hit: Movable? = scene.post.tappedMovable(x, y, reach, editor.selected)
                            if (hit?.name != editor.selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            editor.selected = hit?.name
                        }
                    },
                    onDoubleTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val picked: Set<String> = editor.selection(league.id, target.kind, names)
                        model.edit {
                            if (picked.isEmpty()) it.resetOffsets(league.id, target.kind, format)
                            else it.setOffsets(league.id, target.kind, format, picked.associateWith { Offset() })
                        }
                    }
                )
            }
            .pointerInput(scene, target, editor.selected, chosen, grid, step, safeZone) {
                // A drag that was cut off because this block started over is stored, not left hanging
                drag.value?.takeIf { it.down }?.let { cut: Drag ->
                    drag.value = cut.copy(down = false)
                    model.edit { it.setOffsets(league.id, target.kind, format, cut.offsets) }
                }
                val moved: Movable = scene.post.movables.find { it.name == editor.selected }
                    ?: scene.post.movables.find { it.name in chosen } ?: return@pointerInput
                // Everything selected moves along; the dragged item alone snaps, and not to the ones that follow it
                val together: List<Movable> = scene.post.movables.filter { it.name == moved.name || it.name in chosen }
                val others: List<Movable> = scene.post.movables - together.toSet()
                var starts: Map<String, Offset> = emptyMap()
                var deltaX = 0.0
                var deltaY = 0.0
                var guides = 0
                fun finish() {
                    val last: Drag = drag.value ?: return
                    dragMovedAt[0] = SystemClock.uptimeMillis()
                    drag.value = last.copy(down = false)
                    model.edit { it.setOffsets(league.id, target.kind, format, last.offsets) }
                }
                detectDragGestures(
                    onDragStart  = {
                        starts = content.offsets(league.id, target.kind, format, together.map { it.name })
                        deltaX = 0.0
                        deltaY = 0.0
                    },
                    onDragEnd    = { finish() },
                    onDragCancel = { finish() },
                    onDrag       = { change, amount ->
                        change.consume()
                        dragMovedAt[0] = SystemClock.uptimeMillis()
                        deltaX += amount.x / size.width
                        deltaY += amount.y / size.height
                        val result: Dragged = dragged(together, others, starts, moved, Offset(deltaX, deltaY), format,
                                                      if (grid) step else null, safeZone)
                        val snapped: Snapped = result.snapped
                        // A short buzz when the item catches a new line
                        val lines: Int = (snapped.linesX + snapped.linesY).hashCode()
                        if (lines != guides && (snapped.linesX.isNotEmpty() || snapped.linesY.isNotEmpty())) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        guides = lines
                        val offsets: Map<String, Offset> = result.offsets
                        val changed: Library = content.setOffsets(league.id, target.kind, format, offsets)
                        val redrawn: Scene = editor.recompose(scene, changed, league, target,
                                                              inputs.homeScore, inputs.awayScore, inputs.format)
                        drag.value = Drag(offsets, snapped, redrawn, true)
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
            val faint = Color.White.copy(alpha = if (drag.value?.down == true) 0.38f else 0.18f)
            val cell: Float = (size.width * step).toFloat()
            var x: Float = cell
            while (x < size.width - 1) {
                drawLine(faint, Point(x, 0f), Point(x, size.height))
                x += cell
            }
            var y: Float = cell
            while (y < size.height - 1) {
                drawLine(faint, Point(0f, y), Point(size.width, y))
                y += cell
            }
        }
        // Selected items have a solid frame, the others are dashed
        val dashed = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))
        shown.post.movables.forEach { movable: Movable ->
            val active: Boolean = movable.name in chosen
            drawRect(FRAME.copy(alpha = if (active) 1f else if (chosen.isNotEmpty()) 0.4f else 0.9f),
                     topLeft = Point(movable.box.x.toFloat() * scaleX, movable.box.y.toFloat() * scaleY),
                     size    = Extent(movable.box.width.toFloat() * scaleX, movable.box.height.toFloat() * scaleY),
                     style   = Stroke((if (active) 2.5.dp else 1.5.dp).toPx(), pathEffect = if (active) null else dashed))
        }
        // Middle of the canvas cyan, edges of the safe zone blue, other items pink
        val zone: Box? = if (safeZone) format.safeWindow else null
        fun color(line: Double, edges: List<Double>): Color = when {
            abs(line - 0.5) < 0.0001                -> Color.Cyan
            edges.any { abs(line - it) < 0.0001 }  -> Color.Blue
            else                                    -> Color(0xFFFF2D92)
        }
        drag.value?.takeIf { it.down }?.snapped?.let { snapped: Snapped ->
            snapped.linesX.forEach { line: Double ->
                val x: Float = line.toFloat() * size.width
                val edges: List<Double> = zone?.let { listOf(it.x, it.x + it.width) }.orEmpty()
                drawLine(color(line, edges), Point(x, 0f), Point(x, size.height), 2.dp.toPx())
            }
            snapped.linesY.forEach { line: Double ->
                val y: Float = line.toFloat() * size.height
                val edges: List<Double> = zone?.let { listOf(it.y, it.y + it.height) }.orEmpty()
                drawLine(color(line, edges), Point(0f, y), Point(size.width, y), 2.dp.toPx())
            }
        }
    }
}

/** The movable items by name, the switch for picking several, and arrows that move the selection step by step. */
@Composable
fun SelectionBar(scene: Scene, target: Target, model: LibraryViewModel, content: Library, league: LeagueEntry,
                 editor: EditorViewModel) {
    val format: CanvasFormat = scene.post.format
    val names: List<String> = scene.post.movables.map { it.name }
    val chosen: Set<String> = editor.selection(league.id, target.kind, names)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = editor.multiSelect, onClick = { editor.multiSelect = !editor.multiSelect },
                   label = { Text("☑ Several") },
                   modifier = Modifier.semantics { contentDescription = "Select several items" })
        scene.post.movables.forEach { movable: Movable ->
            val active: Boolean = movable.name in chosen
            FilterChip(selected = active, label = { Text(movableLabel(movable.name)) }, onClick = {
                if (editor.multiSelect) editor.toggleSelection(league.id, target.kind, movable.name)
                else editor.selected = if (editor.selected == movable.name) null else movable.name
            })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (chosen.isNotEmpty()) {
            listOf(Triple("←", "Left", -1 to 0), Triple("↑", "Up", 0 to -1),
                   Triple("↓", "Down", 0 to 1), Triple("→", "Right", 1 to 0))
                .forEach { (symbol: String, name: String, way: Pair<Int, Int>) ->
                    OutlinedButton(onClick = {
                        model.edit { library: Library ->
                            val current: Map<String, Offset> = library.offsets(league.id, target.kind, format, chosen)
                            val next: Map<String, Offset> = scene.post.movables.filter { it.name in chosen }.associate {
                                it.name to it.nudged(current[it.name] ?: Offset(), way.first, way.second, format,
                                                     if (editor.grid) editor.gridStep else null)
                            }
                            library.setOffsets(league.id, target.kind, format, next)
                        }
                    }, modifier = Modifier.semantics { contentDescription = "Move $name" }) { Text(symbol) }
                }
        }
        TextButton(onClick = {
            model.edit { it.resetOffsets(league.id, target.kind, format) }
        }) { Text("Reset positions") }
    }
}
