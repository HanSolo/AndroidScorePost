package eu.hansolo.scorepost

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import eu.hansolo.scorepost.core.Box
import eu.hansolo.scorepost.core.DrawItem
import eu.hansolo.scorepost.core.IconArt
import eu.hansolo.scorepost.core.PhotoTransform
import eu.hansolo.scorepost.core.Post
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A post together with everything needed to draw it. */
class Scene(val post: Post, val images: Map<String, Bitmap>, val photo: Bitmap?, val backdrop: Bitmap?, val fonts: Fonts,
            /** Set while [photo] still lacks its noise reduction: calculates the finished photo, for saving. */
            val finished: (() -> Bitmap)? = null)

private const val GLOW_RADIUS: Double = 1.7
/** Line width of a border in multiples of its setting; only half of the line lies outside the letters. */
private const val CENTERED: Double = 1.5

/** The only drawing code: the preview and the exported image both use it, in canvas pixels. */
object PostRenderer {

    fun draw(canvas: Canvas, scene: Scene, transform: PhotoTransform, photoOnly: Boolean = false) {
        val post: Post = scene.post
        val width: Float = post.format.width.toFloat()
        val height: Float = post.format.height.toFloat()
        val full = RectF(0f, 0f, width, height)
        canvas.save()
        canvas.clipRect(full)
        drawPhoto(canvas, scene, transform, full)
        if (!photoOnly) post.items.forEach { drawItem(canvas, scene, it, full) }
        canvas.restore()
    }

    private fun drawItem(canvas: Canvas, scene: Scene, item: DrawItem, full: RectF) {
        when (item) {
            is DrawItem.Gradient -> drawGradient(canvas, item, full)
            is DrawItem.Overlay  -> scene.images[item.file]?.let { canvas.drawBitmap(it, null, full, imagePaint()) }
            is DrawItem.Fill     -> canvas.drawRect(item.box.toRect(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parse(item.color) })
            is DrawItem.Picture  -> scene.images[item.file]?.let { drawFitted(canvas, it, item.box) }
            is DrawItem.Label    -> drawLabel(canvas, scene.fonts, item)
            is DrawItem.Plate    -> drawPlate(canvas, item)
            is DrawItem.Icon     -> drawIcon(canvas, scene, item)
            is DrawItem.Turned   -> {
                canvas.save()
                canvas.rotate(90f * item.turns, item.x.toFloat(), item.y.toFloat())
                item.items.forEach { drawItem(canvas, scene, it, full) }
                canvas.restore()
            }
        }
    }

