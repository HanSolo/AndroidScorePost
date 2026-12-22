package eu.hansolo.scorepost

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.SponsorEntry
import eu.hansolo.scorepost.core.deleteSponsor
import eu.hansolo.scorepost.core.renameSponsor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The sponsor logos, shared by all leagues. */
@Composable
fun SponsorsDialog(model: LibraryViewModel, library: Library, onClose: () -> Unit) {
    var editing: SponsorEntry? by remember { mutableStateOf<SponsorEntry?>(null) }
    var picked: Uri? by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        picked = uri
    }

    AlertDialog(
        onDismissRequest = onClose,
        title            = { Text("Sponsors") },
        text             = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (library.manifest.sponsors.isEmpty()) Text("No sponsor logos yet.")
                library.manifest.sponsors.sortedBy { it.name.lowercase() }.forEach { sponsor: SponsorEntry ->
                    Row(Modifier.fillMaxWidth().clickable { editing = sponsor }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val file = library.fileName(sponsor.file)?.let(model::logoFile)
                        val bitmap: ImageBitmap? by produceState<ImageBitmap?>(null, file) {
                            value = withContext(Dispatchers.IO) { file?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
                        }
                        // Gray behind, so white logos can be seen as well as black ones
                        Box(Modifier.size(72.dp, 40.dp).background(Color.Gray)) {
                            bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
                        }
                        Text(sponsor.name)
                    }
                }
            }
        },
        confirmButton    = {
            TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Add logo…")
            }
        },
        dismissButton    = { TextButton(onClick = onClose) { Text("Close") } }
    )

    picked?.let { uri: Uri ->
        SponsorName("New sponsor", "", { model.addSponsor(uri, it); picked = null }, { picked = null }, null)
    }
    editing?.let { sponsor: SponsorEntry ->
        SponsorName("Edit sponsor", sponsor.name,
                    { name -> model.edit { it.renameSponsor(sponsor.id, name) }; editing = null },
                    { editing = null },
                    { model.edit { it.deleteSponsor(sponsor.id) }; editing = null })
    }
}

@Composable
private fun SponsorName(title: String, initial: String, onSave: (String) -> Unit, onClose: () -> Unit, onDelete: (() -> Unit)?) {
    var name: String by remember { mutableStateOf(initial) }
    var confirmDelete: Boolean by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title            = { Text(title) },
        text             = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                                  keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words,
                                                                    autoCorrectEnabled = false))
                if (onDelete != null) {
                    TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                        Text(if (confirmDelete) "Tap again to delete for all leagues" else "Delete sponsor")
                    }
                }
            }
        },
        confirmButton    = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton    = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
