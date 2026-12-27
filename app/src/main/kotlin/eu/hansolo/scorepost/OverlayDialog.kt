package eu.hansolo.scorepost

import androidx.compose.runtime.key
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.PostComposer

private val Orientation.label: String
    get() = when (this) {
        Orientation.HORIZONTAL     -> "Horizontal bottom"
        Orientation.HORIZONTAL_TOP -> "Horizontal top"
        Orientation.VERTICAL_LEFT  -> "Vertical left"
        Orientation.VERTICAL_RIGHT -> "Vertical right"
    }

/** Name, format, arrangement and content box of an imported overlay. */
@Composable
fun OverlayDialog(initial: OverlayDraft, onSave: (OverlayDraft) -> Unit, onClose: () -> Unit) {
    var draft: OverlayDraft by remember(initial) { mutableStateOf(initial) }

    /** The area found in a new overlay; without one, the usual area of the format and arrangement. */
    fun area(of: OverlayDraft): List<Double> =
        if (of.opaque != null) of.detected(of.orientation).box
        else PostComposer.defaultContentBox(of.format, of.orientation)

    /** An edited overlay keeps its area. */
    fun change(format: CanvasFormat, orientation: Orientation) {
        draft = if (draft.opaque != null) draft.detected(orientation) else draft.copy(format = format, orientation = orientation)
    }

    fun setBox(index: Int, value: Double) {
        val box: MutableList<Double> = draft.box.toMutableList()
        box[index] = value
        // Stay on the canvas: width and height give way to the position
        box[2] = box[2].coerceIn(0.05, 1.0)
        box[3] = box[3].coerceIn(0.05, 1.0)
        box[0] = box[0].coerceIn(0.0, 1.0 - box[2])
        box[1] = box[1].coerceIn(0.0, 1.0 - box[3])
        draft = draft.copy(box = box)
    }

    AlertDialog(
        onDismissRequest = onClose,
        title            = { Text(if (initial.data == null) "Edit overlay" else "New overlay") },
        text             = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val image = remember(draft.preview) { draft.preview.asImageBitmap() }
                Canvas(
                    Modifier.height(240.dp).aspectRatio(draft.format.width.toFloat() / draft.format.height)
                        .align(Alignment.CenterHorizontally).background(Color(0xFF3A4556))
                ) {
                    drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                    val box: List<Double> = draft.box
                    drawRect(color   = Color.Cyan,
                             topLeft = Offset((box[0] * size.width).toFloat(), (box[1] * size.height).toFloat()),
                             size    = Size((box[2] * size.width).toFloat(), (box[3] * size.height).toFloat()),
                             style   = Stroke(2.dp.toPx()))
                }
                OutlinedTextField(value = draft.name, onValueChange = { draft = draft.copy(name = it) }, label = { Text("Name") },
                                  singleLine = true, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                // The format of a new overlay follows from the size of its image
                if (draft.opaque != null) Text("Format: ${draft.format.label}")
                else Choice(draft.format.label, CanvasFormat.entries.map { it.key to it.label }) { key: String ->
                    CanvasFormat.of(key)?.let { change(it, draft.orientation) }
                }
                Choice(draft.orientation.label, Orientation.entries.map { it.key to it.label }) { key: String ->
                    Orientation.of(key)?.let { change(draft.format, it) }
                }
                Text("Area for logos and scores")
                TextButton(onClick = { draft = draft.copy(box = area(draft)) }) { Text("Reset area") }
                listOf("Left", "Top", "Width", "Height").forEachIndexed { index: Int, label: String ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.width(56.dp))
                        Slider(value = draft.box[index].toFloat(), onValueChange = { setBox(index, it.toDouble()) })
                    }
                }
            }
        },
        confirmButton    = {
            TextButton(onClick = { onSave(draft.copy(name = draft.name.trim())) }, enabled = draft.name.isNotBlank()) { Text("Save") }
        },
        dismissButton    = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
