package eu.hansolo.scorepost

import eu.hansolo.scorepost.core.Library
import java.io.File

/** library.json plus the image and font files, in the private storage of the app. */
class LibraryStore(private val root: File) {
    private val index: File = File(root, "library.json")
    private val folder: File = File(root, "files")

    fun file(name: String): File = File(folder, name)

    fun read(name: String): ByteArray? = file(name).takeIf { name.isNotEmpty() && it.isFile }?.readBytes()

    /** Throws if the stored library is damaged, so it is never silently replaced by an empty one. */
    fun load(): Library = if (index.exists()) Library.decode(index.readText()) else Library.empty()

    /** New files first, then the index, then the files nobody needs any more. */
    fun save(library: Library, newFiles: Map<String, ByteArray> = emptyMap()) {
        folder.mkdirs()
        newFiles.forEach { (name, data) -> file(name).writeBytes(data) }
        val temporary = File(root, "library.json.tmp")
        temporary.writeText(library.encode())
        check(temporary.renameTo(index)) { "Could not save the library." }
        val used: Set<String> = library.files.toSet()
        folder.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }
}
