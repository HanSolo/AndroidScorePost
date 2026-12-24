package eu.hansolo.scorepost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.setPlayerTitleItem
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PlayerInfo
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.playerInfo
import eu.hansolo.scorepost.core.setPlayer
import eu.hansolo.scorepost.core.setPlayerPart
import eu.hansolo.scorepost.core.setTextNumber
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonPrimitive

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

private val PARTS: List<Pair<String, String>> = listOf(
    "title" to "Title", "first" to "First name", "last" to "Last name",
    "number" to "Number", "value" to "Stat values", "label" to "Stat labels"
)

private const val SHARED: String = "shared"

/** Own font, color, size and outline of each part, the box behind the title and how visible the big number is. */
@Composable
fun PlayerDesign(model: LibraryViewModel, library: Library, league: LeagueEntry, fonts: List<String>) {
    val text: LookValues = lookValues(league, PostKind.PLAYER).text
    val logoColor: String? = homeLogoColor(model, library, league)

    SizeSetting("Number visibility", text.number("numberOpacity") ?: 0.3, 0.05f..1.0f, 0.3) { value: Double ->
        model.edit { it.setTextNumber(league.id, PostKind.PLAYER, "numberOpacity", value) }
    }

    var part: String by rememberSaveable { mutableStateOf("first") }
    Setting("Design of") { Choice(PARTS.first { it.first == part }.second, PARTS) { part = it } }

    val own: LookValues = text.part(part)
    fun set(field: String, value: JsonPrimitive?) = model.edit { it.setPlayerPart(league.id, part, field, value) }

    key(part) {
        val font: String? = own.string("fontName")
        val options: List<Pair<String, String>> =
            listOf(SHARED to "Shared font", "" to "System") + fonts.map { it to it }
        Setting("Font") {
            Choice(if (font == null) "Shared font" else font.ifEmpty { "System" }, options) { id: String ->
                set("fontName", if (id == SHARED) null else JsonPrimitive(id))
            }
        }
        ColorSetting("Color", own.string("fillHex"), "Shared color") { set("fillHex", it?.let { hex -> JsonPrimitive(hex) }) }

        // The title is sized by "Title size" above
        if (part != "title") {
            val shared: Double = when (part) {
                "value"         -> text.number("scoreScale")
                "label"         -> text.number("labelScale")
                "first", "last" -> text.number("nameScale")
                else            -> null
            } ?: 1.0
            val range: ClosedFloatingPointRange<Float> = when (part) {
                "number", "value" -> 0.3f..1.0f
                else              -> 0.3f..1.5f
            }
            SizeSetting("Size", own.number("scale") ?: shared, range, shared,
                        changed = own.number("scale") != null, onReset = { set("scale", null) }) { value: Double ->
                set("scale", JsonPrimitive((value * 100).roundToInt() / 100.0))
            }
        }
        Toggle("Outline only", own.flag("outlined") ?: (text.flag("textOutlined") == true)) { value: Boolean ->
            set("outlined", JsonPrimitive(value))
        }
        if (part == "title") {
            val box: LookValues = text.titleItem
            PlateEditor(box.string("plateHex"), box.string("plateBorderHex"), box.number("plateOpacity") ?: 1.0,
                        box.number("skew") ?: 0.0, box.flag("pill") == true, box.flag("plateWide") == true, logoColor) { field, value ->
                model.edit { it.setPlayerTitleItem(league.id, field, value) }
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
