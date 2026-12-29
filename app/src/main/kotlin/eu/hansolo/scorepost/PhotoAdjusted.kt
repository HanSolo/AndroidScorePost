package eu.hansolo.scorepost

import android.graphics.Bitmap
import eu.hansolo.scorepost.core.PhotoAdjust
import eu.hansolo.scorepost.core.PhotoDenoise
import kotlin.math.max
import kotlin.math.min

/** Changed copies of a photo, worked in strips to save memory. */
object PhotoAdjusted {
    private const val STRIP: Int = 128

    fun of(photo: Bitmap, brightness: Double, contrast: Double): Bitmap {
        if (brightness == 0.0 && contrast == 0.0) return photo
        val table: IntArray = PhotoAdjust.table(brightness, contrast)
        val result: Bitmap = Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ARGB_8888)
        val strip = IntArray(photo.width * STRIP)
        for (top in 0 until photo.height step STRIP) {
            val rows: Int = min(STRIP, photo.height - top)
            photo.getPixels(strip, 0, photo.width, 0, top, photo.width, rows)
            PhotoAdjust.apply(strip, photo.width * rows, table)
            result.setPixels(strip, 0, photo.width, 0, top, photo.width, rows)
        }
        return result
    }

    /** null if [active] turned false on the way. */
    fun denoised(photo: Bitmap, strength: Double, active: () -> Boolean): Bitmap? {
        val width: Int = photo.width
        val longest: Int = max(width, photo.height)
        val margin: Int = PhotoDenoise.margin(longest, strength)
        val result: Bitmap = Bitmap.createBitmap(width, photo.height, Bitmap.Config.ARGB_8888)
        val block = IntArray(width * min(photo.height, STRIP + 2 * margin))
        for (top in 0 until photo.height step STRIP) {
            if (!active()) return null
            val from: Int = max(0, top - margin)
            val to: Int = min(photo.height, top + STRIP + margin)
            photo.getPixels(block, 0, width, 0, from, width, to - from)
            PhotoDenoise.apply(block, width, to - from, longest, strength)
            result.setPixels(block, (top - from) * width, width, 0, top, width, min(STRIP, photo.height - top))
        }
        return result
    }
}
