package eu.hansolo.scorepost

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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.PhotoTransform
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.TeamEntry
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
                                              editor.photoVersion) {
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
        OverlayDialog(draft, { library.saveOverlay(it, league.id, editor.kind) }, { library.overlayDraft = null })
    }

    // Quick: photo, match and settings. Design: everything, and the Design tab only for Game Day.
    val panels: List<String> = when {
        !editor.designMode               -> listOf("Photo", "Match", "Settings")
        editor.kind == PostKind.GAME_DAY -> listOf("Photo", "Match", "Layout", "Text", "Design", "Settings")
        else                             -> listOf("Photo", "Match", "Layout", "Text", "Settings")
    }
    val panel: String = if (chosenPanel in panels) chosenPanel else "Photo"
    // On Layout and Design the preview moves texts and logos instead of the photo
    val moving: Boolean = panel == "Layout" || panel == "Design"
    LaunchedEffect(league.id, editor.kind, moving) { editor.selected = null }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Choice(league.name, content.manifest.leagues.sortedBy { it.sortOrder }.map { it.id to it.name },
                   { library.selectLeague(it) })
            listOf(false to "Quick", true to "Design").forEach { (design: Boolean, label: String) ->
                FilterChip(selected = editor.designMode == design, onClick = { editor.chooseDesignMode(design) },
                           label = { Text(label) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PostKind.entries.forEach { kind ->
                FilterChip(selected = editor.kind == kind, onClick = { editor.kind = kind },
                           label = {
                               Text(when (kind) {
                                   PostKind.HALFTIME -> "Halftime"
                                   PostKind.FINAL    -> "Final"
                                   PostKind.GAME_DAY -> "Game Day"
                                   PostKind.PLAYER   -> "Player"
                               })
                           })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            scene?.let { drawn: Scene ->
                if (moving) MovePreview(drawn, inputs, target, library, content, league, editor)
                else Preview(drawn, inputs, target, editor.safeZone, editor)
            }
        }
        if (moving) scene?.let { SelectionBar(it, target, library, content, league, editor) }
        editor.photoNote(target)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        editor.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        PanelGrip(editor)
        // A fixed height, so the preview does not jump when the panel changes
        val tablet: Boolean = LocalConfiguration.current.smallestScreenWidthDp >= 600
        val heights: List<Int> = if (tablet) listOf(220, 380, 540) else listOf(220, 300, 380)
        key(panel, editor.kind) {
            Column(Modifier.height(heights[editor.panelSize].dp).verticalScroll(rememberScrollState()),
                   verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (panel) {
                    "Photo"    -> PhotoPanel(library, content, league, target, editor, onPick = {
                                      photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                  }, onBrowse = { browsing = true })
                    "Layout"   -> LayoutPanel(library, content, league, target, scene?.post?.format ?: inputs.format, editor)
                    "Text"     -> TextPanel(library, content, league, editor.kind)
                    "Design"   -> {
                        GameDayText(library, league)
                        GameDayDesign(library, content, league)
                    }
                    "Settings" -> SettingsPanel(editor, scene?.post?.format)
                    else       -> {
                        TitleField(library, content, league, editor.kind)
                        if (editor.kind == PostKind.PLAYER) {
                            PlayerMatch(library, league)
                        } else if (editor.kind == PostKind.GAME_DAY) {
                            GameDayMatch(library, league)
                        } else {
                            TeamRow("Home", league, league.homeTeam, inputs.homeScore,
                                    { id -> library.chooseTeams(league.id, id, league.awayTeam) },
                                    { editor.setScores(target, it, inputs.awayScore) })
                            TeamRow("Away", league, league.awayTeam, inputs.awayScore,
                                    { id -> library.chooseTeams(league.id, league.homeTeam, id) },
                                    { editor.setScores(target, inputs.homeScore, it) })
                        }
                    }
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

/** The handle above the panel: a tap goes through the three heights, dragging picks one. */
@Composable
private fun PanelGrip(editor: EditorViewModel) {
    Box(
        Modifier.fillMaxWidth().height(20.dp)
            .semantics { contentDescription = "Panel size" }
            .clickable { editor.choosePanelSize((editor.panelSize + 1) % 3) }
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

@Composable
private fun SettingsPanel(editor: EditorViewModel, format: CanvasFormat?) {
    Toggle("Instagram safe zone", editor.safeZone) { editor.chooseSafeZone(it) }
    if (editor.safeZone && format == CanvasFormat.PORTRAIT_3X4) {
        Text("Nothing is cut off at 3:4.", style = MaterialTheme.typography.bodySmall)
    }
    Toggle("Export as JPEG (otherwise PNG)", editor.jpeg) { editor.chooseJpeg(it) }
    Text("Save stores the image in Pictures/ScorePost.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Preview(scene: Scene, inputs: Inputs, target: Target, safeZone: Boolean, editor: EditorViewModel) {
    val format: CanvasFormat = scene.post.format
    val haptic = LocalHapticFeedback.current
    Canvas(
        Modifier.aspectRatio(format.width.toFloat() / format.height)
            .pointerInput(scene, target) {
                val photo = scene.photo ?: return@pointerInput
                detectTransformGestures { _, pan, zoom, _ ->
                    val factor: Double = format.width.toDouble() / size.width
                    editor.setTransform(target, editor.inputs(target).transform.changed(zoom.toDouble(), pan.x * factor, pan.y * factor,
                                                                          photo.width, photo.height, format))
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
            PostRenderer.draw(native, scene, inputs.transform)
            native.restore()
        }
        if (safeZone) drawSafeZone(format)
    }
}

@Composable
private fun TeamRow(label: String, league: LeagueEntry, teamId: String?, score: Int,
                    onTeam: (String) -> Unit, onScore: (Int) -> Unit) {
    val teams: List<TeamEntry> = league.teams.sortedBy { it.name.lowercase() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f)) {
            Choice(teams.find { it.id == teamId }?.name ?: "$label team", teams.map { it.id to "${it.name} (${it.city})" }, onTeam)
        }
        TextButton(onClick = { onScore(score - 1) }) { Text("−") }
        OutlinedTextField(
            value           = if (score == 0) "" else score.toString(),
            onValueChange   = { text -> onScore(text.filter { it.isDigit() }.take(3).toIntOrNull() ?: 0) },
            placeholder     = { Text("0") },
            singleLine      = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
            modifier        = Modifier.width(80.dp)
        )
        TextButton(onClick = { onScore(score + 1) }) { Text("+") }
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
