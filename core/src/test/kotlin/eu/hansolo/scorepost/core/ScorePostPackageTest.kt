package eu.hansolo.scorepost.core

import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScorePostPackageTest {

    private fun encode(json: String): String = Base64.getEncoder().encodeToString(json.encodeToByteArray())
    private fun decode(value: String): JsonObject =
        Json.parseToJsonElement(Base64.getDecoder().decode(value).decodeToString()) as JsonObject

    private fun sample(): ByteArray = javaClass.getResourceAsStream("/sample.scorepost")!!.use { it.readBytes() }

    private fun raw(manifest: String, vararg blobs: ByteArray): ByteArray {
        val json: ByteArray = manifest.encodeToByteArray()
        var out: ByteArray = "SPK1".encodeToByteArray() + java.nio.ByteBuffer.allocate(8).putLong(json.size.toLong()).array() + json
        blobs.forEach { out += it }
        return out
    }

    private val empty: String =
        """"created":"2026-12-22T10:00:00Z","leagues":[],"overlays":[],"sponsors":[],"fonts":[]"""

    private fun reason(data: ByteArray): PackageException.Reason =
        assertThrows(PackageException::class.java) { ScorePostPackage.read(data) }.reason

    @Test fun readsTheSample() {
        val pack: ScorePostPackage = ScorePostPackage.read(sample())
        assertEquals(1, pack.manifest.leagues.size)
        assertEquals(2, pack.manifest.leagues[0].teams.size)
        assertTrue(pack.blob(pack.manifest.leagues[0].teams[0].logo)!!.isNotEmpty())
    }

    @Test fun roundTripKeepsContent() {
        val first: ScorePostPackage  = ScorePostPackage.read(ScorePostPackage.read(sample()).toBytes())
        val second: ScorePostPackage = ScorePostPackage.read(first.toBytes())
        assertEquals(first.manifest, second.manifest)
        assertEquals(first.blobs.size, second.blobs.size)
        first.blobs.indices.forEach { assertArrayEquals(first.blobs[it], second.blobs[it]) }
    }

    @Test fun keepsUnknownFields() {
        val data: ByteArray = raw("""{"format":1,$empty,"platform":"ios","blobSizes":[]}""")
        val written: String = ScorePostPackage.read(data).toBytes().decodeToString()
        assertTrue(written.contains("\"platform\":\"ios\""))
    }

    @Test fun writesRequiredEmptyLists() {
        val written: String = ScorePostPackage.read(raw("""{"format":1,$empty,"blobSizes":[]}""")).toBytes().decodeToString()
        listOf("leagues", "overlays", "sponsors", "fonts", "blobSizes").forEach { assertTrue(written.contains("\"$it\":[]")) }
        assertFalse(written.contains("\"icons\""))
    }

    @Test fun rejectsBadInput() {
        assertEquals(PackageException.Reason.NOT_A_PACKAGE, reason("hello world, no package".encodeToByteArray()))
        assertEquals(PackageException.Reason.NEWER_FORMAT, reason(raw("""{"format":2}""")))
        assertEquals(PackageException.Reason.DAMAGED, reason(raw("""{"format":1,$empty,"blobSizes":[5]}""", ByteArray(2))))
        assertEquals(PackageException.Reason.DAMAGED, reason(raw("""{"format":1,$empty,"blobSizes":[-1]}""")))
        assertEquals(PackageException.Reason.DAMAGED, reason(sample().copyOf(40)))
        val hugeLength: ByteArray = "SPK1".encodeToByteArray() + ByteArray(8) { 0x7F } + ByteArray(4)
        assertEquals(PackageException.Reason.DAMAGED, reason(hugeLength))
    }

    @Test fun addsRequiredTextFields() {
        val input: String = encode("""{"player":{"text":{"fillHex":"#FF0000"}}}""")
        val look: JsonObject = decode(SettingsRepair.repair(SettingsRepair.LOOKS, input))["player"] as JsonObject
        val text: JsonObject = look["text"] as JsonObject
        assertEquals("\"#FF0000\"", text["fillHex"].toString())
        listOf("strokeHex", "outline", "textScale", "scoreScale").forEach { assertTrue(it in text) }
        assertTrue("mask" in look && "orientation" in look)
    }

    @Test fun leavesCompleteSettingsUntouched() {
        val input: String = encode("""{"final": {"mask":{"noOverlay":{}}, "orientation":"verticalLeft", "future": 7}}""")
        assertEquals(input, SettingsRepair.repair(SettingsRepair.LOOKS, input))
        assertEquals("not base64!", SettingsRepair.repair(SettingsRepair.LOOKS, "not base64!"))
    }

    @Test fun upperCasesHomeTeamKeys() {
        val input: String = encode("""{"0a1b2c3d-0000-4000-8000-00000000abcd":{},"none":{}}""")
        val setups: JsonObject = decode(SettingsRepair.repair(SettingsRepair.GAME_DAY_SETUPS, input))
        assertEquals(setOf("0A1B2C3D-0000-4000-8000-00000000ABCD", "none"), setups.keys)
    }

    @Test fun timestampHasNoFraction() {
        assertEquals("2026-12-22T10:00:00Z", ScorePostPackage.timestamp(Instant.parse("2026-12-22T10:00:00.123456Z")))
    }
}
