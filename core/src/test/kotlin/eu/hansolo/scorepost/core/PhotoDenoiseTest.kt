package eu.hansolo.scorepost.core

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PhotoDenoiseTest {
    private val size: Int = 96

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Left half dark, right half bright, with noise in every channel. */
    private fun noisy(): IntArray {
        val random = Random(1)
        return IntArray(size * size) { i: Int ->
            val base: Int = if (i % size < size / 2) 60 else 190
            fun value(): Int = base + (random.nextGaussian() * 8).toInt()
            argb(value(), value(), value())
        }
    }

    private fun spread(pixels: IntArray, shift: Int): Double {
        val values: List<Int> = (20 until 76).flatMap { row: Int -> (8 until 36).map { (pixels[row * size + it] shr shift) and 0xFF } }
        val mean: Double = values.average()
        return values.sumOf { abs(it - mean) } / values.size
    }

    @Test
    fun noiseGoesAndTheEdgeStays() {
        val before: IntArray = noisy()
        val after: IntArray = before.copyOf().also { PhotoDenoise.apply(it, size, size, 3200, 1.0) }
        assertTrue(spread(after, 16) < spread(before, 16) * 0.5)
        val left: Int = (after[48 * size + size / 2 - 1] shr 8) and 0xFF
        val right: Int = (after[48 * size + size / 2] shr 8) and 0xFF
        assertTrue(right - left > 100)
    }

    @Test
    fun zeroStrengthChangesNothing() {
        val before: IntArray = noisy()
        val after: IntArray = before.copyOf().also { PhotoDenoise.apply(it, size, size, 3200, 0.0) }
        assertTrue(before.contentEquals(after))
    }

    @Test
    fun stripsWithMarginGiveTheSameResultAsTheWholePhoto() {
        val whole: IntArray = noisy().also { PhotoDenoise.apply(it, size, size, 3200, 0.5) }
        val source: IntArray = noisy()
        val margin: Int = PhotoDenoise.margin(3200, 0.5)
        val top = 40
        val rows = 16
        val from: Int = maxOf(0, top - margin)
        val to: Int = minOf(size, top + rows + margin)
        val block: IntArray = source.copyOfRange(from * size, to * size)
        PhotoDenoise.apply(block, size, to - from, 3200, 0.5)
        for (i in 0 until rows * size) {
            val expected: Int = whole[top * size + i]
            val actual: Int = block[(top - from) * size + i]
            for (shift in listOf(0, 8, 16)) {
                assertEquals(((expected shr shift) and 0xFF).toDouble(), ((actual shr shift) and 0xFF).toDouble(), 1.0)
            }
        }
    }

    @Test
    fun theStrengthIsKeptInTheLook() {
        val library: Library = Library.empty().addLeague("L", "Test")
        fun post(changed: Library): Post = PostComposer.compose(
            PostRequest(changed, changed.manifest.leagues.first(), PostKind.HALFTIME, 0, 0, CanvasFormat.PORTRAIT_4X5) { 1.0 }
        ) { text, _, height -> text.length * height * 0.5 }
        assertEquals(0.0, post(library).denoise, 0.0)
        val on: Library = library.setPhotoAdjust("L", PostKind.HALFTIME, "photoDenoise", 0.6)
        assertEquals(0.6, post(on).denoise, 1e-9)
        assertEquals(0.0, post(on.setPhotoAdjust("L", PostKind.HALFTIME, "photoDenoise", 0.0)).denoise, 0.0)
    }
}
