package eu.hansolo.scorepost

import android.content.res.AssetManager
import android.graphics.Paint
import android.graphics.Typeface
import eu.hansolo.scorepost.core.FontName
import eu.hansolo.scorepost.core.Library
import java.io.File

/** Fonts by PostScript name: the bundled ones plus those of the library. Empty or unknown = system style. */
class Fonts(private val byName: Map<String, Typeface>) {

    /** PostScript names of all available fonts. */
    val names: List<String> get() = byName.keys.sortedBy { it.lowercase() }

    fun paint(name: String, size: Double): Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = byName[name] ?: SYSTEM
        textSize = size.toFloat()
    }

    companion object {
        private val SYSTEM: Typeface = Typeface.create(Typeface.SANS_SERIF, 800, false)

        /** Reads files; call off the main thread. */
        fun load(assets: AssetManager, library: Library, file: (String) -> File): Fonts {
            val result: MutableMap<String, Typeface> = mutableMapOf()
            assets.list("fonts").orEmpty().filter { it.endsWith(".ttf") }.forEach { name ->
                val data: ByteArray = assets.open("fonts/$name").use { it.readBytes() }
                FontName.postScript(data)?.let { result[it] = Typeface.createFromAsset(assets, "fonts/$name") }
            }
            library.manifest.fonts.forEach { entry ->
                val stored: File = library.fileName(entry.file)?.let(file)?.takeIf { it.isFile } ?: return@forEach
                FontName.postScript(stored.readBytes())?.let { result[it] = Typeface.createFromFile(stored) }
            }
            return Fonts(result)
        }
    }
}
