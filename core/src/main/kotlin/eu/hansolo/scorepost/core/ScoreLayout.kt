package eu.hansolo.scorepost.core

import kotlin.math.max
import kotlin.math.min

/** Halftime and final: port of the layout engine in SampleTemplates.swift. All numbers are taken 1:1. */

enum class SlotKind { HOME_LOGO, AWAY_LOGO, HOME_SCORE, AWAY_SCORE, TITLE, VERSUS, SEPARATOR, SPONSOR, SPONSOR2,
                      DATE, TIME, ADDRESS, HOME_NAME, AWAY_NAME, TEXT1, TEXT2, TEXT3, TEXT4, TEXT5,
                      FIRST_NAME, LAST_NAME, NUMBER, VAL1, VAL2, VAL3, VAL4, VAL5, VAL6, LAB1, LAB2, LAB3, LAB4, LAB5, LAB6 }

data class Slot(val kind: SlotKind, val box: Box, val fontScale: Double = 0.9, val outlined: Boolean = true)

internal data class LayoutOptions(val separator: Boolean, val logos: LogoSize?, val showTitle: Boolean, val logosAbove: Boolean)

internal object ScoreLayout {

    private fun band(f: CanvasFormat, atTop: Boolean, stacked: Boolean): Pair<Double, Double> {
        val width: Double = f.width.toDouble()
        val height: Double = f.height.toDouble()
        val bandHeight: Double = if (stacked) min(height * 0.42, width * 0.52) else min(height * 0.30, width * 0.38)
        return Pair(if (atTop) height * 0.04 else height - bandHeight - height * 0.04, bandHeight)
    }

    fun defaultBox(f: CanvasFormat, orientation: Orientation, stacked: Boolean): Box {
        val w: Double = f.width.toDouble()
        val h: Double = f.height.toDouble()
        return when (orientation) {
            Orientation.HORIZONTAL -> band(f, false, stacked).let { (top, height) -> Box(w * 0.06, top + height * 0.10, w * 0.88, height * 0.90) }
            Orientation.HORIZONTAL_TOP -> band(f, true, stacked).let { (top, height) -> Box(w * 0.06, top, w * 0.88, height * 0.90) }
            Orientation.VERTICAL_LEFT -> Box(w * 0.04, h * 0.12, w * 0.26, h * 0.76)
            Orientation.VERTICAL_RIGHT -> Box(w * 0.70, h * 0.12, w * 0.26, h * 0.76)
        }
    }

    /** [custom] is the content box of an imported overlay. */
    fun slots(f: CanvasFormat, orientation: Orientation, custom: Box?, options: LayoutOptions): List<Slot> {
        val stacked: Boolean = orientation.isHorizontal && options.logosAbove && options.logos != null
        val b: Box = custom ?: defaultBox(f, orientation, stacked)
        val slots: MutableList<Slot> = when {
            stacked                  -> stacked(b, options)
            orientation.isHorizontal -> row(b, f, options)
            else                     -> column(b, f, options)
        }
        val score: Slot = slots.first { it.kind == SlotKind.HOME_SCORE }
        if (options.showTitle) {
            val margin: Double = f.width * 0.06
            var x: Double = if (custom == null) margin else b.x
            var width: Double = if (custom == null) f.width - 2 * margin else b.width
            var height: Double = f.height * 0.05
            val y: Double
            when (orientation) {
                Orientation.HORIZONTAL -> {
                    height = min(f.height * 0.06, band(f, false, stacked).second * 0.30)
                    val logo: Slot? = slots.find { it.kind == SlotKind.HOME_LOGO }
                    y = if (stacked && logo != null) logo.box.y - f.width * 0.012 - height
                        else score.box.y + score.box.height * 0.12 - f.width * 0.006 - height
                }
                Orientation.HORIZONTAL_TOP -> {
                    height = min(f.height * 0.06, band(f, true, stacked).second * 0.30)
                    y = score.box.bottom - score.box.height * 0.12 + f.width * 0.006
                }
                Orientation.VERTICAL_LEFT, Orientation.VERTICAL_RIGHT -> {
                    x = b.x
                    width = b.width
                    y = max(0.0, b.y - height - f.height * 0.005)
                }
            }
            slots.add(0, Slot(SlotKind.TITLE, Box(x, y, width, height), fontScale = 0.85, outlined = false))
        }
        return slots
    }

