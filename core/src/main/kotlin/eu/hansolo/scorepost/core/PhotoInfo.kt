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
            return PhotoInfo(xmp ?: tagged, orientation, previews.distinct().sortedBy { it.length })
        }
    }
}
