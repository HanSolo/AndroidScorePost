package eu.hansolo.scorepost.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class GradientColorTest {
    private fun library(): Library = Library.empty().addLeague("L", "Test")

    private fun gradients(library: Library, kind: PostKind): List<DrawItem.Gradient> =
        PostComposer.compose(
            PostRequest(library, library.manifest.leagues.first(), kind, 42, 39, CanvasFormat.PORTRAIT_4X5) { 1.0 }
        ) { text, _, size -> text.length * size * 0.5 }.items.filterIsInstance<DrawItem.Gradient>()

    private fun look(library: Library, key: String): String? =
        ((decodeLooks(library.manifest.leagues.first())[PostKind.HALFTIME.key] as? JsonObject)?.get(key) as? JsonPrimitive)?.content

    @Test
    fun theLastColorStaysWhileSwitchedOff() {
        val off: Library = library().setLookString("L", PostKind.HALFTIME, "overlayHex", "#112233")
            .setLookString("L", PostKind.HALFTIME, "overlayHex", null)
        assertEquals(null, look(off, "overlayHex"))
        assertEquals("#112233", look(off, "overlayLastHex"))
    }

    @Test
    fun withoutOverlayOnlyAColoredGradientIsDrawn() {
        for (kind in listOf(PostKind.HALFTIME, PostKind.GAME_DAY)) {
            val none: Library = library().useNoOverlay("L", kind)
            assertEquals(0, gradients(none, kind).size)
            val colored: List<DrawItem.Gradient> = gradients(none.setLookString("L", kind, "overlayHex", "#112233"), kind)
            assertEquals("#112233", colored.single().color)
            assertEquals(0, colored.single().plates.size)
        }
    }
}
