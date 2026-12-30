package eu.hansolo.scorepost

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.GameDaySettings
import eu.hansolo.scorepost.core.LayoutSettings
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LogoSize
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.SavedLook
import eu.hansolo.scorepost.core.StarterLook
import eu.hansolo.scorepost.core.applySavedLook
import eu.hansolo.scorepost.core.applyStarterLook
import eu.hansolo.scorepost.core.copyStyle
import eu.hansolo.scorepost.core.deleteOverlay
import eu.hansolo.scorepost.core.gameDaySettings
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.resetDesign
import eu.hansolo.scorepost.core.setDim
import eu.hansolo.scorepost.core.setFreeLogos
import eu.hansolo.scorepost.core.setGameDayFlag
import eu.hansolo.scorepost.core.setLogoScale
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.setLookNumber
import eu.hansolo.scorepost.core.setLookString
import eu.hansolo.scorepost.core.setOrientation
import eu.hansolo.scorepost.core.useBuiltInOverlay
import eu.hansolo.scorepost.core.useNoOverlay
import eu.hansolo.scorepost.core.useOverlay

private const val BUILT_IN: String = "builtIn"
private const val NONE: String = "none"
private const val IMPORT: String = "import"
private const val NO_SPONSOR: String = "default"
private const val FALLBACK_ACCENT: String = "#F26B21"

private val Orientation.label: String
    get() = when (this) {
        Orientation.HORIZONTAL     -> "Horizontal bottom"
        Orientation.HORIZONTAL_TOP -> "Horizontal top"
        Orientation.VERTICAL_LEFT  -> "Vertical left"
        Orientation.VERTICAL_RIGHT -> "Vertical right"
    }

internal val PostKind.title: String
    get() = when (this) {
        PostKind.HALFTIME -> "Halftime"
        PostKind.FINAL    -> "Final"
        PostKind.GAME_DAY -> "Game Day"
        PostKind.PLAYER   -> "Player"
    }

/** The Style tab: the look of the whole post. The texts themselves are on the Elements tab. */
@Composable
fun StylePanel(model: LibraryViewModel, library: Library, league: LeagueEntry, target: Target, format: CanvasFormat,
               editor: EditorViewModel) {
    val kind: PostKind = target.kind
    val look: LookValues = lookValues(league, kind)
    val showLogos: Boolean = look.flag("showLogos") ?: true

    Section("Looks", "style.looks") { Looks(model, library, league, kind) }
    Section("Overlay and format", "style.overlay") { OverlayControls(model, library, league, target, format, editor) }
    Section("Arrangement", "style.arrangement") { ArrangementControls(model, library, league, kind) }
    if (kind != PostKind.PLAYER && showLogos) {
        Section("Logos", "style.logos") { LogoControls(model, league, kind, home = true, away = true) }
    }
    if (kind == PostKind.GAME_DAY) {
        Section("Team names and separator", "style.names", open = false) { NamesAndSeparator(model, league) }
    }
    Section("Sponsors", "style.sponsors", open = false) {
        SponsorControls(model, library, league, kind, second = false)
        if (kind != PostKind.GAME_DAY) SponsorControls(model, library, league, kind, second = true)
    }
    Section("Photo look", "style.photolook", open = false) { PhotoLook(model, library, league, kind) }
}

/** Starting looks (Game Day), the looks saved on this device, copying a style and going back to plain. */
@Composable
private fun Looks(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    if (kind == PostKind.GAME_DAY) {
        val logoColor: String? = homeLogoColor(model, library, league)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StarterLook.entries.forEach { starter: StarterLook ->
                OutlinedButton(onClick = {
                    model.edit { it.applyStarterLook(league.id, starter, logoColor ?: FALLBACK_ACCENT) }
                }) { Text(starter.label) }
            }
        }
    }

    val mine: List<SavedLook> = model.savedLooks(league.id).filter { it.kind == kind }
    mine.forEach { entry: SavedLook ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { model.edit { it.applySavedLook(league.id, entry) } }, modifier = Modifier.weight(1f)) {
                Text(entry.name, maxLines = 1)
            }
            var confirm: Boolean by remember(entry.id) { mutableStateOf(false) }
            TextButton(onClick = { if (confirm) model.deleteLook(league.id, entry.id) else confirm = true }) {
                Text(if (confirm) "Delete?" else "Delete")
            }
        }
    }

    var asking: Boolean by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { asking = true }) { Text("Save this look") }
        Choice("Copy style to…", PostKind.entries.filter { it != kind }.map { it.key to it.title }) { id: String ->
            PostKind.entries.find { it.key == id }?.let { to: PostKind -> model.edit { it.copyStyle(league.id, kind, to) } }
        }
    }
    if (asking) {
        var name: String by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { asking = false },
            title            = { Text("Save this look") },
            text             = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                                  keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                  modifier = Modifier.fillMaxWidth())
            },
            confirmButton    = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    model.saveLook(league.id, kind, name.trim())
                    asking = false
                }) { Text("Save") }
            },
            dismissButton    = { TextButton(onClick = { asking = false }) { Text("Cancel") } }
        )
    }
    InfoNote("A saved look keeps colors, sizes, overlay and positions of this kind of post, but no texts, scores or " +
             "photos. It stays on this device. \"Copy style\" puts the text colors, fonts, sizes, effects, overlay " +
             "darkness and photo look on another kind of post.")
    if (kind == PostKind.GAME_DAY) {
        TextButton(onClick = { model.edit { it.resetDesign(league.id) } }) { Text("Back to plain design") }
    }
}