    private fun row(b: Box, f: CanvasFormat, options: LayoutOptions): MutableList<Slot> {
        var logo = 0.0
        var gap = 0.0
        options.logos?.let { logo = min(b.height * it.rowHeight, b.width * it.rowWidth); gap = b.width * 0.05 }
        val separatorGap: Double = if (options.separator) b.width * 0.03 else 0.0
        val scoreWidth: Double = max(1.0, (b.width - 2 * logo - 2 * gap - separatorGap) / 2)
        val scoreHeight: Double = b.height * 0.89
        val cy: Double = b.midY
        val slots: MutableList<Slot> = mutableListOf()
        if (options.logos != null) slots.add(Slot(SlotKind.HOME_LOGO, Box(b.x, cy - logo / 2, logo, logo)))
        slots.add(Slot(SlotKind.HOME_SCORE, Box(b.x + logo + gap, cy - scoreHeight / 2, scoreWidth, scoreHeight)))
        slots.add(Slot(SlotKind.AWAY_SCORE, Box(b.right - logo - gap - scoreWidth, cy - scoreHeight / 2, scoreWidth, scoreHeight)))
        if (options.logos != null) slots.add(Slot(SlotKind.AWAY_LOGO, Box(b.right - logo, cy - logo / 2, logo, logo)))
        if (options.separator) {
            val t: Double = max(2.0, f.width * 0.004)
            slots.add(Slot(SlotKind.SEPARATOR, Box(b.midX - t / 2, cy - scoreHeight * 0.30, t, scoreHeight * 0.60), outlined = false))
        }
        return slots
    }

    private fun stacked(b: Box, options: LayoutOptions): MutableList<Slot> {
        val preset: LogoSize = options.logos ?: LogoSize.MEDIUM
        val vsWidth: Double = b.width * 0.12
        val column: Double = (b.width - vsWidth) / 2
        val gap: Double = b.height * 0.04
        val logo: Double = min(b.height * 0.40 * preset.columnScale, column * 0.80)
        val scoreHeight: Double = max(1.0, b.height - logo - gap)
        val awayX: Double = b.right - column
        val scoreY: Double = b.y + logo + gap
        val slots: MutableList<Slot> = mutableListOf(
            Slot(SlotKind.HOME_LOGO, Box(b.x + (column - logo) / 2, b.y, logo, logo)),
            Slot(SlotKind.HOME_SCORE, Box(b.x, scoreY, column, scoreHeight)),
            Slot(SlotKind.AWAY_SCORE, Box(awayX, scoreY, column, scoreHeight)),
            Slot(SlotKind.AWAY_LOGO, Box(awayX + (column - logo) / 2, b.y, logo, logo))
        )
        if (options.separator) {
            slots.add(Slot(SlotKind.VERSUS, Box(b.midX - vsWidth / 2, scoreY + scoreHeight * 0.30, vsWidth, scoreHeight * 0.40), fontScale = 0.85))
        }
        return slots
    }

    private fun column(b: Box, f: CanvasFormat, options: LayoutOptions): MutableList<Slot> {
        val gap: Double = b.height * 0.03
        var logo = 0.0
        var gaps = 1.0
        options.logos?.let { logo = min(b.width * 0.78, b.height * 0.20 * it.columnScale); gaps = 3.0 }
        val scoreHeight: Double = max(1.0, (b.height - 2 * logo - gaps * gap) / 2)
        val slots: MutableList<Slot> = mutableListOf()
        var y: Double = b.y
        if (options.logos != null) {
            slots.add(Slot(SlotKind.HOME_LOGO, Box(b.midX - logo / 2, y, logo, logo)))
            y += logo + gap
        }
        slots.add(Slot(SlotKind.HOME_SCORE, Box(b.x, y, b.width, scoreHeight)))
        val homeBottom: Double = y + scoreHeight
        y += scoreHeight + gap
        slots.add(Slot(SlotKind.AWAY_SCORE, Box(b.x, y, b.width, scoreHeight)))
        y += scoreHeight + gap
        if (options.logos != null) slots.add(Slot(SlotKind.AWAY_LOGO, Box(b.midX - logo / 2, y, logo, logo)))
        if (options.separator) {
            val t: Double = max(2.0, f.width * 0.004)
            slots.add(Slot(SlotKind.SEPARATOR, Box(b.x + b.width * 0.20, homeBottom + gap / 2 - t / 2, b.width * 0.60, t), outlined = false))
        }
        return slots
    }

    /** The sponsor logo: a corner the score layout leaves free. */
    fun sponsor(f: CanvasFormat, orientation: Orientation, aspect: Double, scale: Double, second: Boolean): Slot {
        val margin: Double = f.width * 0.04
        val ratio: Double = max(aspect, 0.05)
        var w: Double = f.width * scale
        var h: Double = w / ratio
        val maxHeight: Double = f.height * 0.35
        if (h > maxHeight) { h = maxHeight; w = h * ratio }
        var top: Boolean = orientation != Orientation.HORIZONTAL_TOP
        var right: Boolean = orientation != Orientation.VERTICAL_RIGHT
        if (second) {
            if (orientation.isHorizontal) right = !right else top = !top
        }
        val x: Double = if (right) f.width - margin - w else margin
        val y: Double = if (top) margin else f.height - margin - h
        return Slot(if (second) SlotKind.SPONSOR2 else SlotKind.SPONSOR, Box(x, y, w, h), outlined = false)
    }
}
