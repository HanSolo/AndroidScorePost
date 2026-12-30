package eu.hansolo.scorepost.core

import java.util.Base64
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/* Changes to the layout of a post. Only the edited fields are touched, everything else stays as iOS wrote it. */

/** What the Layout panel shows for one kind of post. */
data class LayoutSettings(
    /** The imported overlay in use, null = built-in or none. */
    val overlay     : OverlayEntry?,
    val noOverlay   : Boolean,
    val orientation : Orientation,
    val showTitle   : Boolean,
    val title       : String,
    val dim         : Double
)

fun Library.layoutSettings(league: LeagueEntry, kind: PostKind): LayoutSettings {
    val look: Node = Node.ofSetting(league.settings[SettingsRepair.LOOKS]).child(kind.key)
    val overlay: OverlayEntry? = PostComposer.overlay(this, league, kind)
    val orientation: Orientation = Orientation.of(overlay?.orientation ?: look.string("orientation"))
        ?: if (kind == PostKind.PLAYER) Orientation.VERTICAL_LEFT else Orientation.HORIZONTAL
    return LayoutSettings(
        overlay     = overlay,
        noOverlay   = overlay == null && look.child("mask").has("noOverlay"),
        orientation = orientation,
        showTitle   = look.bool("showTitle") ?: (kind == PostKind.GAME_DAY || kind == PostKind.PLAYER || overlay == null && orientation.isHorizontal),
        title       = look.string("title") ?: kind.defaultTitle,
        dim         = look.double("dim") ?: if (kind == PostKind.GAME_DAY) 0.4 else 1.0
    )
}

internal fun decodeLooks(league: LeagueEntry): JsonObject = try {
    league.settings[SettingsRepair.LOOKS]
        ?.let { Json.parseToJsonElement(Base64.getDecoder().decode(it).decodeToString()) as? JsonObject }
} catch (e: Exception) {
    null
} ?: JsonObject(emptyMap())

internal fun LeagueEntry.withLooks(looks: JsonObject): LeagueEntry {
    // Without this, the repair would fill in "horizontal" and the first edit of a player post would rearrange it
    val player: JsonObject? = looks[PostKind.PLAYER.key] as? JsonObject
    val complete: JsonObject = if (player == null || "orientation" in player) looks else JsonObject(
        looks + (PostKind.PLAYER.key to JsonObject(player + ("orientation" to JsonPrimitive(Orientation.VERTICAL_LEFT.key))))
    )
    val encoded: String = Base64.getEncoder().encodeToString(complete.toString().encodeToByteArray())
    return copy(settings = settings + (SettingsRepair.LOOKS to SettingsRepair.repair(SettingsRepair.LOOKS, encoded)))
}

/** Sets fields of a look; a null value removes the field, so the default applies again. */
private fun Library.editLook(leagueId: String, kind: PostKind, changes: Map<String, JsonElement?>): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        val looks: JsonObject = decodeLooks(league)
        val look: MutableMap<String, JsonElement> = (looks[kind.key] as? JsonObject).orEmpty().toMutableMap()
        changes.forEach { (key, value) -> if (value == null) look.remove(key) else look[key] = value }
        league.withLooks(JsonObject(looks + (kind.key to JsonObject(look))))
    }))

fun Library.setTitle(leagueId: String, kind: PostKind, title: String): Library =
    editLook(leagueId, kind, mapOf("title" to title.takeIf { it != kind.defaultTitle }?.let { JsonPrimitive(it) }))

fun Library.setShowTitle(leagueId: String, kind: PostKind, show: Boolean): Library =
    editLook(leagueId, kind, mapOf("showTitle" to JsonPrimitive(show)))

fun Library.setDim(leagueId: String, kind: PostKind, dim: Double): Library =
    editLook(leagueId, kind, mapOf("dim" to JsonPrimitive(dim.coerceIn(0.0, 1.0))))

fun Library.setOrientation(leagueId: String, kind: PostKind, orientation: Orientation): Library =
    editLook(leagueId, kind, mapOf("orientation" to JsonPrimitive(orientation.key)))

private fun emptyChoice(name: String): JsonObject = JsonObject(mapOf(name to JsonObject(emptyMap())))

private fun Library.customChoice(overlay: OverlayEntry): JsonObject = JsonObject(mapOf("custom" to JsonObject(mapOf("_0" to JsonObject(mapOf(
    "id"          to JsonPrimitive(overlay.id),
    "name"        to JsonPrimitive(overlay.name),
    "fileName"    to JsonPrimitive(fileName(overlay.file).orEmpty()),
    "format"      to JsonPrimitive(overlay.format),
    "orientation" to JsonPrimitive(overlay.orientation),
    "box"         to JsonObject(listOf("x", "y", "width", "height").zip(overlay.box.map { JsonPrimitive(it) }).toMap())
))))))

