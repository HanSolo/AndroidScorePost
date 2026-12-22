package eu.hansolo.scorepost

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.PostComposer
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

/** An overlay in the dialog. [data] holds the PNG of a new one, null when editing. */
data class OverlayDraft(
    val id          : String,
    val data        : ByteArray?,
    val preview     : Bitmap,
    val name        : String,
    val format      : CanvasFormat,
    val orientation : Orientation,
    /** x, y, width, height as fractions of the canvas. */
    val box         : List<Double>
) {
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
            require(preview.hasAlpha()) { "This PNG has no transparency, it would hide the photo." }

            val ratio: Double = bounds.outWidth.toDouble() / bounds.outHeight
            val format: CanvasFormat = CanvasFormat.entries.minBy { abs(ln(ratio * it.height / it.width)) }
            val name: String = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.substringBeforeLast('.') ?: "Overlay"
            return OverlayDraft(UUID.randomUUID().toString().uppercase(), data, preview, name, format, Orientation.HORIZONTAL,
                                PostComposer.defaultContentBox(format, Orientation.HORIZONTAL))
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
