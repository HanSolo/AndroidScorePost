package eu.hansolo.scorepost

import android.graphics.BitmapFactory
import androidx.compose.ui.platform.LocalContext
import android.content.SharedPreferences
import android.content.Context
import eu.hansolo.scorepost.core.deleteIcon
import eu.hansolo.scorepost.core.deleteSponsor
import eu.hansolo.scorepost.core.deleteOverlay
import eu.hansolo.scorepost.core.renameOverlay
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.ScorePostPackage
import eu.hansolo.scorepost.core.TeamEntry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class LeagueDialog { ADD, RENAME, DELETE }

private data class Deletion(val name: String, val run: () -> Unit)

private data class Renaming(val name: String, val run: (String) -> Unit)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(model: LibraryViewModel, onShowIntro: () -> Unit) {
    val library: Library? = model.library
    val league: LeagueEntry? = model.activeLeague
    var menuOpen: Boolean by remember { mutableStateOf(false) }
    var leagueDialog: LeagueDialog? by remember { mutableStateOf<LeagueDialog?>(null) }
    var editing: TeamEntry? by remember { mutableStateOf<TeamEntry?>(null) }
    var moving: TeamEntry? by remember { mutableStateOf<TeamEntry?>(null) }
    var deletion: Deletion? by remember { mutableStateOf<Deletion?>(null) }
    var renaming: Renaming? by remember { mutableStateOf<Renaming?>(null) }
    var adding: Boolean by remember { mutableStateOf(false) }
    var showSponsors: Boolean by remember { mutableStateOf(false) }
    var about: Boolean by rememberSaveable { mutableStateOf(false) }
    // The titles of the sections that are closed
    val context: Context = LocalContext.current
    val preferences: SharedPreferences = remember { context.getSharedPreferences("library", Context.MODE_PRIVATE) }
    var closed: List<String> by remember {
        mutableStateOf(preferences.getStringSet("closed", null)?.toList() ?: listOf("Overlays", "Sponsors", "Fonts", "Icons"))
    }

