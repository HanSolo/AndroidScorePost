package eu.hansolo.scorepost.core

import kotlinx.serialization.json.JsonObject

/*
 * The manifest of a .scorepost package. Every class keeps the fields it does not know in `extras`,
 * so they are written back unchanged.
 */

data class Manifest(
    val created  : String,
    val leagues  : List<LeagueEntry>,
    val overlays : List<OverlayEntry>,
    val sponsors : List<SponsorEntry>,
    /** null = the package has no "icons" field (older packages). */
    val icons    : List<IconEntry>?,
    val fonts    : List<FontEntry>,
    val extras   : JsonObject = JsonObject(emptyMap())
)

data class LeagueEntry(
    val id          : String,
    val name        : String,
    val sortOrder   : Int,
    val icon        : Int?,
    val teams       : List<TeamEntry>,
    /** Key -> base64 of a JSON document, exactly as in the package. */
    val settings    : Map<String, String>,
    val gameDayDate : Double?,
    val homeTeam    : String?,
    val awayTeam    : String?,
    val extras      : JsonObject = JsonObject(emptyMap())
)

data class TeamEntry(val id: String, val name: String, val city: String, val logo: Int?,
                     val extras: JsonObject = JsonObject(emptyMap()))

data class OverlayEntry(val id: String, val name: String, val file: Int, val format: String, val orientation: String,
                        val box: List<Double>, val extras: JsonObject = JsonObject(emptyMap()))

data class SponsorEntry(val id: String, val name: String, val file: Int, val extras: JsonObject = JsonObject(emptyMap()))

data class IconEntry(val id: String, val name: String, val file: Int, val extras: JsonObject = JsonObject(emptyMap()))

data class FontEntry(val fileName: String, val file: Int, val extras: JsonObject = JsonObject(emptyMap()))
