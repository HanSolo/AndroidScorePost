package eu.hansolo.scorepost.core

import java.nio.ByteBuffer

/** Layouts refer to fonts by their PostScript name (name id 6 of the TrueType/OpenType "name" table). */
object FontName {
    fun postScript(data: ByteArray): String? = try {
        val buffer: ByteBuffer = ByteBuffer.wrap(data)
        val tables: Int = buffer.getShort(4).toInt() and 0xFFFF
        var result: String? = null
        for (i in 0 until tables) {
            val record: Int = 12 + i * 16
            if (String(data, record, 4, Charsets.US_ASCII) != "name") continue
            val start: Int = buffer.getInt(record + 8)
            val count: Int = buffer.getShort(start + 2).toInt() and 0xFFFF
            val strings: Int = start + (buffer.getShort(start + 4).toInt() and 0xFFFF)
            for (n in 0 until count) {
                val entry: Int = start + 6 + n * 12
                if (buffer.getShort(entry + 6).toInt() != 6) continue
                val platform: Int = buffer.getShort(entry).toInt()
                val length: Int = buffer.getShort(entry + 8).toInt() and 0xFFFF
                val offset: Int = strings + (buffer.getShort(entry + 10).toInt() and 0xFFFF)
                result = String(data, offset, length, if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE)
                break
            }
        }
        result?.takeIf { it.isNotEmpty() }
    } catch (e: RuntimeException) {
        null
    }
}
