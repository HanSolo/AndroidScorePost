package eu.hansolo.scorepost

import kotlin.math.abs
import android.net.Uri
import eu.hansolo.scorepost.core.setLookString
import eu.hansolo.scorepost.core.setLookNumber
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.LogoSize
import androidx.compose.runtime.key
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.OutlinedButton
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
import eu.hansolo.scorepost.core.LayoutSettings
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.deleteOverlay
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.setDim
import eu.hansolo.scorepost.core.setLogoScale
import eu.hansolo.scorepost.core.setOrientation
import eu.hansolo.scorepost.core.setShowTitle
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
fun LayoutPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, target: Target, format: CanvasFormat,
                editor: EditorViewModel) {
    val kind: PostKind = target.kind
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
    // An imported overlay is drawn for one format only
    if (settings.overlay == null) {
        Setting("Format") {
            Choice(format.label, CanvasFormat.entries.map { it.key to it.label }) { key: String ->
                CanvasFormat.of(key)?.let { editor.setFormat(target, it) }
            }
        }
    }
    Toggle("Title", settings.showTitle) { show: Boolean -> model.edit { it.setShowTitle(league.id, kind, show) } }
    if (settings.overlay == null && !settings.noOverlay) {
        var dim: Float by remember(league.id, kind, settings.dim) { mutableStateOf(settings.dim.toFloat()) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val default: Double = if (kind == PostKind.GAME_DAY) 0.4 else 1.0
            ResetLabel("Darkness", abs(settings.dim - default) > 0.001) {
                dim = default.toFloat()
                model.edit { it.setDim(league.id, kind, default) }
            }
            Slider(value = dim, onValueChange = { dim = it }, modifier = Modifier.weight(1f),
                   onValueChangeFinished = { model.edit { it.setDim(league.id, kind, dim.toDouble()) } })
        }
    }
    if (kind == PostKind.GAME_DAY) GameDayLayout(model, league)
    if (kind == PostKind.HALFTIME || kind == PostKind.FINAL) ScoreLayout(model, league, kind)
    SponsorLayout(model, library, league, kind)

    // Snap to a grid while moving things
    Toggle("Snap to grid", editor.grid) { editor.chooseGrid(it) }
    if (editor.grid) {
        Setting("Grid size") {
            val steps: List<Pair<String, String>> = listOf("0.025" to "2.5 %", "0.05" to "5 %", "0.1" to "10 %")
            val current: String = steps.minBy { abs(it.first.toDouble() - editor.gridStep) }.second
            Choice(current, steps) { editor.chooseGridStep(it.toDouble()) }
        }
    }
}

/** Logos and the line between the scores of halftime and final. */
@Composable
private fun ScoreLayout(model: LibraryViewModel, league: LeagueEntry, kind: PostKind) {
    val look: LookValues = lookValues(league, kind)
    fun flag(key: String, value: Boolean) = model.edit { it.setLookFlag(league.id, kind, key, value) }

    val showLogos: Boolean = look.flag("showLogos") ?: true
    Toggle("Team logos", showLogos) { flag("showLogos", it) }
    if (showLogos) {
        val size: LogoSize = LogoSize.entries.find { it.name.lowercase() == look.string("logoSize") } ?: LogoSize.MEDIUM
        val sizes: List<Pair<String, String>> =
            LogoSize.entries.map { it.name.lowercase() to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }
        Setting("Logo size") {
            Choice(sizes.first { it.first == size.name.lowercase() }.second, sizes) { id: String ->
                model.edit { it.setLookString(league.id, kind, "logoSize", id) }
            }
        }
        LogoScales(model, league, kind, look)
        Toggle("Logos above scores (horizontal)", look.flag("logosAbove") == true) { flag("logosAbove", it) }
    }
    Toggle("Line between scores", look.flag("separator") ?: (kind == PostKind.FINAL)) { flag("separator", it) }
}

private const val NO_SPONSOR: String = "default"

@Composable
private fun SponsorLayout(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val look: LookValues = lookValues(league, kind)
    val options: List<Pair<String, String>> =
        listOf(NO_SPONSOR to "None") + library.manifest.sponsors.sortedBy { it.name.lowercase() }.map { it.id to it.name }
    listOfNotNull(Triple("Sponsor", "sponsorID", "sponsorScale"),
                  Triple("2nd sponsor", "sponsor2ID", "sponsor2Scale").takeIf { kind != PostKind.GAME_DAY })
        .forEach { (label: String, idKey: String, scaleKey: String) ->
            val id: String? = look.string(idKey)?.uppercase()
            val name: String? = library.manifest.sponsors.find { it.id == id }?.name
            Setting(label) {
                Choice(name ?: "None", options) { chosen: String ->
                    model.edit { it.setLookString(league.id, kind, idKey, chosen.takeIf { value -> value != NO_SPONSOR }) }
                }
            }
            if (name != null) {
                key(league.id, kind, idKey) {
                    SizeSetting("$label size", look.number(scaleKey) ?: 0.22, 0.08f..0.5f, 0.22) { value: Double ->
                        model.edit { it.setLookNumber(league.id, kind, scaleKey, value) }
                    }
                }
            }
        }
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

/** Each logo on its own, on top of the logo size; 100 % is not stored. */
@Composable
internal fun LogoScales(model: LibraryViewModel, league: LeagueEntry, kind: PostKind, look: LookValues) {
    key(league.id, kind) {
        listOf("homeLogoScale" to "Home logo", "awayLogoScale" to "Away logo").forEach { (field, label) ->
            SizeSetting(label, look.number(field) ?: 1.0, 0.4f..1.6f, 1.0) { value: Double ->
                model.edit { it.setLogoScale(league.id, kind, field, value) }
            }
        }
    }
}
