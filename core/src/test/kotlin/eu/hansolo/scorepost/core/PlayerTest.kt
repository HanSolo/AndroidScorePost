package eu.hansolo.scorepost.core

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5

    private fun library(): Library = Library.empty().addLeague("L", "Test")
        .setPlayer("L") { it.copy(firstName = "Ada", lastName = "Lovelace", number = "3",
                                  values = listOf("23", "4", "5", "19", "1", "2")) }

    private fun Library.compose(): Post = PostComposer.compose(
        PostRequest(this, manifest.leagues.first(), PostKind.PLAYER, 0, 0, format) { 1.0 }
    ) { text, _, size -> text.length * size * 0.5 }

    private fun Post.labels(): List<DrawItem.Label> = items.filterIsInstance<DrawItem.Label>()

    @Test
    fun theSamePercentageGivesBothNamesTheSameSize() {
        fun sizes(scale: Double?): Pair<Double, Double> {
            var changed: Library = library().setPlayer("L") { it.copy(lastName = "Eve") }
            if (scale != null) listOf("first", "last").forEach {
                changed = changed.setPartLook("L", PostKind.PLAYER, it, "scale", JsonPrimitive(scale))
            }
            val labels: List<DrawItem.Label> = changed.compose().labels()
            return labels.first { it.text == "Ada" }.size to labels.first { it.text == "Eve" }.size
        }
        val usual: Pair<Double, Double> = sizes(null)
        assertEquals(usual.second * PlayerLayout.FIRST_NAME_RATIO, usual.first, 1e-6)
        val half: Pair<Double, Double> = sizes(0.5)
        assertEquals(half.second, half.first, 1e-6)
        val larger: Pair<Double, Double> = sizes(1.4)
        assertEquals(larger.second, larger.first, 1e-6)
        assertTrue(larger.second > sizes(1.0).second)
    }

    @Test
    fun aNumberAboveFullSizeGrowsAroundItsCenter() {
        fun number(scale: Double): Slot = library()
            .setPartLook("L", PostKind.PLAYER, "number", "scale", JsonPrimitive(scale))
            .compose().slots.first { it.kind == SlotKind.NUMBER }
        val full: Slot = number(1.0)
        val big: Slot = number(3.0)
        assertEquals(full.box.height * 3, big.box.height, 1e-6)
        assertEquals(full.box.midX, big.box.midX, 1e-6)
        assertEquals(full.box.midY, big.box.midY, 1e-6)
        assertEquals(full.fontScale, big.fontScale, 1e-9)
        assertEquals(full.fontScale * 0.5, number(0.5).fontScale, 1e-9)
    }

    @Test
    fun showsTitleNamesNumberAndFourStats() {
        val texts: List<String> = library().compose().labels().map { it.text }
        assertEquals(listOf("PLAYER OF THE MATCH", "3", "Ada", "Lovelace", "23", "PTS", "4", "REB", "5", "AST", "19", "EFF"), texts)
        assertEquals(0.3, library().compose().labels().first { it.text == "3" }.alpha, 0.0)
    }

    @Test
    fun allValuesShareOneSizeForEveryCount() {
        for (count in 0..6) {
            val post: Post = library().setPlayer("L") { it.copy(statCount = count) }.compose()
            assertEquals(count, post.movables.count { it.name.startsWith("stat") })
            val values: List<DrawItem.Label> = post.labels().filter { it.text in listOf("23", "4", "5", "19", "1", "2") }
            assertEquals(count, values.size)
            assertTrue(values.map { it.size }.distinct().size <= 1)
        }
    }

    @Test
    fun editingTheDesignKeepsTheColumnArrangement() {
        val edited: Library = library().setTextNumber("L", PostKind.PLAYER, "textScale", 0.8)
        val league: LeagueEntry = edited.manifest.leagues.first()
        assertEquals(Orientation.VERTICAL_LEFT, edited.layoutSettings(league, PostKind.PLAYER).orientation)
    }

    @Test
    fun partsHaveTheirOwnSettingsAndStatsMoveAsBlocks() {
        val library: Library = library().setPlayerPart("L", "first", "outlined", kotlinx.serialization.json.JsonPrimitive(true))
        assertTrue(library.compose().labels().first { it.text == "Ada" }.hollow)
        assertTrue(!library.compose().labels().first { it.text == "Lovelace" }.hollow)
        val before: List<DrawItem.Label> = library.compose().labels()
        val after: List<DrawItem.Label> = library.setOffset("L", PostKind.PLAYER, format, "stat1", Offset(0.1, 0.0)).compose().labels()
        for (text in listOf("23", "PTS")) {
            assertEquals(before.first { it.text == text }.box.x + 108.0, after.first { it.text == text }.box.x, 0.001)
        }
    }

    @Test
    fun photoLookIsStoredPerKindAndRemovedAgain() {
        val looked: Library = library().setLookFlag("L", PostKind.PLAYER, "photoMono", true)
            .setLookString("L", PostKind.PLAYER, "photoTintHex", "#0057B8")
            .setLookNumber("L", PostKind.PLAYER, "photoTintAmount", 0.4)
        val post: Post = looked.compose()
        assertTrue(post.photoMono)
        assertEquals("#0057B8", post.tintColor)
        assertEquals(0.4, post.tintAmount, 0.0)
        assertTrue(!library().compose().photoMono)
        assertEquals(null, looked.setLookString("L", PostKind.PLAYER, "photoTintHex", null).compose().tintColor)
    }
}
