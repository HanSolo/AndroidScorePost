package eu.hansolo.scorepost

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import eu.hansolo.scorepost.core.LayoutSettings
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.setLookNumber
import eu.hansolo.scorepost.core.setLookString

/** The photo look of one kind of post: black and white, a color tint and the color of the built-in overlay. */
@Composable
fun PhotoPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val look: LookValues = lookValues(league, kind)
    val settings: LayoutSettings = library.layoutSettings(league, kind)
    fun string(name: String, value: String?) = model.edit { it.setLookString(league.id, kind, name, value) }

    // Sliders and dialogs start over for another league or kind of post
    key(league.id, kind) {
        Toggle("Black and white", look.flag("photoMono") == true) { value: Boolean ->
            model.edit { it.setLookFlag(league.id, kind, "photoMono", value) }
        }
        val tint: String? = look.string("photoTintHex")
        ColorSetting("Color tint", tint, "No tint") { string("photoTintHex", it) }
        if (tint != null) {
            SizeSetting("Tint strength", look.number("photoTintAmount") ?: 0.6, 0.05f..1.0f) { value: Double ->
                model.edit { it.setLookNumber(league.id, kind, "photoTintAmount", value) }
            }
        }
        // An imported overlay has its own colors
        if (settings.overlay == null && !settings.noOverlay) {
            ColorSetting("Overlay color", look.string("overlayHex"), "Black") { string("overlayHex", it) }
        }
    }
}
