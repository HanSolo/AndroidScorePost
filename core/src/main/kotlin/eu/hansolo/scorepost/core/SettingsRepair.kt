package eu.hansolo.scorepost.core

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The iOS app drops a whole settings document if one non-optional Swift property is missing.
 * This adds missing required fields and writes UUIDs in upper case. Existing values are never replaced,
 * except an incomplete custom overlay reference, which becomes the built-in overlay.
 */
object SettingsRepair {
    const val LOOKS          : String = "ScorePost.looks"
    const val TEXT_OFFSETS   : String = "ScorePost.textOffsets"
    const val GAME_DAY_SETUPS: String = "ScorePost.gameDaySetups"
    const val PLAYER         : String = "ScorePost.player"

    private val BUILT_IN: JsonObject = JsonObject(mapOf("builtIn" to JsonObject(emptyMap())))
    private val UUID_TEXT: Regex = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

    /** Returns the value unchanged if there is nothing to repair (or it cannot be read). */
    fun repair(key: String, base64: String): String {
        val original: JsonObject = try {
            Json.parseToJsonElement(Base64.getDecoder().decode(base64).decodeToString()) as JsonObject
        } catch (e: Exception) {
            return base64
        }
        val repaired: JsonObject = when (key) {
            LOOKS           -> original.mapObjects(::look)
            TEXT_OFFSETS    -> original.mapObjects(::offset)
            GAME_DAY_SETUPS -> JsonObject(original.mapObjects(::setup).mapKeys { upperUuid(it.key) })
            PLAYER          -> player(original)
            else            -> original
        }
        return if (repaired == original) base64
               else Base64.getEncoder().encodeToString(repaired.toString().encodeToByteArray())
    }

    private fun JsonObject.mapObjects(change: (JsonObject) -> JsonObject): JsonObject =
        JsonObject(mapValues { (_, value) -> if (value is JsonObject) change(value) else value })

    /** Adds every default whose field is missing or null. */
    private fun JsonObject.withDefaults(vararg defaults: Pair<String, JsonElement>): JsonObject {
        val result: MutableMap<String, JsonElement> = toMutableMap()
        for ((field, value) in defaults) {
            val present: JsonElement? = result[field]
            if (present == null || present is JsonNull) result[field] = value
        }
        return JsonObject(result)
    }

    private fun upperUuid(text: String): String = if (UUID_TEXT.matches(text)) text.uppercase() else text

    private fun JsonObject.upperField(field: String): JsonObject {
        val value: JsonPrimitive = this[field] as? JsonPrimitive ?: return this
        return if (value.isString) JsonObject(this + (field to JsonPrimitive(upperUuid(value.content)))) else this
    }

    private fun look(source: JsonObject): JsonObject {
        var look: JsonObject = source.withDefaults("mask" to BUILT_IN, "orientation" to JsonPrimitive("horizontal"))
            .upperField("sponsorID")
            .upperField("sponsor2ID")
        (look["mask"] as? JsonObject)?.let { look = JsonObject(look + ("mask" to mask(it))) }
        (look["text"] as? JsonObject)?.let { text: JsonObject ->
            look = JsonObject(look + ("text" to text.withDefaults(
                "fillHex"    to JsonPrimitive("#FFFFFF"),
                "strokeHex"  to JsonPrimitive("#000000"),
                "outline"    to JsonPrimitive(true),
                "textScale"  to JsonPrimitive(1.0),
                "scoreScale" to JsonPrimitive(1.0)
            )))
        }
        return look
    }

    private fun mask(mask: JsonObject): JsonObject {
        val custom: JsonObject = mask["custom"] as? JsonObject ?: return mask
        val ref: JsonObject? = custom["_0"] as? JsonObject
        val box: JsonObject? = ref?.get("box") as? JsonObject
        val complete: Boolean = ref != null && box != null
            && listOf("id", "name", "fileName", "format", "orientation").all { ref[it] is JsonPrimitive && ref[it] !is JsonNull }
            && listOf("x", "y", "width", "height").all { box[it] is JsonPrimitive && box[it] !is JsonNull }
        if (!complete) return BUILT_IN
        return JsonObject(mask + ("custom" to JsonObject(custom + ("_0" to ref!!.upperField("id")))))
    }

    private fun offset(offset: JsonObject): JsonObject =
        offset.withDefaults("dx" to JsonPrimitive(0.0), "dy" to JsonPrimitive(0.0))

    private fun setup(source: JsonObject): JsonObject {
        var setup: JsonObject = source.withDefaults(
            "logosVertical" to JsonPrimitive(false),
            "address"       to JsonPrimitive(""),
            "offsets"       to JsonObject(emptyMap())
        )
        (setup["offsets"] as? JsonObject)?.let { setup = JsonObject(setup + ("offsets" to it.mapObjects(::offset))) }
        (setup["styles"] as? JsonObject)?.let { styles: JsonObject ->
            setup = JsonObject(setup + ("styles" to styles.mapObjects(::style)))
        }
        return setup
    }

    private fun style(style: JsonObject): JsonObject {
        val icon: JsonPrimitive = style["icon"] as? JsonPrimitive ?: return style
        if (!icon.isString || !icon.content.startsWith("icon:")) return style
        return JsonObject(style + ("icon" to JsonPrimitive("icon:" + upperUuid(icon.content.removePrefix("icon:")))))
    }

    private fun player(player: JsonObject): JsonObject = player.withDefaults(
        "firstName" to JsonPrimitive(""),
        "lastName"  to JsonPrimitive(""),
        "number"    to JsonPrimitive(""),
        "statCount" to JsonPrimitive(4),
        "labels"    to JsonArray(listOf("PTS", "REB", "AST", "EFF", "STL", "BLK").map { JsonPrimitive(it) }),
        "values"    to JsonArray(List(6) { JsonPrimitive("") })
    )
}
