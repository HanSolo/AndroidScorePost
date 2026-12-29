package eu.hansolo.scorepost.core

import java.util.Base64
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** How far something was dragged, as fractions of the canvas (same as on iOS). */
data class Offset(val dx: Double = 0.0, val dy: Double = 0.0)

/**
 * Something that can be dragged. [name] is the iOS key, [base] the box without offset, [box] where it is now
 * (both in canvas pixels). Blocks (logos) stay fully on the canvas and line up by their edges too.
 */
data class Movable(val name: String, val block: Boolean, val base: Box, val box: Box) {
    /** Center of [box], or the closest thing to it within [reach] pixels. */
    fun distance(x: Double, y: Double): Double {
        val dx: Double = max(0.0, max(box.x - x, x - box.right))
        val dy: Double = max(0.0, max(box.y - y, y - box.bottom))
        return dx + dy
    }
}

/** The item under the finger: of those within [reach] pixels, the smallest one (the title box is wide). */
fun Post.movableAt(x: Double, y: Double, reach: Double): Movable? =
    movables.filter { it.distance(x, y) <= reach }
        .minWithOrNull(compareBy<Movable>({ it.distance(x, y) }, { it.box.width * it.box.height }))

/** A snapped position and the guide lines (fractions of the canvas) to show for it. */
data class Snapped(val offset: Offset, val linesX: List<Double>, val linesY: List<Double>)

object Snapping {
    private const val CENTER : Double = 0.025
    private const val ALIGN  : Double = 0.015

    /** [gridStep] is the cell width as a fraction of the canvas width (cells are square), null = no grid. */
    fun snap(item: Movable, wanted: Offset, others: List<Movable>, format: CanvasFormat, gridStep: Double?,
             safeZone: Boolean = false): Snapped {
        val w: Double = format.width.toDouble()
        val h: Double = format.height.toDouble()
        val x = Axis(item.base.x / w, item.base.width / w, if (wanted.dx.isFinite()) wanted.dx else 0.0)
        val y = Axis(item.base.y / h, item.base.height / h, if (wanted.dy.isFinite()) wanted.dy else 0.0)
        x.clamp(item.block, 0.05)
        y.clamp(item.block, 0.03)
        // Edges of the safe zone, only while it is shown
        val window = if (safeZone) format.safeWindow else null
        x.line(item, others.map { Pair(it.box.x / w, it.box.width / w) to it.block }, gridStep,
               window?.let { Pair(it.x, it.x + it.width) })
        y.line(item, others.map { Pair(it.box.y / h, it.box.height / h) to it.block }, gridStep?.let { it * w / h },
               window?.let { Pair(it.y, it.y + it.height) })
        x.clamp(item.block, 0.05)
        y.clamp(item.block, 0.03)
        return Snapped(Offset(x.offset, y.offset), listOfNotNull(x.guide), listOfNotNull(y.guide))
    }

    private class Axis(val start: Double, val size: Double, var offset: Double) {
        var guide: Double? = null

        fun clamp(block: Boolean, margin: Double) {
            val low: Double  = if (block) -start else margin - (start + size / 2)
            val high: Double = if (block) 1 - (start + size) else 1 - margin - (start + size / 2)
            offset = min(max(offset, low), high)
        }

        /** Middle of the canvas first, then other items, then the safe zone, then the grid. */
        fun line(item: Movable, others: List<Pair<Pair<Double, Double>, Boolean>>, step: Double?,
                 zone: Pair<Double, Double>?) {
            val mid: Double = start + size / 2 + offset
            if (abs(mid - 0.5) < CENTER) return snapTo(0.5 - mid, 0.5)

            var best: Pair<Double, Double>? = null
            for ((span, block) in others) {
                val edges: Boolean = item.block && block
                val mine: List<Double> = if (edges) listOf(start + offset, mid, start + size + offset) else listOf(mid)
                val theirs: List<Double> = if (edges) listOf(span.first, span.first + span.second / 2, span.first + span.second)
                                           else listOf(span.first + span.second / 2)
                mine.zip(theirs).forEach { (m, t) ->
                    if (abs(t - m) < ALIGN && abs(t - m) < abs(best?.first ?: 1.0)) best = Pair(t - m, t)
                }
            }
            best?.let { return snapTo(it.first, it.second) }

            // The zone has no inset on one axis, and an item larger than the zone is left alone
            if (zone != null && zone.second - zone.first < 0.999 && size <= zone.second - zone.first) {
                for ((mine, edge) in listOf(start + offset to zone.first, start + size + offset to zone.second)) {
                    if (abs(edge - mine) < 0.015 && abs(edge - mine) < abs(best?.first ?: 1.0)) best = Pair(edge - mine, edge)
                }
                best?.let { return snapTo(it.first, it.second) }
            }

            if (step == null || step <= 0) return
            val values: List<Double> = if (item.block) listOf(start + offset, mid, start + size + offset) else listOf(mid)
            val limit: Double = min(0.012, step * 0.4)
            for (value in values) {
                val line: Double = (value / step).roundToInt() * step
                if (abs(line - value) < limit && abs(line - value) < abs(best?.first ?: 1.0)) best = Pair(line - value, line)
            }
            best?.let { snapTo(it.first, it.second) }
        }

