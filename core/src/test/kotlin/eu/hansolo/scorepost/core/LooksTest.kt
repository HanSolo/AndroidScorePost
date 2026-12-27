package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saved looks, copying a style and undo. */
class LooksTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5

    private fun library(): Library = Library.empty().addLeague("L", "Test")

    private fun Library.text(kind: PostKind): LookValues = lookValues(manifest.leagues.first(), kind).text

    @Test
    fun aSavedLookBringsBackColorsAndPositionsButKeepsTitleAndSponsor() {
        val styled: Library = library().setTextString("L", PostKind.FINAL, "fillHex", "#112233")
            .setTitle("L", PostKind.FINAL, "OLD").setOffset("L", PostKind.FINAL, format, "title", Offset(0.1, 0.2))
        val saved: SavedLook = checkNotNull(styled.captureLook("L", PostKind.FINAL, "Dark", "1"))
        val changed: Library = styled.setTextString("L", PostKind.FINAL, "fillHex", "#FFFFFF")
            .setTitle("L", PostKind.FINAL, "NEW").resetOffsets("L", PostKind.FINAL, format)
            .setLookString("L", PostKind.FINAL, "sponsorID", "S")
        val applied: Library = changed.applySavedLook("L", saved)
        assertEquals("#112233", applied.text(PostKind.FINAL).string("fillHex"))
        assertEquals(0.1, applied.offset("L", PostKind.FINAL, format, "title").dx, 0.0001)
        assertEquals("NEW", lookValues(applied.manifest.leagues.first(), PostKind.FINAL).string("title"))
        assertEquals("S", lookValues(applied.manifest.leagues.first(), PostKind.FINAL).string("sponsorID"))
    }

    @Test
    fun aGameDayLookKeepsTheAddressAndRestoresTheDesign() {
        val styled: Library = library().setGameDayFlag("L", "logosVertical", true).setGameDayString("L", "address", "Old hall")
        val saved: SavedLook = checkNotNull(styled.captureLook("L", PostKind.GAME_DAY, "Stacked", "1"))
        val changed: Library = styled.setGameDayFlag("L", "logosVertical", false).setGameDayString("L", "address", "New hall")
        val settings: GameDaySettings = gameDaySettings(changed.applySavedLook("L", saved).manifest.leagues.first())
        assertTrue(settings.logosVertical)
        assertEquals("New hall", settings.address)
    }

    @Test
    fun savedLooksSurviveStoringAndBrokenEntriesAreLeftOut() {
        val saved: SavedLook = checkNotNull(library().captureLook("L", PostKind.PLAYER, "Blue", "7"))
        assertEquals(listOf(saved), savedLooksOf(listOf(saved).toJsonText()))
        assertTrue(savedLooksOf("[{\"name\":\"x\"}]").isEmpty())
        assertTrue(savedLooksOf("nonsense").isEmpty())
    }

    @Test
    fun copyingAStyleTakesTheTextSettingsOnly() {
        val styled: Library = library().setTextString("L", PostKind.FINAL, "fillHex", "#112233")
            .setTitle("L", PostKind.FINAL, "WON")
        val copied: Library = styled.copyStyle("L", PostKind.FINAL, PostKind.PLAYER)
        assertEquals("#112233", copied.text(PostKind.PLAYER).string("fillHex"))
        assertNull(lookValues(copied.manifest.leagues.first(), PostKind.PLAYER).string("title"))
        assertEquals(Orientation.VERTICAL_LEFT,
                     copied.layoutSettings(copied.manifest.leagues.first(), PostKind.PLAYER).orientation)
    }

    @Test
    fun quickChangesAreOneUndoStep() {
        val history = StyleHistory()
        var current: Library = library()
        fun change(color: String, now: Long) {
            history.note("L", current.styleSnapshot("L"), now)
            current = current.setTextString("L", PostKind.FINAL, "fillHex", color)
        }
        val start: StyleSnapshot = current.styleSnapshot("L")
        change("#000001", 1000)
        change("#000002", 1200)
        change("#000003", 5000)
        assertTrue(history.canUndo("L"))
        assertFalse(history.canUndo("other"))
        current = current.restoreStyle("L", checkNotNull(history.undo("L", current.styleSnapshot("L"))))
        assertEquals("#000002", current.text(PostKind.FINAL).string("fillHex"))
        current = current.restoreStyle("L", checkNotNull(history.undo("L", current.styleSnapshot("L"))))
        assertEquals(start, current.styleSnapshot("L"))
        assertNull(history.undo("L", current.styleSnapshot("L")))
        val again: StyleSnapshot? = history.redo("L", current.styleSnapshot("L"))
        assertNotNull(again)
        current = current.restoreStyle("L", checkNotNull(again))
        assertEquals("#000002", current.text(PostKind.FINAL).string("fillHex"))
        change("#000009", 9000)
        assertFalse(history.canRedo("L"))
    }
}
