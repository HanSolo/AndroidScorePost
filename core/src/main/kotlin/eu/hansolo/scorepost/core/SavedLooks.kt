package eu.hansolo.scorepost.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * A look saved under a name: colors, sizes, overlay and positions of one kind of post. Texts, scores, photos,
 * titles and sponsors are not part of it. As on iOS it stays on the device and is not part of a package.
 */
data class SavedLook(
    val id      : String,
    val name    : String,
    val kind    : PostKind,
    val look    : JsonObject,
    /** Positions of halftime, final and player. */
    val offsets : JsonObject,
    /** Game Day: design of the texts, arrangement of the logos and positions of the home team. */
    val setup   : JsonObject?
)

/** Fields of a look that belong to the game, not to the look. */
private val OWN_FIELDS: List<String> = listOf("title", "sponsorID", "sponsor2ID")

private val SETUP_FIELDS: List<String> =
    listOf("logosVertical", "logosFree", "freeVersus", "styles", "namesMode", "versusMode", "versusCustom", "offsets")

private val COPIED_FIELDS: List<String> = listOf("text", "dim", "overlayHex", "photoMono", "photoTintHex", "photoTintAmount",
                                                "photoTintLastHex", "overlayLastHex")

fun Library.captureLook(leagueId: String, kind: PostKind, name: String, id: String): SavedLook? {
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return null
    val look: JsonObject = decodeLooks(league)[kind.key] as? JsonObject ?: JsonObject(emptyMap())
    val setup: JsonObject? = if (kind == PostKind.GAME_DAY) JsonObject(setupOf(league).filterKeys { it in SETUP_FIELDS }) else null
    return SavedLook(id, name, kind, JsonObject(look.filterKeys { it !in OWN_FIELDS }),
                     JsonObject(offsetsOf(league).filterKeys { it.startsWith("${kind.key}|") }), setup)
}

/** Title and sponsors of the current post stay; a Game Day look keeps address and text lines of the home team. */
fun Library.applySavedLook(leagueId: String, saved: SavedLook): Library {
    val prefix = "${saved.kind.key}|"
    var next: Library = copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        val looks: JsonObject = decodeLooks(league)
        val current: JsonObject = looks[saved.kind.key] as? JsonObject ?: JsonObject(emptyMap())
        val look = JsonObject(saved.look + current.filterKeys { it in OWN_FIELDS })
        league.withLooks(JsonObject(looks + (saved.kind.key to look)))
    }))
    next = next.changeOffsets(leagueId) { all -> JsonObject(all.filterKeys { !it.startsWith(prefix) } + saved.offsets) }
    val setup: JsonObject = saved.setup ?: return next
    return next.editSetup(leagueId) { own ->
        SETUP_FIELDS.forEach { own.remove(it) }
        own.putAll(setup)
    }
}

/** Text colors, fonts, sizes, effects, overlay darkness and photo look go to another kind of post. */
fun Library.copyStyle(leagueId: String, from: PostKind, to: PostKind): Library {
    if (from == to) return this
    return copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        val looks: JsonObject = decodeLooks(league)
        val source: JsonObject = looks[from.key] as? JsonObject ?: return@map league
        val target: MutableMap<String, JsonElement> = (looks[to.key] as? JsonObject).orEmpty().toMutableMap()
        COPIED_FIELDS.forEach { field ->
            val value: JsonElement? = source[field]
            if (value == null) target.remove(field) else target[field] = value
        }
        league.withLooks(JsonObject(looks + (to.key to JsonObject(target))))
    }))
}

fun List<SavedLook>.toJsonText(): String = JsonArray(map { entry ->
    val fields: MutableMap<String, JsonElement> = mutableMapOf(
        "id" to JsonPrimitive(entry.id), "name" to JsonPrimitive(entry.name), "kind" to JsonPrimitive(entry.kind.key),
        "look" to entry.look, "offsets" to entry.offsets
    )
    entry.setup?.let { fields["setup"] = it }
    JsonObject(fields)
}).toString()

/** Entries that cannot be read are left out. */
fun savedLooksOf(text: String?): List<SavedLook> {
    val array: JsonArray = try {
        text?.let { Json.parseToJsonElement(it) as? JsonArray }
    } catch (e: Exception) {
        null
    } ?: return emptyList()
    return array.mapNotNull { element ->
        val entry: JsonObject = element as? JsonObject ?: return@mapNotNull null
        val node = Node(entry)
        val kind: PostKind = PostKind.entries.find { it.key == node.string("kind") } ?: return@mapNotNull null
        SavedLook(node.string("id") ?: return@mapNotNull null, node.string("name") ?: return@mapNotNull null, kind,
                  entry["look"] as? JsonObject ?: return@mapNotNull null,
                  entry["offsets"] as? JsonObject ?: JsonObject(emptyMap()), entry["setup"] as? JsonObject)
    }
}
