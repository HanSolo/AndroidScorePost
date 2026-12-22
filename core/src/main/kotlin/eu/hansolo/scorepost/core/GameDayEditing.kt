package eu.hansolo.scorepost.core

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/* Everything of a Game Day post that belongs to one home team, stored as iOS stores it (GameDaySetup). */

/** Setups are keyed by the home team, "none" while no team is chosen. */
internal fun setupKey(league: LeagueEntry): String = league.teams.find { it.id == league.homeTeam }?.id?.uppercase() ?: "none"

private fun setupsOf(league: LeagueEntry): JsonObject = try {
    league.settings[SettingsRepair.GAME_DAY_SETUPS]
        ?.let { Json.parseToJsonElement(Base64.getDecoder().decode(it).decodeToString()) as? JsonObject }
} catch (e: Exception) {
    null
} ?: JsonObject(emptyMap())

internal fun setupOf(league: LeagueEntry): JsonObject = setupsOf(league)[setupKey(league)] as? JsonObject ?: JsonObject(emptyMap())

internal fun Library.editSetup(leagueId: String, change: (MutableMap<String, JsonElement>) -> Unit): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        val setup: MutableMap<String, JsonElement> = setupOf(league).toMutableMap()
        change(setup)
        val all = JsonObject(setupsOf(league) + (setupKey(league) to JsonObject(setup)))
        val encoded: String = Base64.getEncoder().encodeToString(all.toString().encodeToByteArray())
        league.copy(settings = league.settings +
            (SettingsRepair.GAME_DAY_SETUPS to SettingsRepair.repair(SettingsRepair.GAME_DAY_SETUPS, encoded)))
    }))

/** The stored fields of the current home team's setup, for the editor. */
data class GameDaySettings(
    val logosVertical : Boolean,
    val logosFree     : Boolean,
    val freeVersus    : Boolean,
    val address       : String,
    val extraTexts    : List<String>,
    val extraOn       : List<Boolean>,
    val namesMode     : String,
    val versusMode    : String,
    val versusCustom  : String,
    val dateText      : String,
    val timeText      : String,
    private val styles: JsonObject
) {
    fun style(item: String): ItemStyle = ItemStyle.of(styles[item] as? JsonObject)
}

fun gameDaySettings(league: LeagueEntry): GameDaySettings {
    val setup: JsonObject = setupOf(league)
    val node = Node(setup)
    fun list(key: String): List<JsonPrimitive?> = (setup[key] as? JsonArray)?.map { it as? JsonPrimitive }.orEmpty()
    val texts: List<JsonPrimitive?> = list("extraTexts")
    val on: List<JsonPrimitive?> = list("extraOn")
    return GameDaySettings(
        logosVertical = node.bool("logosVertical") == true,
        logosFree     = node.bool("logosFree") == true,
        freeVersus    = node.bool("freeVersus") == true,
        address       = node.string("address").orEmpty(),
        extraTexts    = List(4) { texts.getOrNull(it)?.content.orEmpty() },
        extraOn       = List(4) { on.getOrNull(it)?.content?.toBooleanStrictOrNull() ?: true },
        namesMode     = node.string("namesMode") ?: "off",
        versusMode    = node.string("versusMode") ?: "vs",
        versusCustom  = node.string("versusCustom").orEmpty(),
        dateText      = node.string("dateText").orEmpty(),
        timeText      = node.string("timeText").orEmpty(),
        styles        = setup["styles"] as? JsonObject ?: JsonObject(emptyMap())
    )
}

fun Library.setGameDayString(leagueId: String, key: String, value: String): Library =
    editSetup(leagueId) { it[key] = JsonPrimitive(value) }

fun Library.setGameDayFlag(leagueId: String, key: String, value: Boolean): Library =
    editSetup(leagueId) { it[key] = JsonPrimitive(value) }

fun Library.setExtra(leagueId: String, index: Int, text: String, on: Boolean): Library {
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return this
    val current: GameDaySettings = gameDaySettings(league)
    return editSetup(leagueId) { setup ->
        setup["extraTexts"] = JsonArray(current.extraTexts.mapIndexed { i, old -> JsonPrimitive(if (i == index) text else old) })
        setup["extraOn"] = JsonArray(current.extraOn.mapIndexed { i, old -> JsonPrimitive(if (i == index) on else old) })
    }
}

/** Switching to free logos keeps the positions the group had. */
fun Library.setFreeLogos(leagueId: String, free: Boolean): Library = editSetup(leagueId) { setup ->
    setup["logosFree"] = JsonPrimitive(free)
    if (!free) return@editSetup
    val vertical: Boolean = Node(JsonObject(setup)).bool("logosVertical") == true
    val group: String = if (vertical) "logoGroupV" else "logoGroup"
    val suffix: String = if (vertical) "|V" else "|H"
    val offsets: MutableMap<String, JsonElement> = (setup["offsets"] as? JsonObject).orEmpty().toMutableMap()
    offsets.toMap().forEach { (key, value) ->
        val parts: List<String> = key.split("|")
        if (parts.size == 2 && parts[1] == group) {
            listOf("homeLogo", "awayLogo", "divider").forEach { offsets.getOrPut("${parts[0]}|$it$suffix") { value } }
        }
    }
    setup["offsets"] = JsonObject(offsets)
}

