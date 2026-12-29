package eu.hansolo.scorepost.core

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Noise reduction for high-ISO photos, in the two steps of PhotoDenoise.swift:
 * 1. Color noise: the colors are blurred, the brightness of every pixel is kept.
 * 2. Brightness noise: an edge preserving filter (a small bilateral filter in place of Core Image's noise reduction).
 * Works on a block of ARGB pixels, so a large photo can be done in strips with [margin] extra rows on both sides.
 */
object PhotoDenoise {
    private const val WINDOW: Int = 2
    /** Effect at slider 100 %, as on iOS: above this faces, hair and jersey print looked smoothed. */
    private const val MAX_EFFECT: Double = 0.6

    /** The strength the filters work with for a slider value of 0...1. */
    private fun effect(slider: Double): Double = slider.coerceIn(0.0, 1.0) * MAX_EFFECT

    private fun boxRadius(longest: Int, strength: Double): Int {
        // Three box blurs come close to the Gaussian blur of iOS
        val sigma: Double = longest * 0.0025 * effect(strength)
        return ((sqrt(4 * sigma * sigma + 1) - 1) / 2).roundToInt()
    }

    /** Rows around a block that change its result. [longest] is the long side of the whole photo. */
    fun margin(longest: Int, strength: Double): Int = 3 * boxRadius(longest, strength) + WINDOW

    /** Changes the first [width] * [height] pixels in place; alpha stays. */
    fun apply(pixels: IntArray, width: Int, height: Int, longest: Int, strength: Double) {
        if (strength <= 0.004 || width <= 0 || height <= 0) return
        val amount: Double = effect(strength)
        val count: Int = width * height

        // 1. Brightness, and the two color differences that are blurred
        val luma = FloatArray(count)
        val red  = FloatArray(count)
        val blue = FloatArray(count)
        for (i in 0 until count) {
            val pixel: Int = pixels[i]
            val r: Int = (pixel shr 16) and 0xFF
            val g: Int = (pixel shr 8) and 0xFF
            val b: Int = pixel and 0xFF
            val y: Float = 0.3f * r + 0.59f * g + 0.11f * b
            luma[i] = y
            red[i]  = r - y
            blue[i] = b - y
        }
        val radius: Int = boxRadius(longest, strength)
        if (radius > 0) {
            val spare = FloatArray(count)
            for (plane in listOf(red, blue)) {
                repeat(3) {
                    boxRows(plane, spare, width, height, radius)
                    boxColumns(spare, plane, width, height, radius)
                }
            }
        }

        // 2. Smooth the brightness where neighbors differ only as much as noise does
        val sigma: Double = (0.004 + 0.04 * amount) * 255 * 1.5
        val similar = FloatArray(256) { d: Int -> exp(-(d * d) / (2 * sigma * sigma)).toFloat() }
        val size: Int = 2 * WINDOW + 1
        val near = FloatArray(size * size) { i: Int ->
            val dx: Int = i % size - WINDOW
            val dy: Int = i / size - WINDOW
            exp(-(dx * dx + dy * dy) / 8.0).toFloat()
        }
        IntStream.range(0, height).parallel().forEach { row: Int ->
            for (column in 0 until width) {
                val at: Int = row * width + column
                val own: Float = luma[at]
                var sum = 0f
                var weights = 0f
                for (dy in -WINDOW..WINDOW) {
                    val line: Int = (row + dy).coerceIn(0, height - 1) * width
                    for (dx in -WINDOW..WINDOW) {
                        val value: Float = luma[line + (column + dx).coerceIn(0, width - 1)]
                        val weight: Float = near[(dy + WINDOW) * size + dx + WINDOW] *
                                            similar[abs(value - own).toInt().coerceAtMost(255)]
                        sum += weight * value
                        weights += weight
                    }
                }
                val y: Float = sum / weights
                val r: Float = y + red[at]
                val b: Float = y + blue[at]
                val g: Float = (y - 0.3f * r - 0.11f * b) / 0.59f
                pixels[at] = (pixels[at] and 0xFF000000.toInt()) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
            }
        }
    }

    private fun byte(value: Float): Int = (value + 0.5f).toInt().coerceIn(0, 255)

    private fun boxRows(from: FloatArray, to: FloatArray, width: Int, height: Int, radius: Int) {
        IntStream.range(0, height).parallel().forEach { row: Int ->
            val start: Int = row * width
            var sum = 0f
            for (i in -radius..radius) sum += from[start + i.coerceIn(0, width - 1)]
            for (x in 0 until width) {
                to[start + x] = sum / (2 * radius + 1)
                sum += from[start + (x + radius + 1).coerceAtMost(width - 1)] - from[start + (x - radius).coerceAtLeast(0)]
            }
        }
    }

    private fun boxColumns(from: FloatArray, to: FloatArray, width: Int, height: Int, radius: Int) {
        IntStream.range(0, width).parallel().forEach { x: Int ->
            var sum = 0f
            for (i in -radius..radius) sum += from[i.coerceIn(0, height - 1) * width + x]
            for (row in 0 until height) {
                to[row * width + x] = sum / (2 * radius + 1)
                sum += from[(row + radius + 1).coerceAtMost(height - 1) * width + x] -
                       from[(row - radius).coerceAtLeast(0) * width + x]
            }
        }
    }
}
