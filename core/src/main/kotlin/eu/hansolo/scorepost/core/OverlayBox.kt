package eu.hansolo.scorepost.core

import kotlin.math.abs
import kotlin.math.max

/** What the transparency of an overlay says about it. */
data class OverlayAnalysis(val orientation: Orientation, val box: List<Double>)

/** Port of MaskProcessor.swift. [opaque] is the alpha channel on a coarse grid, row 0 on top: alpha >= 128. */
object OverlayBox {
    const val GRID_WIDTH: Int = 270

    /** The format with this aspect ratio (2 % tolerance), null if there is none. */
    fun format(width: Int, height: Int): CanvasFormat? {
        if (height <= 0) return null
        val ratio: Double = width.toDouble() / height
        return CanvasFormat.entries.find { abs(ratio / (it.width.toDouble() / it.height) - 1) < 0.02 }
    }

    /** false if the image would cover the whole photo. */
    fun hasTransparency(opaque: BooleanArray): Boolean = opaque.count { !it } > opaque.size * 0.02

    fun analyze(opaque: BooleanArray, width: Int, height: Int, format: CanvasFormat, forced: Orientation?): OverlayAnalysis {
        var minX: Int = width
        var minY: Int = height
        var maxX: Int = -1
        var maxY: Int = -1
        var sumX = 0.0
        var sumY = 0.0
        var count = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (!opaque[y * width + x]) continue
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                sumX += x
                sumY += y
                count++
            }
        }
        fun fallback(orientation: Orientation) = OverlayAnalysis(orientation, PostComposer.defaultContentBox(format, orientation))
        if (count == 0) return fallback(forced ?: Orientation.HORIZONTAL)

        val by0: Double = minY.toDouble() / height
        val by1: Double = (maxY + 1.0) / height
        val bw: Double = (maxX + 1.0) / width - minX.toDouble() / width
        val bh: Double = by1 - by0
        val cx: Double = sumX / count / width
        val cy: Double = sumY / count / height
        val orientation: Orientation = forced ?: when {
            bh >= 0.85 && bw <= 0.65 -> if (cx < 0.5) Orientation.VERTICAL_LEFT else Orientation.VERTICAL_RIGHT
            cy < 0.5                 -> Orientation.HORIZONTAL_TOP
            else                     -> Orientation.HORIZONTAL
        }

        if (orientation.isHorizontal) {
            // Not a band: there is nothing to detect
            if (bh > 0.6) return fallback(orientation)
            val top: Double = by0 + 0.12 * bh
            return OverlayAnalysis(orientation, listOf(0.05, top, 0.90, by1 - 0.12 * bh - top))
        }
        if (bw > 0.7) return fallback(orientation)
        // How far the opaque column reaches from its edge; a low percentile, so the box also fits narrow spots
        val top = 0.14
        val bottom = 0.87
        val fromLeft: Boolean = orientation == Orientation.VERTICAL_LEFT
        val extents: List<Double> = ((top * height).toInt() until (bottom * height).toInt()).map { row: Int ->
            var n = 0
            while (n < width && opaque[row * width + if (fromLeft) n else width - 1 - n]) n++
            n.toDouble() / width
        }.sorted()
        val low: Double = if (extents.isEmpty()) 0.3 else extents[((extents.size - 1) * 0.2).toInt()]
        val margin = 0.03
        val boxWidth: Double = max(0.12, low - 2 * margin)
        val left: Double = if (fromLeft) margin else 1 - margin - boxWidth
        return OverlayAnalysis(orientation, listOf(left, top, boxWidth, bottom - top))
    }
}