        private fun snapTo(delta: Double, line: Double) {
            offset += delta
            guide = line
        }
    }
}

internal fun offsetsOf(league: LeagueEntry): JsonObject = try {
    league.settings[SettingsRepair.TEXT_OFFSETS]
        ?.let { Json.parseToJsonElement(Base64.getDecoder().decode(it).decodeToString()) as? JsonObject }
} catch (e: Exception) {
    null
} ?: JsonObject(emptyMap())

internal fun Library.changeOffsets(leagueId: String, change: (JsonObject) -> JsonObject): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        val encoded: String = Base64.getEncoder().encodeToString(change(offsetsOf(league)).toString().encodeToByteArray())
        league.copy(settings = league.settings + (SettingsRepair.TEXT_OFFSETS to encoded))
    }))

private fun prefix(kind: PostKind, format: CanvasFormat): String = "${kind.key}|${format.key}|"

/* Halftime and final keep positions per league; Game Day keeps them per home team, inside its setup. */

fun Library.offset(leagueId: String, kind: PostKind, format: CanvasFormat, name: String): Offset {
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return Offset()
    val node: Node = if (kind == PostKind.GAME_DAY) {
                         val offsets: Node = Node(setupOf(league)).child("offsets")
                         val own: String = if (name == "time" && !offsets.has("${format.key}|time")) "dateTime" else name
                         offsets.child("${format.key}|$own")
                     }
                     else Node(offsetsOf(league)).child(prefix(kind, format) + name)
    return Offset(node.double("dx") ?: 0.0, node.double("dy") ?: 0.0)
}

fun Library.setOffset(leagueId: String, kind: PostKind, format: CanvasFormat, name: String, offset: Offset): Library {
    val value = JsonObject(mapOf("dx" to JsonPrimitive(offset.dx), "dy" to JsonPrimitive(offset.dy)))
    return if (kind == PostKind.GAME_DAY) editSetup(leagueId) { setup ->
        setup["offsets"] = JsonObject((setup["offsets"] as? JsonObject).orEmpty() + ("${format.key}|$name" to value))
    } else changeOffsets(leagueId) { all -> JsonObject(all + (prefix(kind, format) + name to value)) }
}

private fun Library.hasOffset(leagueId: String, kind: PostKind, format: CanvasFormat, name: String): Boolean {
    val league: LeagueEntry = manifest.leagues.find { it.id == leagueId } ?: return false
    return offsetsOf(league).containsKey(prefix(kind, format) + name)
}

/**
 * After another overlay was chosen: what the user had moved keeps its relative position inside the content box of
 * the layout ([before] to [after]). Items that already have a position in the new layout keep it. Not for Game Day.
 */
