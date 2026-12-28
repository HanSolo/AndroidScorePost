package eu.hansolo.scorepost.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

/* Several items at once: pick, group, move together, align and distribute (same rules as on iOS). */

/** Items that are selected and moved together. An item belongs to one group at most. */
typealias ItemGroups = List<List<String>>

enum class AlignEdge { LEFT, CENTER_X, RIGHT, TOP, CENTER_Y, BOTTOM }

/** [primary] is the item whose settings are shown, [extra] are the ones picked in addition. */
data class Selection(val primary: String? = null, val extra: Set<String> = emptySet()) {

    /** Everything that is selected: the picked items and their groups, as far as they are on the post. */
    fun effective(groups: ItemGroups, existing: Collection<String>): Set<String> {
        val chosen: Set<String> = extra + listOfNotNull(primary)
        return chosen.flatMapTo(mutableSetOf()) { groups.membersOf(it) }.filterTo(mutableSetOf()) { it in existing }
    }

    /** Adds the item with its group, or takes both out again. */
    fun toggled(name: String, groups: ItemGroups): Selection {
        val members: Set<String> = groups.membersOf(name)
        val picked: Set<String> = extra + listOfNotNull(primary)
        val next: Set<String> = if (picked.any { it in members }) picked - members else picked + members
        val first: String? = if (name in next) name else next.minOrNull()
        return Selection(first, next - listOfNotNull(first).toSet())
    }
}

/** The item itself, or all items of its group. */
fun ItemGroups.membersOf(name: String): Set<String> = find { name in it }?.toSet() ?: setOf(name)

/** [names] become one group; groups that are left with less than two items are dropped. */
fun ItemGroups.grouped(names: Set<String>): ItemGroups =
    if (names.size < 2) this
    else map { group -> group.filter { it !in names } }.filter { it.size > 1 } + listOf(names.sorted())

/** Dissolves every group that holds one of [names]. */
fun ItemGroups.ungrouped(names: Set<String>): ItemGroups = filter { group -> group.none { it in names } }

fun ItemGroups.isGroup(names: Set<String>): Boolean = names.size > 1 && any { it.toSet() == names }

fun ItemGroups.toJsonText(): String =
    JsonArray(map { group -> JsonArray(group.map { JsonPrimitive(it) }) }).toString()

fun itemGroupsOf(text: String?): ItemGroups = try {
    (Json.parseToJsonElement(text ?: "[]") as JsonArray)
        .map { group -> (group as JsonArray).map { (it as JsonPrimitive).content } }
        .filter { it.size > 1 }
} catch (e: Exception) {
    emptyList()
}

/** Where a drag puts the selected items. */
data class Dragged(val offsets: Map<String, Offset>, val snapped: Snapped)

/**
 * [primary] and everything in [items] after a drag by [delta] from [starts]. One item snaps as always. Several snap as a
 * whole: guides, safe zone and grid use the middle of the frame around them, and they stop together as soon as one of
 * them would leave the canvas.
 */
fun dragged(items: List<Movable>, others: List<Movable>, starts: Map<String, Offset>, primary: Movable, delta: Offset,
            format: CanvasFormat, gridStep: Double?, safeZone: Boolean): Dragged {
    fun startOf(item: Movable): Offset = starts[item.name] ?: Offset()
    if (items.size < 2) {
        val from: Offset = startOf(primary)
        val snapped: Snapped = Snapping.snap(primary, Offset(from.dx + delta.dx, from.dy + delta.dy), others, format,
                                             gridStep, safeZone)
        return Dragged(mapOf(primary.name to snapped.offset), snapped)
    }
    // The layout frames where they are now; a number grown beyond its area does not widen the group
    val placed: List<Box> = items.map { it.base.moved(startOf(it).dx * format.width, startOf(it).dy * format.height) }
    val left: Double   = placed.minOf { it.x }
    val top: Double    = placed.minOf { it.y }
    val frame = Box(left, top, placed.maxOf { it.right } - left, placed.maxOf { it.bottom } - top)
    val snapped: Snapped = Snapping.snap(Movable("", false, frame, frame), delta, others, format, gridStep, safeZone)
    var dx: Double = snapped.offset.dx
    var dy: Double = snapped.offset.dy
    for (item in items) {
        val from: Offset = startOf(item)
        val fit: Offset = item.limited(Offset(from.dx + dx, from.dy + dy), format)
        if (abs(fit.dx - from.dx) < abs(dx)) dx = fit.dx - from.dx
        if (abs(fit.dy - from.dy) < abs(dy)) dy = fit.dy - from.dy
    }
    return Dragged(items.associate { it.name to Offset(startOf(it).dx + dx, startOf(it).dy + dy) }, snapped)
}

