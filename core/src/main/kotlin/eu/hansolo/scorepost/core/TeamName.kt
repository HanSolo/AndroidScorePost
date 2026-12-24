package eu.hansolo.scorepost.core

import kotlin.math.min

/** A team name standing in for a missing logo: its rows, the text size and the box of each row. */
internal class FittedName(val rows: List<String>, val size: Double, val boxes: List<Box>)

/** Port of TeamNameLogo.swift: up to three rows, as large as the logo area allows. */
internal object TeamName {
    const val STROKE: Double = 0.05

    /** Every way to split the words of [name] into 1 to 3 rows. */
    private fun splits(name: String): List<List<String>> {
        val words: List<String> = name.split(" ").filter { it.isNotEmpty() }
        val result: MutableList<List<String>> = mutableListOf()
        fun join(from: Int, to: Int): String = words.subList(from, to).joinToString(" ")
        if (words.isEmpty()) return result
        result.add(listOf(join(0, words.size)))
        for (a in 1 until words.size) result.add(listOf(join(0, a), join(a, words.size)))
        for (a in 1 until words.size - 1) {
            for (b in a + 1 until words.size) result.add(listOf(join(0, a), join(a, b), join(b, words.size)))
        }
        return result
    }

    fun fit(name: String, font: String, box: Box, measurer: TextMeasurer): FittedName? {
        var rows: List<String> = emptyList()
        var size: Double = 1.0
        for (candidate in splits(name)) {
            var fitting: Double = box.height / candidate.size * 0.85
            for (line in candidate) {
                val width: Double = measurer.width(line, font, 100.0)
                if (width > 0) fitting = min(fitting, box.width * 0.96 * 100 / width)
            }
            if (rows.isEmpty() || fitting > size * 1.001) {
                rows = candidate
                size = fitting
            }
        }
        if (rows.isEmpty()) return null
        val height: Double = box.height / rows.size
        return FittedName(rows, size, rows.indices.map { Box(box.x, box.y + it * height, box.width, height) })
    }

    /** Names for the logo slots of teams without a logo. */
    fun standIns(slots: List<Slot>, home: TeamEntry?, away: TeamEntry?, library: Library, font: String,
                 measurer: TextMeasurer): Map<SlotKind, FittedName> =
        slots.mapNotNull { slot: Slot ->
            val team: TeamEntry = when (slot.kind) {
                SlotKind.HOME_LOGO -> home
                SlotKind.AWAY_LOGO -> away
                else               -> null
            } ?: return@mapNotNull null
            if (library.fileName(team.logo) != null) return@mapNotNull null
            fit(team.name, font, slot.box, measurer)?.let { slot.kind to it }
        }.toMap()
}
