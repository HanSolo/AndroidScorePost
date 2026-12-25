package eu.hansolo.scorepost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.PlayerInfo
import eu.hansolo.scorepost.core.playerInfo
import eu.hansolo.scorepost.core.setPlayer

/** Name, number and statistics of the player of the match. */
@Composable
fun PlayerMatch(model: LibraryViewModel, league: LeagueEntry) {
    val player: PlayerInfo = playerInfo(league)
    fun change(edit: (PlayerInfo) -> PlayerInfo) = model.edit { it.setPlayer(league.id, edit) }
    fun List<String>.with(index: Int, value: String): List<String> = mapIndexed { i, old -> if (i == index) value else old }

    PlayerField("${league.id}.first", player.firstName, "First name", Modifier.fillMaxWidth()) { text: String ->
        change { it.copy(firstName = text) }
    }
    PlayerField("${league.id}.last", player.lastName, "Last name", Modifier.fillMaxWidth()) { text: String ->
        change { it.copy(lastName = text) }
    }
    PlayerField("${league.id}.number", player.number, "Number", Modifier.width(120.dp), KeyboardType.Number) { text: String ->
        change { it.copy(number = text) }
    }
    Setting("Statistics") {
        Choice(player.statCount.toString(), (0..6).map { it.toString() to it.toString() }) { count: String ->
            change { it.copy(statCount = count.toInt()) }
        }
    }
    repeat(player.statCount) { index: Int ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerField("${league.id}.label$index", player.labels[index], "Label ${index + 1}", Modifier.width(130.dp)) { text: String ->
                change { it.copy(labels = it.labels.with(index, text)) }
            }
            PlayerField("${league.id}.value$index", player.values[index], "Value", Modifier.width(110.dp), KeyboardType.Decimal) { text: String ->
                change { it.copy(values = it.values.with(index, text)) }
            }
        }
    }
}

/** The field keeps its own text, so the cursor does not jump while the change is stored. [id] says whose text it is. */
@Composable
private fun PlayerField(id: String, value: String, label: String, modifier: Modifier,
                        keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    var text: String by remember(id) { mutableStateOf(value) }
    OutlinedTextField(
        value           = text,
        onValueChange   = { changed: String -> text = changed; onChange(changed) },
        label           = { androidx.compose.material3.Text(label) },
        singleLine      = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard,
                                          capitalization = KeyboardCapitalization.None),
        modifier        = modifier
    )
}
