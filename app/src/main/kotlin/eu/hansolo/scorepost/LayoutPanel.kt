package eu.hansolo.scorepost

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import eu.hansolo.scorepost.core.LayoutSettings
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.deleteOverlay
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.setDim
import eu.hansolo.scorepost.core.setOrientation
import eu.hansolo.scorepost.core.setShowTitle
import eu.hansolo.scorepost.core.setTitle
import eu.hansolo.scorepost.core.useBuiltInOverlay
import eu.hansolo.scorepost.core.useNoOverlay
import eu.hansolo.scorepost.core.useOverlay

private const val BUILT_IN: String = "builtIn"
private const val NONE: String = "none"
private const val IMPORT: String = "import"

private val Orientation.label: String
    get() = when (this) {
        Orientation.HORIZONTAL     -> "Horizontal bottom"
        Orientation.HORIZONTAL_TOP -> "Horizontal top"
        Orientation.VERTICAL_LEFT  -> "Vertical left"
        Orientation.VERTICAL_RIGHT -> "Vertical right"
    }

/** Overlay, arrangement and title of one kind of post. */
@Composable
fun LayoutPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val settings: LayoutSettings = library.layoutSettings(league, kind)
    var confirmDelete: Boolean by remember(settings.overlay?.id) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.openOverlay(uri)
    }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val current: String = settings.overlay?.name ?: if (settings.noOverlay) "No overlay" else "Built-in"
        val options: List<Pair<String, String>> = listOf(BUILT_IN to "Built-in", NONE to "No overlay") +
            library.manifest.overlays.sortedBy { it.name.lowercase() }
                .map { it.id to "${it.name} (${CanvasFormat.of(it.format)?.label ?: it.format})" } +
            (IMPORT to "Import PNG…")
        Choice(current, options) { id: String ->
            when (id) {
                BUILT_IN -> model.edit { it.useBuiltInOverlay(league.id, kind) }
                NONE     -> model.edit { it.useNoOverlay(league.id, kind) }
                IMPORT   -> picker.launch(arrayOf("image/png"))
                else     -> model.edit { it.useOverlay(league.id, kind, id) }
            }
        }
        settings.overlay?.let { overlay ->
            OutlinedButton(onClick = { model.editOverlay(overlay) }) { Text("Edit") }
            TextButton(onClick = {
                if (confirmDelete) model.edit { it.deleteOverlay(overlay.id) } else confirmDelete = true
            }) { Text(if (confirmDelete) "Delete for all leagues?" else "Delete") }
        }
        // An imported overlay brings its own arrangement
        if (settings.overlay == null && kind != PostKind.GAME_DAY) {
            Choice(settings.orientation.label, Orientation.entries.map { it.key to it.label }) { key: String ->
                Orientation.of(key)?.let { orientation -> model.edit { it.setOrientation(league.id, kind, orientation) } }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(checked = settings.showTitle, onCheckedChange = { show -> model.edit { it.setShowTitle(league.id, kind, show) } })
        // The field keeps its own text, so the cursor does not jump while the change is stored
        var title: String by remember(league.id, kind) { mutableStateOf(settings.title) }
        OutlinedTextField(
            value           = title,
            onValueChange   = { text: String -> title = text; model.edit { it.setTitle(league.id, kind, text) } },
            label           = { Text("Title") },
            singleLine      = true,
            enabled         = settings.showTitle,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier        = Modifier.fillMaxWidth()
        )
    }
    if (settings.overlay == null && !settings.noOverlay) {
        var dim: Float by remember(league.id, kind, settings.dim) { mutableStateOf(settings.dim.toFloat()) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Darkness")
            Slider(value = dim, onValueChange = { dim = it },
                   onValueChangeFinished = { model.edit { it.setDim(league.id, kind, dim.toDouble()) } })
        }
    }
    if (kind == PostKind.GAME_DAY) GameDayLayout(model, league)
}

/** Name, format, arrangement and content box of an imported overlay. */
@Composable
fun OverlayDialog(initial: OverlayDraft, onSave: (OverlayDraft) -> Unit, onClose: () -> Unit) {
    var draft: OverlayDraft by remember(initial) { mutableStateOf(initial) }

    /** A new overlay starts with the default box of the chosen format and arrangement. */
    fun change(format: CanvasFormat, orientation: Orientation) {
        val box: List<Double> = if (draft.data == null) draft.box else PostComposer.defaultContentBox(format, orientation)
        draft = draft.copy(format = format, orientation = orientation, box = box)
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
                Choice(draft.format.label, CanvasFormat.entries.map { it.key to it.label }) { key: String ->
                    CanvasFormat.of(key)?.let { change(it, draft.orientation) }
                }
                Choice(draft.orientation.label, Orientation.entries.map { it.key to it.label }) { key: String ->
                    Orientation.of(key)?.let { change(draft.format, it) }
                }
                Text("Area for logos and scores")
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