/** Lines the items up with an outer edge or the middle of the frame around all of them. */
fun aligned(items: List<Movable>, current: Map<String, Offset>, edge: AlignEdge, format: CanvasFormat): Map<String, Offset> {
    if (items.size < 2) return emptyMap()
    val left: Double   = items.minOf { it.box.x }
    val right: Double  = items.maxOf { it.box.right }
    val top: Double    = items.minOf { it.box.y }
    val bottom: Double = items.maxOf { it.box.bottom }
    return items.associate { item ->
        val box: Box = item.box
        var dx = 0.0
        var dy = 0.0
        when (edge) {
            AlignEdge.LEFT     -> dx = left - box.x
            AlignEdge.CENTER_X -> dx = (left + right) / 2 - box.midX
            AlignEdge.RIGHT    -> dx = right - box.right
            AlignEdge.TOP      -> dy = top - box.y
            AlignEdge.CENTER_Y -> dy = (top + bottom) / 2 - box.midY
            AlignEdge.BOTTOM   -> dy = bottom - box.bottom
        }
        item.name to item.shifted(current[item.name] ?: Offset(), dx, dy, format)
    }
}

/** Equal gaps between three or more items; the first and the last one stay where they are. */
fun distributed(items: List<Movable>, current: Map<String, Offset>, horizontal: Boolean,
                format: CanvasFormat): Map<String, Offset> {
    if (items.size < 3) return emptyMap()
    fun start(box: Box): Double = if (horizontal) box.x else box.y
    fun size(box: Box): Double = if (horizontal) box.width else box.height
    val sorted: List<Movable> = items.sortedBy { start(it.box) + size(it.box) / 2 }
    val span: Double = start(sorted.last().box) + size(sorted.last().box) - start(sorted.first().box)
    val gap: Double = (span - sorted.sumOf { size(it.box) }) / (sorted.size - 1)
    var cursor: Double = start(sorted.first().box)
    return sorted.associate { item ->
        val delta: Double = cursor - start(item.box)
        cursor += size(item.box) + gap
        item.name to item.shifted(current[item.name] ?: Offset(), if (horizontal) delta else 0.0,
                                  if (horizontal) 0.0 else delta, format)
    }
}

/** [dx] and [dy] in canvas pixels on top of the stored position. */
private fun Movable.shifted(current: Offset, dx: Double, dy: Double, format: CanvasFormat): Offset =
    limited(Offset(current.dx + dx / format.width, current.dy + dy / format.height), format)

/** The stored positions of these items. Read all of them before writing: "time" follows "dateTime" until it has its own. */
fun Library.offsets(leagueId: String, kind: PostKind, format: CanvasFormat, names: Collection<String>): Map<String, Offset> =
    names.associateWith { offset(leagueId, kind, format, it) }

fun Library.setOffsets(leagueId: String, kind: PostKind, format: CanvasFormat, offsets: Map<String, Offset>): Library =
    offsets.entries.fold(this) { library, (name, offset) -> library.setOffset(leagueId, kind, format, name, offset) }
