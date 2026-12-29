package eu.hansolo.scorepost

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PhotoTransform
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.setPhotoAdjust

private const val NOISY_ISO: Int = 6400

/** The photo: choosing it, brightness and contrast. Its look is on the Style tab. */
@Composable
fun PhotoPanel(model: LibraryViewModel, league: LeagueEntry, target: Target, editor: EditorViewModel,
               onPick: () -> Unit, onBrowse: () -> Unit) {
    val kind: PostKind = target.kind
    val look: LookValues = lookValues(league, kind)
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
    // Sliders start over for another league or kind of post
    key(league.id, kind) {
        SizeSetting("Brightness", look.number("photoBrightness") ?: 0.0, -1.0f..1.0f, 0.0) { adjust("photoBrightness", it) }
        SizeSetting("Contrast", look.number("photoContrast") ?: 0.0, -1.0f..1.0f, 0.0) { adjust("photoContrast", it) }
        val iso: Int? = editor.photoIso(target)
        if (hasPhoto && iso != null && iso >= NOISY_ISO && (look.number("photoDenoise") ?: 0.0) == 0.0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⚠ ISO $iso: this photo may be noisy. Noise reduction can help.", Modifier.weight(1f),
                     style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { adjust("photoDenoise", 0.3) }) { Text("Apply") }
            }
        }
        SizeSetting("Noise reduction", look.number("photoDenoise") ?: 0.0, 0.0f..1.0f, 0.0) { adjust("photoDenoise", it) }
    }
    InfoNote("Drag the preview to move the photo, pinch to zoom, double tap to reset. These settings are " +
             "saved for this kind of post. +1 is one stop brighter; very bright spots can clip. Noise reduction is for " +
             "high-ISO photos, it takes a moment to show and too much makes them soft.")
}
