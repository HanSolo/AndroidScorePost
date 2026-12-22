package eu.hansolo.scorepost

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.DateStyle
import eu.hansolo.scorepost.core.GameDaySettings
import eu.hansolo.scorepost.core.IconArt
import eu.hansolo.scorepost.core.ItemStyle
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LogoSize
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.StarterLook
import eu.hansolo.scorepost.core.TeamEntry
import eu.hansolo.scorepost.core.TimeStyle
import eu.hansolo.scorepost.core.applyStarterLook
import eu.hansolo.scorepost.core.deleteIcon
import eu.hansolo.scorepost.core.gameDaySettings
import eu.hansolo.scorepost.core.gameDayTime
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.resetDesign
import eu.hansolo.scorepost.core.setExtra
import eu.hansolo.scorepost.core.setFreeLogos
import eu.hansolo.scorepost.core.setGameDayDate
import eu.hansolo.scorepost.core.setGameDayFlag
import eu.hansolo.scorepost.core.setGameDayString
import eu.hansolo.scorepost.core.setItemValue
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.setLookString
import eu.hansolo.scorepost.core.setTextString
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/** Teams, date, time and address of the next match. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameDayMatch(model: LibraryViewModel, league: LeagueEntry) {
    val teams: List<TeamEntry> = league.teams.sortedBy { it.name.lowercase() }
    val options: List<Pair<String, String>> = teams.map { it.id to "${it.name} (${it.city})" }
    Setting("Home") {
        Choice(teams.find { it.id == league.homeTeam }?.name ?: "Home team", options) { id: String ->
            model.chooseTeams(league.id, id, league.awayTeam)
        }
    }
    Setting("Away") {
        Choice(teams.find { it.id == league.awayTeam }?.name ?: "Away team", options) { id: String ->
            model.chooseTeams(league.id, league.homeTeam, id)
        }
    }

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

    // The address belongs to the home team, like the whole Game Day setup
    StoredField("${league.id}.${league.homeTeam}.address", gameDaySettings(league).address, "Address") { text: String ->
        model.edit { it.setGameDayString(league.id, "address", text) }
    }
}

/** Arrangement of the logos and what is shown; part of the Layout panel. */
@Composable
fun GameDayLayout(model: LibraryViewModel, league: LeagueEntry) {
    val setup: GameDaySettings = gameDaySettings(league)
    val look: LookValues = lookValues(league, PostKind.GAME_DAY)
    fun lookFlag(key: String, value: Boolean) = model.edit { it.setLookFlag(league.id, PostKind.GAME_DAY, key, value) }

    val showLogos: Boolean = look.flag("showLogos") ?: true
    Toggle("Team logos", showLogos) { lookFlag("showLogos", it) }
    if (showLogos) {
        val size: LogoSize = LogoSize.entries.find { it.name.lowercase() == look.string("logoSize") } ?: LogoSize.MEDIUM
        val sizes: List<Pair<String, String>> =
            LogoSize.entries.map { it.name.lowercase() to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }
        Setting("Logo size") {
            Choice(sizes.first { it.first == size.name.lowercase() }.second, sizes) { id: String ->
                model.edit { it.setLookString(league.id, PostKind.GAME_DAY, "logoSize", id) }
            }
        }
    }
    Toggle("Logos stacked", setup.logosVertical) { value: Boolean ->
        model.edit { it.setGameDayFlag(league.id, "logosVertical", value) }
    }
    Toggle("Move each logo on its own", setup.logosFree) { value: Boolean -> model.edit { it.setFreeLogos(league.id, value) } }
    if (setup.logosFree) {
        Toggle("Show \"vs\"", setup.freeVersus) { value: Boolean ->
            model.edit { it.setGameDayFlag(league.id, "freeVersus", value) }
        }
    }
    Toggle("Date and time", look.flag("showDateTime") ?: true) { lookFlag("showDateTime", it) }
    Toggle("Address", look.flag("showAddress") ?: true) { lookFlag("showAddress", it) }
}

