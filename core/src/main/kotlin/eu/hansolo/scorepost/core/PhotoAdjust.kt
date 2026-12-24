package eu.hansolo.scorepost.core

import kotlin.math.roundToInt

/**
 * Brightness and contrast of a photo as a lookup table for each color channel, the same arithmetic as CanvasView.swift:
 * brighter multiplies the light (+1 doubles it), darker mixes in black, contrast stretches around the middle.
 */
object PhotoAdjust {
    /** [brightness] and [contrast] from -1 to 1; 0 changes nothing. */
    fun table(brightness: Double, contrast: Double): IntArray {
        val b: Double = brightness.coerceIn(-1.0, 1.0)
        val gain: Double = if (b >= 0) 1 + b else 1 + 0.7 * b
        val factor: Double = 1 + 0.5 * contrast.coerceIn(-1.0, 1.0)
        return IntArray(256) { value: Int ->
            val lit: Double = (value / 255.0 * gain).coerceAtMost(1.0)
            (((lit - 0.5) * factor + 0.5).coerceIn(0.0, 1.0) * 255).roundToInt()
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
