package eu.hansolo.scorepost

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.DateLanguage
import eu.hansolo.scorepost.core.DateStyle
import eu.hansolo.scorepost.core.GameDaySettings
import eu.hansolo.scorepost.core.IconArt
import eu.hansolo.scorepost.core.ItemStyle
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.TimeStyle
import eu.hansolo.scorepost.core.deleteIcon
import eu.hansolo.scorepost.core.gameDaySettings
import eu.hansolo.scorepost.core.gameDayTime
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.setExtra
import eu.hansolo.scorepost.core.setGameDayDate
import eu.hansolo.scorepost.core.setGameDayString
import eu.hansolo.scorepost.core.setItemValue
import eu.hansolo.scorepost.core.setTextString
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonPrimitive

/* The parts of the Game Day post, used by the Match, Style and Elements tabs. */

/** Date and time of the next match. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateAndTime(model: LibraryViewModel, league: LeagueEntry) {
    val time: ZonedDateTime = gameDayTime(league)
    var pickDate: Boolean by remember { mutableStateOf(false) }
    var pickTime: Boolean by remember { mutableStateOf(false) }
    fun store(value: ZonedDateTime) = model.edit { it.setGameDayDate(league.id, value.toEpochSecond().toDouble()) }

    Setting("Date and time") {
        OutlinedButton(onClick = { pickDate = true }) { Text(DateStyle.NUMERIC.format(time)) }
        OutlinedButton(onClick = { pickTime = true }) { Text(TimeStyle.H24.format(time)) }
    }
    if (pickDate) {
        // The picker counts days in UTC
        val state = rememberDatePickerState(
            initialSelectedDateMillis = time.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton    = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis: Long ->
                        val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        store(time.with(day))
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton    = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } }
        ) { DatePicker(state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            text             = { TimePicker(state) },
            confirmButton    = {
                TextButton(onClick = {
                    store(time.withHour(state.hour).withMinute(state.minute).withSecond(0))
                    pickTime = false
                }) { Text("OK") }
            },
            dismissButton    = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } }
        )
    }
}

/** The address belongs to the home team, like the whole Game Day setup. */
@Composable
fun AddressField(model: LibraryViewModel, league: LeagueEntry) {
    StoredField("${league.id}.${league.homeTeam}.address", gameDaySettings(league).address, "Address") { text: String ->
        model.edit { it.setGameDayString(league.id, "address", text) }
    }
}

val LINE_NAMES: List<String> = listOf("Header", "Subtitle", "Extra line", "Footer", "Extra line 2")

/** One of the five own lines with its switch. */
@Composable
fun TextLine(model: LibraryViewModel, league: LeagueEntry, index: Int) {
    val setup: GameDaySettings = gameDaySettings(league)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(checked = setup.extraOn[index], onCheckedChange = { on: Boolean ->
            model.edit { current: Library ->
                val stored: LeagueEntry = current.manifest.leagues.first { it.id == league.id }
                current.setExtra(league.id, index, gameDaySettings(stored).extraTexts[index], on)
            }
        })
        StoredField("${league.id}.${league.homeTeam}.text$index", setup.extraTexts[index], LINE_NAMES[index]) { value: String ->
            model.edit { current: Library ->
                val stored: LeagueEntry = current.manifest.leagues.first { it.id == league.id }
                current.setExtra(league.id, index, value, gameDaySettings(stored).extraOn[index])
            }
        }
    }
}

/** How the date ([date] = true) or the time is written. */
@Composable
fun DateFormatControls(model: LibraryViewModel, league: LeagueEntry, date: Boolean) {
    val setup: GameDaySettings = gameDaySettings(league)
    val text: LookValues = lookValues(league, PostKind.GAME_DAY).text
    val owner = "${league.id}.${league.homeTeam}"
    val time: ZonedDateTime = gameDayTime(league)
    fun string(key: String, value: String) = model.edit { it.setGameDayString(league.id, key, value) }
    fun textString(key: String, value: String?) = model.edit { it.setTextString(league.id, PostKind.GAME_DAY, key, value) }

    // Patterns belong to the league like the styles, own texts to the home team
    if (date) {
        val language: DateLanguage = DateLanguage.of(text.string("dateLanguage"))
        ChoiceSetting("Language", DateLanguage.entries.map { it.key to it.title }, language.key) { key: String ->
            textString("dateLanguage", key.takeIf { it != DateLanguage.EN.key })
        }
        ChoiceSetting("Date format", DateStyle.entries.map { it.key to it.format(time, language) },
                      DateStyle.of(text.string("dateStyle")).key) { key: String -> textString("dateStyle", key) }
        StoredField("${league.id}.datePattern", text.string("datePattern").orEmpty(), "Own pattern (e.g. dd MMMM yyyy)") {
            textString("datePattern", it.ifEmpty { null })
        }
        StoredField("$owner.dateText", setup.dateText, "Own text (e.g. TONIGHT)") { string("dateText", it) }
    } else {
        ChoiceSetting("Time format", TimeStyle.entries.map { it.key to it.format(time) },
                      TimeStyle.of(text.string("timeStyle")).key) { key: String -> textString("timeStyle", key) }
        StoredField("${league.id}.timePattern", text.string("timePattern").orEmpty(), "Own pattern (e.g. HH:mm 'Uhr')") {
            textString("timePattern", it.ifEmpty { null })
        }
        StoredField("$owner.timeText", setup.timeText, "Own text (e.g. TIP-OFF 7 PM)") { string("timeText", it) }
    }
    InfoNote("Pattern letters: dd day, MMMM month name, MMM short month, yyyy year, EEEE weekday, HH hour, mm minute. " +
             "Fixed text goes in 'single quotes'. Month and weekday names follow the language. A pattern replaces the " +
             "format above, an own text replaces everything.")
}