@Composable
private fun OverlayControls(model: LibraryViewModel, library: Library, league: LeagueEntry, target: Target,
                            format: CanvasFormat, editor: EditorViewModel) {
    val kind: PostKind = target.kind
    val settings: LayoutSettings = library.layoutSettings(league, kind)
    var confirmDelete: Boolean by remember(settings.overlay?.id) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) model.openOverlay(uri)
    }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val current: String = settings.overlay?.name ?: if (settings.noOverlay) "No overlay" else "Built-in"
        val options: List<Pair<String, String>> = listOf(BUILT_IN to "Built-in", NONE to "No overlay") +
            library.manifest.overlays.sortedBy { it.name.lowercase() }
                .map { it.id to "${it.name} (${CanvasFormat.of(it.format)?.label ?: it.format})" } +
            (IMPORT to "Import PNG…")
        Choice(current, options) { id: String ->
            val had: Boolean = settings.overlay != null
            fun choose(custom: Boolean, change: (Library) -> Library) = editor.chooseOverlay(model, target, had, custom, change)
            when (id) {
                BUILT_IN -> choose(false) { it.useBuiltInOverlay(league.id, kind) }
                NONE     -> choose(false) { it.useNoOverlay(league.id, kind) }
                IMPORT   -> picker.launch(arrayOf("image/png"))
                else     -> choose(true) { it.useOverlay(league.id, kind, id) }
            }
        }
        settings.overlay?.let { overlay ->
            OutlinedButton(onClick = { model.editOverlay(overlay) }) { Text("Edit") }
            TextButton(onClick = {
                if (confirmDelete) model.edit { it.deleteOverlay(overlay.id) } else confirmDelete = true
            }) { Text(if (confirmDelete) "Delete for all leagues?" else "Delete") }
        }
    }
    // An imported overlay is drawn for one format only
    if (settings.overlay == null) {
        ChoiceSetting("Format", CanvasFormat.entries.map { it.key to it.label }, format.key) { key: String ->
            CanvasFormat.of(key)?.let { editor.setFormat(target, it) }
        }
    }
    val colored: Boolean = lookValues(league, kind).string("overlayHex") != null
    if (settings.overlay == null && !settings.noOverlay || colored) {
        key(league.id, kind) {
            SizeSetting("Darkness", settings.dim, 0f..1f, if (kind == PostKind.GAME_DAY) 0.4 else 1.0) { value: Double ->
                model.edit { it.setDim(league.id, kind, value) }
            }
        }
    }
}

@Composable
private fun ArrangementControls(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val settings: LayoutSettings = library.layoutSettings(league, kind)
    val look: LookValues = lookValues(league, kind)

    if (kind == PostKind.GAME_DAY) {
        val setup: GameDaySettings = gameDaySettings(league)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !setup.logosFree, onClick = { model.edit { it.setFreeLogos(league.id, false) } },
                       label = { Text("Grouped") })
            FilterChip(selected = setup.logosFree, onClick = { model.edit { it.setFreeLogos(league.id, true) } },
                       label = { Text("Free") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Side by side", true to "Stacked").forEach { (vertical: Boolean, label: String) ->
                FilterChip(selected = setup.logosVertical == vertical, label = { Text(label) },
                           onClick = { model.edit { it.setGameDayFlag(league.id, "logosVertical", vertical) } })
            }
        }
        if (setup.logosFree) InfoNote("Free: drag each logo in the preview. Side by side or stacked sets where they start.")
        return
    }
    // An imported overlay brings its own arrangement
    if (settings.overlay != null) {
        Text("The arrangement (${settings.orientation.label.lowercase()}) is set by the overlay.",
             style = MaterialTheme.typography.bodySmall)
        return
    }
    ChoiceSetting("Arrangement", Orientation.entries.map { it.key to it.label }, settings.orientation.key) { key: String ->
        Orientation.of(key)?.let { orientation -> model.edit { it.setOrientation(league.id, kind, orientation) } }
    }
    // Halftime and final in a row: logos beside the scores, or each logo above its score
    if (kind != PostKind.PLAYER && (look.flag("showLogos") ?: true) && settings.orientation.isHorizontal) {
        val above: Boolean = look.flag("logosAbove") == true
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Logos beside", true to "Logos above").forEach { (value: Boolean, label: String) ->
                FilterChip(selected = above == value, label = { Text(label) },
                           onClick = { model.edit { it.setLookFlag(league.id, kind, "logosAbove", value) } })
            }
        }
    }
}

