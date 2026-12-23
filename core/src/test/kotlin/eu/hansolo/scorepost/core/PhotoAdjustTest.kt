package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoAdjustTest {
    @Test
    fun zeroChangesNothing() {
        PhotoAdjust.table(0.0, 0.0).forEachIndexed { value: Int, result: Int -> assertEquals(value, result) }
    }

    @Test
    fun endsStayAndCurvesNeverFall() {
        listOf(-1.0, -0.4, 0.4, 1.0).forEach { brightness: Double ->
            listOf(-0.5, 0.0, 0.5).forEach { contrast: Double ->
                val table: IntArray = PhotoAdjust.table(brightness, contrast)
                assertEquals(0, table[0])
                assertEquals(255, table[255])
                assertTrue((1..255).all { table[it] >= table[it - 1] })
            }
        }
    }

    @Test
    fun brightnessLiftsMidtonesAndContrastSpreadsThem() {
        assertTrue(PhotoAdjust.table(0.5, 0.0)[80] > 100)
        val contrasted: IntArray = PhotoAdjust.table(0.0, 0.5)
        assertTrue(contrasted[64] < 64 && contrasted[192] > 192)
    }

    @Test
    fun keepsAlphaAndAppliesEachChannel() {
        val pixels: IntArray = intArrayOf(0x80402010.toInt(), 0x11223344)
        val inverted: IntArray = IntArray(256) { 255 - it }
        PhotoAdjust.apply(pixels, 1, inverted)
        assertEquals(0x80BFDFEF.toInt(), pixels[0])
        assertEquals(0x11223344, pixels[1])
    }
}
