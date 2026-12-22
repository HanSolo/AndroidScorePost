package eu.hansolo.scorepost.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ExportTest {
    private fun imported(): Pair<Library, Map<String, ByteArray>> {
        val data: ByteArray = javaClass.getResourceAsStream("/sample.scorepost")!!.use { it.readBytes() }
        val result: ImportResult = LibraryImport(Library.empty(), ScorePostPackage.read(data), true) { null }.run()
        return Pair(result.library, result.newFiles)
    }

    @Test
    fun exportedPackageHoldsTheWholeLibrary() {
        val (library, files) = imported()
        val read: ScorePostPackage = ScorePostPackage.read(library.toPackage(files::get, "2026-12-22T10:00:00Z").toBytes())
        assertEquals(library.manifest.copy(created = "2026-12-22T10:00:00Z"), read.manifest)
        assertEquals(library.files.size, read.blobs.size)
        library.files.forEachIndexed { index, name -> assertArrayEquals(files[name], read.blobs[index]) }
    }

    @Test
    fun missingFileStopsTheExport() {
        val (library, _) = imported()
        assertThrows(IllegalStateException::class.java) { library.toPackage({ null }) }
    }

    @Test
    fun teamsWithoutLogoAreNamed() {
        val library: Library = Library.empty().addLeague("L", "Test").putTeam("L", "T", "Ducks", "Town", null)
        assertEquals(listOf("Ducks (Test)"), library.teamsWithoutLogo())
    }
}