/** The size of both logos and, on top of it, of each one. */
@Composable
internal fun LogoControls(model: LibraryViewModel, league: LeagueEntry, kind: PostKind, home: Boolean, away: Boolean) {
    val look: LookValues = lookValues(league, kind)
    val size: LogoSize = LogoSize.entries.find { it.name.lowercase() == look.string("logoSize") } ?: LogoSize.MEDIUM
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LogoSize.entries.forEach { entry: LogoSize ->
            FilterChip(selected = entry == size,
                       label = { Text(entry.name.lowercase().replaceFirstChar { c -> c.uppercase() }) },
                       onClick = { model.edit { it.setLookString(league.id, kind, "logoSize", entry.name.lowercase()) } })
        }
    }
    val sides: List<Pair<String, String>> = listOfNotNull(("homeLogoScale" to "Home logo").takeIf { home },
                                                          ("awayLogoScale" to "Away logo").takeIf { away })
    sides.forEach { (field: String, label: String) ->
        // 100 % is not stored
        key(league.id, kind, field) {
            SizeSetting(label, look.number(field) ?: 1.0, 0.4f..1.6f, 1.0) { value: Double ->
                model.edit { it.setLogoScale(league.id, kind, field, value) }
            }
        }
    }
}

/** Which sponsor logo is on the post and how large it is. */
@Composable
internal fun SponsorControls(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind,
                             second: Boolean) {
    val look: LookValues = lookValues(league, kind)
    val label: String = if (second) "2nd sponsor" else "Sponsor"
    val idKey: String = if (second) "sponsor2ID" else "sponsorID"
    val scaleKey: String = if (second) "sponsor2Scale" else "sponsorScale"
    val options: List<Pair<String, String>> =
        listOf(NO_SPONSOR to "None") + library.manifest.sponsors.sortedBy { it.name.lowercase() }.map { it.id to it.name }
    val id: String? = look.string(idKey)?.uppercase()
    val name: String? = library.manifest.sponsors.find { it.id == id }?.name
    Setting(label) {
        Choice(name ?: "None", options) { chosen: String ->
            model.edit { it.setLookString(league.id, kind, idKey, chosen.takeIf { value -> value != NO_SPONSOR }) }
        }
    }
    if (name != null) {
        key(league.id, kind, idKey) {
            SizeSetting("$label size", look.number(scaleKey) ?: 0.22, 0.08f..0.5f, 0.22) { value: Double ->
                model.edit { it.setLookNumber(league.id, kind, scaleKey, value) }
            }
        }
    }
}

@Composable
private fun PhotoLook(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val look: LookValues = lookValues(league, kind)
    val settings: LayoutSettings = library.layoutSettings(league, kind)
    val logoColor: String? = homeLogoColor(model, library, league)
    fun string(name: String, value: String?) = model.edit { it.setLookString(league.id, kind, name, value) }

    Toggle("Black and white", look.flag("photoMono") == true) { value: Boolean ->
        model.edit { it.setLookFlag(league.id, kind, "photoMono", value) }
    }
    val tint: String? = look.string("photoTintHex")
    Toggle("Color tint", tint != null) { on: Boolean -> string("photoTintHex", if (on) look.string("photoTintLastHex") ?: logoColor ?: "#1E6BFF" else null) }
    if (tint != null) {
        ColorSetting("Tint color", tint, "No tint") { string("photoTintHex", it) }
        if (logoColor != null) TextButton(onClick = { string("photoTintHex", logoColor) }) { Text("From logo") }
        key(league.id, kind) {
            SizeSetting("Strength", look.number("photoTintAmount") ?: 0.6, 0.1f..1.0f, 0.6) { value: Double ->
                model.edit { it.setLookNumber(league.id, kind, "photoTintAmount", value) }
            }
        }
    }
    val overlay: String? = look.string("overlayHex")
    Toggle("Colored overlay gradient", overlay != null) { on: Boolean ->
        string("overlayHex", if (on) look.string("overlayLastHex") ?: "#0A1E50" else null)
    }
    if (overlay != null) ColorSetting("Overlay color", overlay, "Black") { string("overlayHex", it) }
    if (settings.overlay != null || settings.noOverlay) {
        InfoNote("With your own overlay or without one, the gradient lies between the photo and the overlay. " +
                 "Its strength is the Darkness slider under Overlay.")
    }
}
