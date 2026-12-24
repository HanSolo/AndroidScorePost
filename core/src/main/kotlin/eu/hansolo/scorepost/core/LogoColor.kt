package eu.hansolo.scorepost.core

import kotlin.math.min
import kotlin.math.roundToInt

/** The most striking color of a team logo, the same arithmetic as LogoColor.swift. */
object LogoColor {
    /** "#RRGGBB" of the dominant saturated color of ARGB [pixels], null for black, white and gray logos. */
    fun dominantHex(pixels: IntArray): String? {
        val weight = DoubleArray(12)
        val reds = DoubleArray(12)
        val greens = DoubleArray(12)
        val blues = DoubleArray(12)
        for (pixel in pixels) {
            if ((pixel ushr 24) < 128) continue
            val r: Double = ((pixel shr 16) and 0xFF) / 255.0
            val g: Double = ((pixel shr 8) and 0xFF) / 255.0
            val b: Double = (pixel and 0xFF) / 255.0
            val high: Double = maxOf(r, g, b)
            val delta: Double = high - minOf(r, g, b)
            if (high < 0.18 || delta < 0.2) continue
            var hue: Double = when (high) {
                r    -> (g - b) / delta
                g    -> 2 + (b - r) / delta
                else -> 4 + (r - g) / delta
            } / 6
            if (hue < 0) hue += 1
            val bucket: Int = min(11, (hue * 12).toInt())
            val w: Double = delta / high * high
            weight[bucket] += w
            reds[bucket] += r * w
            greens[bucket] += g * w
            blues[bucket] += b * w
        }
        var best = 0
        for (i in 1 until 12) if (weight[i] > weight[best]) best = i
        if (weight[best] <= 0) return null
        fun channel(sum: DoubleArray): Int = (sum[best] / weight[best] * 255).roundToInt().coerceIn(0, 255)
        return "#%02X%02X%02X".format(channel(reds), channel(greens), channel(blues))
    }
}