fun Library.useBuiltInOverlay(leagueId: String, kind: PostKind): Library =
    editLook(leagueId, kind, mapOf("mask" to emptyChoice("builtIn")))

fun Library.useNoOverlay(leagueId: String, kind: PostKind): Library =
    editLook(leagueId, kind, mapOf("mask" to emptyChoice("noOverlay")))

fun Library.useOverlay(leagueId: String, kind: PostKind, overlayId: String): Library {
    val overlay: OverlayEntry = manifest.overlays.find { it.id == overlayId } ?: return this
    return editLook(leagueId, kind, mapOf("mask" to customChoice(overlay)))
}

/** Every look of every league that uses this overlay gets the new choice. */
private fun Library.replaceChoice(overlayId: String, choice: JsonObject): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        val looks: JsonObject = decodeLooks(league)
        var changed = false
        val result: Map<String, JsonElement> = looks.mapValues { (_, value) ->
            val look: JsonObject = value as? JsonObject ?: return@mapValues value
            val custom: JsonObject? = (look["mask"] as? JsonObject)?.get("custom") as? JsonObject
            val id: String? = ((custom?.get("_0") as? JsonObject)?.get("id") as? JsonPrimitive)?.content
            if (!overlayId.equals(id, ignoreCase = true)) return@mapValues value
            changed = true
            JsonObject(look + ("mask" to choice))
        }
        if (changed) league.withLooks(JsonObject(result)) else league
    }))

/** [fileName] is the name of the newly stored PNG. */
fun Library.addOverlay(id: String, name: String, format: CanvasFormat, orientation: Orientation, box: List<Double>,
                       fileName: String): Library {
    val entry = OverlayEntry(id.uppercase(), name, files.size, format.key, orientation.key, box)
    return Library(manifest.copy(overlays = manifest.overlays + entry), files + fileName)
}

fun Library.updateOverlay(id: String, name: String, format: CanvasFormat, orientation: Orientation, box: List<Double>): Library {
    val old: OverlayEntry = manifest.overlays.find { it.id == id } ?: return this
    val entry: OverlayEntry = old.copy(name = name, format = format.key, orientation = orientation.key, box = box)
    val next: Library = copy(manifest = manifest.copy(overlays = manifest.overlays.map { if (it.id == id) entry else it }))
    return next.replaceChoice(id, next.customChoice(entry))
}

/** The looks that use the overlay get the new name too; everything else about it stays. */
fun Library.renameOverlay(id: String, name: String): Library {
    val old: OverlayEntry = manifest.overlays.find { it.id == id } ?: return this
    val entry: OverlayEntry = old.copy(name = name)
    val next: Library = copy(manifest = manifest.copy(overlays = manifest.overlays.map { if (it.id == id) entry else it }))
    return next.replaceChoice(id, next.customChoice(entry))
}

/** Posts that used it go back to the built-in overlay. */
fun Library.deleteOverlay(id: String): Library =
    replaceChoice(id, emptyChoice("builtIn"))
        .let { it.copy(manifest = it.manifest.copy(overlays = it.manifest.overlays.filterNot { entry -> entry.id == id })) }
        .compact()

/* ---------------------------------------------------------------- design: single fields of a look */

/** Read access to the stored fields of one look; null = not set, the default applies. */
class LookValues internal constructor(private val node: Node) {
    fun string(key: String): String? = node.string(key)
    fun flag(key: String): Boolean? = node.bool(key)
    fun number(key: String): Double? = node.double(key)
    val text: LookValues get() = LookValues(node.child("text"))
    /** The box behind the title of the player post, on its text style. */
    val titleItem: LookValues get() = LookValues(node.child("titleItem"))
    /** Own settings of one part of the player post, on its text style. */
    fun part(name: String): LookValues = LookValues(node.child("parts").child(name))
}

fun lookValues(league: LeagueEntry, kind: PostKind): LookValues =
    LookValues(Node.ofSetting(league.settings[SettingsRepair.LOOKS]).child(kind.key))

/** Fields of the look itself (logos, separator, sponsors). A null value restores the default. */
fun Library.setLookString(leagueId: String, kind: PostKind, key: String, value: String?): Library {
    val changes: MutableMap<String, JsonElement?> = mutableMapOf(key to value?.let { JsonPrimitive(it) })
    // The last chosen color stays while the switch is off, so it comes back when it is switched on
    REMEMBERED_COLORS[key]?.let { memory: String ->
        val league: LeagueEntry? = manifest.leagues.find { it.id == leagueId }
        val before: JsonElement? = league?.let { (decodeLooks(it)[kind.key] as? JsonObject)?.get(key) }
        (changes[key] ?: before)?.let { changes[memory] = it }
    }
    return editLook(leagueId, kind, changes)
}

private val REMEMBERED_COLORS: Map<String, String> =
    mapOf("photoTintHex" to "photoTintLastHex", "overlayHex" to "overlayLastHex")

