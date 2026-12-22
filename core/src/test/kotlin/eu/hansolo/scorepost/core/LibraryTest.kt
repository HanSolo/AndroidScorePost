package eu.hansolo.scorepost.core

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private val png: ByteArray = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 1, 2, 3, 4)

    private fun encode(json: String): String = Base64.getEncoder().encodeToString(json.encodeToByteArray())
    private fun decode(value: String): String = Base64.getDecoder().decode(value).decodeToString()

    private fun pack(sponsorInLook: String, leagueId: String = "L1", teamId: String = "T1"): ScorePostPackage {
        val looks: String = encode("""{"final":{"mask":{"builtIn":{}},"orientation":"horizontal","sponsorID":"$sponsorInLook"}}""")
        val league = LeagueEntry(leagueId, "NBBL", 0, null, listOf(TeamEntry(teamId, "Ballers", "Town", 0)),
                                 mapOf(SettingsRepair.LOOKS to looks), null, teamId, null)
        val manifest = Manifest("2026-12-22T10:00:00Z", listOf(league), emptyList(),
                                listOf(SponsorEntry("S1", "Logo", 1), SponsorEntry("S2", "Logo", 2)), null, emptyList())
        return ScorePostPackage(manifest, listOf(png, png, png))
    }

    private fun merge(library: Library, pack: ScorePostPackage, overwrite: Boolean, store: MutableMap<String, ByteArray>): Library {
        val result: ImportResult = LibraryImport(library, pack, overwrite) { store[it] }.run()
        store.putAll(result.newFiles)
        return result.library
    }

    private fun looks(library: Library): String = decode(library.manifest.leagues[0].settings.getValue(SettingsRepair.LOOKS))

    @Test fun skippedDuplicateSponsorIsRemapped() {
        val library: Library = merge(Library.empty(), pack("S2"), true, mutableMapOf())
        assertEquals(listOf("S1"), library.manifest.sponsors.map { it.id })
        assertTrue(looks(library).contains("\"sponsorID\":\"S1\""))
    }

    @Test fun importingTwiceAddsNothing() {
        val store: MutableMap<String, ByteArray> = mutableMapOf()
        val first: Library = merge(Library.empty(), pack("S2"), true, store)
        for (overwrite in listOf(true, false)) {
            val second: Library = merge(first, pack("S2"), overwrite, store)
            assertEquals(1, second.manifest.sponsors.size)
            assertEquals(1, second.manifest.leagues[0].teams.size)
            assertEquals(first.files.size, second.files.size)
        }
    }

    @Test fun matchesByNameAndAdoptsTheImportedIds() {
        val own: Library = Library.empty().addLeague("OWN", "nbbl").putTeam("OWN", "MINE", "ballers", "town", "a.png")
        val result: Library = merge(own, pack("S1"), true, mutableMapOf())
        assertEquals(listOf("L1"), result.manifest.leagues.map { it.id })
        assertEquals(listOf("T1"), result.manifest.leagues[0].teams.map { it.id })
        assertEquals("T1", result.manifest.leagues[0].homeTeam)
    }

    @Test fun storedLibraryDecodesToTheSame() {
        val library: Library = merge(Library.empty(), pack("S1"), true, mutableMapOf())
        assertEquals(library, Library.decode(library.encode()))
    }

    @Test fun deletingDropsFiles() {
        val library: Library = Library.empty().addLeague("L", "x").putTeam("L", "T", "a", "b", "a.png")
            .putTeam("L", "T", "a", "b", "new.png")
        assertEquals(listOf("new.png"), library.files)
        assertTrue(library.deleteLeague("L").files.isEmpty())
    }
}
