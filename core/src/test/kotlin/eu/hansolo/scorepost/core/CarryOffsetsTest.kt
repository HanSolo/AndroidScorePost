package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CarryOffsetsTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5
    private val other: CanvasFormat = CanvasFormat.PORTRAIT_3X4
    private fun library(): Library = Library.empty().addLeague("L", "Test")

    private fun post(library: Library, canvas: CanvasFormat, kind: PostKind = PostKind.HALFTIME): Post =
        PostComposer.compose(
            PostRequest(library, library.manifest.leagues.first(), kind, 42, 39, canvas) { 1.0 }
        ) { text, _, size -> text.length * size * 0.5 }

    @Test
    fun aMovedItemFollowsAndOthersStay() {
        val moved: Library = library().setOffset("L", PostKind.HALFTIME, format, "title", Offset(0.0, 0.1))
        val carried: Library = moved.carriedOffsets("L", PostKind.HALFTIME, post(moved, format), post(moved, other))
        assertEquals(true, carried.offset("L", PostKind.HALFTIME, other, "title").dy > 0.02)
        assertEquals(Offset(), carried.offset("L", PostKind.HALFTIME, other, "homeScore|horizontal"))
    }

    @Test
    fun anExistingPositionIsKept() {
        val moved: Library = library().setOffset("L", PostKind.HALFTIME, format, "title", Offset(0.0, 0.1))
            .setOffset("L", PostKind.HALFTIME, other, "title", Offset(0.0, 0.03))
        val carried: Library = moved.carriedOffsets("L", PostKind.HALFTIME, post(moved, format), post(moved, other))
        assertEquals(Offset(0.0, 0.03), carried.offset("L", PostKind.HALFTIME, other, "title"))
    }

    @Test
    fun aLongNameShrinksTheFirstNameToo() {
        fun sizes(last: String): Pair<Double, Double> {
            val named: Library = library().setPlayer("L") { it.copy(firstName = "Ann", lastName = last) }
            val labels: List<DrawItem.Label> = post(named, format, PostKind.PLAYER).items.filterIsInstance<DrawItem.Label>()
            return Pair(labels.first { it.text == "Ann" }.size, labels.first { it.text == last }.size)
        }
        val short: Pair<Double, Double> = sizes("Eve")
        val long: Pair<Double, Double> = sizes("Featherstonehaugh-Cholmondeley")
        assertEquals(true, long.second < short.second)
        assertEquals(short.first / short.second, long.first / long.second, 1e-9)
    }
}
