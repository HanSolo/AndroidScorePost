package eu.hansolo.scorepost

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color.parseColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/* The building blocks every panel uses, so the whole app is operated the same way. */

private val SWATCHES: List<String> = listOf(
    "#FFFFFF", "#000000", "#FFE600", "#F26B21", "#E10600",
    "#8B0000", "#0057B8", "#0B1F4B", "#00A3E0", "#00843D"
)

/** A titled group of controls that can be folded. Whether it is open is remembered per [id]. */
@Composable
internal fun Section(title: String, id: String, open: Boolean = true, content: @Composable () -> Unit) {
    val context: Context = LocalContext.current
    val stored: SharedPreferences = remember { context.getSharedPreferences("sections", Context.MODE_PRIVATE) }
    var shown: Boolean by remember(id) { mutableStateOf(stored.getBoolean(id, open)) }
    TextButton(onClick = {
        shown = !shown
        stored.edit().putBoolean(id, shown).apply()
    }) { Text((if (shown) "▾ " else "▸ ") + title, style = MaterialTheme.typography.titleSmall) }
    if (shown) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

/** A hint behind a small button instead of a block of text in the panel. */
@Composable
internal fun InfoNote(text: String) {
    var shown: Boolean by remember { mutableStateOf(false) }
    TextButton(onClick = { shown = true }) { Text("ⓘ Tip", style = MaterialTheme.typography.bodySmall) }
    if (shown) {
        AlertDialog(onDismissRequest = { shown = false }, text = { Text(text) },
                    confirmButton = { TextButton(onClick = { shown = false }) { Text("OK") } })
    }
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
private fun ResetLabel(text: String, changed: Boolean, onReset: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val reset: State<() -> Unit> = rememberUpdatedState {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onReset()
    }
    Box(Modifier.width(92.dp).heightIn(min = 48.dp)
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
 * Label, slider, value in percent and a reset button; a double tap on the label resets too. Stored when the finger
 * lifts, so dragging does not write the library all the time.
 */
@Composable
internal fun SizeSetting(label: String, value: Double, range: ClosedFloatingPointRange<Float>, default: Double,
                         changed: Boolean = abs(value - default) > 0.001, onReset: (() -> Unit)? = null,
                         onChange: (Double) -> Unit) {
    val stored: Float = value.toFloat().coerceIn(range.start, range.endInclusive)
    val position: MutableFloatState = remember { mutableFloatStateOf(stored) }
    val save: State<(Double) -> Unit> = rememberUpdatedState(onChange)
    LaunchedEffect(stored) { position.floatValue = stored }
    fun reset() {
        position.floatValue = default.toFloat()
        if (onReset != null) onReset() else save.value(default)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ResetLabel(label, changed) { reset() }
        Slider(value = position.floatValue, onValueChange = { position.floatValue = it }, valueRange = range,
               modifier = Modifier.weight(1f), onValueChangeFinished = { save.value(position.floatValue.toDouble()) })
        // The number can be typed: tap it, enter the percent, then the check mark or "Done" on the keyboard
        var typing: Boolean by remember { mutableStateOf(false) }
        val focus: FocusManager = LocalFocusManager.current
        NumberField((position.floatValue * 100).roundToInt(), negative = range.start < 0f,
                    description = "$label in percent", onFocus = { typing = it },
                    inRange = { it / 100f in range }) { typed: Int ->
            val next: Float = (typed / 100f).coerceIn(range.start, range.endInclusive)
            position.floatValue = next
            save.value(next.toDouble())
        }
        Text("%", style = MaterialTheme.typography.bodySmall)
        if (typing) {
            TextButton(onClick = { focus.clearFocus() },
                       modifier = Modifier.width(44.dp).semantics { contentDescription = "Done" }) { Text("✓") }
        } else {
            TextButton(onClick = { reset() }, enabled = changed,
                       modifier = Modifier.width(44.dp).semantics { contentDescription = "Reset $label" }) { Text("↺") }
        }
    }
}

/**
 * A small field for a whole number. Its content is selected when it gets the focus, so the first digit replaces the
 * old number. While typing, [onTyped] gets every number for which [inRange] is true, and the text is left as typed;
 * any other number arrives when the field is left, where the caller limits it.
 */
@Composable
private fun NumberField(number: Int, negative: Boolean, description: String, onFocus: (Boolean) -> Unit,
                        inRange: (Int) -> Boolean, onTyped: (Int) -> Unit) {
    val focus: FocusManager = LocalFocusManager.current
    var focused: Boolean by remember { mutableStateOf(false) }
    var field: TextFieldValue by remember { mutableStateOf(TextFieldValue(number.toString())) }
    LaunchedEffect(focused) {
        if (focused) {
            // After the tap has placed the cursor
            delay(50)
            field = field.copy(selection = TextRange(0, field.text.length))
        }
    }
    // Only a field that is not being typed in follows the slider
    LaunchedEffect(number, focused) {
        if (!focused) field = TextFieldValue(number.toString())
    }
    BasicTextField(
        value           = field,
        onValueChange   = { value: TextFieldValue ->
            if (value.text.length <= 4 && value.text.all { it.isDigit() || (negative && it == '-') }) {
                val changed: Boolean = value.text != field.text
                field = value
                // Moving the cursor is no input
                if (changed) value.text.toIntOrNull()?.let { if (inRange(it)) onTyped(it) }
            }
        },
        singleLine      = true,
        textStyle       = MaterialTheme.typography.bodySmall.copy(textAlign = TextAlign.End,
                                                                  color = MaterialTheme.colorScheme.onSurface),
        cursorBrush     = SolidColor(MaterialTheme.colorScheme.primary),
        // The number keyboard has no minus everywhere
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done,
                                          keyboardType = if (negative) KeyboardType.Text else KeyboardType.Number),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier        = Modifier.width(40.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics { contentDescription = description }
            .onFocusChanged { state ->
                if (focused && !state.isFocused) {
                    field.text.toIntOrNull()?.let { if (it != number) onTyped(it) }
                }
                focused = state.isFocused
                onFocus(state.isFocused)
            }
    )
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
