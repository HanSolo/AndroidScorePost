package eu.hansolo.scorepost.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Own simple drawings for the symbols iOS takes from SF Symbols (which may only be used on Apple platforms).
 * Coordinates are 0...1; everything is drawn in one color.
 */
object IconArt {
    /** [points] as x0, y0, x1, y1 ...; [width] > 0 strokes a line (closed if [closed]), 0 fills the area. */
    class Stroke(val points: List<Double>, val width: Double, val closed: Boolean)

    /** What the editor offers: iOS symbol name to label. */
    val choices: List<Pair<String, String>> = listOf(
        "calendar" to "Calendar", "clock" to "Clock", "mappin.and.ellipse" to "Map pin",
        "basketball.fill" to "Basketball", "volleyball.fill" to "Volleyball", "soccerball" to "Soccer",
        "hockey.puck.fill" to "Hockey puck", "football.fill" to "Football", "tennisball.fill" to "Tennis / baseball",
        "trophy.fill" to "Trophy", "star.fill" to "Star", "flame.fill" to "Flame", "bolt.fill" to "Bolt",
        "flag.checkered" to "Flag", "heart.fill" to "Heart", "building.2.fill" to "Building"
    )

    private fun line(vararg p: Double, width: Double = 0.08) = Stroke(p.toList(), width, false)
    private fun ring(vararg p: Double, width: Double = 0.08) = Stroke(p.toList(), width, true)
    private fun area(vararg p: Double) = Stroke(p.toList(), 0.0, true)

    private fun arc(cx: Double, cy: Double, r: Double, from: Double, to: Double, steps: Int = 24): DoubleArray =
        DoubleArray((steps + 1) * 2) { i ->
            val angle: Double = (from + (to - from) * (i / 2) / steps) * PI / 180
            if (i % 2 == 0) cx + r * cos(angle) else cy + r * sin(angle)
        }

    private fun circle(cx: Double = 0.5, cy: Double = 0.5, r: Double = 0.44, width: Double = 0.08) =
        ring(*arc(cx, cy, r, 0.0, 360.0, 36), width = width)

    private fun star(): Stroke = area(*DoubleArray(20) { i ->
        val k: Int = i / 2
        val r: Double = if (k % 2 == 0) 0.50 else 0.21
        val angle: Double = (-90 + k * 36) * PI / 180
        if (i % 2 == 0) 0.5 + r * cos(angle) else 0.52 + r * sin(angle)
    })

