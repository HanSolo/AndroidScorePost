package eu.hansolo.scorepost

import kotlinx.serialization.json.JsonPrimitive
import eu.hansolo.scorepost.core.setPlayerTitleItem
import eu.hansolo.scorepost.core.setPartLook
import eu.hansolo.scorepost.core.gameDaySettings
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.ItemStyle
import eu.hansolo.scorepost.core.GameDaySettings
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.detectTapGestures
import android.graphics.Color.parseColor
import android.net.Uri
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.resetTextSettings
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.setTextFlag
import eu.hansolo.scorepost.core.setTextNumber
import eu.hansolo.scorepost.core.setTextString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DEFAULT: String = "default"
private const val SYSTEM: String = "system"
private const val IMPORT_FONT: String = "import"
private const val SHARED: String = "shared"
private const val DEFAULT_GLOW: String = "#FF3B1F"

private val SWATCHES: List<String> = listOf(
    "#FFFFFF", "#000000", "#FFE600", "#F26B21", "#E10600",
    "#8B0000", "#0057B8", "#0B1F4B", "#00A3E0", "#00843D"
)

/** Fonts, colors, outline and sizes of the texts of one kind of post. */
@Composable
fun TextPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val look: LookValues = lookValues(league, kind)
    val text: LookValues = look.text

    fun textString(key: String, value: String?) = model.edit { it.setTextString(league.id, kind, key, value) }
    fun textFlag(key: String, value: Boolean) = model.edit { it.setTextFlag(league.id, kind, key, value) }
    fun textNumber(key: String, value: Double) = model.edit { it.setTextNumber(league.id, kind, key, value) }

    // Fonts
    val assets = LocalContext.current.assets
    val names: List<String> by produceState(emptyList<String>(), library.manifest.fonts, library.files) {
        value = withContext(Dispatchers.IO) {
            try {
                Fonts.load(assets, library, model::logoFile).names
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.importFont(uri)
    }
    val fontOptions: List<Pair<String, String>> = listOf(SYSTEM to "System") + names.map { it to it } + (IMPORT_FONT to "Import font…")

    val textFont: String = text.string("fontName").orEmpty()
    Setting("Text font") {
        Choice(textFont.ifEmpty { "System" }, fontOptions) { id: String ->
            if (id == IMPORT_FONT) fontPicker.launch(arrayOf("*/*")) else textString("fontName", if (id == SYSTEM) "" else id)
        }
    }
    val gameDay: Boolean = kind == PostKind.GAME_DAY
    val scoreFont: String? = text.string("scoreFontName")
    val playerPost: Boolean = kind == PostKind.PLAYER
    if (!gameDay) Setting(if (playerPost) "Number font" else "Score font") {
        Choice(if (scoreFont == null) "Same as text" else scoreFont.ifEmpty { "System" },
               listOf(DEFAULT to "Same as text") + fontOptions) { id: String ->
            when (id) {
                IMPORT_FONT  -> fontPicker.launch(arrayOf("*/*"))
                DEFAULT -> textString("scoreFontName", null)
                SYSTEM  -> textString("scoreFontName", "")
                else    -> textString("scoreFontName", id)
            }
        }
    }

    // Color and border of all texts
    val outline: Boolean = text.flag("outline") ?: true
    val allHollow: Boolean = text.flag("textOutlined") == true
    ColorSetting("Text color", text.string("fillHex"), "White") { textString("fillHex", it) }
    Toggle("Border", outline) { textFlag("outline", it) }
    if (outline) ColorSetting("Border color", text.string("strokeHex"), "Black") { textString("strokeHex", it) }
    Toggle("Texts as outline only", allHollow) { textFlag("textOutlined", it) }

    // Scores
    if (!gameDay && !playerPost) {
        ColorSetting("Score color", text.string("scoreFillHex"), "Text color") { textString("scoreFillHex", it) }
        ColorSetting("Home score", text.string("homeScoreFillHex"), "Score color") { textString("homeScoreFillHex", it) }
        ColorSetting("Away score", text.string("awayScoreFillHex"), "Score color") { textString("awayScoreFillHex", it) }
        val boxed: Boolean = text.flag("scoreBox") == true
        Toggle("Score boxes", boxed) { textFlag("scoreBox", it) }
        if (boxed) {
            ColorSetting("Box color", text.string("scoreBoxHex"), "Yellow") { textString("scoreBoxHex", it) }
            ColorSetting("Home box", text.string("homeScoreBoxHex"), "Box color") { textString("homeScoreBoxHex", it) }
            ColorSetting("Away box", text.string("awayScoreBoxHex"), "Box color") { textString("awayScoreBoxHex", it) }
        } else {
            Toggle("Home score as outline only", text.flag("homeScoreOutlined") == true) { textFlag("homeScoreOutlined", it) }
            Toggle("Away score as outline only", text.flag("awayScoreOutlined") == true) { textFlag("awayScoreOutlined", it) }
        }
        // Glow: a soft colored halo, each score on its own; size, spread and strength are shared
        listOf("homeScoreGlowHex" to "Home", "awayScoreGlowHex" to "Away").forEach { (field, side) ->
            val glow: String? = text.string(field)
            Toggle("$side glow", glow != null) { on: Boolean -> textString(field, if (on) DEFAULT_GLOW else null) }
            if (glow != null) ColorSetting("$side glow color", glow, "Orange red") { textString(field, it ?: DEFAULT_GLOW) }
        }
        // Gradient in the digits: lighter at the top, darker at the bottom; the strength is shared
        val homeGraded: Boolean = text.flag("homeScoreGradient") == true
        val awayGraded: Boolean = text.flag("awayScoreGradient") == true
        Toggle("Home gradient", homeGraded) { textFlag("homeScoreGradient", it) }
        Toggle("Away gradient", awayGraded) { textFlag("awayScoreGradient", it) }
        if (homeGraded || awayGraded) {
            key(league.id, kind) {
                SizeSetting("Gradient", text.number("scoreGradientAmount") ?: 0.4, 0.1f..0.8f, 0.4) { textNumber("scoreGradientAmount", it) }
            }
        }
        if (text.string("homeScoreGlowHex") != null || text.string("awayScoreGlowHex") != null) {
            key(league.id, kind) {
                SizeSetting("Glow size", text.number("scoreGlowSize") ?: 1.0, 0.3f..2.0f, 1.0) { textNumber("scoreGlowSize", it) }
                SizeSetting("Spread", text.number("scoreGlowSpread") ?: 1.0, 0.2f..2.0f, 1.0) { textNumber("scoreGlowSpread", it) }
                SizeSetting("Strength", text.number("scoreGlowOpacity") ?: 0.6, 0.1f..1.0f, 0.6) { textNumber("scoreGlowOpacity", it) }
            }
        }
        key(league.id, kind) {
            SizeSetting("Score size", text.number("scoreScale") ?: 1.0, 0.2f..1.0f, 1.0) { textNumber("scoreScale", it) }
        }
    }

    // Each text on its own
    Text("Single texts", style = MaterialTheme.typography.titleSmall)
    val setup: GameDaySettings? = if (gameDay) gameDaySettings(league) else null

    fun partLook(part: String): PartLook {
        if (setup != null) {
            val item: ItemStyle = setup.style(part)
            return PartLook(item.fontName, item.scale.takeIf { abs(it - 1.0) > 0.001 }, item.outlined, item.fillHex,
                            item.border, item.strokeHex, item.turns)
        }
        val own: LookValues = text.part(part)
        return PartLook(own.string("fontName"), own.number("scale"), own.flag("outlined"), own.string("fillHex"),
                        own.flag("border"), own.string("strokeHex"), own.number("turns")?.toInt())
    }

    @Composable
    fun section(title: String, part: String, size: PartSize, rotatable: Boolean = false, extra: @Composable () -> Unit = {}) {
        val own: PartLook = partLook(part)
        fun set(field: String, value: JsonPrimitive?) = model.edit { it.setPartLook(league.id, kind, part, field, value) }
        fun string(field: String, value: String?) = set(field, value?.let { JsonPrimitive(it) })
        var open: Boolean by rememberSaveable(part) { mutableStateOf(false) }
        TextButton(onClick = { open = !open }) { Text((if (open) "▾ " else "▸ ") + title) }
        if (!open) return
        // A size that all posts of a kind share is stored with the text settings, any other with the part
        SizeSetting("Size", size.value ?: own.scale ?: size.fallback, size.range, size.fallback,
                    changed = if (size.value != null) abs(size.value - size.fallback) > 0.001 else own.scale != null,
                    onReset = if (size.store == null) ({ set("scale", null) }) else null) { value: Double ->
            val rounded: Double = (value * 100).roundToInt() / 100.0
            if (size.store != null) textNumber(size.store, rounded) else set("scale", JsonPrimitive(rounded))
        }
        ColorSetting("Color", own.fillHex, "Shared color") { string("fillHex", it) }
        val hollow: Boolean = own.outlined ?: allHollow
        Toggle("Outline only", hollow) { set("outlined", JsonPrimitive(it)) }
        if (!hollow) {
            Toggle("Border", own.border ?: outline) { on: Boolean ->
                set("border", if (on == outline) null else JsonPrimitive(on))
            }
            if (own.border ?: outline) ColorSetting("Border color", own.strokeHex, "Shared color") { string("strokeHex", it) }
        }
        val font: String? = own.fontName
        val options: List<Pair<String, String>> =
            listOf(SHARED to "Shared font", "" to "System") + names.map { it to it } + (IMPORT_FONT to "Import font…")
        Setting("Font") {
            Choice(if (font == null) "Shared font" else font.ifEmpty { "System" }, options) { id: String ->
                when (id) {
                    IMPORT_FONT -> fontPicker.launch(arrayOf("*/*"))
                    SHARED      -> set("fontName", null)
                    else        -> string("fontName", id)
                }
            }
        }
        if (rotatable) {
            val turns: Int = (((own.turns ?: 0) % 4) + 4) % 4
            Setting("Rotation") {
                Choice("${turns * 90}°", (0..3).map { it.toString() to "${it * 90}°" }) { id: String ->
                    set("turns", id.toInt().takeIf { it != 0 }?.let { JsonPrimitive(it) })
                }
            }
        }
        extra()
    }

    fun shared(key: String): PartSize = PartSize(store = key, value = text.number(key) ?: 1.0)

    key(league.id, kind, league.homeTeam) {
        section("Title", "title", shared("textScale"), rotatable = true) {
            if (playerPost) {
                val box: LookValues = text.titleItem
                PlateEditor(box.string("plateHex"), box.string("plateBorderHex"), box.number("plateOpacity") ?: 1.0,
                            box.number("skew") ?: 0.0, box.flag("pill") == true, box.flag("plateWide") == true,
                            homeLogoColor(model, library, league)) { field, value ->
                    model.edit { it.setPlayerTitleItem(league.id, field, value) }
                }
            }
        }
        if (gameDay) {
            section("Date", "date", shared("dateScale"))
            section("Time", "time", shared("dateScale"))
            section("Address", "address", shared("addressScale"))
            section("VS", "versus", shared("vsScale"))
            section("Team names", "names", PartSize())
            section("Header", "text1", PartSize())
            section("Subtitle", "text2", PartSize(), rotatable = true)
            section("Extra line", "text3", PartSize())
            section("Footer", "text4", PartSize())
            section("Extra line 2", "text5", PartSize())
        } else if (playerPost) {
            val nameScale: Double = text.number("nameScale") ?: 1.0
            section("First name", "first", PartSize(fallback = nameScale, range = 0.3f..1.5f))
            section("Last name", "last", PartSize(fallback = nameScale, range = 0.3f..1.5f))
            section("Number", "number", PartSize(range = 0.3f..1.0f)) {
                SizeSetting("Visibility", text.number("numberOpacity") ?: 0.3, 0.05f..1.0f, 0.3) { textNumber("numberOpacity", it) }
            }
            section("Stat values", "value", PartSize(fallback = text.number("scoreScale") ?: 1.0, range = 0.3f..1.0f))
            section("Stat labels", "label", PartSize(fallback = text.number("labelScale") ?: 1.0, range = 0.3f..1.5f))
        } else if (PostComposer.logosAboveActive(library, league, kind)) {
            section("VS", "versus", shared("vsScale"))
        }
    }
    TextButton(onClick = { model.edit { it.resetTextSettings(league.id, kind) } }) { Text("Reset all text settings") }
}

/** The own settings of one text; null = the shared setting. */
private class PartLook(val fontName: String?, val scale: Double?, val outlined: Boolean?, val fillHex: String?,
                       val border: Boolean?, val strokeHex: String?, val turns: Int?)

/** Where the size slider of a text stores its value: in the text setting [store], or with the text itself. */
private class PartSize(val store: String? = null, val value: Double? = null, val fallback: Double = 1.0,
                       val range: ClosedFloatingPointRange<Float> = 0.3f..2.5f)

@Composable
internal fun Setting(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium)
        content()
    }
}