/** Own lines, team names, the word between the teams and how date and time are written. */
@Composable
fun GameDayText(model: LibraryViewModel, league: LeagueEntry) {
    val setup: GameDaySettings = gameDaySettings(league)
    val text: LookValues = lookValues(league, PostKind.GAME_DAY).text
    val owner = "${league.id}.${league.homeTeam}"
    fun string(key: String, value: String) = model.edit { it.setGameDayString(league.id, key, value) }

    repeat(4) { index: Int ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = setup.extraOn[index], onCheckedChange = { on: Boolean ->
                model.edit { current: Library ->
                    val stored: LeagueEntry = current.manifest.leagues.first { it.id == league.id }
                    current.setExtra(league.id, index, gameDaySettings(stored).extraTexts[index], on)
                }
            })
            StoredField("$owner.text$index", setup.extraTexts[index], "Line ${index + 1}") { value: String ->
                model.edit { current: Library ->
                    val stored: LeagueEntry = current.manifest.leagues.first { it.id == league.id }
                    current.setExtra(league.id, index, value, gameDaySettings(stored).extraOn[index])
                }
            }
        }
    }

    ChoiceSetting("Team names", listOf("off" to "Off", "below" to "Below logos", "above" to "Above logos"),
                  setup.namesMode) { string("namesMode", it) }
    ChoiceSetting("Between", listOf("vs" to "vs", "at" to "at", "symbol" to "@", "custom" to "Own word"),
                  setup.versusMode) { string("versusMode", it) }
    if (setup.versusMode == "custom") {
        StoredField("$owner.versus", setup.versusCustom, "Own word") { string("versusCustom", it) }
    }

    val time: ZonedDateTime = gameDayTime(league)
    ChoiceSetting("Date format", DateStyle.entries.map { it.key to it.format(time) },
                  DateStyle.of(text.string("dateStyle")).key) { key: String ->
        model.edit { it.setTextString(league.id, PostKind.GAME_DAY, "dateStyle", key) }
    }
    ChoiceSetting("Time format", TimeStyle.entries.map { it.key to it.format(time) },
                  TimeStyle.of(text.string("timeStyle")).key) { key: String ->
        model.edit { it.setTextString(league.id, PostKind.GAME_DAY, "timeStyle", key) }
    }
    StoredField("$owner.dateText", setup.dateText, "Own date text (replaces the date)") { string("dateText", it) }
    StoredField("$owner.timeText", setup.timeText, "Own time text (replaces the time)") { string("timeText", it) }
}

private val ITEMS: List<Pair<String, String>> = listOf(
    "title" to "Title", "date" to "Date", "time" to "Time", "address" to "Address", "versus" to "VS",
    "names" to "Team names", "text1" to "Line 1", "text2" to "Line 2", "text3" to "Line 3", "text4" to "Line 4"
)

private const val NONE: String = "none"
private const val IMPORT: String = "import"
private const val FALLBACK_ACCENT: String = "#F26B21"

/** Starting looks and the design of each single text; part of the Design panel. */
@Composable
fun GameDayDesign(model: LibraryViewModel, library: Library, league: LeagueEntry) {
    val setup: GameDaySettings = gameDaySettings(league)
    val scope = rememberCoroutineScope()

    Text("Starting looks (replace the text design below)", style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StarterLook.entries.forEach { starter: StarterLook ->
            OutlinedButton(onClick = {
                val logo: File? = league.teams.find { it.id == league.homeTeam }?.logo
                    ?.let { library.fileName(it) }?.let { model.logoFile(it) }
                scope.launch {
                    val accent: String = withContext(Dispatchers.IO) { logo?.let { accentOf(it) } } ?: FALLBACK_ACCENT
                    model.edit { it.applyStarterLook(league.id, starter, accent) }
                }
            }) { Text(starter.label) }
        }
        TextButton(onClick = { model.edit { it.resetDesign(league.id) } }) { Text("Reset") }
    }

    var item: String by rememberSaveable { mutableStateOf("title") }
    ChoiceSetting("Design of", ITEMS, item) { item = it }
    key(item) { ItemDesign(model, library, league, item, setup.style(item)) }
}

