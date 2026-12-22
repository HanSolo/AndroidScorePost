package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignEditingTest {
    private fun library(): Library = Library.empty().addLeague("L", "Test")
    private fun Library.values(): LookValues = lookValues(manifest.leagues.first(), PostKind.HALFTIME)
    private fun Library.compose(): Post = PostComposer.compose(
        PostRequest(this, manifest.leagues.first(), PostKind.HALFTIME, 10, 20, CanvasFormat.PORTRAIT_4X5) { 1.0 }
    ) { text, _, size -> text.length * size * 0.5 }

    @Test
    fun textFieldsKeepTheRequiredOnes() {
        val edited: Library = library().setTextString("L", PostKind.HALFTIME, "fontName", "Anton-Regular")
        assertEquals("Anton-Regular", edited.values().text.string("fontName"))
        assertEquals("#FFFFFF", edited.values().text.string("fillHex"))
        assertEquals(1.0, edited.values().text.number("scoreScale")!!, 0.0)
        assertNull(edited.setTextString("L", PostKind.HALFTIME, "fontName", null).values().text.string("fontName"))
    }

    @Test
    fun scoreBoxIsDrawnInTheChosenColor() {
        val post: Post = library()
            .setTextFlag("L", PostKind.HALFTIME, "scoreBox", true)
            .setTextString("L", PostKind.HALFTIME, "scoreBoxHex", "#102030")
            .compose()
        assertEquals(2, post.items.filterIsInstance<DrawItem.Fill>().count { it.color == "#102030" })
    }

    @Test
    fun logosCanBeSwitchedOff() {
        val post: Post = library().setLookFlag("L", PostKind.HALFTIME, "showLogos", false).compose()
        assertTrue(post.slots.none { it.kind == SlotKind.HOME_LOGO })
    }

    @Test
    fun fontWithTheSameFileNameIsReplaced() {
        val twice: Library = library().addFont("a.ttf", "1.ttf").addFont("a.ttf", "2.ttf")
        assertEquals(1, twice.manifest.fonts.size)
        assertEquals(listOf("2.ttf"), twice.files)
    }
}
