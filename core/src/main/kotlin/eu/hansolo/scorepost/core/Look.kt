package eu.hansolo.scorepost.core

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

enum class PostKind(val key: String, val defaultTitle: String) {
    HALFTIME("halftime", "HALFTIME"), FINAL("final", "FINAL"), GAME_DAY("gameDay", "GAME DAY"),
    PLAYER("player", "PLAYER OF THE MATCH")
}

/** Read access to the stored JSON. Missing values fall back to the iOS defaults. */
internal class Node(private val json: JsonObject?) {
    private fun primitive(key: String): JsonPrimitive? = (json?.get(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }
    fun string(key: String): String? = primitive(key)?.takeIf { it.isString }?.content
    fun bool(key: String): Boolean? = primitive(key)?.booleanOrNull
    fun double(key: String): Double? = primitive(key)?.doubleOrNull?.takeIf { it.isFinite() }
    fun child(key: String): Node = Node(json?.get(key) as? JsonObject)
    fun has(key: String): Boolean = json?.containsKey(key) == true

    companion object {
        fun ofSetting(base64: String?): Node = Node(base64?.let {
            try {
                Json.parseToJsonElement(Base64.getDecoder().decode(it).decodeToString()) as? JsonObject
            } catch (e: Exception) {
                null
            }
        })
    }
}
