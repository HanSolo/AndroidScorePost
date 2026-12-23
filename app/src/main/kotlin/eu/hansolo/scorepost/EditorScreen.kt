package eu.hansolo.scorepost

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TabRow
import androidx.compose.material3.Tab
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
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.TeamEntry
import eu.hansolo.scorepost.core.resetOffsets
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
    val target = Target(league.id, editor.kind)
    val inputs: Inputs = editor.inputs(target)
    val hasOverlay: Boolean = PostComposer.overlay(content, league, target.kind) != null
    val scene: Scene? by produceState<Scene?>(null, content, target, inputs.homeScore, inputs.awayScore, inputs.format,
                                              inputs.brightness, inputs.contrast, editor.photoVersion) {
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
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) editor.pickPhoto(Target(league.id, editor.kind), uri)
    }

    var chosenPanel: String by rememberSaveable { mutableStateOf("Match") }
    var moving: Boolean by rememberSaveable { mutableStateOf(false) }
    var grid: Boolean by rememberSaveable { mutableStateOf(false) }
    var safeZone: Boolean by rememberSaveable { mutableStateOf(false) }
    var saveMenu: Boolean by remember { mutableStateOf(false) }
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

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Choice(league.name, content.manifest.leagues.sortedBy { it.sortOrder }.map { it.id to it.name },
                   { library.selectLeague(it) })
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
            // An imported overlay is drawn for one format only
            if (!hasOverlay) {
                Choice(inputs.format.label, CanvasFormat.entries.map { it.key to it.label },
                       { key -> CanvasFormat.of(key)?.let { editor.setFormat(target, it) } })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            scene?.let { drawn: Scene ->
                if (moving) MovePreview(drawn, inputs, target, grid, safeZone, library, content, league, editor)
                else Preview(drawn, inputs, target, safeZone, editor)
            }
        }
        val panels: List<String> = if (editor.kind == PostKind.GAME_DAY) listOf("Photo", "Match", "Layout", "Text", "Design")
                                   else listOf("Photo", "Match", "Layout", "Design")
        val panel: String = if (chosenPanel in panels) chosenPanel else "Match"
        TabRow(selectedTabIndex = panels.indexOf(panel)) {
            panels.forEach { label: String ->
                Tab(selected = panel == label, onClick = { chosenPanel = label }, text = { Text(label) })
            }
        }
        // A fixed height, so the preview does not jump when the panel changes
        Column(Modifier.height(196.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (panel == "Photo") {
                PhotoPanel(library, content, league, editor.kind, editor)
            } else if (panel == "Layout") {
                LayoutPanel(library, content, league, editor.kind)
                Toggle("Instagram safe zone", safeZone) { safeZone = it }
                if (safeZone && scene?.post?.format == CanvasFormat.PORTRAIT_3X4) {
                    Text("Nothing is cut off at 3:4.", style = MaterialTheme.typography.bodySmall)
                }
            } else if (panel == "Design") {
                DesignPanel(library, content, league, editor.kind)
            } else if (panel == "Text") {
                GameDayText(library, league)
            } else if (editor.kind == PostKind.PLAYER) {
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
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = moving, onClick = { moving = !moving }, label = { Text("Move") })
            if (moving) {
                FilterChip(selected = grid, onClick = { grid = !grid }, label = { Text("Grid") })
                TextButton(onClick = {
                    scene?.post?.format?.let { format -> library.edit { it.resetOffsets(league.id, target.kind, format) } }
                }) { Text("Reset") }
            } else {
                OutlinedButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Photo") }
                OutlinedButton(onClick = { browsing = true }) { Text("Files") }
                TextButton(onClick = { editor.setTransform(target, PhotoTransform()) }) { Text("Reset zoom") }
            }
            Box {
                Button(onClick = { saveMenu = true }, enabled = scene?.photo != null) { Text("Save") }
                DropdownMenu(expanded = saveMenu, onDismissRequest = { saveMenu = false }) {
                    listOf(false to "PNG", true to "JPEG").forEach { (jpeg, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            saveMenu = false
                            scene?.let { editor.save(it, inputs.transform, jpeg) }
                        })
                    }
                }
            }
        }
        editor.photoNote(target)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        editor.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun Preview(scene: Scene, inputs: Inputs, target: Target, safeZone: Boolean, editor: EditorViewModel) {
    val format: CanvasFormat = scene.post.format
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