    val packagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.openPackage(uri)
    }
    val exportTarget = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) model.exportPackage(uri)
    }
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val chosen: LeagueEntry? = model.activeLeague
        if (uri != null && chosen != null) model.setLeagueIcon(chosen.id, uri)
    }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.importFont(uri)
    }

    fun toggle(title: String) {
        closed = if (title in closed) closed - title else closed + title
        preferences.edit().putStringSet("closed", closed.toSet()).apply()
    }

    Scaffold { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                library?.fileName(league?.icon)?.let { Logo(model.logoFile(it), 40.dp) }
                Box {
                    OutlinedButton(onClick = { menuOpen = true }) { Text(league?.name ?: "No league") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        @Composable
                        fun Item(label: String, action: () -> Unit) {
                            DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; action() })
                        }
                        library?.manifest?.leagues?.sortedBy { it.sortOrder }?.forEach { entry ->
                            Item(entry.name) { model.selectLeague(entry.id) }
                        }
                        Item("New league…") { leagueDialog = LeagueDialog.ADD }
                        if (league != null) {
                            Item("Rename…") { leagueDialog = LeagueDialog.RENAME }
                            Item("League icon…") {
                                iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            if (league.icon != null) Item("Remove icon") { model.setLeagueIcon(league.id, null) }
                            Item("Delete…") { leagueDialog = LeagueDialog.DELETE }
                        }
                    }
                }
                Button(onClick = { packagePicker.launch(arrayOf("*/*")) }, enabled = library != null) { Text("Import") }
                Button(onClick = { exportTarget.launch("ScorePost.scorepost") },
                       enabled = library != null && library.manifest.leagues.isNotEmpty()) { Text("Export") }
                TextButton(onClick = { about = true }) { Text("About") }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                val teams: List<TeamEntry> = league?.teams.orEmpty().sortedBy { it.name.lowercase() }
                item(key = "header.Teams") {
                    SectionHeader("Teams", teams.size, "Teams" !in closed, { toggle("Teams") },
                                  if (league != null) "Add team" else null) { adding = true }
                }
                if ("Teams" !in closed) items(teams, key = { "team.${it.id}" }) { team: TeamEntry ->
                    LibraryLine(team.name, team.city, library?.fileName(team.logo)?.let(model::logoFile),
                          onClick = { editing = team },
                          actions = listOfNotNull(
                              "Edit" to { editing = team },
                              ("Move to league…" to { moving = team })
                                  .takeIf { (library?.manifest?.leagues?.size ?: 0) > 1 },
                              "Delete" to {
                                  league?.let { current ->
                                      deletion = Deletion(team.name) { model.deleteTeam(current.id, team.id) }
                                  }
                                  Unit
                              }
                          ))
                }
                if (library != null) {
                    val manifest = library.manifest
                    item(key = "header.Overlays") {
                        SectionHeader("Overlays", manifest.overlays.size, "Overlays" !in closed, { toggle("Overlays") })
                    }
                    if ("Overlays" !in closed) items(manifest.overlays, key = { "overlay.${it.id}" }) { overlay ->
                        LibraryLine(overlay.name, "Change its area under Post, Design, Layout",
                              library.fileName(overlay.file)?.let(model::logoFile), onClick = {},
                              actions = listOf("Rename" to {
                                  renaming = Renaming(overlay.name) { name -> model.edit { it.renameOverlay(overlay.id, name) } }
                              }, "Delete" to {
                                  deletion = Deletion(overlay.name) { model.edit { it.deleteOverlay(overlay.id) } }
                              }))
                    }
                    item(key = "header.Sponsors") {
                        SectionHeader("Sponsors", manifest.sponsors.size, "Sponsors" !in closed, { toggle("Sponsors") },
                                      "Manage") { showSponsors = true }
                    }
                    if ("Sponsors" !in closed) items(manifest.sponsors, key = { "sponsor.${it.id}" }) { sponsor ->
                        LibraryLine(sponsor.name, null, library.fileName(sponsor.file)?.let(model::logoFile),
                              onClick = { showSponsors = true },
                              actions = listOf("Delete" to {
                                  deletion = Deletion(sponsor.name) { model.edit { it.deleteSponsor(sponsor.id) } }
                              }))
                    }
                    item(key = "header.Fonts") {
                        SectionHeader("Fonts", manifest.fonts.size, "Fonts" !in closed, { toggle("Fonts") },
                                      "Import") { fontPicker.launch(arrayOf("*/*")) }
                    }
                    if ("Fonts" !in closed) items(manifest.fonts, key = { "font.${it.fileName}" }) { font ->
                        LibraryLine(font.fileName, null, null, onClick = {},
                              actions = listOf("Delete" to {
                                  deletion = Deletion(font.fileName) { model.edit { it.deleteFont(font.fileName) } }
                              }))
                    }
                    item(key = "header.Icons") {
                        SectionHeader("Icons", manifest.icons.orEmpty().size, "Icons" !in closed, { toggle("Icons") })
                    }
                    if ("Icons" !in closed) items(manifest.icons.orEmpty(), key = { "icon.${it.id}" }) { icon ->
                        LibraryLine(icon.name, null, library.fileName(icon.file)?.let(model::logoFile), onClick = {},
                              actions = listOf("Rename" to {
                                  renaming = Renaming(icon.name) { name -> model.edit { it.renameIcon(icon.id, name) } }
                              }, "Delete" to {
                                  deletion = Deletion(icon.name) { model.edit { it.deleteIcon(icon.id) } }
                              }))
                    }
                }
                item(key = "hint") {
                    Text("Press and hold an entry to rename or delete it.", Modifier.padding(vertical = 12.dp),
                         style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (about) AboutDialog(onShowIntro = { about = false; onShowIntro() }, onClose = { about = false })

    deletion?.let { wanted: Deletion ->
        AlertDialog(
            onDismissRequest = { deletion = null },
            title            = { Text("Delete \"${wanted.name}\"?") },
            text             = { Text("This cannot be undone.") },
            confirmButton    = { TextButton(onClick = { wanted.run(); deletion = null }) { Text("Delete") } },
            dismissButton    = { TextButton(onClick = { deletion = null }) { Text("Cancel") } }
        )
    }

    renaming?.let { wanted: Renaming ->
        NameDialog("Rename", wanted.name, { wanted.run(it); renaming = null }, { renaming = null })
    }

    moving?.let { team: TeamEntry ->
        val others: List<LeagueEntry> = library?.manifest?.leagues?.filter { it.id != league?.id }.orEmpty()
        AlertDialog(
            onDismissRequest = { moving = null },
            title            = { Text("Move \"${team.name}\" to") },
            text             = {
                Column {
                    others.sortedBy { it.sortOrder }.forEach { other: LeagueEntry ->
                        TextButton(onClick = {
                            league?.let { model.moveTeam(it.id, other.id, team.id) }
                            moving = null
                        }) { Text(other.name) }
                    }
                }
            },
            confirmButton    = {},
            dismissButton    = { TextButton(onClick = { moving = null }) { Text("Cancel") } }
        )
    }

    if (league != null && (adding || editing != null)) {
        TeamDialog(
            team     = editing,
            onSave   = { name, city, logo -> model.saveTeam(league.id, editing?.id, name, city, logo); adding = false; editing = null },
            onDelete = { id ->
                val name: String = editing?.name.orEmpty()
                deletion = Deletion(name) { model.deleteTeam(league.id, id) }
                editing = null
            },
            onRemoveLogo = { id -> model.removeLogo(league.id, id); editing = null },
            onClose  = { adding = false; editing = null }
        )
    }

    if (showSponsors && library != null) {
        SponsorsDialog(model, library) { showSponsors = false }
    }

    when (leagueDialog) {
        LeagueDialog.ADD -> NameDialog("New league", "", { model.addLeague(it); leagueDialog = null }, { leagueDialog = null })
        LeagueDialog.RENAME -> if (league != null) {
            NameDialog("Rename league", league.name, { model.renameLeague(league.id, it); leagueDialog = null }, { leagueDialog = null })
        }
        LeagueDialog.DELETE -> if (league != null) {
            AlertDialog(
                onDismissRequest = { leagueDialog = null },
                title            = { Text("Delete ${league.name}?") },
                text             = { Text("Its ${league.teams.size} teams and layouts are deleted. This cannot be undone.") },
                confirmButton    = { TextButton(onClick = { model.deleteLeague(league.id); leagueDialog = null }) { Text("Delete") } },
                dismissButton    = { TextButton(onClick = { leagueDialog = null }) { Text("Cancel") } }
            )
        }
        null -> {}
    }

    model.pendingImport?.let { pack: ScorePostPackage ->
        val names: String = pack.manifest.leagues.joinToString { "${it.name} (${it.teams.size} teams)" }
        AlertDialog(
            onDismissRequest = { model.pendingImport = null },
            title            = { Text("Import package") },
            text             = { Text("$names\n${pack.manifest.overlays.size} overlays, ${pack.manifest.sponsors.size} sponsors, ${pack.manifest.fonts.size} fonts") },
            confirmButton    = { TextButton(onClick = { model.applyImport(overwrite = true) }) { Text("Overwrite") } },
            dismissButton    = { TextButton(onClick = { model.applyImport(overwrite = false) }) { Text("Only add new") } }
        )
    }
}

@Composable
private fun Logo(file: File?, size: Dp = 48.dp) {
    val bitmap: ImageBitmap? by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { file?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    }
    Box(Modifier.size(size)) {
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, open: Boolean, onToggle: () -> Unit, button: String? = null,
                          onButton: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("${if (open) "▾" else "▸"} $title ($count)", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (button != null) TextButton(onClick = onButton) { Text(button) }
    }
}

/** One line of the library; pressing and holding offers the [actions]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryLine(name: String, detail: String?, file: File?, onClick: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    var menu: Boolean by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier              = Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menu = true }, onLongClickLabel = "Delete and more")
                .heightIn(min = 56.dp).padding(vertical = 4.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (file != null) Logo(file)
            Column {
                Text(name, style = MaterialTheme.typography.titleMedium)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            actions.forEach { (label: String, action: () -> Unit) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
            }
        }
    }
}

/** No autocorrect: names come in any language. */
private val NAME_KEYBOARD: KeyboardOptions =
    KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false)

@Composable
private fun NameField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, keyboardOptions = NAME_KEYBOARD)
}

