package eu.hansolo.scorepost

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

    // Colors and outline
    ColorSetting("Text color", text.string("fillHex"), "White") { textString("fillHex", it) }
    Toggle("Outline", text.flag("outline") ?: true) { textFlag("outline", it) }
    ColorSetting("Outline color", text.string("strokeHex"), "Black") { textString("strokeHex", it) }
    Toggle("Texts as outline only", text.flag("textOutlined") == true) { textFlag("textOutlined", it) }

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
    }

    // Sizes
    key(league.id, kind) {
        SizeSetting("Title size", text.number("textScale") ?: 1.0, 0.3f..2.5f, 1.0) { textNumber("textScale", it) }
        if (gameDay) {
            SizeSetting("Date size", text.number("dateScale") ?: 1.0, 0.3f..2.5f, 1.0) { textNumber("dateScale", it) }
            SizeSetting("Address size", text.number("addressScale") ?: 1.0, 0.3f..2.5f, 1.0) { textNumber("addressScale", it) }
            SizeSetting("VS size", text.number("vsScale") ?: 1.0, 0.3f..2.5f, 1.0) { textNumber("vsScale", it) }
        } else if (playerPost) {
            PlayerDesign(model, library, league, names)
        } else {
            SizeSetting("Score size", text.number("scoreScale") ?: 1.0, 0.5f..1.0f, 1.0) { textNumber("scoreScale", it) }
        }
    }
    TextButton(onClick = { model.edit { it.resetTextSettings(league.id, kind) } }) { Text("Reset all text settings") }
}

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
