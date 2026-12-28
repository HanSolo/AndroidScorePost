package eu.hansolo.scorepost.core

import java.util.Base64
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Name, number and statistics of the player of the match, stored per league as on iOS (PlayerInfo.swift). */
data class PlayerInfo(
    val firstName : String       = "",
    val lastName  : String       = "",
    val number    : String       = "",
    val statCount : Int          = 4,
    val labels    : List<String> = listOf("PTS", "REB", "AST", "EFF", "STL", "BLK"),
    val values    : List<String> = List(6) { "" }
)

private fun storedPlayer(league: LeagueEntry): JsonObject = try {
    league.settings[SettingsRepair.PLAYER]
        ?.let { Json.parseToJsonElement(Base64.getDecoder().decode(it).decodeToString()) as? JsonObject }
} catch (e: Exception) {
    null
} ?: JsonObject(emptyMap())

fun playerInfo(league: LeagueEntry): PlayerInfo {
    val json: JsonObject = storedPlayer(league)
    val node = Node(json)
    val defaults = PlayerInfo()
    fun list(key: String, fallback: List<String>): List<String> {
        val array: JsonArray = json[key] as? JsonArray ?: return fallback
        return List(6) { (array.getOrNull(it) as? JsonPrimitive)?.content.orEmpty() }
    }
    return PlayerInfo(
        firstName = node.string("firstName").orEmpty(),
        lastName  = node.string("lastName").orEmpty(),
        number    = node.string("number").orEmpty(),
        statCount = (node.double("statCount")?.toInt() ?: 4).coerceIn(0, 6),
        labels    = list("labels", defaults.labels),
        values    = list("values", defaults.values)
    )
}

fun Library.setPlayer(leagueId: String, change: (PlayerInfo) -> PlayerInfo): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        val info: PlayerInfo = change(playerInfo(league))
        val json = JsonObject(storedPlayer(league) + mapOf(
            "firstName" to JsonPrimitive(info.firstName),
            "lastName"  to JsonPrimitive(info.lastName),
            "number"    to JsonPrimitive(info.number),
            "statCount" to JsonPrimitive(info.statCount.coerceIn(0, 6)),
            "labels"    to JsonArray(info.labels.map { JsonPrimitive(it) }),
            "values"    to JsonArray(info.values.map { JsonPrimitive(it) })
        ))
        val encoded: String = Base64.getEncoder().encodeToString(json.toString().encodeToByteArray())
        league.copy(settings = league.settings + (SettingsRepair.PLAYER to SettingsRepair.repair(SettingsRepair.PLAYER, encoded)))
    }))

/** Port of playerBox and playerSlots (SampleTemplates.swift). */
internal object PlayerLayout {
    /** Default size of the first name relative to the last name: the ratio of their frames. */
    const val FIRST_NAME_RATIO: Double = 0.20 / 0.38

    val values: List<SlotKind> = listOf(SlotKind.VAL1, SlotKind.VAL2, SlotKind.VAL3, SlotKind.VAL4, SlotKind.VAL5, SlotKind.VAL6)
    val labels: List<SlotKind> = listOf(SlotKind.LAB1, SlotKind.LAB2, SlotKind.LAB3, SlotKind.LAB4, SlotKind.LAB5, SlotKind.LAB6)

    fun box(f: CanvasFormat, orientation: Orientation): Box {
        val w: Double = f.width.toDouble()
        val h: Double = f.height.toDouble()
        val band: Double = min(h * 0.42, w * 0.52)
        return when (orientation) {
            Orientation.HORIZONTAL     -> Box(w * 0.06, h - band - h * 0.04, w * 0.88, band)
            Orientation.HORIZONTAL_TOP -> Box(w * 0.06, h * 0.04, w * 0.88, band)
            Orientation.VERTICAL_LEFT  -> Box(w * 0.05, h * 0.14, w * 0.40, h * 0.74)
            Orientation.VERTICAL_RIGHT -> Box(w * 0.55, h * 0.14, w * 0.40, h * 0.74)
        }
    }

    fun slots(f: CanvasFormat, orientation: Orientation, custom: Box?, statCount: Int, showTitle: Boolean): List<Slot> {
        val b: Box = custom ?: box(f, orientation)
        val n: Int = statCount.coerceIn(0, 6)
        val slots: MutableList<Slot> = mutableListOf()

        var c: Box = b
        val title: Box
        if (orientation.isHorizontal) {
            val height: Double = b.height * 0.13
            title = Box(b.x, b.y, b.width, height)
            val used: Double = height + b.height * 0.03
            c = Box(b.x, b.y + used, b.width, b.height - used)
        } else {
            val height: Double = f.height * 0.05
            title = Box(b.x, max(0.0, b.y - height - f.height * 0.005), b.width, height)
        }
        if (showTitle) slots.add(Slot(SlotKind.TITLE, title, fontScale = 0.85, outlined = false))

        val names: Box
        val grid: Box
        if (orientation.isHorizontal) {
            val left: Double = if (n == 0) c.width else c.width * 0.44
            names = Box(c.x, c.y, left, c.height)
            grid = Box(c.x + left + c.width * 0.04, c.y, max(1.0, c.width - left - c.width * 0.04), c.height)
        } else {
            val height: Double = if (n == 0) c.height else c.height * 0.30
            names = Box(c.x, c.y, c.width, height)
            val y: Double = c.y + height + c.height * 0.03
            grid = Box(c.x, y, c.width, max(1.0, c.bottom - y))
        }
        slots.add(Slot(SlotKind.NUMBER, names, outlined = false))

        val first: Double = names.height * 0.20
        val last: Double = names.height * 0.38
        val gap: Double = names.height * 0.02
        val top: Double = names.midY - (first + gap + last) / 2
        // Both names get a frame of the same height; the first name is centered where its lower frame used to be
        slots.add(Slot(SlotKind.FIRST_NAME, Box(names.x, top + first / 2 - last / 2, names.width, last)))
        slots.add(Slot(SlotKind.LAST_NAME, Box(names.x, top + first + gap, names.width, last)))
        if (n == 0) return slots

        val columns: Int = if (orientation.isHorizontal) (if (n <= 3) n else if (n == 4) 2 else 3) else (if (n == 1) 1 else 2)
        val rows: Int = (n + columns - 1) / columns
        val cw: Double = grid.width / columns
        val ch: Double = min(grid.height / rows, cw)
        val pad: Double = cw * 0.04
        for (i in 0 until n) {
            val row: Int = i / columns
            val column: Int = i % columns
            val inRow: Int = min(columns, n - row * columns)
            val x: Double = grid.x + column * cw + (columns - inRow) * cw / 2
            val y: Double = grid.midY - ch * rows / 2 + row * ch
            slots.add(Slot(values[i], Box(x + pad, y, cw - 2 * pad, ch * 0.58)))
            slots.add(Slot(labels[i], Box(x + pad, y + ch * 0.60, cw - 2 * pad, ch * 0.26), fontScale = 0.85))
        }
        return slots
    }
}
