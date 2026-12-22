package eu.hansolo.scorepost

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Same rules as on iOS: trim transparent padding, fit into a transparent square of at most 512 px. */
object LogoProcessor {
    private const val DECODE_SIDE: Int = 2048
    private const val MAX_SIDE: Int = 512
    private const val MAX_SPONSOR_SIDE: Int = 1024

    /** Sponsor logos are often wide: trimmed only, at most 1024 px on the longer side. */
    fun trimmedPng(resolver: ContentResolver, uri: Uri): ByteArray {
        val cropped: Bitmap = trim(decode(resolver, uri))
        val scale: Float = min(1f, MAX_SPONSOR_SIDE.toFloat() / max(cropped.width, cropped.height))
        val result: Bitmap = if (scale >= 1f) cropped else Bitmap.createScaledBitmap(
            cropped, max(1, (cropped.width * scale).roundToInt()), max(1, (cropped.height * scale).roundToInt()), true
        )
        return png(result)
    }

    fun normalizedPng(resolver: ContentResolver, uri: Uri): ByteArray {
        val cropped: Bitmap = trim(decode(resolver, uri))
        val longest: Int = max(cropped.width, cropped.height)
        val scale: Float = min(1f, MAX_SIDE.toFloat() / longest)
        val side: Int = max(1, (longest * scale).roundToInt())
        val width: Float = cropped.width * scale
        val height: Float = cropped.height * scale

        val result: Bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val target = RectF((side - width) / 2f, (side - height) / 2f, (side + width) / 2f, (side + height) / 2f)
        Canvas(result).drawBitmap(cropped, null, target, Paint(Paint.FILTER_BITMAP_FLAG))

        return png(result)
    }

    private fun png(bitmap: Bitmap): ByteArray {
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        return bytes.toByteArray()
    }

    private fun decode(resolver: ContentResolver, uri: Uri): Bitmap {
        val source: ImageDecoder.Source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest: Int = max(info.size.width, info.size.height)
            if (longest > DECODE_SIDE) {
                val scale: Float = DECODE_SIDE.toFloat() / longest
                decoder.setTargetSize(max(1, (info.size.width * scale).roundToInt()), max(1, (info.size.height * scale).roundToInt()))
            }
        }
    }

    private fun trim(bitmap: Bitmap): Bitmap {
        val width: Int = bitmap.width
        val height: Int = bitmap.height
        val row = IntArray(width)
        var minX: Int = width
        var minY: Int = height
        var maxX: Int = -1
        var maxY: Int = -1
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                if ((row[x] ushr 24) > 8) {
                    minX = min(minX, x)
                    maxX = max(maxX, x)
                    minY = min(minY, y)
                    maxY = max(maxY, y)
                }
            }
        }
        return if (maxX < 0) bitmap else Bitmap.createBitmap(bitmap, minX, minY, maxX - minX + 1, maxY - minY + 1)
    }
}
