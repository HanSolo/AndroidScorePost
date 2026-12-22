package eu.hansolo.scorepost.core

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutEditingTest {
    private val box: List<Double> = listOf(0.1, 0.7, 0.8, 0.2)

    private fun library(): Library = Library.empty().addLeague("L", "Test")
        .addOverlay("O", "Frame", CanvasFormat.SQUARE, Orientation.HORIZONTAL_TOP, box, "o.png")

    private fun Library.league(): LeagueEntry = manifest.leagues.first()
    private fun Library.looks(): String = Base64.getDecoder().decode(league().settings[SettingsRepair.LOOKS]).decodeToString()
    private fun Library.settings(): LayoutSettings = layoutSettings(league(), PostKind.FINAL)

    @Test
    fun editingKeepsUnknownFieldsAndAddsRequiredOnes() {
        val start: Library = library()
        val stored: String = Base64.getEncoder().encodeToString("""{"final":{"fromTheFuture":7}}""".encodeToByteArray())
        val league: LeagueEntry = start.league().copy(settings = mapOf(SettingsRepair.LOOKS to stored))
        val edited: Library = start.copy(manifest = start.manifest.copy(leagues = listOf(league)))
            .setTitle("L", PostKind.FINAL, "END")
        assertTrue(edited.looks().contains("\"fromTheFuture\":7"))
        assertTrue(edited.looks().contains("\"mask\""))
        assertEquals("END", edited.settings().title)
        assertEquals("FINAL", edited.setTitle("L", PostKind.FINAL, "FINAL").settings().title)
    }

    @Test
    fun chosenOverlayBringsFormatAndArrangement() {
        val chosen: Library = library().useOverlay("L", PostKind.FINAL, "O")
        assertEquals(Orientation.HORIZONTAL_TOP, chosen.settings().orientation)
        val post: Post = PostComposer.compose(PostRequest(chosen, chosen.league(), PostKind.FINAL, 1, 2, CanvasFormat.STORY) { 1.0 })
            { text, _, size -> text.length * size * 0.5 }
        assertEquals(CanvasFormat.SQUARE, post.format)
    }

    @Test
    fun editedAndDeletedOverlaysUpdateTheLooks() {
        val chosen: Library = library().useOverlay("L", PostKind.FINAL, "O")
        val renamed: Library = chosen.updateOverlay("O", "New name", CanvasFormat.SQUARE, Orientation.VERTICAL_LEFT, box)
        assertTrue(renamed.looks().contains("New name"))
        val deleted: Library = renamed.deleteOverlay("O")
        assertNull(deleted.settings().overlay)
        assertTrue(deleted.looks().contains("\"builtIn\""))
        assertTrue(deleted.files.isEmpty())
        assertNotNull(chosen.settings().overlay)
    }
}
