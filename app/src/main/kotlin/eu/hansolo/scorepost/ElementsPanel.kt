package eu.hansolo.scorepost

import android.content.res.AssetManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.setBorderWidth
import eu.hansolo.scorepost.core.GameDaySettings
import eu.hansolo.scorepost.core.ungrouped
import eu.hansolo.scorepost.core.setOffsets
import eu.hansolo.scorepost.core.offsets
import eu.hansolo.scorepost.core.movableLabel
import eu.hansolo.scorepost.core.isGroup
import eu.hansolo.scorepost.core.grouped
import eu.hansolo.scorepost.core.distributed
import eu.hansolo.scorepost.core.aligned
import eu.hansolo.scorepost.core.Offset
import eu.hansolo.scorepost.core.Movable
import eu.hansolo.scorepost.core.ItemGroups
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.AlignEdge
import eu.hansolo.scorepost.core.ItemStyle
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.gameDaySettings
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.resetOffsets
import eu.hansolo.scorepost.core.resetTextSettings
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.setPartLook
import eu.hansolo.scorepost.core.setPlayerTitleItem
import eu.hansolo.scorepost.core.setTextFlag
import eu.hansolo.scorepost.core.setTextNumber
import eu.hansolo.scorepost.core.setTextString
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

private const val FIRST_NAME_RATIO: Double = 0.20 / 0.38
private val BORDER_WIDTHS: ClosedFloatingPointRange<Float> = 0.2f..2.0f
private const val DEFAULT: String = "default"
private const val SYSTEM: String = "system"
private const val IMPORT_FONT: String = "import"
private const val SHARED: String = "shared"
private const val DEFAULT_GLOW: String = "#FF3B1F"

/** The own settings of one text; null = the shared setting. */
private class PartLook(val fontName: String?, val scale: Double?, val outlined: Boolean?, val fillHex: String?,
                       val border: Boolean?, val strokeHex: String?, val borderWidth: Double?, val turns: Int?)

/** Where the size slider of a text stores its value: in the text setting [store], or with the text itself. */
private class PartSize(val store: String? = null, val value: Double? = null, val fallback: Double = 1.0,
                       val range: ClosedFloatingPointRange<Float> = 0.3f..2.5f,
                       /** Shown value = stored value * unit. */
                       val unit: Double = 1.0)

/** What every inspector needs. */
private class Inspector(val model: LibraryViewModel, val library: Library, val league: LeagueEntry, val kind: PostKind,
                        val names: List<String>, val importFont: () -> Unit) {
    val text: LookValues = lookValues(league, kind).text
    val outline: Boolean = text.flag("outline") ?: true
    val allHollow: Boolean = text.flag("textOutlined") == true

    fun textString(key: String, value: String?) = model.edit { it.setTextString(league.id, kind, key, value) }
    fun textFlag(key: String, value: Boolean) = model.edit { it.setTextFlag(league.id, kind, key, value) }
    fun textNumber(key: String, value: Double) = model.edit { it.setTextNumber(league.id, kind, key, value) }
    val sharedBorder: Double = text.number("borderWidth") ?: 1.0
    fun borderWidth(value: Double) = model.edit { it.setBorderWidth(league.id, kind, value) }
    fun shared(key: String): PartSize = PartSize(store = key, value = text.number(key) ?: 1.0)

    fun partLook(part: String): PartLook {
        if (kind == PostKind.GAME_DAY) {
            val item: ItemStyle = gameDaySettings(league).style(part)
            return PartLook(item.fontName, item.scale.takeIf { abs(it - 1.0) > 0.001 }, item.outlined, item.fillHex,
                            item.border, item.strokeHex, item.borderWidth, item.turns)
        }
        val own: LookValues = text.part(part)
        return PartLook(own.string("fontName"), own.number("scale"), own.flag("outlined"), own.string("fillHex"),
                        own.flag("border"), own.string("strokeHex"), own.number("borderWidth"),
                        own.number("turns")?.toInt())
    }
}

