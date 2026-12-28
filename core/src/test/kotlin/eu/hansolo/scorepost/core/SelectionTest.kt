package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5

    private fun item(name: String, x: Double, y: Double, width: Double = 100.0): Movable =
        Movable(name, false, Box(x, y, width, 50.0), Box(x, y, width, 50.0))

    @Test
    fun aGroupIsSelectedAndToggledAsOne() {
        val groups: ItemGroups = emptyList<List<String>>().grouped(setOf("title", "address"))
        val existing: List<String> = listOf("title", "address", "number")
        assertEquals(setOf("title", "address"), Selection("title").effective(groups, existing))
        val both: Selection = Selection("number").toggled("address", groups)
        assertEquals(setOf("title", "address", "number"), both.effective(groups, existing))
        assertEquals("address", both.primary)
        assertEquals(setOf("number"), both.toggled("title", groups).effective(groups, existing))
    }

    @Test
    fun anItemBelongsToOneGroupAndSmallGroupsGoAway() {
        val first: ItemGroups = emptyList<List<String>>().grouped(setOf("a", "b"))
        val next: ItemGroups = first.grouped(setOf("b", "c"))
        assertEquals(listOf(listOf("b", "c")), next)
        assertEquals(next, itemGroupsOf(next.toJsonText()))
        assertTrue(next.ungrouped(setOf("c")).isEmpty())
        assertTrue(itemGroupsOf("broken").isEmpty())
    }

    @Test
    fun alignLeftMovesEverythingToTheOuterEdge() {
        val items: List<Movable> = listOf(item("a", 100.0, 100.0), item("b", 400.0, 300.0))
        val result: Map<String, Offset> = aligned(items, emptyMap(), AlignEdge.LEFT, format)
        assertEquals(0.0, result.getValue("a").dx, 1e-9)
        assertEquals(-300.0 / format.width, result.getValue("b").dx, 1e-9)
    }

    @Test
    fun distributeKeepsTheEndsAndSpacesTheRestEvenly() {
        val items: List<Movable> = listOf(item("a", 100.0, 100.0), item("b", 220.0, 100.0), item("c", 700.0, 100.0))
        val result: Map<String, Offset> = distributed(items, emptyMap(), true, format)
        assertEquals(0.0, result.getValue("a").dx, 1e-9)
        assertEquals(0.0, result.getValue("c").dx, 1e-9)
        assertEquals(180.0 / format.width, result.getValue("b").dx, 1e-9)
    }

    @Test
    fun severalItemsSnapWithTheFrameAroundThem() {
        // Together from 100 to 500: their middle is 300, the middle of the canvas 540
        val items: List<Movable> = listOf(item("a", 100.0, 100.0), item("b", 400.0, 300.0))
        val result: Dragged = dragged(items, emptyList(), emptyMap(), items[0], Offset(230.0 / format.width, 0.0),
                                      format, null, false)
        assertEquals(240.0 / format.width, result.offsets.getValue("a").dx, 1e-9)
        assertEquals(240.0 / format.width, result.offsets.getValue("b").dx, 1e-9)
    }

    @Test
    fun severalItemsStopTogetherAtTheEdge() {
        val items: List<Movable> = listOf(item("a", 100.0, 100.0), item("b", 600.0, 300.0))
        val result: Dragged = dragged(items, emptyList(), emptyMap(), items[1], Offset(-0.9, 0.0), format, null, false)
        // "a" may only go until its middle is at 5 % of the width
        val limit: Double = 0.05 - 150.0 / format.width
        assertEquals(limit, result.offsets.getValue("a").dx, 1e-9)
        assertEquals(limit, result.offsets.getValue("b").dx, 1e-9)
    }

    @Test
    fun theTitleUnitIsOneForTheReferenceFrame() {
        val slot = Slot(SlotKind.TITLE, Box(0.0, 0.0, 500.0, format.height * 0.05), fontScale = 0.85)
        assertEquals(1.0, titleSizeUnit(listOf(slot), format), 1e-9)
        val gameDay = Slot(SlotKind.TITLE, Box(0.0, 0.0, 500.0, format.height * 0.11), fontScale = 0.9)
        assertEquals(2.329, titleSizeUnit(listOf(gameDay), format), 0.001)
    }
}
