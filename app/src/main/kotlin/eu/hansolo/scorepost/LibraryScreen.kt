package eu.hansolo.scorepost

import android.graphics.BitmapFactory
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

@Composable
fun LibraryScreen(model: LibraryViewModel, onShowIntro: () -> Unit) {
    val library: Library? = model.library
    val league: LeagueEntry? = model.activeLeague
    var menuOpen: Boolean by remember { mutableStateOf(false) }
    var leagueDialog: LeagueDialog? by remember { mutableStateOf<LeagueDialog?>(null) }
    var editing: TeamEntry? by remember { mutableStateOf<TeamEntry?>(null) }
    var adding: Boolean by remember { mutableStateOf(false) }
    var showSponsors: Boolean by remember { mutableStateOf(false) }

    val packagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.openPackage(uri)
    }

    val exportTarget = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) model.exportPackage(uri)
    }

    Scaffold { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menuOpen = true }) { Text(league?.name ?: "No league") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        library?.manifest?.leagues?.sortedBy { it.sortOrder }?.forEach { entry ->
                            DropdownMenuItem(text = { Text(entry.name) }, onClick = { model.selectLeague(entry.id); menuOpen = false })
                        }
                        DropdownMenuItem(text = { Text("New league…") }, onClick = { leagueDialog = LeagueDialog.ADD; menuOpen = false })
                        if (league != null) {
                            DropdownMenuItem(text = { Text("Rename…") }, onClick = { leagueDialog = LeagueDialog.RENAME; menuOpen = false })
                            DropdownMenuItem(text = { Text("Delete…") }, onClick = { leagueDialog = LeagueDialog.DELETE; menuOpen = false })
                        }
                    }
                }
                Button(onClick = { packagePicker.launch(arrayOf("*/*")) }, enabled = library != null) { Text("Import") }
                OutlinedButton(onClick = { showSponsors = true }, enabled = library != null) { Text("Sponsors") }
                Button(onClick = { exportTarget.launch("ScorePost.scorepost") },
                       enabled = library != null && library.manifest.leagues.isNotEmpty()) { Text("Export") }
                if (league != null) {
                    Button(onClick = { adding = true }) { Text("Add team") }
                }
            }
            TextButton(onClick = onShowIntro) { Text("Show intro") }
            if (library != null) {
                val manifest = library.manifest
                Text("${manifest.overlays.size} overlays, ${manifest.sponsors.size} sponsors, ${manifest.fonts.size} fonts",
                     style = MaterialTheme.typography.bodySmall)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(league?.teams.orEmpty().sortedBy { it.name.lowercase() }, key = { it.id }) { team: TeamEntry ->
                    Row(
                        modifier              = Modifier.fillMaxWidth().clickable { editing = team }.padding(vertical = 8.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Logo(library?.fileName(team.logo)?.let(model::logoFile))
                        Column {
                            Text(team.name, style = MaterialTheme.typography.titleMedium)
                            Text(team.city, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (league != null && (adding || editing != null)) {
        TeamDialog(
            team     = editing,
            onSave   = { name, city, logo -> model.saveTeam(league.id, editing?.id, name, city, logo); adding = false; editing = null },
            onDelete = { id -> model.deleteTeam(league.id, id); editing = null },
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
private fun Logo(file: File?) {
    val bitmap: ImageBitmap? by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { file?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    }
    Box(Modifier.size(48.dp)) {
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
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
private fun TeamDialog(team: TeamEntry?, onSave: (String, String, Uri?) -> Unit, onDelete: (String) -> Unit, onClose: () -> Unit) {
    var name: String by rememberSaveable { mutableStateOf(team?.name.orEmpty()) }
    var city: String by rememberSaveable { mutableStateOf(team?.city.orEmpty()) }
    var logo: Uri? by rememberSaveable { mutableStateOf<Uri?>(null) }
    var confirmDelete: Boolean by remember { mutableStateOf(false) }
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
                if (team != null) {
                    TextButton(onClick = { if (confirmDelete) onDelete(team.id) else confirmDelete = true }) {
                        Text(if (confirmDelete) "Tap again to delete" else "Delete team", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton    = { TextButton(onClick = { onSave(name.trim(), city.trim(), logo) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton    = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