/**
 * The Elements tab: everything about the element picked in the preview, always in the same order. With nothing
 * picked: the settings all texts share. [picked] is the name of the movable item without its arrangement.
 */
@Composable
fun ElementsPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, target: Target,
                  editor: EditorViewModel, picked: String?, movables: List<Movable>, format: CanvasFormat,
                  titleUnit: Double) {
    val assets: AssetManager = LocalContext.current.assets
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
    val inspector = Inspector(model, library, league, target.kind, names) { fontPicker.launch(arrayOf("*/*")) }

    val chosen: Set<String> = editor.selection(league.id, target.kind, movables.map { it.name })
    if (chosen.size > 1) {
        SelectionTools(model, league, target, editor, movables.filter { it.name in chosen }, format)
    }
    // Items picked one by one are only arranged; their settings are edited one at a time
    if (chosen.size > 1 && editor.pickedSeveral) {
        // nothing more
    } else if (picked == null) {
        Text("All texts", style = MaterialTheme.typography.titleMedium)
        AllTexts(inspector)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(movableLabel(picked), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { editor.selected = null }) { Text("All texts") }
        }
        // Another element starts with fresh controls
        key(league.id, target.kind, league.homeTeam, picked) { Element(inspector, picked, titleUnit) }
    }
    Section("Position", "elements.position", open = false) {
        Toggle("Snap to grid", editor.grid) { editor.chooseGrid(it) }
        if (editor.grid) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.025 to "2.5 %", 0.05 to "5 %", 0.1 to "10 %").forEach { (step: Double, label: String) ->
                    FilterChip(selected = abs(editor.gridStep - step) < 0.001, onClick = { editor.chooseGridStep(step) },
                               label = { Text(label) })
                }
            }
        }
        TextButton(onClick = {
            model.edit { it.resetOffsets(league.id, target.kind, editor.inputs(target).format) }
        }) { Text("Reset positions") }
        InfoNote("Tap an item to select it, then drag anywhere or use the arrows. A double tap puts it back.")
    }
}

/** Align, distribute, group and reset for several items (picked one by one, or a group). */
@Composable
private fun SelectionTools(model: LibraryViewModel, league: LeagueEntry, target: Target, editor: EditorViewModel,
                           items: List<Movable>, format: CanvasFormat) {
    val names: Set<String> = items.map { it.name }.toSet()
    val groups: ItemGroups = editor.groups(league.id, target.kind)
    val group: Boolean = groups.isGroup(names)
    fun move(change: (Map<String, Offset>) -> Map<String, Offset>) = model.edit { library: Library ->
        library.setOffsets(league.id, target.kind, format,
                           change(library.offsets(league.id, target.kind, format, names)))
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (group) "Group of ${names.size}" else "${names.size} selected", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { editor.selected = null }) { Text("Clear") }
    }
    Text(items.joinToString { movableLabel(it.name) }, style = MaterialTheme.typography.bodySmall)
    Text("Align", style = MaterialTheme.typography.titleSmall)
    listOf(listOf(AlignEdge.LEFT to "Left", AlignEdge.CENTER_X to "Center", AlignEdge.RIGHT to "Right"),
           listOf(AlignEdge.TOP to "Top", AlignEdge.CENTER_Y to "Middle", AlignEdge.BOTTOM to "Bottom"))
        .forEach { row: List<Pair<AlignEdge, String>> ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (edge: AlignEdge, label: String) ->
                    OutlinedButton(onClick = { move { aligned(items, it, edge, format) } }) { Text(label) }
                }
            }
        }
    Text("Distribute", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(true to "Horizontally", false to "Vertically").forEach { (horizontal: Boolean, label: String) ->
            OutlinedButton(onClick = { move { distributed(items, it, horizontal, format) } }, enabled = items.size > 2) {
                Text(label)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            editor.setGroups(league.id, target.kind, if (group) groups.ungrouped(names) else groups.grouped(names))
            if (!group) {
                editor.selected = names.minOrNull()
                editor.multiSelect = false
            }
        }) { Text(if (group) "Ungroup" else "Group") }
        OutlinedButton(onClick = { move { current -> current.mapValues { Offset() } } }) { Text("Reset positions") }
    }
    InfoNote("Switch on \"Several\" next to the item names to pick more than one. Drag in the preview or use the arrows " +
             "to move them together. A group is selected and moved as one: tap any item of it. Align uses the outer " +
             "edges of the selection; distribute keeps the first and the last item and spaces the rest evenly.")
}