fun Library.carriedOffsets(leagueId: String, kind: PostKind, before: Post, after: Post): Library {
    if (kind == PostKind.GAME_DAY) return this
    fun content(post: Post): Box? {
        if (post.movables.isEmpty()) return null
        val x: Double = post.movables.minOf { it.base.x }
        val y: Double = post.movables.minOf { it.base.y }
        return Box(x, y, post.movables.maxOf { it.base.right } - x, post.movables.maxOf { it.base.bottom } - y)
    }
    val old: Box = content(before)?.takeIf { it.width > 0 && it.height > 0 } ?: return this
    val new: Box = content(after)?.takeIf { it.width > 0 && it.height > 0 } ?: return this
    // Where the moved items are, relative to the old content box; the name without the arrangement suffix
    val moved: Map<String, Pair<Double, Double>> = before.movables.mapNotNull { movable ->
        val offset: Offset = movable.limited(offset(leagueId, kind, before.format, movable.name), before.format)
        if (offset.dx == 0.0 && offset.dy == 0.0) return@mapNotNull null
        val x: Double = movable.base.midX + offset.dx * before.format.width
        val y: Double = movable.base.midY + offset.dy * before.format.height
        movable.name.substringBefore('|') to Pair((x - old.x) / old.width, (y - old.y) / old.height)
    }.toMap()
    return after.movables.fold(this) { library: Library, movable: Movable ->
        val at: Pair<Double, Double> = moved[movable.name.substringBefore('|')] ?: return@fold library
        if (library.hasOffset(leagueId, kind, after.format, movable.name)) return@fold library
        val wanted = Offset((new.x + at.first * new.width - movable.base.midX) / after.format.width,
                            (new.y + at.second * new.height - movable.base.midY) / after.format.height)
        val offset: Offset = movable.limited(wanted, after.format)
        if (abs(offset.dx) < 0.0005 && abs(offset.dy) < 0.0005) library
        else library.setOffset(leagueId, kind, after.format, movable.name, offset)
    }
}

/** Everything of this kind of post and format goes back to where the layout puts it. */
fun Library.resetOffsets(leagueId: String, kind: PostKind, format: CanvasFormat): Library =
    if (kind == PostKind.GAME_DAY) editSetup(leagueId) { setup ->
        setup["offsets"] = JsonObject((setup["offsets"] as? JsonObject).orEmpty().filterKeys { !it.startsWith("${format.key}|") })
    } else changeOffsets(leagueId) { all -> JsonObject(all.filterKeys { !it.startsWith(prefix(kind, format)) }) }

/** The item a tap selects: the smallest under the finger, and with every further tap on the same spot the next one. */
fun Post.tappedMovable(x: Double, y: Double, reach: Double, selected: String?): Movable? {
    val under: List<Movable> = movables.filter { it.distance(x, y) <= reach }
        .sortedWith(compareBy<Movable>({ it.distance(x, y) }, { it.box.width * it.box.height }))
    if (under.isEmpty()) return null
    val at: Int = under.indexOfFirst { it.name == selected }
    return under[(at + 1) % under.size]
}

/** One arrow press: [dx] and [dy] are -1, 0 or 1; a step is one grid cell, without grid half a percent of the width. */
fun Movable.nudged(current: Offset, dx: Int, dy: Int, format: CanvasFormat, gridStep: Double?): Offset {
    val step: Double = gridStep ?: 0.005
    val wanted = Offset(current.dx + dx * step, current.dy + dy * step * format.width / format.height)
    // No other items and no grid: only the limits of the canvas apply, and the middle must not catch the item
    return limited(wanted, format)
}

/** [wanted] kept on the canvas, as far as this item may go. */
fun Movable.limited(wanted: Offset, format: CanvasFormat): Offset {
    val w: Double = format.width.toDouble()
    val h: Double = format.height.toDouble()
    fun limit(value: Double, start: Double, size: Double, margin: Double): Double {
        val low: Double = if (block) -start else margin - (start + size / 2)
        val high: Double = if (block) 1 - (start + size) else 1 - margin - (start + size / 2)
        return min(max(value, low), high)
    }
    return Offset(limit(wanted.dx, base.x / w, base.width / w, 0.05), limit(wanted.dy, base.y / h, base.height / h, 0.03))
}

/** The name shown for a movable item; [name] is the iOS key. */
fun movableLabel(name: String): String {
    val key: String = name.substringBefore('|')
    return when (key) {
        "title"     -> "Title"
        "dateTime"  -> "Date"
        "time"      -> "Time"
        "address"   -> "Address"
        "logoGroup", "logoGroupV" -> "Logos"
        "sponsor"   -> "Sponsor"
        "sponsor2"  -> "2nd sponsor"
        "text1"     -> "Header"
        "text2"     -> "Subtitle"
        "text3"     -> "Extra line"
        "text4"     -> "Footer"
        "text5"     -> "Extra line 2"
        "homeLogo"  -> "Home logo"
        "awayLogo"  -> "Away logo"
        "homeScore" -> "Home score"
        "awayScore" -> "Away score"
        "divider"   -> "Divider"
        "firstName" -> "First name"
        "lastName"  -> "Last name"
        "number"    -> "Number"
        else        -> if (key.startsWith("stat")) "Stat ${key.removePrefix("stat")}" else key
    }
}
