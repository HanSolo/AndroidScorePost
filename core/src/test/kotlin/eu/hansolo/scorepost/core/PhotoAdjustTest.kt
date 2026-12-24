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
    fun brighterDoublesTheLightAndDarkerMixesInBlack() {
        assertEquals(128, PhotoAdjust.table(1.0, 0.0)[64])
        assertEquals(255, PhotoAdjust.table(1.0, 0.0)[200])
        assertEquals(60, PhotoAdjust.table(-1.0, 0.0)[200])
        assertEquals(0, PhotoAdjust.table(1.0, 0.0)[0])
    }

    @Test
    fun contrastWorksAroundTheMiddle() {
        val more: IntArray = PhotoAdjust.table(0.0, 1.0)
        assertTrue(more[64] < 64 && more[192] > 192)
        val less: IntArray = PhotoAdjust.table(0.0, -1.0)
        assertTrue(less[0] > 0 && less[255] < 255)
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
