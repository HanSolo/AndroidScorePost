package eu.hansolo.scorepost.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Manifest <-> JSON. Written by hand so that no field can be left out by accident. */
internal object ManifestJson {

    // ---------------------------------------------------------------- reading

    private fun damaged(): Nothing = throw PackageException(PackageException.Reason.DAMAGED)

    private fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: damaged()
    private fun JsonObject.value(key: String): JsonElement? = this[key]?.takeUnless { it is JsonNull }
    private fun JsonObject.string(key: String): String = (value(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: damaged()
    private fun JsonObject.int(key: String): Int = (value(key) as? JsonPrimitive)?.intOrNull ?: damaged()
    private fun JsonObject.intOrNullAt(key: String): Int? = if (value(key) == null) null else int(key)
    private fun JsonObject.doubleOrNullAt(key: String): Double? = (value(key) as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.array(key: String): JsonArray = value(key) as? JsonArray ?: damaged()
    private fun JsonObject.uuid(key: String): String = string(key).uppercase()
    private fun JsonObject.uuidOrNull(key: String): String? = if (value(key) == null) null else uuid(key)
    private fun JsonObject.without(vararg keys: String): JsonObject = JsonObject(filterKeys { it !in keys })

    fun read(root: JsonObject): Manifest = Manifest(
        created  = root.string("created"),
        leagues  = root.array("leagues").map { league(it.obj()) },
        overlays = root.array("overlays").map { overlay(it.obj()) },
        sponsors = root.array("sponsors").map { sponsor(it.obj()) },
        icons    = if (root.value("icons") == null) null else root.array("icons").map { icon(it.obj()) },
        fonts    = root.array("fonts").map { font(it.obj()) },
        extras   = root.without("format", "created", "leagues", "overlays", "sponsors", "icons", "fonts", "blobSizes")
    )

    private fun league(o: JsonObject): LeagueEntry = LeagueEntry(
        id          = o.uuid("id"),
        name        = o.string("name"),
        sortOrder   = o.int("sortOrder"),
        icon        = o.intOrNullAt("icon"),
        teams       = o.array("teams").map { team(it.obj()) },
        settings    = o.value("settings").obj().mapValues { (it.value as? JsonPrimitive)?.content ?: damaged() },
        gameDayDate = o.doubleOrNullAt("gameDayDate"),
        homeTeam    = o.uuidOrNull("homeTeam"),
        awayTeam    = o.uuidOrNull("awayTeam"),
        extras      = o.without("id", "name", "sortOrder", "icon", "teams", "settings", "gameDayDate", "homeTeam", "awayTeam")
    )

    private fun team(o: JsonObject): TeamEntry =
        TeamEntry(o.uuid("id"), o.string("name"), o.string("city"), o.intOrNullAt("logo"), o.without("id", "name", "city", "logo"))

    private fun overlay(o: JsonObject): OverlayEntry = OverlayEntry(
        o.uuid("id"), o.string("name"), o.int("file"), o.string("format"), o.string("orientation"),
        o.array("box").map { (it as? JsonPrimitive)?.doubleOrNull ?: damaged() },
        o.without("id", "name", "file", "format", "orientation", "box")
    )

    private fun sponsor(o: JsonObject): SponsorEntry =
        SponsorEntry(o.uuid("id"), o.string("name"), o.int("file"), o.without("id", "name", "file"))

    private fun icon(o: JsonObject): IconEntry =
        IconEntry(o.uuid("id"), o.string("name"), o.int("file"), o.without("id", "name", "file"))

    private fun font(o: JsonObject): FontEntry =
        FontEntry(o.string("fileName"), o.int("file"), o.without("fileName", "file"))

    // ---------------------------------------------------------------- writing

    /** Known fields win over extras. Optional fields that are null are left out, as Swift does. */
    private fun obj(extras: JsonObject, fill: JsonObjectBuilder.() -> Unit): JsonObject =
        JsonObject(extras + buildJsonObject(fill))

    private fun <T> list(items: List<T>, convert: (T) -> JsonObject): JsonArray =
        buildJsonArray { items.forEach { add(convert(it)) } }

    fun write(manifest: Manifest, format: Int, blobSizes: List<Int>): JsonObject = obj(manifest.extras) {
        put("format", format)
        put("created", manifest.created)
        put("leagues", list(manifest.leagues) { write(it) })
        put("overlays", list(manifest.overlays) { item ->
            obj(item.extras) {
                put("id", item.id.uppercase())
                put("name", item.name)
                put("file", item.file)
                put("format", item.format)
                put("orientation", item.orientation)
                put("box", buildJsonArray { item.box.forEach { add(it) } })
            }
        })
        put("sponsors", list(manifest.sponsors) { named(it.extras, it.id, it.name, it.file) })
        manifest.icons?.let { icons -> put("icons", list(icons) { named(it.extras, it.id, it.name, it.file) }) }
        put("fonts", list(manifest.fonts) { item -> obj(item.extras) { put("fileName", item.fileName); put("file", item.file) } })
        put("blobSizes", buildJsonArray { blobSizes.forEach { add(it) } })
    }

    private fun named(extras: JsonObject, id: String, name: String, file: Int): JsonObject = obj(extras) {
        put("id", id.uppercase())
        put("name", name)
        put("file", file)
    }

    private fun write(league: LeagueEntry): JsonObject = obj(league.extras) {
        put("id", league.id.uppercase())
        put("name", league.name)
        put("sortOrder", league.sortOrder)
        league.icon?.let { put("icon", it) }
        put("teams", list(league.teams) { team ->
            obj(team.extras) {
                put("id", team.id.uppercase())
                put("name", team.name)
                put("city", team.city)
                team.logo?.let { put("logo", it) }
            }
        })
        put("settings", JsonObject(league.settings.mapValues { JsonPrimitive(SettingsRepair.repair(it.key, it.value)) }))
        league.gameDayDate?.let { put("gameDayDate", it) }
        league.homeTeam?.let { put("homeTeam", it.uppercase()) }
        league.awayTeam?.let { put("awayTeam", it.uppercase()) }
    }
}