    /** The blurred, darkened copy that fills the canvas behind a zoomed out photo. Made once per photo and format. */
    fun backdrop(photo: Bitmap, width: Int, height: Int, mono: Boolean): Bitmap {
        val small: Bitmap = Bitmap.createBitmap(width / 8, height / 8, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(small)
        val scale: Float = max(small.width.toFloat() / photo.width, small.height.toFloat() / photo.height) * 1.2f
        val w: Float = photo.width * scale
        val h: Float = photo.height * scale
        val left: Float = (small.width - w) / 2
        val top: Float = (small.height - h) / 2
        canvas.drawBitmap(photo, null, RectF(left, top, left + w, top + h), imagePaint(mono))
        blur(small, 6)
        canvas.drawColor(Color.argb((0.35f * 255).roundToInt(), 0, 0, 0))
        return small
    }

    private fun drawPhoto(canvas: Canvas, scene: Scene, transform: PhotoTransform, full: RectF) {
        val photo: Bitmap? = scene.photo
        if (photo == null) {
            canvas.drawRect(full, Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, full.bottom, parse("#1B2A41"), parse("#0C1220"), Shader.TileMode.CLAMP)
            })
            return
        }
        val frame: Box = transform.frame(photo.width, photo.height, scene.post.format)
        val covers: Boolean = frame.x <= 0.5 && frame.y <= 0.5 && frame.right >= full.right - 0.5 && frame.bottom >= full.bottom - 0.5
        if (!covers) scene.backdrop?.let { canvas.drawBitmap(it, null, full, imagePaint()) }
        canvas.drawBitmap(photo, null, frame.toRect(), imagePaint(scene.post.photoMono))
        scene.post.tintColor?.let { hex: String ->
            canvas.drawRect(full, Paint().apply {
                color = parse(hex, scene.post.tintAmount)
                blendMode = BlendMode.COLOR
            })
        }
    }

    private fun drawGradient(canvas: Canvas, item: DrawItem.Gradient, full: RectF) {
        canvas.drawRect(full, Paint().apply {
            shader = LinearGradient(item.x0.toFloat(), item.y0.toFloat(), item.x1.toFloat(), item.y1.toFloat(),
                                    parse(item.color, item.alpha), parse(item.color, item.endAlpha), Shader.TileMode.CLAMP)
        })
        val plate: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parse("#FFFFFF", 0.14) }
        val radius: Float = item.plateRadius.toFloat()
        item.plates.forEach { canvas.drawRoundRect(it.toRect(), radius, radius, plate) }
    }

    /** A rectangle, a parallelogram with slanted sides, or a pill. */
    private fun drawPlate(canvas: Canvas, item: DrawItem.Plate) {
        val box: Box = item.box
        val path = Path()
        if (item.pill) {
            val radius: Float = (box.height / 2).toFloat()
            path.addRoundRect(box.toRect(), radius, radius, Path.Direction.CW)
        } else {
            path.moveTo((box.x + item.slant).toFloat(), box.y.toFloat())
            path.lineTo(box.right.toFloat(), box.y.toFloat())
            path.lineTo((box.right - item.slant).toFloat(), box.bottom.toFloat())
            path.lineTo(box.x.toFloat(), box.bottom.toFloat())
            path.close()
        }
        val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = parse(item.color, item.alpha)
            if (item.shadow > 0) setShadowLayer(item.shadow.toFloat(), 0f, (item.shadow / 2).toFloat(), parse("#000000", 0.55))
        }
        canvas.drawPath(path, paint)
        item.border?.let { hex: String ->
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = item.borderWidth.toFloat()
                color = parse(hex)
            })
        }
    }

    /** An own picture, tinted like the text unless it keeps its colors, or one of the built-in shapes. */
    private fun drawIcon(canvas: Canvas, scene: Scene, item: DrawItem.Icon) {
        val file: String? = item.file
        if (file != null) {
            val image: Bitmap = scene.images[file] ?: return
            val paint: Paint = imagePaint()
            if (!item.original) paint.colorFilter = PorterDuffColorFilter(parse(item.color), PorterDuff.Mode.SRC_IN)
            drawFitted(canvas, image, item.box, paint)
            return
        }
        val box: Box = item.box
        for (stroke in IconArt.shapes(item.name)) {
            val path = Path()
            for (i in 0 until stroke.points.size - 1 step 2) {
                val x: Float = (box.x + stroke.points[i] * box.width).toFloat()
                val y: Float = (box.y + stroke.points[i + 1] * box.height).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (stroke.closed) path.close()
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = parse(item.color)
                if (stroke.width > 0) {
                    style = Paint.Style.STROKE
                    strokeWidth = (stroke.width * box.height).toFloat()
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
            })
        }
    }

    private fun drawFitted(canvas: Canvas, image: Bitmap, box: Box, paint: Paint = imagePaint()) {
        val scale: Double = min(box.width / image.width, box.height / image.height)
        val width: Double = image.width * scale
        val height: Double = image.height * scale
        canvas.drawBitmap(image, null, Box(box.midX - width / 2, box.midY - height / 2, width, height).toRect(), paint)
    }

    private fun drawLabel(canvas: Canvas, fonts: Fonts, item: DrawItem.Label) {
        val paint: Paint = fonts.paint(item.font, item.size).apply {
            textAlign = Paint.Align.CENTER
            letterSpacing = if (item.size > 0) (item.tracking / item.size).toFloat() else 0f
        }
        // The shadow belongs to the lowest layer only, or it would darken the text itself
        fun shadow(on: Boolean) {
            if (on && item.shadow) {
                paint.setShadowLayer((item.size * 0.12).toFloat(), 0f, (item.size * 0.06).toFloat(), parse("#000000", 0.55))
            } else {
                paint.clearShadowLayer()
            }
        }
        var outline: Double = item.outline
        if (item.fitHeight) {
            val line: Float = paint.fontMetrics.run { descent - ascent }
            if (line > item.box.height && line > 0) {
                val scale: Float = max(0.2f, item.box.height.toFloat() / line)
                paint.textSize *= scale
                outline *= scale
            }
        }
        val x: Float = item.box.midX.toFloat()
        val metrics: Paint.FontMetrics = paint.fontMetrics
        val baseline: Float = item.box.midY.toFloat() - (metrics.ascent + metrics.descent) / 2
        // Borders and outlined letters are a line centered on the contour of the letters, half inside and half outside.
        // Overlapping contours are merged, or the line would show inside the letters.
        val outlined: Boolean = item.hollow || item.outlineColor != null
        val line: Float = if (item.hollow) max(1.5, outline * CENTERED).toFloat() else (outline * CENTERED).toFloat()
        val contour: Path? = if (!outlined) null else {
            val letters = Path()
            paint.getTextPath(item.text, 0, item.text.length, x, baseline, letters)
            val merged = Path()
            if (merged.op(letters, Path(), Path.Op.UNION)) merged else letters
        }
        fun stroke(color: Int) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = line
            paint.color = color
        }
        // The glow lies behind everything of the text; its shape is covered by the text drawn afterwards
        item.glow?.let { glow: DrawItem.Glow ->
            stroke(parse(glow.color))
            paint.style = if (item.hollow) Paint.Style.STROKE else Paint.Style.FILL_AND_STROKE
            if (!outlined) paint.strokeWidth = 0f
            glow.layers.asReversed().forEach { (radius: Double, opacity: Double) ->
                // Android takes a blur radius, about 1.7 times the value iOS uses for the same softness
                paint.setShadowLayer(max(0.5, radius * GLOW_RADIUS).toFloat(), 0f, 0f, parse(glow.color, opacity))
                if (contour != null) canvas.drawPath(contour, paint) else canvas.drawText(item.text, x, baseline, paint)
            }
            paint.clearShadowLayer()
        }
        if (item.hollow && contour != null) {
            stroke(parse(item.color, item.alpha))
            shadow(true)
            canvas.drawPath(contour, paint)
            return
        }
        // The outer half of the border casts the shadow too
        if (item.shadow && contour != null && line > 0.5f) {
            stroke(parse(item.outlineColor ?: item.color))
            shadow(true)
            canvas.drawPath(contour, paint)
        }
        paint.style = Paint.Style.FILL
        shadow(true)
        paint.color = parse(item.color, item.alpha)
        item.shade?.let { shade: DrawItem.Shade ->
            // From the top of the digits to the baseline, not over the whole line box
            val bounds: Rect = Rect()
            paint.getTextBounds("H", 0, 1, bounds)
            val height: Float = item.box.height.toFloat()
            val top: Float = (baseline - bounds.height()).coerceIn(item.box.y.toFloat(), item.box.y.toFloat() + 0.98f * height)
            val bottom: Float = baseline.coerceIn(top + 0.01f * height, max(item.box.bottom.toFloat(), top + 0.01f * height))
            paint.shader = LinearGradient(0f, top, 0f, bottom,
                                          intArrayOf(parse(shade.light), parse(item.color), parse(shade.dark)),
                                          floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawText(item.text, x, baseline, paint)
        paint.shader = null
        paint.clearShadowLayer()
        val edge: String = item.outlineColor ?: return
        if (contour != null && line > 0.5f) {
            stroke(parse(edge))
            canvas.drawPath(contour, paint)
        }
    }

    private fun imagePaint(mono: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (mono) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    }

    private fun Box.toRect(): RectF = RectF(x.toFloat(), y.toFloat(), right.toFloat(), bottom.toFloat())

    private fun parse(hex: String, alpha: Double? = null): Int {
        val color: Int = try { Color.parseColor(hex) } catch (e: IllegalArgumentException) { Color.WHITE }
        return if (alpha == null) color
        else Color.argb((alpha.coerceIn(0.0, 1.0) * 255).roundToInt(), Color.red(color), Color.green(color), Color.blue(color))
    }

    /** Three passes of a box blur, close to a Gaussian blur. */
    private fun blur(bitmap: Bitmap, radius: Int) {
        val w: Int = bitmap.width
        val h: Int = bitmap.height
        var source = IntArray(w * h)
        var target = IntArray(w * h)
        bitmap.getPixels(source, 0, w, 0, 0, w, h)
        fun pass(lines: Int, length: Int, lineStep: Int, step: Int) {
            for (line in 0 until lines) {
                val start: Int = line * lineStep
                var r = 0
                var g = 0
                var b = 0
                for (i in -radius..radius) {
                    val p: Int = source[start + i.coerceIn(0, length - 1) * step]
                    r += Color.red(p); g += Color.green(p); b += Color.blue(p)
                }
                val count: Int = 2 * radius + 1
                for (i in 0 until length) {
                    target[start + i * step] = Color.rgb(r / count, g / count, b / count)
                    val add: Int = source[start + min(i + radius + 1, length - 1) * step]
                    val drop: Int = source[start + max(i - radius, 0) * step]
                    r += Color.red(add) - Color.red(drop)
                    g += Color.green(add) - Color.green(drop)
                    b += Color.blue(add) - Color.blue(drop)
                }
            }
            val swap: IntArray = source
            source = target
            target = swap
        }
        repeat(3) {
            pass(h, w, w, 1)
            pass(w, h, 1, w)
        }
        bitmap.setPixels(source, 0, w, 0, 0, w, h)
    }
}