@Composable
private fun ItemDesign(model: LibraryViewModel, library: Library, league: LeagueEntry, item: String, style: ItemStyle) {
    fun set(field: String, value: JsonPrimitive?) = model.edit { it.setItemValue(league.id, item, field, value) }
    fun string(field: String, value: String?) = set(field, value?.let { JsonPrimitive(it) })
    fun flag(field: String, value: Boolean) = set(field, if (value) JsonPrimitive(true) else null)
    fun number(field: String, value: Double) = set(field, JsonPrimitive((value * 100).roundToInt() / 100.0))

    ColorSetting("Color", style.fillHex, "Text color") { string("fillHex", it) }
    if (item == "title") {
        ColorSetting("Last word", style.fill2Hex, "Same color") { string("fill2Hex", it) }
        Toggle("Last word as outline only", style.outline2) { flag("outline2", it) }
    }
    SizeSetting("Size", style.scale, 0.5f..2.0f) { number("scale", it) }
    SizeSetting("Spacing", style.tracking, 0f..0.4f) { number("tracking", it) }
    Toggle("Uppercase", style.uppercase) { flag("uppercase", it) }
    Toggle("Shadow", style.shadow) { flag("shadow", it) }
    Toggle("Lines at the sides", style.rules) { flag("rules", it) }

    ColorSetting("Plate", style.plateHex, "No plate") { string("plateHex", it) }
    if (style.plateHex != null) {
        ColorSetting("Plate border", style.plateBorderHex, "No border") { string("plateBorderHex", it) }
        SizeSetting("Opacity", style.plateOpacity, 0.1f..1.0f) { number("plateOpacity", it) }
        SizeSetting("Slant", style.skew, 0f..0.6f) { number("skew", it) }
        Toggle("Pill shape", style.pill) { flag("pill", it) }
        Toggle("Wide plate", style.plateWide) { flag("plateWide", it) }
    }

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
}

@Composable
private fun ChoiceSetting(label: String, options: List<Pair<String, String>>, selected: String, onChoose: (String) -> Unit) {
    Setting(label) { Choice(options.find { it.first == selected }?.second ?: selected, options, onChoose) }
}

/** The field keeps its own text, so the cursor does not jump while the change is stored. [id] says whose text it is. */
@Composable
private fun StoredField(id: String, value: String, label: String, onChange: (String) -> Unit) {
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

/** The most striking color of a logo: the strongest hue among its saturated pixels. null for black and white logos. */
private fun accentOf(file: File): String? {
    val logo: Bitmap = BitmapFactory.decodeFile(file.path) ?: return null
    val weights = DoubleArray(24)
    val reds = DoubleArray(24)
    val greens = DoubleArray(24)
    val blues = DoubleArray(24)
    val hsv = FloatArray(3)
    val step: Int = maxOf(1, maxOf(logo.width, logo.height) / 128)
    for (y in 0 until logo.height step step) {
        for (x in 0 until logo.width step step) {
            val pixel: Int = logo.getPixel(x, y)
            if (Color.alpha(pixel) < 200) continue
            Color.colorToHSV(pixel, hsv)
            if (hsv[1] < 0.45f || hsv[2] < 0.35f) continue
            val bucket: Int = (hsv[0] / 15).toInt().coerceIn(0, 23)
            val weight: Double = (hsv[1] * hsv[2]).toDouble()
            weights[bucket] += weight
            reds[bucket] += weight * Color.red(pixel)
            greens[bucket] += weight * Color.green(pixel)
            blues[bucket] += weight * Color.blue(pixel)
        }
    }
    val best: Int = weights.indices.maxBy { weights[it] }
    if (weights[best] <= 0.0) return null
    return "#%02X%02X%02X".format((reds[best] / weights[best]).roundToInt(), (greens[best] / weights[best]).roundToInt(),
                                  (blues[best] / weights[best]).roundToInt())
}