@Composable
private fun SharedBorderWidth(on: Inspector) {
    SizeSetting("Border and line width", on.sharedBorder, BORDER_WIDTHS, 1.0) { on.borderWidth((it * 100).roundToInt() / 100.0) }
}

@Composable
private fun AllTexts(on: Inspector) {
    InfoNote("Tap an element in the preview, or choose it in the bar above the panel, to change it on its own. " +
             "What you set here is used by every text that has no settings of its own.")
    ColorSetting("Color", on.text.string("fillHex"), "White") { on.textString("fillHex", it) }
    FilledOrOutlined(on.allHollow) { on.textFlag("textOutlined", it) }
    Toggle("Border", on.outline) { on.textFlag("outline", it) }
    if (on.outline && !on.allHollow) ColorSetting("Border color", on.text.string("strokeHex"), "Black") { on.textString("strokeHex", it) }
    if (on.outline || on.allHollow) SharedBorderWidth(on)
    val font: String = on.text.string("fontName").orEmpty()
    Setting("Font") {
        Choice(font.ifEmpty { "System" }, listOf(SYSTEM to "System") + on.names.map { it to it } + (IMPORT_FONT to "Import font…")) { id: String ->
            if (id == IMPORT_FONT) on.importFont() else on.textString("fontName", if (id == SYSTEM) "" else id)
        }
    }
    TextButton(onClick = { on.model.edit { it.resetTextSettings(on.league.id, on.kind) } }) { Text("Reset all text settings") }
}

@Composable
private fun FilledOrOutlined(outlined: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !outlined, onClick = { onChange(false) }, label = { Text("Filled") })
        FilterChip(selected = outlined, onClick = { onChange(true) }, label = { Text("Outlined") })
    }
}

