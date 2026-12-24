package eu.hansolo.scorepost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.setTitle

/** The headline of the post, with a way back to the usual one. */
@Composable
fun TitleField(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val stored: String = library.layoutSettings(league, kind).title
    // Counts the resets, so the field takes over the usual title again
    var resets: Int by remember(league.id, kind) { mutableStateOf(0) }
    // The field keeps its own text, so the cursor does not jump while the change is stored
    var title: String by remember(league.id, kind, resets) {
        mutableStateOf(if (resets == 0) stored else kind.defaultTitle)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value           = title,
            onValueChange   = { value: String ->
                title = value
                model.edit { it.setTitle(league.id, kind, value) }
            },
            label           = { Text("Title") },
            singleLine      = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier        = Modifier.weight(1f)
        )
        if (title != kind.defaultTitle) {
            TextButton(onClick = {
                model.edit { it.setTitle(league.id, kind, kind.defaultTitle) }
                resets++
            }) { Text("Reset") }
        }
    }
}
