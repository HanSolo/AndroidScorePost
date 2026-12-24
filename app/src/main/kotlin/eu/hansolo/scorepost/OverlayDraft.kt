package eu.hansolo.scorepost

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.OverlayAnalysis
import eu.hansolo.scorepost.core.OverlayBox
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** An overlay in the dialog. [data] holds the PNG of a new one, null when editing. */
data class OverlayDraft(
    val id          : String,
    val data        : ByteArray?,
    val preview     : Bitmap,
    val name        : String,
    val format      : CanvasFormat,
    val orientation : Orientation,
    /** x, y, width, height as fractions of the canvas. */
    val box         : List<Double>,
    /** Which points of a scaled copy of a new overlay are opaque, to find its area again. */
    val opaque      : BooleanArray? = null
) {
    /** The area that fits a new overlay if it is read as [orientation]. */
    fun detected(orientation: Orientation): OverlayDraft {
        val points: BooleanArray = opaque ?: return copy(orientation = orientation)
        val height: Int = points.size / OverlayBox.GRID_WIDTH
        val analysis: OverlayAnalysis = OverlayBox.analyze(points, OverlayBox.GRID_WIDTH, height, format, orientation)
        return copy(orientation = analysis.orientation, box = analysis.box)
    }

    companion object {
        private const val MAX_BYTES: Int = 30 * 1024 * 1024
        private const val PREVIEW: Int = 1024

        fun read(resolver: ContentResolver, uri: Uri): OverlayDraft {
            val data: ByteArray = checkNotNull(resolver.openInputStream(uri)) { "Could not open the file." }.use { it.readBytes() }
            require(data.size <= MAX_BYTES) { "The file is larger than 30 MB." }
            require(data.size > 8 && data[1] == 'P'.code.toByte() && data[2] == 'N'.code.toByte() && data[3] == 'G'.code.toByte()) {
                "An overlay must be a PNG file."
            }
            val bounds: BitmapFactory.Options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The image cannot be read." }
            val options: BitmapFactory.Options = BitmapFactory.Options().apply { inSampleSize = sample(bounds) }
            val preview: Bitmap = requireNotNull(BitmapFactory.decodeByteArray(data, 0, data.size, options)) { "The image cannot be read." }
            val format: CanvasFormat = requireNotNull(OverlayBox.format(bounds.outWidth, bounds.outHeight)) {
                "Size ${bounds.outWidth}×${bounds.outHeight} does not match a supported format (4:5, 3:4, 1:1, 1.91:1, 16:9 or 9:16)."
            }
            val width: Int = OverlayBox.GRID_WIDTH
            val height: Int = max(1, (width.toDouble() * bounds.outHeight / bounds.outWidth).roundToInt())
            val small: Bitmap = Bitmap.createScaledBitmap(preview, width, height, true)
            val pixels = IntArray(width * height)
            small.getPixels(pixels, 0, width, 0, 0, width, height)
            val opaque = BooleanArray(pixels.size) { (pixels[it] ushr 24) >= 128 }
            require(OverlayBox.hasTransparency(opaque)) {
                "The image has no transparent area, so it would cover the whole photo. Export it as PNG with transparency."
            }
            val analysis: OverlayAnalysis = OverlayBox.analyze(opaque, width, height, format, null)
            val name: String = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.substringBeforeLast('.') ?: "Overlay"
            return OverlayDraft(UUID.randomUUID().toString().uppercase(), data, preview, name, format, analysis.orientation,
                                analysis.box, opaque)
        }

        fun preview(file: File): Bitmap? {
            val bounds: BitmapFactory.Options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample(bounds) })
        }

        private fun sample(bounds: BitmapFactory.Options): Int {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > PREVIEW) sample *= 2
            return sample
        }
    }
}
