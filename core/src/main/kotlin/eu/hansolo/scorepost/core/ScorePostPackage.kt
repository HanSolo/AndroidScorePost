package eu.hansolo.scorepost.core

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * "SPK1" | 8 bytes: length of the manifest (big endian) | manifest (JSON, UTF-8) | blob 0 | blob 1 ...
 */
class ScorePostPackage(val manifest: Manifest, val blobs: List<ByteArray>) {

    /** The blob with this index, null if there is none. */
    fun blob(index: Int?): ByteArray? = index?.let { blobs.getOrNull(it) }

    fun toBytes(): ByteArray {
        val json: ByteArray = ManifestJson.write(manifest, FORMAT, blobs.map { it.size }).toString().encodeToByteArray()
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out: DataOutputStream ->
            out.write(MAGIC)
            out.writeLong(json.size.toLong())
            out.write(json)
            blobs.forEach { out.write(it) }
        }
        return bytes.toByteArray()
    }

    companion object {
        const val FORMAT: Int = 1
        private const val HEADER: Int = 12
        private val MAGIC: ByteArray = "SPK1".encodeToByteArray()

        /** iOS reads ISO 8601 dates; keep them without fractions of a second. */
        fun timestamp(now: Instant = Instant.now()): String = now.truncatedTo(ChronoUnit.SECONDS).toString()

        /** Reads a package. The input is untrusted: every length is checked. */
        fun read(data: ByteArray): ScorePostPackage {
            if (data.size < HEADER || !data.copyOfRange(0, 4).contentEquals(MAGIC)) {
                throw PackageException(PackageException.Reason.NOT_A_PACKAGE)
            }
            val length: Long = ByteBuffer.wrap(data, 4, 8).long
            if (length < 0 || length > data.size - HEADER) throw PackageException(PackageException.Reason.DAMAGED)

            var offset: Int = HEADER + length.toInt()
            val root: JsonObject = try {
                Json.parseToJsonElement(data.decodeToString(HEADER, offset)) as JsonObject
            } catch (e: Exception) {
                throw PackageException(PackageException.Reason.DAMAGED, e)
            }

            val format: Int = (root["format"] as? JsonPrimitive)?.intOrNull
                ?: throw PackageException(PackageException.Reason.DAMAGED)
            if (format > FORMAT) throw PackageException(PackageException.Reason.NEWER_FORMAT)

            val sizes: JsonArray = root["blobSizes"] as? JsonArray ?: throw PackageException(PackageException.Reason.DAMAGED)
            val blobs: List<ByteArray> = sizes.map { element ->
                val size: Int = (element as? JsonPrimitive)?.intOrNull ?: -1
                if (size < 0 || size > data.size - offset) throw PackageException(PackageException.Reason.DAMAGED)
                val blob: ByteArray = data.copyOfRange(offset, offset + size)
                offset += size
                blob
            }
            return ScorePostPackage(ManifestJson.read(root), blobs)
        }
    }
}
