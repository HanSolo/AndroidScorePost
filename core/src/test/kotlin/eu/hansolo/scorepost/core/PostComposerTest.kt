package eu.hansolo.scorepost.core

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PostComposerTest {
    /** Every character is half as wide as the font size. */
    private val measurer = TextMeasurer { text, _, size -> text.length * size * 0.5 }

    private fun compose(kind: PostKind, looks: String? = null, offsets: String? = null): Post {
        var library: Library = Library.empty().addLeague("L", "Test")
        val settings: MutableMap<String, String> = mutableMapOf()
        looks?.let { settings[SettingsRepair.LOOKS] = Base64.getEncoder().encodeToString(it.encodeToByteArray()) }
        offsets?.let { settings[SettingsRepair.TEXT_OFFSETS] = Base64.getEncoder().encodeToString(it.encodeToByteArray()) }
        val league: LeagueEntry = library.manifest.leagues.first().copy(settings = settings)
        library = library.copy(manifest = library.manifest.copy(leagues = listOf(league)))
        return PostComposer.compose(PostRequest(library, league, kind, 8, 108, CanvasFormat.PORTRAIT_4X5) { 1.0 }, measurer)
    }

    private fun Post.slot(kind: SlotKind): Slot = slots.first { it.kind == kind }

    @Test
    fun bothScoresShareOneSize() {
        val sizes: List<Double> = compose(PostKind.FINAL).items.filterIsInstance<DrawItem.Label>()
            .filter { it.text == "8" || it.text == "108" }.map { it.size }
        assertEquals(2, sizes.size)
        assertEquals(sizes[0], sizes[1], 0.0001)
    }

    @Test
    fun builtInLayoutHasGradientAndTitle() {
        val post: Post = compose(PostKind.HALFTIME)
        assertTrue(post.items.first() is DrawItem.Gradient)
        assertTrue(post.items.filterIsInstance<DrawItem.Label>().any { it.text == "HALFTIME" })
    }

    @Test
    fun savedOffsetMovesTheScoreAndIsClamped() {
        val base: Box = compose(PostKind.FINAL).slot(SlotKind.HOME_SCORE).box
        val moved: Box = compose(PostKind.FINAL,
            offsets = """{"final|portrait4x5|homeScore|horizontal":{"dx":0.1,"dy":-9}}""").slot(SlotKind.HOME_SCORE).box
        assertEquals(base.x + 108.0, moved.x, 0.001)
        assertEquals(0.03 * 1350, moved.midY, 0.001)
    }

    @Test
    fun photoCoversTheCanvasAndCannotBeDraggedAway() {
        val start = PhotoTransform()
        val frame: Box = start.changed(1.0, 5000.0, 5000.0, 2000, 3000, CanvasFormat.PORTRAIT_4X5)
            .frame(2000, 3000, CanvasFormat.PORTRAIT_4X5)
        assertEquals(0.0, frame.x, 0.001)
        assertEquals(0.0, frame.y, 0.001)
        assertEquals(1080.0, frame.width, 0.001)
    }
}
