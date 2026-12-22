package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovingTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5

    private fun Library.compose(): Post = PostComposer.compose(
        PostRequest(this, manifest.leagues.first(), PostKind.HALFTIME, 10, 20, format) { 2.0 }
    ) { text, _, size -> text.length * size * 0.5 }

    private fun library(): Library = Library.empty().addLeague("L", "Test")

    @Test
    fun storedOffsetMovesTheItem() {
        val before: Movable = library().compose().movables.first { it.name == "title" }
        val moved: Library = library().setOffset("L", PostKind.HALFTIME, format, "title", Offset(0.1, -0.2))
        val after: Movable = moved.compose().movables.first { it.name == "title" }
        assertEquals(before.box.midX + 108, after.box.midX, 0.001)
        assertEquals(before.box.midY - 270, after.box.midY, 0.001)
        assertEquals(before.base.midX, after.base.midX, 0.001)
    }

    @Test
    fun resetRemovesOnlyThisKindAndFormat() {
        val library: Library = library()
            .setOffset("L", PostKind.HALFTIME, format, "title", Offset(0.1, 0.1))
            .setOffset("L", PostKind.FINAL, format, "title", Offset(0.1, 0.1))
            .resetOffsets("L", PostKind.HALFTIME, format)
        assertEquals(Offset(), library.offset("L", PostKind.HALFTIME, format, "title"))
        assertEquals(Offset(0.1, 0.1), library.offset("L", PostKind.FINAL, format, "title"))
    }

    @Test
    fun snapsToTheMiddleAndStaysOnTheCanvas() {
        val item = Movable("x", true, Box(0.0, 0.0, 108.0, 135.0), Box(0.0, 0.0, 108.0, 135.0))
        val middle: Snapped = Snapping.snap(item, Offset(0.44, 0.2), emptyList(), format, null)
        assertEquals(0.45, middle.offset.dx, 0.0001)
        assertEquals(listOf(0.5), middle.linesX)
        assertTrue(middle.linesY.isEmpty())
        val outside: Snapped = Snapping.snap(item, Offset(5.0, -5.0), emptyList(), format, null)
        assertEquals(0.9, outside.offset.dx, 0.0001)
        assertEquals(0.0, outside.offset.dy, 0.0001)
    }

    @Test
    fun deletingASponsorTakesItOutOfThePosts() {
        val library: Library = library().addSponsor("s", "Sponsor", "s.png")
            .setLookString("L", PostKind.FINAL, "sponsorID", "S")
        val deleted: Library = library.deleteSponsor("S")
        assertTrue(deleted.manifest.sponsors.isEmpty() && deleted.files.isEmpty())
        assertNull(lookValues(deleted.manifest.leagues.first(), PostKind.FINAL).string("sponsorID"))
    }

    @Test
    fun safeWindowFollowsTheGridCrop() {
        assertEquals(null, CanvasFormat.PORTRAIT_3X4.safeWindow)
        assertEquals(240.0, CanvasFormat.STORY.safeWindow!!.y * 1920, 0.001)
        assertEquals(33.75, CanvasFormat.PORTRAIT_4X5.safeWindow!!.x * 1080, 0.001)
    }

    @Test
    fun edgesSnapToTheSafeZoneOnlyWhileItIsShown() {
        val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5
        val item = Movable("logo", true, Box(200.0, 200.0, 108.0, 100.0), Box(200.0, 200.0, 108.0, 100.0))
        val wanted = Offset((40.0 - 200.0) / 1080, 0.0)
        val shown: Snapped = Snapping.snap(item, wanted, emptyList(), format, null, true)
        assertEquals((33.75 - 200.0) / 1080, shown.offset.dx, 0.00001)
        val hidden: Snapped = Snapping.snap(item, wanted, emptyList(), format, null)
        assertEquals(wanted.dx, hidden.offset.dx, 0.00001)
    }
}