/** Size, rotation, color, filled or outlined, border and font of one text. */
@Composable
private fun PartControls(on: Inspector, part: String, size: PartSize, rotatable: Boolean = false) {
    val own: PartLook = on.partLook(part)
    fun set(field: String, value: JsonPrimitive?) = on.model.edit { it.setPartLook(on.league.id, on.kind, part, field, value) }
    fun string(field: String, value: String?) = set(field, value?.let { JsonPrimitive(it) })
    fun rounded(value: Double): Double = (value * 100).roundToInt() / 100.0
    fun stored(value: Double): Double = (value / size.unit * 10000).roundToInt() / 10000.0

    // A size that all posts of a kind share is stored with the text settings, any other with the part
    SizeSetting("Size", size.value ?: own.scale ?: size.fallback, size.range, size.fallback,
                changed = if (size.value != null) abs(size.value - size.fallback) > 0.001 else own.scale != null,
                onReset = if (size.store == null) ({ set("scale", null) }) else null) { value: Double ->
        if (size.store != null) on.textNumber(size.store, if (size.unit == 1.0) rounded(value) else stored(value)) else set("scale", JsonPrimitive(rounded(value)))
    }
    // A starting look or a package may have given this text a factor of its own on top of the shared size
    val extra: Double? = own.scale
    if (size.store != null && on.kind == PostKind.GAME_DAY && extra != null) {
        SizeSetting("Extra size", extra, 0.3f..2.5f, 1.0, onReset = { set("scale", null) }) { value: Double ->
            set("scale", JsonPrimitive(rounded(value)))
        }
    }
    if (rotatable) {
        val turns: Int = (((own.turns ?: 0) % 4) + 4) % 4
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..3).forEach { way: Int ->
                FilterChip(selected = turns == way, label = { Text("${way * 90}°") },
                           onClick = { set("turns", way.takeIf { it != 0 }?.let { JsonPrimitive(it) }) })
            }
        }
    }
    ColorSetting("Color", own.fillHex, "Shared color") { string("fillHex", it) }
    val hollow: Boolean = own.outlined ?: on.allHollow
    FilledOrOutlined(hollow) { set("outlined", JsonPrimitive(it)) }
    if (!hollow) {
        Toggle("Border", own.border ?: on.outline) { value: Boolean ->
            set("border", if (value == on.outline) null else JsonPrimitive(value))
        }
        if (own.border ?: on.outline) ColorSetting("Border color", own.strokeHex, "Shared color") { string("strokeHex", it) }
    }
    if (hollow || (own.border ?: on.outline)) {
        SizeSetting(if (hollow) "Line width" else "Border width", own.borderWidth ?: on.sharedBorder, BORDER_WIDTHS,
                    on.sharedBorder, changed = own.borderWidth != null, onReset = { set("borderWidth", null) }) { value: Double ->
            set("borderWidth", if (abs(value - on.sharedBorder) < 0.005) null else JsonPrimitive(rounded(value)))
        }
    }
    val font: String? = own.fontName
    Setting("Font") {
        Choice(if (font == null) "Shared font" else font.ifEmpty { "System" },
               listOf(SHARED to "Shared font", "" to "System") + on.names.map { it to it } + (IMPORT_FONT to "Import font…")) { id: String ->
            when (id) {
                IMPORT_FONT -> on.importFont()
                SHARED      -> set("fontName", null)
                else        -> string("fontName", id)
            }
        }
    }
}

@Composable
private fun Element(on: Inspector, picked: String, titleUnit: Double) {
    val gameDay: Boolean = on.kind == PostKind.GAME_DAY
    val player: Boolean = on.kind == PostKind.PLAYER
    when (picked) {
        "title" -> {
            TitleField(on.model, on.library, on.league, on.kind)
            // The percentage is relative to the title of a halftime post, so 100 % is the same size everywhere
            PartControls(on, "title", PartSize(store = "textScale", value = (on.text.number("textScale") ?: 1.0) * titleUnit,
                                               fallback = titleUnit, range = 0.3f..4.0f, unit = titleUnit), rotatable = true)
            if (gameDay) ItemEffects(on.model, on.library, on.league, "title")
            if (player) PlayerTitleBox(on)
        }
        "dateTime", "time" -> {
            val date: Boolean = picked == "dateTime"
            val part: String = if (date) "date" else "time"
            DateAndTime(on.model, on.league)
            PartControls(on, part, on.shared("dateScale"))
            DateFormatControls(on.model, on.league, date)
            ItemEffects(on.model, on.library, on.league, part)
        }
        "address" -> {
            AddressField(on.model, on.league)
            PartControls(on, "address", on.shared("addressScale"))
            ItemEffects(on.model, on.library, on.league, "address")
        }
        "text1", "text2", "text3", "text4", "text5" -> {
            TextLine(on.model, on.league, picked.removePrefix("text").toInt() - 1)
            PartControls(on, picked, PartSize(), rotatable = picked == "text2")
            ItemEffects(on.model, on.library, on.league, picked)
        }
        "homeScore" -> Score(on, home = true)
        "awayScore" -> Score(on, home = false)
        "logoGroup", "logoGroupV" -> Logos(on, home = true, away = true)
        "homeLogo"  -> Logos(on, home = true, away = false)
        "awayLogo"  -> Logos(on, home = false, away = true)
        "sponsor"   -> SponsorControls(on.model, on.library, on.league, on.kind, second = false)
        "sponsor2"  -> SponsorControls(on.model, on.library, on.league, on.kind, second = true)
        "divider"   -> Divider(on)
        "firstName", "lastName" -> {
            val nameScale: Double = (on.text.number("nameScale") ?: 1.0) *
                if (picked == "firstName") FIRST_NAME_RATIO else 1.0
            PartControls(on, if (picked == "firstName") "first" else "last",
                         PartSize(fallback = nameScale, range = 0.3f..1.5f))
        }
        "number" -> {
            PartControls(on, "number", PartSize(range = 0.3f..3.0f))
            SizeSetting("Visibility", on.text.number("numberOpacity") ?: 0.3, 0.05f..1.0f, 0.3) { on.textNumber("numberOpacity", it) }
        }
        else -> if (picked.startsWith("stat")) {
            Text("Values", style = MaterialTheme.typography.titleSmall)
            key("value") {
                PartControls(on, "value", PartSize(fallback = on.text.number("scoreScale") ?: 1.0, range = 0.3f..1.0f))
            }
            Text("Labels", style = MaterialTheme.typography.titleSmall)
            key("label") {
                PartControls(on, "label", PartSize(fallback = on.text.number("labelScale") ?: 1.0, range = 0.3f..1.5f))
            }
            InfoNote("All statistics have the same size and look: the values on top, the labels below.")
        }
    }
}

