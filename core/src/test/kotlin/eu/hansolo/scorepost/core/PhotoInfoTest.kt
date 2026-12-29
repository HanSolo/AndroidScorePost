package eu.hansolo.scorepost.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoInfoTest {
    private fun source(bytes: ByteArray) = object : ByteSource {
        override val size: Long = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray = bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
    }

    /** A tiny file laid out like a NEF: orientation, XMP rating and one preview in the first directory. */
    private fun raw(order: ByteOrder): ByteArray {
        val xmp: ByteArray = "<xmp:Rating>5</xmp:Rating>".encodeToByteArray()
        val buffer: ByteBuffer = ByteBuffer.allocate(200).order(order)
        val mark: Byte = if (order == ByteOrder.LITTLE_ENDIAN) 'I'.code.toByte() else 'M'.code.toByte()
        buffer.put(mark).put(mark).putShort(42).putInt(8)
        buffer.putShort(4)
        buffer.putShort(0x0112).putShort(3).putInt(1).putShort(6).putShort(0)
        buffer.putShort(0x0201).putShort(4).putInt(1).putInt(150)
        buffer.putShort(0x0202).putShort(4).putInt(1).putInt(20)
        buffer.putShort(0x02BC).putShort(1).putInt(xmp.size).putInt(100)
        buffer.putInt(0)
        buffer.position(100)
        buffer.put(xmp)
        return buffer.array()
    }

    @Test
    fun readsRatingOrientationAndPreview() {
        listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN).forEach { order: ByteOrder ->
            val info: PhotoInfo = PhotoInfo.read(source(raw(order)))
            assertEquals(5, info.rating)
            assertEquals(6, info.orientation)
            assertEquals(EmbeddedJpeg(150, 20), info.largest)
        }
    }

    @Test
    fun readsBothXmpSpellingsAndSurvivesBrokenFiles() {
        assertEquals(3, PhotoInfo.xmpRating("<rdf:Description xmp:Rating=\"3\"/>"))
        assertEquals(-1, PhotoInfo.xmpRating("<xmp:Rating>-1</xmp:Rating>"))
        assertEquals(null, PhotoInfo.xmpRating("<xmp:Label>Red</xmp:Label>"))
        assertEquals(null, PhotoInfo.read(source(raw(ByteOrder.LITTLE_ENDIAN).copyOf(30))).rating)
    }

    @Test
    fun warnsAboutSmallPreviewsOnly() {
        assertEquals(true, PhotoInfo.isSmallPreview(1080, 1616))
        assertEquals(false, PhotoInfo.isSmallPreview(4096, 2731))
    }

    /** A directory with a pointer to the EXIF directory, which holds the ISO; optionally wrapped in a JPEG. */
    private fun exif(iso: Int, order: ByteOrder, jpeg: Boolean, more: Int? = null): ByteArray {
        val buffer: ByteBuffer = ByteBuffer.allocate(80).order(order)
        val mark: Byte = if (order == ByteOrder.LITTLE_ENDIAN) 'I'.code.toByte() else 'M'.code.toByte()
        buffer.put(mark).put(mark).putShort(42).putInt(8)
        buffer.putShort(1)
        buffer.putShort(0x8769.toShort()).putShort(4).putInt(1).putInt(26)
        buffer.putInt(0)
        buffer.putShort(if (more == null) 1 else 2)
        buffer.putShort(0x8827.toShort()).putShort(3).putInt(1).putShort(iso.toShort()).putShort(0)
        if (more != null) buffer.putShort(0x8832.toShort()).putShort(4).putInt(1).putInt(more)
        buffer.putInt(0)
        val tiff: ByteArray = buffer.array()
        if (!jpeg) return tiff
        val length: Int = tiff.size + 8
        return byteArrayOf(-1, -40, -1, -31, (length shr 8).toByte(), length.toByte()) +
               "Exif".encodeToByteArray() + byteArrayOf(0, 0) + tiff
    }

    @Test
    fun readsTheIsoFromRawAndJpegFiles() {
        listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN).forEach { order: ByteOrder ->
            assertEquals(12800, PhotoInfo.iso(source(exif(12800, order, false))))
            assertEquals(8000, PhotoInfo.iso(source(exif(8000, order, true))))
        }
        assertEquals(102400, PhotoInfo.iso(source(exif(65535, ByteOrder.LITTLE_ENDIAN, false, 102400))))
        assertEquals(null, PhotoInfo.iso(source(raw(ByteOrder.LITTLE_ENDIAN))))
        assertEquals(null, PhotoInfo.iso(source(exif(800, ByteOrder.LITTLE_ENDIAN, true).copyOf(20))))
    }
}