@Composable
private fun NameDialog(title: String, initial: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var name: String by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onClose,
        title            = { Text(title) },
        text             = { NameField(name, "Name") { name = it } },
        confirmButton    = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton    = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

@Composable
private fun TeamDialog(team: TeamEntry?, onSave: (String, String, Uri?) -> Unit, onDelete: (String) -> Unit,
                       onRemoveLogo: (String) -> Unit, onClose: () -> Unit) {
    var name: String by rememberSaveable { mutableStateOf(team?.name.orEmpty()) }
    var city: String by rememberSaveable { mutableStateOf(team?.city.orEmpty()) }
    var logo: Uri? by rememberSaveable { mutableStateOf<Uri?>(null) }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) logo = uri
    }
    AlertDialog(
        onDismissRequest = onClose,
        title            = { Text(if (team == null) "New team" else "Edit team") },
        text             = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NameField(name, "Name") { name = it }
                NameField(city, "City") { city = it }
                OutlinedButton(onClick = { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Text(if (logo == null) "Choose logo" else "Logo chosen")
                }
                if (logo == null && team?.logo == null) {
                    Text("Optional. Without a logo the team name is shown.", style = MaterialTheme.typography.bodySmall)
                }
                if (team?.logo != null) {
                    TextButton(onClick = { onRemoveLogo(team.id) }) { Text("Remove logo") }
                }
                if (team != null) {
                    TextButton(onClick = { onDelete(team.id) }) {
                        Text("Delete team", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton    = { TextButton(onClick = { onSave(name.trim(), city.trim(), logo) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton    = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
