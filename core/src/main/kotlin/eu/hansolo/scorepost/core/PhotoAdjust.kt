package eu.hansolo.scorepost.core

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Brightness and contrast of a photo as a lookup table for each color channel. Black stays black and white stays
 * white: brightness lifts or lowers the midtones, contrast bends the curve into an S without clipping.
 */
object PhotoAdjust {
    /** [brightness] from -1 to 1, [contrast] from -0.5 to 0.5; 0 changes nothing. */
    fun table(brightness: Double, contrast: Double): IntArray {
        val gamma: Double = 2.0.pow(-brightness.coerceIn(-1.0, 1.0))
        val strength: Double = contrast.coerceIn(-0.5, 0.5)
        return IntArray(256) { value: Int ->
            val lit: Double = (value / 255.0).pow(gamma)
            val curve: Double = lit * lit * (3 - 2 * lit)
            ((lit + 2 * strength * (curve - lit)).coerceIn(0.0, 1.0) * 255).roundToInt()
        }
    }

    /** Changes the first [count] ARGB pixels in place; alpha stays. */
    fun apply(pixels: IntArray, count: Int, table: IntArray) {
        for (index in 0 until count) {
            val pixel: Int = pixels[index]
            pixels[index] = (pixel and 0xFF000000.toInt()) or
                (table[(pixel shr 16) and 0xFF] shl 16) or (table[(pixel shr 8) and 0xFF] shl 8) or table[pixel and 0xFF]
        }
    }
}
