package eu.hansolo.scorepost.core

/** Random access to a photo file, so a large RAW file never has to be read as a whole. */
interface ByteSource {
    val size: Long

    /** Exactly [length] bytes starting at [offset]. */
    fun read(offset: Long, length: Int): ByteArray
}

/** A JPEG image embedded in a RAW file. */
data class EmbeddedJpeg(val offset: Long, val length: Int)

/**
 * What the file browser needs to know about a photo: the star rating, how it has to be turned (EXIF values 1 to 8)
 * and, for RAW files built like TIFF (NEF, DNG, CR2, ARW), the embedded JPEG previews from small to large.
 */
data class PhotoInfo(val rating: Int?, val orientation: Int, val previews: List<EmbeddedJpeg>) {
    /** Large enough for a thumbnail without decoding the full image. */
    val thumbnail: EmbeddedJpeg? get() = previews.firstOrNull { it.length >= 100_000 } ?: previews.lastOrNull()
    val largest: EmbeddedJpeg? get() = previews.lastOrNull()

    companion object {
        /** Previews with a shorter long side than this can look soft in a post. */
        private const val SHARP_SIDE: Int = 2160

        fun isSmallPreview(width: Int, height: Int): Boolean = maxOf(width, height) < SHARP_SIDE

        private const val XMP_HEAD: Int = 256 * 1024
        private val RATING = Regex("""xmp:Rating(?:>\s*|\s*=\s*["'])(-?\d)""")

        /** Rating 0 to 5 (-1 = rejected) from XMP text, as in a sidecar file. */
        fun xmpRating(text: String): Int? = RATING.find(text)?.groupValues?.get(1)?.toInt()?.takeIf { it in -1..5 }

        fun read(source: ByteSource): PhotoInfo {
            val none = PhotoInfo(null, 1, emptyList())
            if (source.size < 8) return none
            val head: ByteArray = source.read(0, 8)
            val little: Boolean = head[0] == 'I'.code.toByte() && head[1] == 'I'.code.toByte()
            val big: Boolean    = head[0] == 'M'.code.toByte() && head[1] == 'M'.code.toByte()
            if (!little && !big) {
                // A JPEG and others keep their XMP near the start of the file
                val start: ByteArray = source.read(0, minOf(source.size, XMP_HEAD.toLong()).toInt())
                return PhotoInfo(xmpRating(start.decodeToString()), 1, emptyList())
            }
            fun number(bytes: ByteArray, at: Int, count: Int): Long = (0 until count).fold(0L) { sum, i ->
                sum or ((bytes[at + i].toLong() and 0xFF) shl (8 * if (little) i else count - 1 - i))
            }

            var xmp: Int? = null
            var tagged: Int? = null
            var orientation = 1
            val previews: MutableList<EmbeddedJpeg> = mutableListOf()
            val seen: MutableSet<Long> = mutableSetOf()
            val open: ArrayDeque<Long> = ArrayDeque(listOf(number(head, 4, 4)))
            val first: Long = open.first()
            while (open.isNotEmpty() && seen.size < 32) {
                val start: Long = open.removeFirst()
                if (start <= 0 || start + 2 > source.size || !seen.add(start)) continue
                val count: Int = number(source.read(start, 2), 0, 2).toInt()
                if (count > 1000 || start + 2 + count * 12L + 4 > source.size) continue
                val entries: ByteArray = source.read(start + 2, count * 12 + 4)
                var jpegOffset = 0L
                var jpegLength = 0L
                for (index in 0 until count) {
                    val at: Int = index * 12
                    val tag: Int = number(entries, at, 2).toInt()
                    val type: Int = number(entries, at + 2, 2).toInt()
                    val values: Long = number(entries, at + 4, 4)
                    val single: Long = if (type == 3) number(entries, at + 8, 2) else number(entries, at + 8, 4)
                    when (tag) {
                        0x0112 -> if (start == first) orientation = single.toInt().takeIf { it in 1..8 } ?: 1
                        0x0201 -> jpegOffset = single
                        0x0202 -> jpegLength = single
                        0x4746 -> tagged = single.toInt().takeIf { it in 0..5 }
                        0x02BC -> if (values in 5..XMP_HEAD.toLong() && single + values <= source.size) {
                            xmp = xmpRating(source.read(single, values.toInt()).decodeToString())
                        }
                        0x014A -> if (values == 1L) open.add(single)
                                  else if (values in 2..16 && single + values * 4 <= source.size) {
                                      val list: ByteArray = source.read(single, values.toInt() * 4)
                                      for (i in 0 until values.toInt()) open.add(number(list, i * 4, 4))
                                  }
                    }
                }
                if (jpegOffset > 0 && jpegLength in 1..64_000_000L && jpegOffset + jpegLength <= source.size) {
                    previews.add(EmbeddedJpeg(jpegOffset, jpegLength.toInt()))
                }
                open.add(number(entries, count * 12, 4))
            }
            return PhotoInfo(xmp ?: tagged ?: sonyRating(source, little, first, ::number), orientation,
                             previews.distinct().sortedBy { it.length })
        }

        /** The ISO the photo was taken with, from a JPEG or a file built like TIFF (NEF, DNG, CR2, ARW); null if not said. */
        fun iso(source: ByteSource): Int? = try {
            tiffStart(source)?.let { iso(source, it) }
        } catch (e: Exception) {
            null
        }

        /** Where the TIFF structure with the EXIF data begins: at once, or inside the APP1 segment of a JPEG. */
        private fun tiffStart(source: ByteSource): Long? {
            if (source.size < 8) return null
            val head: ByteArray = source.read(0, 2)
            if (head[0] == head[1] && (head[0] == 'I'.code.toByte() || head[0] == 'M'.code.toByte())) return 0L
            if (head[0] != 0xFF.toByte() || head[1] != 0xD8.toByte()) return null
            var at = 2L
            while (at + 10 <= source.size) {
                val marker: ByteArray = source.read(at, 4)
                val kind: Int = marker[1].toInt() and 0xFF
                // The picture itself starts: no EXIF data
                if (marker[0] != 0xFF.toByte() || kind == 0xDA || kind == 0xD9) return null
                if (kind == 0xE1 && source.read(at + 4, 6).decodeToString() == "Exif\u0000\u0000") return at + 10
                at += 2 + (((marker[2].toInt() and 0xFF) shl 8) or (marker[3].toInt() and 0xFF))
            }
            return null
        }

        private fun iso(source: ByteSource, base: Long): Int? {
            val head: ByteArray = source.read(base, 8)
            val little: Boolean = head[0] == 'I'.code.toByte()
            fun number(bytes: ByteArray, at: Int, count: Int): Long = (0 until count).fold(0L) { sum, i ->
                sum or ((bytes[at + i].toLong() and 0xFF) shl (8 * if (little) i else count - 1 - i))
            }
            /* The value of a short or long tag in the directory at [start], counted from [base] */
            fun find(start: Long, wanted: Int): Long? {
                if (start <= 0 || base + start + 2 > source.size) return null
                val count: Int = number(source.read(base + start, 2), 0, 2).toInt()
                if (count > 1000 || base + start + 2 + count * 12L > source.size) return null
                val entries: ByteArray = source.read(base + start + 2, count * 12)
                val index: Int = (0 until count).firstOrNull { number(entries, it * 12, 2).toInt() == wanted } ?: return null
                val short: Boolean = number(entries, index * 12 + 2, 2).toInt() == 3
                return number(entries, index * 12 + 8, if (short) 2 else 4)
            }
            val first: Long = number(head, 4, 4)
            val exif: Long? = find(first, 0x8769)
            fun tag(wanted: Int): Long? = exif?.let { find(it, wanted) } ?: find(first, wanted)
            var value: Long = tag(0x8827) ?: 0
            // 65535 means "more than fits here": then the recommended exposure index or the ISO speed says it
            if (value == 0L || value == 65535L) value = tag(0x8833) ?: tag(0x8832) ?: value
            return value.takeIf { it in 1..10_000_000L }?.toInt()
        }

        /** Sony writes no XMP: the stars are tag 0x2002 of its MakerNote (IFD0, Exif IFD, MakerNote). */
        private fun sonyRating(source: ByteSource, little: Boolean, first: Long, number: (ByteArray, Int, Int) -> Long): Int? {
            /* The type and the 4 value bytes of the tag in the directory at [start] */
            fun find(start: Long, wanted: Int): Pair<Int, ByteArray>? {
                if (start <= 0 || start + 2 > source.size) return null
                val count: Int = number(source.read(start, 2), 0, 2).toInt()
                if (count > 1000 || start + 2 + count * 12L > source.size) return null
                val entries: ByteArray = source.read(start + 2, count * 12)
                val index: Int = (0 until count).firstOrNull { number(entries, it * 12, 2).toInt() == wanted } ?: return null
                return Pair(number(entries, index * 12 + 2, 2).toInt(), entries.copyOfRange(index * 12 + 8, index * 12 + 12))
            }
            fun pointer(start: Long, tag: Int): Long? = find(start, tag)?.let { number(it.second, 0, 4) }

            // Only Sony: the tag means something else for other makes
            val make: Long = pointer(first, 0x010F) ?: return null
            if (make + 4 > source.size || source.read(make, 4).decodeToString() != "SONY") return null
            val exif: Long = pointer(first, 0x8769) ?: return null
            var note: Long = pointer(exif, 0x927C) ?: return null
            if (note + 8 <= source.size && source.read(note, 8).decodeToString() == "SONY DSC") note += 12
            val (type, value) = find(note, 0x2002) ?: return null
            val stars: Long = when (type) {
                3    -> number(value, 0, 2)
                4    -> number(value, 0, 4)
                else -> return null
            }
            return stars.toInt().takeIf { it in 0..5 }
        }
    }
}
