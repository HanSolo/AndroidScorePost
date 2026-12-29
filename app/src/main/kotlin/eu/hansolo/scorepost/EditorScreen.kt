package eu.hansolo.scorepost

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import eu.hansolo.scorepost.core.SnappedPhoto
import android.net.Uri
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.background
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.PhotoTransform
import eu.hansolo.scorepost.core.PostKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun EditorScreen(library: LibraryViewModel, editor: EditorViewModel) {
    val content: Library? = library.library
    val league: LeagueEntry? = library.activeLeague
    if (content == null || league == null) {
        Text("Import a package or create a league in the Library tab first.", Modifier.padding(16.dp))
        return
    }
    val target = Target(league.id, editor.kind, league.homeTeam)
    val inputs: Inputs = editor.inputs(target)
    val scene: Scene? by produceState<Scene?>(null, content, target, inputs.homeScore, inputs.awayScore, inputs.format,
                                              editor.photoVersion, editor.denoiseVersion) {
        value = withContext(Dispatchers.Default) {
            try {
                editor.scene(content, league, target, inputs.homeScore, inputs.awayScore, inputs.format, library::logoFile)
            } catch (e: Exception) {
                editor.status = "The post cannot be drawn: ${e.message}"
                null
            } catch (e: OutOfMemoryError) {
                editor.status = "Not enough memory for this photo."
                null
            }
        }
    }
    // The picker returns after the screen may have been rebuilt, so it takes the target of that moment
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) editor.pickPhoto(Target(league.id, editor.kind, league.homeTeam), uri)
    }

    var chosenPanel: String by rememberSaveable { mutableStateOf("Match") }
    var browsing: Boolean by rememberSaveable { mutableStateOf(false) }
    if (browsing) {
        PhotoBrowser(onPick = { uri: Uri, name: String ->
            browsing = false
            editor.pickPhoto(target, uri, name)
        }, onClose = { browsing = false })
    }
    library.overlayDraft?.let { draft: OverlayDraft ->
        OverlayDialog(draft, { saved: OverlayDraft ->
            val kind = editor.kind
            val format: CanvasFormat = editor.inputs(target).format
            library.saveOverlay(saved, league.id, kind) { current, next ->
                editor.followed(library, league.id, kind, current, next, format, format)
            }
        }, { library.overlayDraft = null })
    }

    // Quick: photo and match. Design: everything.
    val panels: List<String> = if (editor.designMode) listOf("Photo", "Match", "Style", "Elements") else listOf("Photo", "Match")
    val panel: String = if (chosenPanel in panels) chosenPanel else "Photo"
    // On Style and Elements the preview moves texts and logos instead of the photo
    val moving: Boolean = panel == "Style" || panel == "Elements"
    LaunchedEffect(league.id, editor.kind, moving) {
        editor.selected = null
        editor.multiSelect = false
    }
    // Tapping an item while the Style tab is open: its settings are on the Elements tab
    LaunchedEffect(editor.selected) {
        if (editor.selected != null && panel == "Style") chosenPanel = "Elements"
    }
    var settings: Boolean by rememberSaveable { mutableStateOf(false) }
    if (settings) SettingsDialog(editor, scene?.post?.format) { settings = false }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Choice(league.name, content.manifest.leagues.sortedBy { it.sortOrder }.map { it.id to it.name },
                   { library.selectLeague(it) })
            listOf(false to "Quick", true to "Design").forEach { (design: Boolean, label: String) ->
                FilterChip(selected = editor.designMode == design, onClick = { editor.chooseDesignMode(design) },
                           label = { Text(label) })
            }
            TextButton(onClick = { settings = true }, modifier = Modifier.semantics { contentDescription = "Settings" }) {
                Text("⚙", style = MaterialTheme.typography.titleLarge)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PostKind.entries.forEach { kind ->
                FilterChip(selected = editor.kind == kind, onClick = { editor.kind = kind },
                           label = { Text(kind.title) })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            scene?.let { drawn: Scene ->
                if (moving && !editor.comparing) MovePreview(drawn, inputs, target, library, content, league, editor)
                else Preview(drawn, inputs, target, editor.safeZone, editor)
                if (!moving) MoveHint(editor.moveHint)
            }
        }
        if (editor.designMode) EditBar(library, league, editor)
        if (moving) scene?.let { SelectionBar(it, target, library, content, league, editor) }
        editor.photoNote(target)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        editor.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        PanelGrip(editor)
        // A fixed height, so the preview does not jump when the panel changes
        val tablet: Boolean = LocalConfiguration.current.smallestScreenWidthDp >= 600
        val heights: List<Int> = if (tablet) listOf(220, 380, 540) else listOf(220, 300, 380)
        // Undo, redo and import start the fields over, so they show the stored texts
        key(panel, editor.kind, library.restores) {
            Column(Modifier.height(heights[editor.panelSize].dp).verticalScroll(rememberScrollState()),
                   verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (panel) {
                    "Photo"    -> PhotoPanel(library, league, target, editor, onPick = {
                                      photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                  }, onBrowse = { browsing = true })
                    "Style"    -> StylePanel(library, content, league, target, scene?.post?.format ?: inputs.format, editor)
                    "Elements" -> {
                        val picked: String? = scene?.post?.movables?.find { it.name == editor.selected }?.name?.substringBefore('|')
                        ElementsPanel(library, content, league, target, editor, picked,
                                      scene?.post?.movables.orEmpty(), scene?.post?.format ?: inputs.format,
                                      scene?.post?.titleSizeUnit ?: 1.0)
                    }
                    else       -> MatchPanel(library, content, league, target, inputs, editor)
                }
            }
        }

        // Tool bar with Save at the right
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                panels.forEach { label: String ->
                    TextButton(onClick = { chosenPanel = label }) {
                        Text(label, color = if (panel == label) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                             fontWeight = if (panel == label) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            Button(onClick = { scene?.let { editor.save(it, inputs.transform) } },
                   enabled = scene?.photo != null && !editor.saving,
                   modifier = Modifier.semantics { contentDescription = "Save to Photos" }) { Text("Save") }
        }
    }
}

/** The handle above the panel: drag to change the height. A tap does nothing, quick taps on the arrows hit it. */
@Composable
private fun PanelGrip(editor: EditorViewModel) {
    Box(
        Modifier.fillMaxWidth().height(20.dp)
            .semantics {
                contentDescription = "Panel size"
                customActions = listOf(
                    CustomAccessibilityAction("Taller") { editor.choosePanelSize(editor.panelSize + 1); true },
                    CustomAccessibilityAction("Shorter") { editor.choosePanelSize(editor.panelSize - 1); true })
            }
            .pointerInput(Unit) {
                var moved = 0f
                detectVerticalDragGestures(onDragStart = { moved = 0f }) { change, amount ->
                    change.consume()
                    moved += amount
                    val step: Float = 48.dp.toPx()
                    if (moved <= -step) { editor.choosePanelSize(editor.panelSize + 1); moved = 0f }
                    if (moved >= step) { editor.choosePanelSize(editor.panelSize - 1); moved = 0f }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(40.dp, 4.dp).background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
    }
}

/** Settings that are not about one post: safe zone and the file format of the export. */
@Composable
private fun SettingsDialog(editor: EditorViewModel, format: CanvasFormat?, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title            = { Text("Settings") },
        text             = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Toggle("Instagram safe zone", editor.safeZone) { editor.chooseSafeZone(it) }
                if (editor.safeZone && format == CanvasFormat.PORTRAIT_3X4) {
                    Text("Nothing is cut off at 3:4.", style = MaterialTheme.typography.bodySmall)
                }
                Toggle("Export as JPEG (otherwise PNG)", editor.jpeg) { editor.chooseJpeg(it) }
                Text("Save stores the image in Pictures/ScorePost.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton    = { TextButton(onClick = onClose) { Text("Done") } }
    )
}

/** Undo, redo and "hold to compare", which shows the photo alone while the finger stays on it. */
@Composable
private fun EditBar(library: LibraryViewModel, league: LeagueEntry, editor: EditorViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { library.undo(league.id) }, enabled = library.canUndo(league.id),
                   modifier = Modifier.semantics { contentDescription = "Undo" }) { Text("↶ Undo") }
        TextButton(onClick = { library.redo(league.id) }, enabled = library.canRedo(league.id),
                   modifier = Modifier.semantics { contentDescription = "Redo" }) { Text("↷ Redo") }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Text(if (editor.comparing) "Original" else "Hold to compare",
                 style = MaterialTheme.typography.labelLarge,
                 modifier = Modifier
                     .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                     .pointerInput(Unit) {
                         detectTapGestures(onPress = {
                             editor.comparing = true
                             try {
                                 tryAwaitRelease()
                             } finally {
                                 editor.comparing = false
                             }
                         })
                     }
                     .padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun Preview(scene: Scene, inputs: Inputs, target: Target, safeZone: Boolean, editor: EditorViewModel) {
    val format: CanvasFormat = scene.post.format
    val haptic = LocalHapticFeedback.current
    // The gesture as the fingers move it; what is shown and stored may be snapped to the middle
    var raw: PhotoTransform? by remember { mutableStateOf<PhotoTransform?>(null) }
    var pinched: Boolean by remember { mutableStateOf(false) }
    var guides: Pair<Boolean, Boolean> by remember { mutableStateOf(Pair(false, false)) }
    Canvas(
        Modifier.aspectRatio(format.width.toFloat() / format.height)
            // Watches every touch: the start of a gesture and its end
            .pointerInput(target) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    editor.hideMoveHint()
                    raw = null
                    pinched = false
                    do {
                        val event: PointerEvent = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    guides = Pair(false, false)
                }
            }
            .pointerInput(scene, target) {
                val photo = scene.photo ?: return@pointerInput
                detectTransformGestures { _, pan, zoom, _ ->
                    val factor: Double = format.width.toDouble() / size.width
                    val before: PhotoTransform = editor.inputs(target).transform
                    val moved: PhotoTransform = (raw ?: before).changed(zoom.toDouble(), pan.x * factor, pan.y * factor,
                                                                        photo.width, photo.height, format)
                    raw = moved
                    if (zoom != 1f) pinched = true
                    val snapped: SnappedPhoto = moved.snapped(pinched, 10.dp.toPx() * factor, photo.width, photo.height, format)
                    // A short buzz when the photo catches a line or its start size
                    if ((snapped.vertical && !guides.first) || (snapped.horizontal && !guides.second) ||
                        (pinched && snapped.transform.scale == 1.0 && before.scale != 1.0)) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    guides = Pair(snapped.vertical, snapped.horizontal)
                    editor.setTransform(target, snapped.transform)
                }
            }
            .pointerInput(target) {
                detectTapGestures(onDoubleTap = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    editor.setTransform(target, PhotoTransform())
                })
            }
    ) {
        drawIntoCanvas { canvas ->
            val native: android.graphics.Canvas = canvas.nativeCanvas
            native.save()
            native.scale(size.width / format.width, size.height / format.height)
            PostRenderer.draw(native, scene, inputs.transform, editor.comparing)
            native.restore()
        }
        // Cyan like the guides of the items
        if (guides.first) drawLine(Color.Cyan, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.5.dp.toPx())
        if (guides.second) drawLine(Color.Cyan, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5.dp.toPx())
        if (safeZone) drawSafeZone(format)
    }
}

/** Shown over the preview after a photo was picked. It lets all touches through. */
@Composable
private fun MoveHint(visible: Boolean) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Column(Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                   .padding(horizontal = 16.dp, vertical = 12.dp),
               horizontalAlignment = Alignment.CenterHorizontally) {
            Text("✥", color = Color.White, style = MaterialTheme.typography.displaySmall)
            Text("Drag to move, pinch to zoom", color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** A button that opens a menu of id/label pairs. */
@Composable
internal fun Choice(title: String, options: List<Pair<String, String>>, onChoose: (String) -> Unit) {
    var open: Boolean by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(title, maxLines = 1) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { onChoose(id); open = false })
            }
        }
    }
}