@Composable
private fun PlayerTitleBox(on: Inspector) {
    val box: LookValues = on.text.titleItem
    PlateEditor(box.string("plateHex"), box.string("plateBorderHex"), box.number("plateOpacity") ?: 1.0,
                box.number("skew") ?: 0.0, box.flag("pill") == true, box.flag("plateWide") == true,
                homeLogoColor(on.model, on.library, on.league)) { field, value ->
        on.model.edit { it.setPlayerTitleItem(on.league.id, field, value) }
    }
}

/** One score first, then what both share. */
@Composable
private fun Score(on: Inspector, home: Boolean) {
    val side: String = if (home) "home" else "away"
    val boxed: Boolean = on.text.flag("scoreBox") == true
    ColorSetting("Color", on.text.string("${side}ScoreFillHex"), "Score color") { on.textString("${side}ScoreFillHex", it) }
    if (boxed) {
        ColorSetting("Box color", on.text.string("${side}ScoreBoxHex"), "Shared") { on.textString("${side}ScoreBoxHex", it) }
    } else {
        FilledOrOutlined(on.text.flag("${side}ScoreOutlined") == true) { on.textFlag("${side}ScoreOutlined", it) }
    }
    val graded: Boolean = on.text.flag("${side}ScoreGradient") == true
    Toggle("Gradient", graded) { on.textFlag("${side}ScoreGradient", it) }
    if (graded) {
        SizeSetting("Gradient", on.text.number("scoreGradientAmount") ?: 0.4, 0.1f..0.8f, 0.4) { on.textNumber("scoreGradientAmount", it) }
    }
    val glow: String? = on.text.string("${side}ScoreGlowHex")
    Toggle("Glow", glow != null) { value: Boolean -> on.textString("${side}ScoreGlowHex", if (value) DEFAULT_GLOW else null) }
    if (glow != null) {
        ColorSetting("Glow color", glow, "Orange red") { on.textString("${side}ScoreGlowHex", it ?: DEFAULT_GLOW) }
        SizeSetting("Glow size", on.text.number("scoreGlowSize") ?: 1.0, 0.3f..2.0f, 1.0) { on.textNumber("scoreGlowSize", it) }
        SizeSetting("Spread", on.text.number("scoreGlowSpread") ?: 1.0, 0.2f..2.0f, 1.0) { on.textNumber("scoreGlowSpread", it) }
        SizeSetting("Strength", on.text.number("scoreGlowOpacity") ?: 0.6, 0.1f..1.0f, 0.6) { on.textNumber("scoreGlowOpacity", it) }
    }

    Text("Both scores", style = MaterialTheme.typography.titleSmall)
    SizeSetting("Score size", on.text.number("scoreScale") ?: 1.0, 0.2f..1.0f, 1.0) { on.textNumber("scoreScale", it) }
    val font: String? = on.text.string("scoreFontName")
    Setting("Font") {
        Choice(if (font == null) "Same as text" else font.ifEmpty { "System" },
               listOf(DEFAULT to "Same as text", SYSTEM to "System") + on.names.map { it to it } + (IMPORT_FONT to "Import font…")) { id: String ->
            when (id) {
                IMPORT_FONT -> on.importFont()
                DEFAULT     -> on.textString("scoreFontName", null)
                SYSTEM      -> on.textString("scoreFontName", "")
                else        -> on.textString("scoreFontName", id)
            }
        }
    }
    ColorSetting("Score color", on.text.string("scoreFillHex"), "Text color") { on.textString("scoreFillHex", it) }
    // Switching the box on also makes the digits black, unless a digit color was chosen (as on iOS)
    Toggle("Colored box behind the scores", boxed) { value: Boolean ->
        val blacken: Boolean = value && on.text.string("scoreFillHex") == null
        on.model.edit { current: Library ->
            val switched: Library = current.setTextFlag(on.league.id, on.kind, "scoreBox", value)
            if (blacken) switched.setTextString(on.league.id, on.kind, "scoreFillHex", "#000000") else switched
        }
    }
    if (boxed) {
        ColorSetting("Box color", on.text.string("scoreBoxHex"), "Yellow") { on.textString("scoreBoxHex", it) }
    } else {
        Toggle("Border", on.outline) { on.textFlag("outline", it) }
        if (on.outline) ColorSetting("Border color", on.text.string("strokeHex"), "Black") { on.textString("strokeHex", it) }
    }
    if (!boxed && (on.outline || on.text.flag("homeScoreOutlined") == true || on.text.flag("awayScoreOutlined") == true)) {
        SharedBorderWidth(on)
    }
    InfoNote("Both scores always have the same size: the size at which the longer score fits. Size, font, box, " +
             "border, gradient strength and glow settings are shared; color, filled or outlined, gradient and " +
             "glow are switched for each score.")
}