/**
 * The label of a slider: a double tap puts the slider back to its default. It is highlighted while the value is
 * not the default. Screen readers get the reset as an action of its own.
 */
@Composable
internal fun ResetLabel(text: String, changed: Boolean, onReset: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val reset: State<() -> Unit> = rememberUpdatedState {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onReset()
    }
    Box(Modifier.width(110.dp).heightIn(min = 48.dp)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { reset.value() }) }
            .semantics(mergeDescendants = true) {
                customActions = listOf(CustomAccessibilityAction("Reset to default") { reset.value(); true })
            },
        contentAlignment = Alignment.CenterStart) {
        Text(text, style = MaterialTheme.typography.bodyMedium,
             color = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Stored when the finger lifts, so dragging does not write the library all the time. The position lives in one
 * state object for the lifetime of the slider, so the callbacks never read an outdated one.
 * The percentage shows the stored value.
 */
@Composable
internal fun SizeSetting(label: String, value: Double, range: ClosedFloatingPointRange<Float>, default: Double,
                         changed: Boolean = abs(value - default) > 0.001, onReset: (() -> Unit)? = null,
                         onChange: (Double) -> Unit) {
    val stored: Float = value.toFloat().coerceIn(range.start, range.endInclusive)
    val position: MutableFloatState = remember { mutableFloatStateOf(stored) }
    val save: State<(Double) -> Unit> = rememberUpdatedState(onChange)
    LaunchedEffect(stored) { position.floatValue = stored }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ResetLabel("$label ${(value * 100).roundToInt()}%", changed) {
            position.floatValue = default.toFloat()
            if (onReset != null) onReset() else save.value(default)
        }
        Slider(value = position.floatValue, onValueChange = { position.floatValue = it }, valueRange = range,
               modifier = Modifier.weight(1f), onValueChangeFinished = { save.value(position.floatValue.toDouble()) })
    }
}

/** [value] null = not set; [fallback] says what applies then. */
@Composable
internal fun ColorSetting(label: String, value: String?, fallback: String, onChange: (String?) -> Unit) {
    var open: Boolean by remember { mutableStateOf(false) }
    Setting(label) {
        OutlinedButton(onClick = { open = true }) {
            if (value != null) Box(Modifier.size(18.dp).background(color(value)).border(1.dp, Color.Gray))
            Text(if (value == null) fallback else " $value")
        }
    }
    if (open) {
        var hex: String by remember { mutableStateOf(value.orEmpty()) }
        val valid: Boolean = HEX.matches(hex)
        AlertDialog(
            onDismissRequest = { open = false },
            title            = { Text(label) },
            text             = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SWATCHES.chunked(5).forEach { row: List<String> ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { swatch: String ->
                                Box(Modifier.size(40.dp).background(color(swatch)).border(1.dp, Color.Gray)
                                    .clickable { onChange(swatch); open = false })
                            }
                        }
                    }
                    OutlinedTextField(value = hex, onValueChange = { hex = it.trim().uppercase().take(7) },
                                      label = { Text("#RRGGBB") }, singleLine = true,
                                      keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                }
            },
            confirmButton    = { TextButton(onClick = { onChange(hex); open = false }, enabled = valid) { Text("Use") } },
            dismissButton    = { TextButton(onClick = { onChange(null); open = false }) { Text(fallback) } }
        )
    }
}

private val HEX: Regex = Regex("#[0-9A-F]{6}")

private fun color(hex: String): Color = try {
    Color(parseColor(hex))
} catch (e: IllegalArgumentException) {
    Color.White
}
