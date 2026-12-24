package eu.hansolo.scorepost

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LayoutSettings
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PhotoTransform
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.setLookNumber
import eu.hansolo.scorepost.core.setLookString
import eu.hansolo.scorepost.core.setPhotoAdjust

/** The photo: choosing it, brightness and contrast, and in design mode the look of this kind of post. */
@Composable
fun PhotoPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, target: Target, editor: EditorViewModel,
               onPick: () -> Unit, onBrowse: () -> Unit) {
    val kind: PostKind = target.kind
    val look: LookValues = lookValues(league, kind)
    val settings: LayoutSettings = library.layoutSettings(league, kind)
    val logoColor: String? = homeLogoColor(model, library, league)
    fun string(name: String, value: String?) = model.edit { it.setLookString(league.id, kind, name, value) }
    fun adjust(name: String, value: Double) = model.edit { it.setPhotoAdjust(league.id, kind, name, value) }

    val hasPhoto: Boolean = editor.hasPhoto(target)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onPick) { Text(if (hasPhoto) "Change photo" else "Choose photo") }
        OutlinedButton(onClick = onBrowse) { Text("Files") }
        if (hasPhoto) {
            TextButton(onClick = { editor.setTransform(target, PhotoTransform()) }) { Text("Reset zoom") }
            TextButton(onClick = { editor.removePhoto(target) }) { Text("Remove photo") }
        }
    }
    Text("Drag the preview to move the photo, pinch to zoom in or out, double tap to reset.",
         style = MaterialTheme.typography.bodySmall)

    // Sliders and dialogs start over for another league or kind of post
    key(league.id, kind) {
        val brightness: Double = look.number("photoBrightness") ?: 0.0
        val contrast: Double = look.number("photoContrast") ?: 0.0
        SizeSetting("Brightness", brightness, -1.0f..1.0f, 0.0) { adjust("photoBrightness", it) }
        SizeSetting("Contrast", contrast, -1.0f..1.0f, 0.0) { adjust("photoContrast", it) }
        if (brightness != 0.0 || contrast != 0.0) {
            TextButton(onClick = {
                model.edit {
                    it.setPhotoAdjust(league.id, kind, "photoBrightness", 0.0)
                        .setPhotoAdjust(league.id, kind, "photoContrast", 0.0)
                }
            }) { Text("Reset brightness and contrast") }
        }
        Text("Saved for this kind of post. +1 is one stop brighter; very bright spots can clip.",
             style = MaterialTheme.typography.bodySmall)

        if (editor.designMode) {
            Toggle("Black and white", look.flag("photoMono") == true) { value: Boolean ->
                model.edit { it.setLookFlag(league.id, kind, "photoMono", value) }
            }
            val tint: String? = look.string("photoTintHex")
            Toggle("Color tint", tint != null) { on: Boolean -> string("photoTintHex", if (on) logoColor ?: "#1E6BFF" else null) }
            if (tint != null) {
                ColorSetting("Tint color", tint, "No tint") { string("photoTintHex", it) }
                if (logoColor != null) TextButton(onClick = { string("photoTintHex", logoColor) }) { Text("From logo") }
                SizeSetting("Strength", look.number("photoTintAmount") ?: 0.6, 0.1f..1.0f, 0.6) { value: Double ->
                    model.edit { it.setLookNumber(league.id, kind, "photoTintAmount", value) }
                }
            }
            // An imported overlay has its own colors
            if (settings.overlay == null && !settings.noOverlay) {
                val overlay: String? = look.string("overlayHex")
                Toggle("Colored overlay gradient", overlay != null) { on: Boolean ->
                    string("overlayHex", if (on) "#0A1E50" else null)
                }
                if (overlay != null) ColorSetting("Overlay color", overlay, "Black") { string("overlayHex", it) }
            }
        }
    }
}
