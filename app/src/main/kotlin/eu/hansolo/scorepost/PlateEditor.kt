package eu.hansolo.scorepost

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonPrimitive

/** The box behind a text: the same controls for the Game Day texts and the title of the player post. */
@Composable
internal fun PlateEditor(color: String?, border: String?, opacity: Double, slant: Double, pill: Boolean, wide: Boolean,
                         logoColor: String?, set: (String, JsonPrimitive?) -> Unit) {
    fun number(field: String, value: Double) = set(field, JsonPrimitive((value * 100).roundToInt() / 100.0))
    fun flag(field: String, value: Boolean) = set(field, if (value) JsonPrimitive(true) else null)

    Toggle("Box behind the text", color != null) { on: Boolean ->
        set("plateHex", if (on) JsonPrimitive(logoColor ?: "#F26B21") else null)
    }
    if (color == null) return

    ColorSetting("Box color", color, "No box") { value: String? -> set("plateHex", value?.let { JsonPrimitive(it) }) }
    if (logoColor != null) TextButton(onClick = { set("plateHex", JsonPrimitive(logoColor)) }) { Text("From logo") }
    Toggle("Border", border != null) { on: Boolean -> set("plateBorderHex", if (on) JsonPrimitive("#FFFFFF") else null) }
    if (border != null) {
        ColorSetting("Border color", border, "No border") { value: String? ->
            set("plateBorderHex", value?.let { JsonPrimitive(it) })
        }
    }
    SizeSetting("Opacity", opacity, 0.2f..1.0f, 1.0) { number("plateOpacity", it) }
    SizeSetting("Slant", slant, 0f..0.5f, 0.0) { number("skew", it) }
    Toggle("Rounded ends", pill) { flag("pill", it) }
    Toggle("Full width", wide) { flag("plateWide", it) }
}
