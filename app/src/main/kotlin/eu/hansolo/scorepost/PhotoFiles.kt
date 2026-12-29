package eu.hansolo.scorepost

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import eu.hansolo.scorepost.core.ByteSource
import eu.hansolo.scorepost.core.EmbeddedJpeg
import eu.hansolo.scorepost.core.PhotoInfo
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max

/** A folder or photo below the chosen folder. */
data class Entry(val id: String, val uri: Uri, val name: String, val folder: Boolean, val modified: Long,
                 val sidecar: Uri? = null)

object PhotoFiles {
    private val RAW: Set<String> = setOf("nef", "nrw", "dng", "cr2", "arw")
    private val IMAGES: Set<String> = setOf("jpg", "jpeg", "png", "heic")

    private fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isRaw(name: String): Boolean = extension(name) in RAW

    /** Folders by name, then photos with the newest first. An .xmp file with the same name belongs to its photo. */
    fun list(resolver: ContentResolver, tree: Uri, folderId: String): List<Entry> {
        val children: Uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId)
        val columns: Array<String> = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                             DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                             DocumentsContract.Document.COLUMN_MIME_TYPE,
                                             DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val all: MutableList<Entry> = mutableListOf()
        checkNotNull(resolver.query(children, columns, null, null, null)).use { cursor ->
            while (cursor.moveToNext()) {
                val id: String = cursor.getString(0)
                all.add(Entry(id, DocumentsContract.buildDocumentUriUsingTree(tree, id), cursor.getString(1),
                              cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR, cursor.getLong(3)))
            }
        }
        val sidecars: Map<String, Uri> = all.filter { extension(it.name) == "xmp" }
            .associate { it.name.substringBeforeLast('.').lowercase() to it.uri }
        val folders: List<Entry> = all.filter { it.folder && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
        val photos: List<Entry> = all.filter { !it.folder && !it.name.startsWith(".") &&
                                               (extension(it.name) in RAW || extension(it.name) in IMAGES) }
            .map { it.copy(sidecar = sidecars[it.name.substringBeforeLast('.').lowercase()]) }
            .sortedWith(compareByDescending<Entry> { it.modified }.thenByDescending { it.name })
        return folders + photos
    }

    private class ChannelSource(private val channel: FileChannel) : ByteSource {
        override val size: Long = channel.size()

        override fun read(offset: Long, length: Int): ByteArray {
            val buffer: ByteBuffer = ByteBuffer.allocate(length)
            while (buffer.hasRemaining()) {
                if (channel.read(buffer, offset + buffer.position()) < 0) throw IOException("File ends early")
            }
            return buffer.array()
        }
    }

    private fun <T> open(resolver: ContentResolver, uri: Uri, work: (ByteSource) -> T): T {
        val descriptor: ParcelFileDescriptor = checkNotNull(resolver.openFileDescriptor(uri, "r"))
        return descriptor.use { FileInputStream(it.fileDescriptor).use { stream -> work(ChannelSource(stream.channel)) } }
    }

    /** The ISO of a photo, or null if the file does not say. */
    fun iso(resolver: ContentResolver, uri: Uri): Int? =
        runCatching { open(resolver, uri) { PhotoInfo.iso(it) } }.getOrNull()
            // HEIC and others that are not read here
            ?: runCatching {
                checkNotNull(resolver.openInputStream(uri)).use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0).takeIf { value -> value > 0 }
                }
            }.getOrNull()

    /** Stars of a photo; a sidecar file (as written by Lightroom or Photo Mechanic) wins over the file itself. */
    fun rating(resolver: ContentResolver, entry: Entry): Int {
        val external: Int? = entry.sidecar?.let { sidecar: Uri ->
            runCatching {
                checkNotNull(resolver.openInputStream(sidecar)).use { PhotoInfo.xmpRating(it.readBytes().decodeToString()) }
            }.getOrNull()
        }
        return external ?: runCatching { open(resolver, entry.uri) { PhotoInfo.read(it).rating } }.getOrNull() ?: 0
    }

    /** The bytes of an embedded preview together with how it has to be turned. */
    private fun preview(resolver: ContentResolver, uri: Uri, pick: (PhotoInfo) -> EmbeddedJpeg?): Pair<ByteArray, Int> =
        open(resolver, uri) { source: ByteSource ->
            val info: PhotoInfo = PhotoInfo.read(source)
            val jpeg: EmbeddedJpeg = checkNotNull(pick(info)) { "This file has no preview image" }
            Pair(source.read(jpeg.offset, jpeg.length), info.orientation)
        }

    /** The previews carry no orientation of their own; it is stored in the RAW file. */
    private fun turned(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees: Float = when (orientation) {
            3    -> 180f
            6    -> 90f
            8    -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun decode(source: ImageDecoder.Source, longestSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest: Int = max(info.size.width, info.size.height)
            if (longest > longestSide) {
                decoder.setTargetSize(max(1, info.size.width * longestSide / longest),
                                      max(1, info.size.height * longestSide / longest))
            }
        }

    /** The picture of a RAW file, no larger than [longestSide], the right way up. */
    fun rawImage(resolver: ContentResolver, uri: Uri, longestSide: Int): Bitmap {
        val (bytes, orientation) = preview(resolver, uri) { it.largest }
        return turned(decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), longestSide), orientation)
    }

    fun thumbnail(resolver: ContentResolver, entry: Entry, longestSide: Int): Bitmap {
        if (!isRaw(entry.name)) return decode(ImageDecoder.createSource(resolver, entry.uri), longestSide)
        val (bytes, orientation) = preview(resolver, entry.uri) { it.thumbnail }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        options.inSampleSize = Integer.highestOneBit(max(1, max(options.outWidth, options.outHeight) / longestSide))
        options.inJustDecodeBounds = false
        return turned(checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)), orientation)
    }
}
