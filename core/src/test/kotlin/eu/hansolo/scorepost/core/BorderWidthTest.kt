package eu.hansolo.scorepost.core

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class BorderWidthTest {
    private fun library(): Library = Library.empty().addLeague("L", "Test")

    /** Outline setting of a text in relation to its size. */
    private fun fraction(library: Library, wanted: String): Double {
        val post: Post = PostComposer.compose(
            PostRequest(library, library.manifest.leagues.first(), PostKind.HALFTIME, 42, 39, CanvasFormat.PORTRAIT_4X5) { 1.0 }
        ) { text, _, height -> text.length * height * 0.5 }
        val labels: List<DrawItem.Label> = post.items.filterIsInstance<DrawItem.Label>()
        val label: DrawItem.Label = labels.firstOrNull { it.text == wanted } ?: error("labels: " + labels.map { it.text })
        return label.outline / label.size
    }

    @Test
    fun sharedAndOwnWidthMultiplyTheStandardWidth() {
        assertEquals(0.035, fraction(library(), "HALFTIME"), 1e-9)
        val shared: Library = library().setTextFlag("L", PostKind.HALFTIME, "scoreBox", false)
            .setBorderWidth("L", PostKind.HALFTIME, 2.0)
            // The title has no border in the built-in layout
            .setPartLook("L", PostKind.HALFTIME, "title", "border", JsonPrimitive(true))
        assertEquals(0.07, fraction(shared, "HALFTIME"), 1e-9)
        assertEquals(0.07, fraction(shared, "42"), 1e-9)
        val own: Library = shared.setPartLook("L", PostKind.HALFTIME, "title", "borderWidth", JsonPrimitive(0.5))
        assertEquals(0.0175, fraction(own, "HALFTIME"), 1e-9)
        assertEquals(0.035, fraction(shared.setBorderWidth("L", PostKind.HALFTIME, 1.0), "42"), 1e-9)
    }

    @Test
    fun outlinedTextUsesTheSameWidth() {
        val hollow: Library = library().setTextFlag("L", PostKind.HALFTIME, "outline", false)
            .setTextFlag("L", PostKind.HALFTIME, "textOutlined", true)
            .setBorderWidth("L", PostKind.HALFTIME, 1.6)
        assertEquals(0.035 * 1.6, fraction(hollow, "HALFTIME"), 1e-9)
    }
}