/** One option of one text ("title", "date", ...). null removes it. */
fun Library.setItemValue(leagueId: String, item: String, field: String, value: JsonPrimitive?): Library =
    editSetup(leagueId) { setup ->
        val styles: MutableMap<String, JsonElement> = (setup["styles"] as? JsonObject).orEmpty().toMutableMap()
        val style: MutableMap<String, JsonElement> = (styles[item] as? JsonObject).orEmpty().toMutableMap()
        if (value == null) style.remove(field) else style[field] = value
        if (style.isEmpty()) styles.remove(item) else styles[item] = JsonObject(style)
        if (styles.isEmpty()) setup.remove("styles") else setup["styles"] = JsonObject(styles)
    }

private val DESIGN_FIELDS: List<String> = listOf("styles", "extraTexts", "extraOn", "namesMode", "versusMode",
                                                 "versusCustom", "dateText", "timeText")

/** Back to the plain design; positions, address and logo arrangement stay. */
fun Library.resetDesign(leagueId: String): Library = editSetup(leagueId) { setup -> DESIGN_FIELDS.forEach { setup.remove(it) } }

enum class StarterLook(val label: String) { PLATES("Plates"), CLEAN("Clean"), TWO_TONE("Two-tone") }

/** [accent] is the most striking color of the home team's logo. */
fun Library.applyStarterLook(leagueId: String, look: StarterLook, accent: String): Library {
    var result: Library = resetDesign(leagueId)
    fun style(item: String, vararg fields: Pair<String, Any>) {
        fields.forEach { (field, value) ->
            val json: JsonPrimitive = when (value) {
                is Boolean -> JsonPrimitive(value)
                is Number  -> JsonPrimitive(value)
                else       -> JsonPrimitive(value.toString())
            }
            result = result.setItemValue(leagueId, item, field, json)
        }
    }
    when (look) {
        StarterLook.PLATES -> {
            result = result.setGameDayString(leagueId, "namesMode", "below")
            style("names", "fillHex" to "#111111", "plateHex" to "#FFFFFF", "skew" to 0.25, "plateWide" to true,
                  "uppercase" to true, "scale" to 0.8)
            style("date", "plateHex" to "#111111", "skew" to 0.2, "uppercase" to true)
            style("time", "fillHex" to "#111111", "plateHex" to accent, "skew" to 0.2, "uppercase" to true)
            style("versus", "fillHex" to accent, "uppercase" to true)
            style("address", "icon" to "mappin.and.ellipse", "uppercase" to true, "tracking" to 0.05)
        }
        StarterLook.CLEAN -> {
            style("names", "uppercase" to true, "tracking" to 0.04, "scale" to 0.7)
            style("date", "icon" to "calendar", "uppercase" to true, "tracking" to 0.05)
            style("time", "icon" to "clock", "uppercase" to true, "tracking" to 0.05)
            style("address", "icon" to "mappin.and.ellipse", "uppercase" to true, "tracking" to 0.08)
            style("versus", "uppercase" to true, "rules" to true)
            style("title", "fill2Hex" to accent)
        }
        StarterLook.TWO_TONE -> {
            style("names", "uppercase" to true, "scale" to 0.7)
            style("date", "rules" to true, "uppercase" to true, "tracking" to 0.08)
            style("time", "rules" to true, "uppercase" to true, "tracking" to 0.08)
            style("address", "uppercase" to true, "tracking" to 0.12)
            style("versus", "fillHex" to accent, "pill" to true)
            style("title", "fill2Hex" to accent, "outline2" to true, "shadow" to true)
        }
    }
    return result
}

/** Date and time of the match, seconds since 1970 as iOS stores them. */
fun Library.setGameDayDate(leagueId: String, seconds: Double): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { if (it.id == leagueId) it.copy(gameDayDate = seconds) else it }))

/** An own icon; [fileName] is the name of the newly stored PNG. */
fun Library.addIcon(id: String, name: String, fileName: String): Library {
    val entry = IconEntry(id.uppercase(), name, files.size)
    return Library(manifest.copy(icons = manifest.icons.orEmpty() + entry), files + fileName)
}

/** Also takes the icon out of every text that shows it, for all leagues and home teams. */
fun Library.deleteIcon(id: String): Library {
    val name = "icon:${id.uppercase()}"
    val leagues: List<LeagueEntry> = manifest.leagues.map { league ->
        val all: JsonObject = setupsOf(league)
        var changed = false
        val cleaned: Map<String, JsonElement> = all.mapValues { (_, setup) ->
            val styles: JsonObject = (setup as? JsonObject)?.get("styles") as? JsonObject ?: return@mapValues setup
            val next: Map<String, JsonElement> = styles.mapValues { (_, style) ->
                val icon: String? = ((style as? JsonObject)?.get("icon") as? JsonPrimitive)?.content
                if (icon != null && icon.equals(name, ignoreCase = true)) {
                    changed = true
                    JsonObject((style as JsonObject) - "icon" - "iconOriginal" - "iconAfter")
                } else style
            }
            JsonObject((setup as JsonObject) + ("styles" to JsonObject(next)))
        }
        if (!changed) return@map league
        val encoded: String = Base64.getEncoder().encodeToString(JsonObject(cleaned).toString().encodeToByteArray())
        league.copy(settings = league.settings +
            (SettingsRepair.GAME_DAY_SETUPS to SettingsRepair.repair(SettingsRepair.GAME_DAY_SETUPS, encoded)))
    }
    val icons: List<IconEntry>? = manifest.icons?.filterNot { it.id.equals(id, ignoreCase = true) }
    return copy(manifest = manifest.copy(leagues = leagues, icons = icons)).compact()
}
