package eu.hansolo.scorepost.core

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameDayTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5

    private fun library(): Library = Library.empty().addLeague("L", "Test")
        .putTeam("L", "H", "Home", "A", "h.png").putTeam("L", "A", "Away", "B", "a.png").chooseTeams("L", "H", "A")
        .setGameDayDate("L", 1799589600.0)

    private fun Library.compose(): Post = PostComposer.compose(
        PostRequest(this, manifest.leagues.first(), PostKind.GAME_DAY, 0, 0, format) { 1.0 }
    ) { text, _, size -> text.length * size * 0.5 }

    private fun Post.texts(): List<String> = items.filterIsInstance<DrawItem.Label>().map { it.text }

    @Test
    fun showsTitleDateTimeAndVersus() {
        val texts: List<String> = library().compose().texts()
        assertEquals("GAME DAY", texts.first())
        assertTrue("vs" in texts)
        assertEquals("10.01.2027", DateStyle.NUMERIC.format(gameDayTime(library().manifest.leagues.first(), ZoneOffset.UTC)))
    }

    @Test
    fun longAddressGoesOnTwoRows() {
        val texts: List<String> = library()
            .setGameDayString("L", "address", "Sporthalle Carl von Ossietzky Schulzentrum, Bremerhaven")
            .compose().texts()
        assertTrue("Schulzentrum, Bremerhaven" in texts.joinToString("|"))
        assertTrue(texts.none { "Sporthalle" in it && "Bremerhaven" in it })
    }

    @Test
    fun positionsBelongToTheHomeTeam() {
        val moved: Library = library().setOffset("L", PostKind.GAME_DAY, format, "title", Offset(0.0, 0.1))
        assertEquals(Offset(0.0, 0.1), moved.offset("L", PostKind.GAME_DAY, format, "title"))
        assertEquals(Offset(), moved.chooseTeams("L", "A", "H").offset("L", PostKind.GAME_DAY, format, "title"))
    }

    @Test
    fun freeLogosKeepThePositionOfTheGroup() {
        val library: Library = library().setOffset("L", PostKind.GAME_DAY, format, "logoGroup", Offset(0.0, 0.2))
        val before: Double = library.compose().movables.first { it.name == "logoGroup" }.box.y
        val free: Library = library.setFreeLogos("L", true)
        assertEquals(before, free.compose().movables.first { it.name == "homeLogo|H" }.box.y, 0.001)
    }

    @Test
    fun starterLooksApplyAndResetAgain() {
        val plates: Library = library().applyStarterLook("L", StarterLook.PLATES, "#F26B21")
        assertEquals(4, plates.compose().items.filterIsInstance<DrawItem.Plate>().size)
        assertTrue("HOME" in plates.compose().texts())
        assertTrue(plates.resetDesign("L").compose().items.none { it is DrawItem.Plate })
        val clean: Post = library().applyStarterLook("L", StarterLook.CLEAN, "#F26B21").compose()
        assertEquals(2, clean.items.filterIsInstance<DrawItem.Icon>().size)
        assertTrue("DAY" in clean.texts())
    }

    @Test
    fun deletingAnOwnIconTakesItOutOfTheTexts() {
        val id = "11111111-2222-3333-4444-555555555555"
        val library: Library = library().addIcon(id, "Ball", "ball.png")
            .setItemValue("L", "date", "icon", kotlinx.serialization.json.JsonPrimitive("icon:$id"))
        assertEquals("ball.png", library.compose().items.filterIsInstance<DrawItem.Icon>().single().file)

        val deleted: Library = library.deleteIcon(id)
        assertTrue(deleted.manifest.icons.orEmpty().isEmpty())
        assertTrue("ball.png" !in deleted.files)
        assertTrue(deleted.compose().items.none { it is DrawItem.Icon })
    }
}