@Composable
private fun Logos(on: Inspector, home: Boolean, away: Boolean) {
    LogoControls(on.model, on.league, on.kind, home, away)
    if (on.kind != PostKind.GAME_DAY) return
    val setup: GameDaySettings = gameDaySettings(on.league)
    if (setup.namesMode != "off") {
        Text("Team names", style = MaterialTheme.typography.titleSmall)
        key("names") {
            PartControls(on, "names", PartSize())
            ItemEffects(on.model, on.library, on.league, "names")
        }
    }
    // Grouped logos carry the word between the teams with them, it cannot be picked on its own
    if (!setup.logosFree) {
        Section("Word between the teams", "elements.versus", open = false) {
            PartControls(on, "versus", on.shared("vsScale"))
            ItemEffects(on.model, on.library, on.league, "versus")
        }
    }
}

/** "vs" on Game Day and above the logos, otherwise the line between the scores. */
@Composable
private fun Divider(on: Inspector) {
    if (on.kind == PostKind.GAME_DAY) {
        PartControls(on, "versus", on.shared("vsScale"))
        ItemEffects(on.model, on.library, on.league, "versus")
        return
    }
    val above: Boolean = PostComposer.logosAboveActive(on.library, on.league, on.kind)
    val shown: Boolean = lookValues(on.league, on.kind).flag("separator") ?: (on.kind == PostKind.FINAL)
    Toggle(if (above) "Show \"vs\"" else "Show the line", shown) { value: Boolean ->
        on.model.edit { it.setLookFlag(on.league.id, on.kind, "separator", value) }
    }
    if (above) PartControls(on, "versus", on.shared("vsScale"))
}