fun Library.setLookFlag(leagueId: String, kind: PostKind, key: String, value: Boolean): Library =
    editLook(leagueId, kind, mapOf(key to JsonPrimitive(value)))

fun Library.setLogoScale(leagueId: String, kind: PostKind, field: String, value: Double): Library =
    editLook(leagueId, kind, mapOf(field to if (kotlin.math.abs(value - 1.0) < 0.005) null else JsonPrimitive(value)))

fun Library.setLookNumber(leagueId: String, kind: PostKind, key: String, value: Double): Library =
    editLook(leagueId, kind, mapOf(key to JsonPrimitive(value)))

private fun Library.editText(leagueId: String, kind: PostKind, key: String, value: JsonElement?): Library {
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return this
    val look: JsonObject? = decodeLooks(league)[kind.key] as? JsonObject
    val text: MutableMap<String, JsonElement> = (look?.get("text") as? JsonObject).orEmpty().toMutableMap()
    if (value == null) text.remove(key) else text[key] = value
    return editLook(leagueId, kind, mapOf("text" to JsonObject(text)))
}

/** Fields of the text style (fonts, colors, outline, sizes, score boxes). */
fun Library.setTextString(leagueId: String, kind: PostKind, key: String, value: String?): Library =
    editText(leagueId, kind, key, value?.let { JsonPrimitive(it) })

fun Library.setTextFlag(leagueId: String, kind: PostKind, key: String, value: Boolean): Library =
    editText(leagueId, kind, key, JsonPrimitive(value))

fun Library.setTextNumber(leagueId: String, kind: PostKind, key: String, value: Double): Library =
    editText(leagueId, kind, key, JsonPrimitive(value))

/** Width of all borders as a multiple of the standard width; 1 is not stored. */
fun Library.setBorderWidth(leagueId: String, kind: PostKind, value: Double): Library =
    editText(leagueId, kind, "borderWidth", if (abs(value - 1.0) < 0.005) null else JsonPrimitive(value))

/** Adds a font; one with the same file name is replaced. [storedName] is the name of the newly stored file. */
fun Library.addFont(fileName: String, storedName: String): Library {
    val entry = FontEntry(fileName, files.size)
    return Library(manifest.copy(fonts = manifest.fonts.filterNot { it.fileName == fileName } + entry), files + storedName)
        .compact()
}

/**
 * One setting ("fontName", "scale", "outlined", "fillHex", "border", "strokeHex",
 * "borderWidth") of one text of a post;
 * null = the shared setting. Game Day keeps it with the home team, the other posts in the text settings.
 */
fun Library.setPartLook(leagueId: String, kind: PostKind, part: String, field: String, value: JsonPrimitive?): Library {
    if (kind == PostKind.GAME_DAY) return setItemValue(leagueId, part, field, value)
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return this
    val text: JsonObject? = (decodeLooks(league)[kind.key] as? JsonObject)?.get("text") as? JsonObject
    val parts: MutableMap<String, JsonElement> = (text?.get("parts") as? JsonObject).orEmpty().toMutableMap()
    val own: MutableMap<String, JsonElement> = (parts[part] as? JsonObject).orEmpty().toMutableMap()
    if (value == null) own.remove(field) else own[field] = value
    if (own.isEmpty()) parts.remove(part) else parts[part] = JsonObject(own)
    return editText(leagueId, kind, "parts", if (parts.isEmpty()) null else JsonObject(parts))
}

fun Library.setPlayerPart(leagueId: String, part: String, field: String, value: JsonPrimitive?): Library =
    setPartLook(leagueId, PostKind.PLAYER, part, field, value)

/** Brightness, contrast or noise reduction of the photo of this kind of post; 0 is not stored.
 *  [key] is "photoBrightness", "photoContrast" or "photoDenoise". */
fun Library.setPhotoAdjust(leagueId: String, kind: PostKind, key: String, value: Double): Library {
    val limited: Double = value.coerceIn(-1.0, 1.0)
    return editLook(leagueId, kind, mapOf(key to if (abs(limited) < 0.005) null else JsonPrimitive(limited)))
}

/** Fonts, colors, outline and sizes of this kind of post go back to the defaults, including the player parts. */
fun Library.resetTextSettings(leagueId: String, kind: PostKind): Library = editLook(leagueId, kind, mapOf("text" to null))

/** One option of the box behind the title of the player post; null removes it. */
fun Library.setPlayerTitleItem(leagueId: String, field: String, value: JsonPrimitive?): Library {
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return this
    val text: JsonObject? = (decodeLooks(league)[PostKind.PLAYER.key] as? JsonObject)?.get("text") as? JsonObject
    val item: MutableMap<String, JsonElement> = (text?.get("titleItem") as? JsonObject).orEmpty().toMutableMap()
    if (value == null) item.remove(field) else item[field] = value
    return editText(leagueId, PostKind.PLAYER, "titleItem", if (item.isEmpty()) null else JsonObject(item))
}