/** Team names next to the logos and the word between the teams. */
@Composable
fun NamesAndSeparator(model: LibraryViewModel, league: LeagueEntry) {
    val setup: GameDaySettings = gameDaySettings(league)
    fun string(key: String, value: String) = model.edit { it.setGameDayString(league.id, key, value) }

    ChoiceSetting("Team names", listOf("off" to "Off", "below" to "Below logos", "above" to "Above logos"),
                  setup.namesMode) { string("namesMode", it) }
    ChoiceSetting("Between", listOf("vs" to "vs", "at" to "at", "symbol" to "@", "custom" to "Own word"),
                  setup.versusMode) { string("versusMode", it) }
    if (setup.versusMode == "custom") {
        StoredField("${league.id}.${league.homeTeam}.versus", setup.versusCustom, "Own word") { string("versusCustom", it) }
    }
}

private const val NONE: String = "none"
private const val IMPORT: String = "import"

/** What comes on top of the shared controls of a Game Day text. */
@Composable
fun ItemEffects(model: LibraryViewModel, library: Library, league: LeagueEntry, item: String) {
    val style: ItemStyle = gameDaySettings(league).style(item)
    fun set(field: String, value: JsonPrimitive?) = model.edit { it.setItemValue(league.id, item, field, value) }
    fun string(field: String, value: String?) = set(field, value?.let { JsonPrimitive(it) })
    fun flag(field: String, value: Boolean) = set(field, if (value) JsonPrimitive(true) else null)
    fun number(field: String, value: Double) = set(field, JsonPrimitive((value * 100).roundToInt() / 100.0))

    Toggle("Capitals", style.uppercase) { flag("uppercase", it) }
    Toggle("Shadow", style.shadow) { flag("shadow", it) }
    Toggle("Lines left and right", style.rules) { flag("rules", it) }
    SizeSetting("Spacing", style.tracking, 0f..0.3f, 0.0) { number("tracking", it) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.importIcon(uri, league.id, item)
    }
    val own: List<Pair<String, String>> = library.manifest.icons.orEmpty().map { "icon:${it.id}" to it.name }
    val icons: List<Pair<String, String>> =
        listOf(NONE to "No icon") + IconArt.choices + own + (IMPORT to "Import picture…")
    val current: String = icons.find { it.first.equals(style.icon, ignoreCase = true) }?.second
        ?: style.icon.ifEmpty { "No icon" }
    Setting("Icon") {
        Choice(current, icons) { id: String ->
            when (id) {
                NONE   -> string("icon", null)
                IMPORT -> picker.launch(arrayOf("image/*"))
                else   -> string("icon", id)
            }
        }
    }
    if (style.icon.isNotEmpty()) {
        Toggle("Icon after the text", style.iconAfter) { flag("iconAfter", it) }
    }
    if (style.icon.startsWith("icon:")) {
        Toggle("Keep the icon's own colors", style.iconOriginal) { flag("iconOriginal", it) }
        var confirm: Boolean by remember(style.icon) { mutableStateOf(false) }
        TextButton(onClick = {
            if (confirm) model.edit { it.deleteIcon(style.icon.removePrefix("icon:")) } else confirm = true
        }) { Text(if (confirm) "Delete for all leagues?" else "Delete this icon") }
    }

    PlateEditor(style.plateHex, style.plateBorderHex, style.plateOpacity, style.skew, style.pill, style.plateWide,
                homeLogoColor(model, library, league), ::set)

    if (item == "title") {
        ColorSetting("Last word", style.fill2Hex, "Same color") { string("fill2Hex", it) }
        Toggle("Last word as outline", style.outline2) { flag("outline2", it) }
        InfoNote("The title needs at least two words for a second color.")
    }
}

@Composable
internal fun ChoiceSetting(label: String, options: List<Pair<String, String>>, selected: String, onChoose: (String) -> Unit) {
    Setting(label) { Choice(options.find { it.first == selected }?.second ?: selected, options, onChoose) }
}

/** The field keeps its own text, so the cursor does not jump while the change is stored. [id] says whose text it is. */
@Composable
internal fun StoredField(id: String, value: String, label: String, onChange: (String) -> Unit) {
    var text: String by remember(id) { mutableStateOf(value) }
    OutlinedTextField(
        value           = text,
        onValueChange   = { changed: String -> text = changed; onChange(changed) },
        label           = { Text(label) },
        singleLine      = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier        = Modifier.fillMaxWidth()
    )
}
