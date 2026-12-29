package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoSnapTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5

    private fun PhotoTransform.snap(pinched: Boolean): SnappedPhoto = snapped(pinched, 30.0, 2000, 3000, format)

    @Test
    fun theMiddleSnapsOnlyWhenClose() {
        val near: SnappedPhoto = PhotoTransform(1.5, 0.51, 0.6).snap(false)
        assertEquals(0.5, near.transform.centerX, 1e-9)
        assertEquals(0.6, near.transform.centerY, 1e-9)
        assertTrue(near.vertical)
        assertFalse(near.horizontal)
    }

    @Test
    fun theZoomSnapsToFullSizeOnlyWhilePinching() {
        assertEquals(1.0, PhotoTransform(1.02).snap(true).transform.scale, 1e-9)
        assertEquals(1.02, PhotoTransform(1.02).snap(false).transform.scale, 1e-9)
        assertEquals(1.04, PhotoTransform(1.04).snap(true).transform.scale, 1e-9)
    }
}
