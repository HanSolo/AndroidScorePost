package eu.hansolo.scorepost.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A rectangle in canvas pixels, origin top-left. */
data class Box(val x: Double, val y: Double, val width: Double, val height: Double) {
    val right: Double get() = x + width
    val bottom: Double get() = y + height
    val midX: Double get() = x + width / 2
    val midY: Double get() = y + height / 2
    fun moved(dx: Double, dy: Double): Box = copy(x = x + dx, y = y + dy)
    fun inset(dx: Double, dy: Double): Box = Box(x + dx, y + dy, width - 2 * dx, height - 2 * dy)
}

enum class CanvasFormat(val key: String, val width: Int, val height: Int, val label: String) {
    PORTRAIT_4X5("portrait4x5", 1080, 1350, "4:5"),
    PORTRAIT_3X4("portrait3x4", 1080, 1440, "3:4"),
    SQUARE("square", 1080, 1080, "1:1"),
    LANDSCAPE("landscape", 1080, 566, "1.91:1"),
    WIDE_16X9("wide16x9", 1200, 675, "16:9"),
    STORY("story", 1080, 1920, "9:16");

    /**
     * The part of the canvas that stays visible in Instagram's 3:4 profile grid (and clear of the Story and Reel
     * interface on 9:16), as fractions of the canvas, centered. null for 3:4 itself.
     */
    val safeWindow: Box? get() {
        val aspect: Double = width.toDouble() / height
        if (abs(aspect - 0.75) < 0.001) return null
        if (aspect > 0.75) {
            val fraction: Double = 0.75 / aspect
            return Box((1 - fraction) / 2, 0.0, fraction, 1.0)
        }
        val fraction: Double = aspect / 0.75
        return Box(0.0, (1 - fraction) / 2, 1.0, fraction)
    }

    companion object {
        fun of(key: String?): CanvasFormat? = entries.find { it.key == key }
    }
}

enum class Orientation(val key: String) {
    HORIZONTAL("horizontal"), HORIZONTAL_TOP("horizontalTop"), VERTICAL_LEFT("verticalLeft"), VERTICAL_RIGHT("verticalRight");

    val isHorizontal: Boolean get() = this == HORIZONTAL || this == HORIZONTAL_TOP

    companion object {
        fun of(key: String?): Orientation? = entries.find { it.key == key }
    }
}

enum class LogoSize(val rowHeight: Double, val rowWidth: Double, val columnScale: Double) {
    SMALL(0.50, 0.12, 0.6), MEDIUM(0.80, 0.19, 1.0), LARGE(1.00, 0.24, 1.2)
}

/** Zoom and pan of the photo, the same rules as PhotoTransform.swift. */
/** [vertical] and [horizontal]: the middle of the photo sits on that middle line of the canvas. */
data class SnappedPhoto(val transform: PhotoTransform, val vertical: Boolean, val horizontal: Boolean)

data class PhotoTransform(val scale: Double = 1.0, val centerX: Double = 0.5, val centerY: Double = 0.5) {

    fun clamped(photoWidth: Int, photoHeight: Int, format: CanvasFormat): PhotoTransform {
        val zoom: Double = min(max(scale, MIN_SCALE), MAX_SCALE)
        val fill: Double = max(format.width.toDouble() / photoWidth, format.height.toDouble() / photoHeight)
        val halfX: Double = format.width / 2.0 / (photoWidth * fill * zoom)
        val halfY: Double = format.height / 2.0 / (photoHeight * fill * zoom)
        return PhotoTransform(zoom, limit(centerX, halfX), limit(centerY, halfY))
    }

    /** Where the photo is drawn on the canvas. */
    fun frame(photoWidth: Int, photoHeight: Int, format: CanvasFormat): Box {
        val t: PhotoTransform = clamped(photoWidth, photoHeight, format)
        val fill: Double = max(format.width.toDouble() / photoWidth, format.height.toDouble() / photoHeight)
        val width: Double = photoWidth * fill * t.scale
        val height: Double = photoHeight * fill * t.scale
        return Box(format.width / 2.0 - t.centerX * width, format.height / 2.0 - t.centerY * height, width, height)
    }

    /** A pinch or drag; [panX] and [panY] are canvas pixels. */
    fun changed(zoom: Double, panX: Double, panY: Double, photoWidth: Int, photoHeight: Int, format: CanvasFormat): PhotoTransform {
        val zoomed: PhotoTransform = copy(scale = scale * zoom).clamped(photoWidth, photoHeight, format)
        val frame: Box = zoomed.frame(photoWidth, photoHeight, format)
        return zoomed.copy(centerX = zoomed.centerX - panX / frame.width, centerY = zoomed.centerY - panY / frame.height)
            .clamped(photoWidth, photoHeight, format)
    }

    /**
     * The photo while it is moved: its middle catches the middle of the canvas within [reach] canvas pixels, and after
     * a pinch ([pinched]) a zoom within 3 % of the start size goes back to it. Apply it to the unsnapped transform of
     * the gesture, so that the photo can be pulled away again.
     */
    fun snapped(pinched: Boolean, reach: Double, photoWidth: Int, photoHeight: Int, format: CanvasFormat): SnappedPhoto {
        val zoom: Double = if (pinched && abs(scale - 1) < 0.03) 1.0 else scale
        val zoomed: PhotoTransform = copy(scale = zoom).clamped(photoWidth, photoHeight, format)
        val frame: Box = zoomed.frame(photoWidth, photoHeight, format)
        val vertical: Boolean   = abs((0.5 - zoomed.centerX) * frame.width) < reach
        val horizontal: Boolean = abs((0.5 - zoomed.centerY) * frame.height) < reach
        val result: PhotoTransform = zoomed.copy(centerX = if (vertical) 0.5 else zoomed.centerX,
                                                 centerY = if (horizontal) 0.5 else zoomed.centerY)
        return SnappedPhoto(result.clamped(photoWidth, photoHeight, format), vertical, horizontal)
    }

    /**
     * [half] is half the canvas as a fraction of the photo. A photo bigger than the canvas can be moved until one of
     * its edges reaches the middle of the canvas, a smaller one stays completely inside.
     */
    private fun limit(value: Double, half: Double): Double =
        if (half <= 0.5) min(max(value, 0.0), 1.0) else min(max(value, 1 - half), half)

    companion object {
        const val MIN_SCALE: Double = 0.25
        const val MAX_SCALE: Double = 8.0
    }
}