    fun shapes(name: String): List<Stroke> = when {
        "calendar" in name   -> listOf(ring(0.1, 0.18, 0.9, 0.18, 0.9, 0.92, 0.1, 0.92), area(0.1, 0.18, 0.9, 0.18, 0.9, 0.38, 0.1, 0.38),
                                       line(0.3, 0.06, 0.3, 0.24), line(0.7, 0.06, 0.7, 0.24),
                                       line(0.28, 0.56, 0.4, 0.56), line(0.6, 0.56, 0.72, 0.56), line(0.28, 0.74, 0.4, 0.74))
        "clock" in name || "stopwatch" in name -> listOf(circle(), line(0.5, 0.24, 0.5, 0.5, 0.68, 0.62))
        "mappin" in name || "location" in name -> listOf(ring(*arc(0.5, 0.38, 0.32, 140.0, 400.0), 0.5, 0.94), circle(0.5, 0.38, 0.09))
        "basketball" in name -> listOf(circle(), line(0.5, 0.06, 0.5, 0.94, width = 0.06), line(0.06, 0.5, 0.94, 0.5, width = 0.06),
                                       line(*arc(0.02, 0.5, 0.33, -60.0, 60.0), width = 0.06),
                                       line(*arc(0.98, 0.5, 0.33, 120.0, 240.0), width = 0.06))
        "volleyball" in name -> listOf(circle(), line(*arc(0.95, 0.30, 0.46, 115.0, 205.0), width = 0.06),
                                       line(*arc(0.18, 0.12, 0.46, 5.0, 95.0), width = 0.06),
                                       line(*arc(0.36, 1.06, 0.46, 240.0, 325.0), width = 0.06))
        "soccer" in name     -> listOf(circle(), area(0.5, 0.33, 0.66, 0.45, 0.6, 0.64, 0.4, 0.64, 0.34, 0.45),
                                       line(0.5, 0.33, 0.5, 0.08, width = 0.05), line(0.66, 0.45, 0.91, 0.38, width = 0.05),
                                       line(0.6, 0.64, 0.76, 0.86, width = 0.05), line(0.4, 0.64, 0.24, 0.86, width = 0.05),
                                       line(0.34, 0.45, 0.09, 0.38, width = 0.05))
        "puck" in name || "hockey" in name -> listOf(ring(*DoubleArray(74) { i ->
                                           val a: Double = (i / 2) * 10 * PI / 180
                                           if (i % 2 == 0) 0.5 + 0.44 * cos(a) else 0.40 + 0.17 * sin(a)
                                       }), line(0.06, 0.4, 0.06, 0.64), line(0.94, 0.4, 0.94, 0.64),
                                       line(*DoubleArray(38) { i ->
                                           val a: Double = (i / 2) * 10 * PI / 180
                                           if (i % 2 == 0) 0.5 + 0.44 * cos(a) else 0.64 + 0.17 * sin(a)
                                       }))
        "football" in name || "rugby" in name -> listOf(ring(*arc(0.5, 0.95, 0.67, 228.0, 312.0), *arc(0.5, 0.05, 0.67, 48.0, 132.0)),
                                       line(0.34, 0.5, 0.66, 0.5, width = 0.05), line(0.42, 0.43, 0.42, 0.57, width = 0.05),
                                       line(0.5, 0.43, 0.5, 0.57, width = 0.05), line(0.58, 0.43, 0.58, 0.57, width = 0.05))
        "ball" in name       -> listOf(circle(), line(*arc(0.0, 0.5, 0.4, -55.0, 55.0), width = 0.06),
                                       line(*arc(1.0, 0.5, 0.4, 125.0, 235.0), width = 0.06))
        "trophy" in name || "medal" in name -> listOf(area(0.26, 0.08, 0.74, 0.08, 0.72, 0.42, 0.62, 0.56, 0.38, 0.56, 0.28, 0.42),
                                       line(0.28, 0.16, 0.1, 0.16, 0.14, 0.34, 0.32, 0.44), line(0.72, 0.16, 0.9, 0.16, 0.86, 0.34, 0.68, 0.44),
                                       line(0.5, 0.55, 0.5, 0.82, width = 0.1), area(0.28, 0.80, 0.72, 0.80, 0.76, 0.94, 0.24, 0.94))
        "flame" in name      -> listOf(area(0.52, 0.02, 0.66, 0.26, 0.74, 0.22, 0.86, 0.52, 0.82, 0.78, 0.66, 0.94, 0.42, 0.96,
                                            0.22, 0.84, 0.14, 0.62, 0.22, 0.40, 0.34, 0.52, 0.34, 0.30))
        "bolt" in name       -> listOf(area(0.58, 0.02, 0.18, 0.56, 0.44, 0.56, 0.38, 0.98, 0.82, 0.40, 0.54, 0.40))
        "flag" in name       -> listOf(line(0.16, 0.04, 0.16, 0.96), ring(0.16, 0.12, 0.88, 0.12, 0.88, 0.60, 0.16, 0.60),
                                       area(0.16, 0.12, 0.40, 0.12, 0.40, 0.36, 0.16, 0.36), area(0.64, 0.12, 0.88, 0.12, 0.88, 0.36, 0.64, 0.36),
                                       area(0.40, 0.36, 0.64, 0.36, 0.64, 0.60, 0.40, 0.60))
        "heart" in name      -> listOf(area(*arc(0.29, 0.34, 0.23, 135.0, 340.0), *arc(0.71, 0.34, 0.23, 200.0, 405.0), 0.5, 0.92))
        "building" in name   -> listOf(ring(0.12, 0.92, 0.12, 0.08, 0.58, 0.08, 0.58, 0.92), ring(0.58, 0.38, 0.9, 0.38, 0.9, 0.92, 0.58, 0.92),
                                       line(0.26, 0.26, 0.44, 0.26), line(0.26, 0.46, 0.44, 0.46), line(0.26, 0.66, 0.44, 0.66))
        else                 -> listOf(star())
    }
}
