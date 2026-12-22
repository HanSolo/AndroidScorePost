package eu.hansolo.scorepost.core

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Rewrites the ids of sponsors, overlays and icons the layout settings point to. */
internal object SettingsReferences {

    fun remap(key: String, base64: String, ids: Map<String, String>): String {
        if (ids.isEmpty() || (key != SettingsRepair.LOOKS && key != SettingsRepair.GAME_DAY_SETUPS)) return base64
        val original: JsonObject = try {
            Json.parseToJsonElement(Base64.getDecoder().decode(base64).decodeToString()) as JsonObject
        } catch (e: Exception) {
            return base64
        }
        val change: (JsonObject) -> JsonObject = if (key == SettingsRepair.LOOKS) { look -> look(look, ids) }
                                                 else { setup -> setup(setup, ids) }
        val result = JsonObject(original.mapValues { (_, value) -> if (value is JsonObject) change(value) else value })
        return if (result == original) base64
               else Base64.getEncoder().encodeToString(result.toString().encodeToByteArray())
    }

    private fun JsonObject.withId(field: String, ids: Map<String, String>, prefix: String = ""): JsonObject {
        val value: JsonPrimitive = this[field] as? JsonPrimitive ?: return this
        if (!value.isString || !value.content.startsWith(prefix)) return this
        val replacement: String = ids[value.content.removePrefix(prefix).uppercase()] ?: return this
        return JsonObject(this + (field to JsonPrimitive(prefix + replacement)))
    }

    private fun JsonObject.child(field: String, change: (JsonObject) -> JsonObject): JsonObject {
        val value: JsonObject = this[field] as? JsonObject ?: return this
        return JsonObject(this + (field to change(value)))
    }

    private fun look(look: JsonObject, ids: Map<String, String>): JsonObject =
        look.withId("sponsorID", ids).withId("sponsor2ID", ids)
            .child("mask") { mask -> mask.child("custom") { custom -> custom.child("_0") { it.withId("id", ids) } } }

    private fun setup(setup: JsonObject, ids: Map<String, String>): JsonObject = setup.child("styles") { styles ->
        JsonObject(styles.mapValues { (_, style) -> if (style is JsonObject) style.withId("icon", ids, "icon:") else style })
    }
}
