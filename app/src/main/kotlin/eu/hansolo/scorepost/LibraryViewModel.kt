package eu.hansolo.scorepost

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.FontName
import eu.hansolo.scorepost.core.addFont
import eu.hansolo.scorepost.core.SavedLook
import eu.hansolo.scorepost.core.StyleHistory
import eu.hansolo.scorepost.core.StyleSnapshot
import eu.hansolo.scorepost.core.captureLook
import eu.hansolo.scorepost.core.restoreStyle
import eu.hansolo.scorepost.core.savedLooksOf
import eu.hansolo.scorepost.core.styleSnapshot
import eu.hansolo.scorepost.core.toJsonText
import eu.hansolo.scorepost.core.addSponsor
import eu.hansolo.scorepost.core.ImportResult
import eu.hansolo.scorepost.core.Orientation
import eu.hansolo.scorepost.core.OverlayEntry
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.addOverlay
import eu.hansolo.scorepost.core.updateOverlay
import eu.hansolo.scorepost.core.useOverlay
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LibraryImport
import eu.hansolo.scorepost.core.PackageException
import eu.hansolo.scorepost.core.ScorePostPackage
import java.io.File
import java.util.UUID
import eu.hansolo.scorepost.core.addIcon
import eu.hansolo.scorepost.core.setItemValue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LibraryStore(File(application.filesDir, "library").apply { mkdirs() })
    private val preferences: SharedPreferences = application.getSharedPreferences("scorepost", Context.MODE_PRIVATE)
    private val lock = Mutex()

    /** null while loading, or when the stored library cannot be read. */
    var library: Library? by mutableStateOf(null)
        private set
    var message: String? by mutableStateOf(null)
    var pendingImport: ScorePostPackage? by mutableStateOf(null)
    var activeLeagueId: String? by mutableStateOf(preferences.getString("activeLeague", null))
        private set

    val activeLeague: LeagueEntry?
        get() {
            val leagues: List<LeagueEntry> = library?.manifest?.leagues?.sortedBy { it.sortOrder }.orEmpty()
            return leagues.find { it.id == activeLeagueId } ?: leagues.firstOrNull()
        }

    init {
        viewModelScope.launch {
            try {
                library = withContext(Dispatchers.IO) { store.load() }
            } catch (e: Exception) {
                message = "The stored library cannot be read: ${e.message}"
            }
        }
    }

    fun logoFile(name: String): File = store.file(name)

    fun selectLeague(id: String) {
        activeLeagueId = id
        preferences.edit().putString("activeLeague", id).apply()
    }

    fun addLeague(name: String) {
        val id: String = UUID.randomUUID().toString().uppercase()
        change { it.addLeague(id, name) }
        selectLeague(id)
    }

    fun renameLeague(id: String, name: String) = change { it.renameLeague(id, name) }

    /** Also removes the photos kept for this league. */
    fun deleteLeague(id: String) {
        File(getApplication<Application>().filesDir, "photos").listFiles()
            ?.filter { it.name.startsWith("$id.") }
            ?.forEach { it.delete() }
        preferences.edit().remove("savedLooks.$id").apply()
        change { it.deleteLeague(id) }
    }

    /** Also removes the Game Day photo kept for this home team. */
    fun deleteTeam(leagueId: String, teamId: String) {
        gameDayPhoto(leagueId, teamId).delete()
        change { it.deleteTeam(leagueId, teamId) }
    }

    fun moveTeam(fromId: String, toId: String, teamId: String) {
        gameDayPhoto(fromId, teamId).renameTo(gameDayPhoto(toId, teamId))
        change { it.moveTeam(fromId, toId, teamId) }
    }

    private fun gameDayPhoto(leagueId: String, teamId: String): File =
        File(getApplication<Application>().filesDir, "photos/$leagueId.${PostKind.GAME_DAY.key}.$teamId")

    fun removeLogo(leagueId: String, teamId: String) = change { it.removeLogo(leagueId, teamId) }

    fun setLeagueIcon(leagueId: String, uri: Uri?) = mutate { current ->
        val data: ByteArray? = uri?.let { LogoProcessor.normalizedPng(getApplication<Application>().contentResolver, it) }
        val fileName: String? = data?.let { "${UUID.randomUUID()}.png" }
        val next: Library = current.setLeagueIcon(leagueId, fileName)
        store.save(next, if (fileName != null) mapOf(fileName to data) else emptyMap())
        next
    }

    fun chooseTeams(leagueId: String, home: String?, away: String?) = change { it.chooseTeams(leagueId, home, away) }

    fun saveTeam(leagueId: String, teamId: String?, name: String, city: String, logo: Uri?) = mutate { current ->
        val data: ByteArray? = logo?.let { LogoProcessor.normalizedPng(getApplication<Application>().contentResolver, it) }
        val fileName: String? = data?.let { "${UUID.randomUUID()}.png" }
        val next: Library = current.putTeam(leagueId, teamId ?: UUID.randomUUID().toString(), name, city, fileName)
        val newFiles: Map<String, ByteArray> = if (fileName != null) mapOf(fileName to data) else emptyMap()
        store.save(next, newFiles)
        next
    }

    fun openPackage(uri: Uri) {
        viewModelScope.launch {
            try {
                pendingImport = withContext(Dispatchers.IO) {
                    val data: ByteArray = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw PackageException(PackageException.Reason.DAMAGED)
                    ScorePostPackage.read(data)
                }
            } catch (e: Exception) {
                message = e.message ?: "Could not read the file."
            } catch (e: OutOfMemoryError) {
                message = "The package is too large for this device."
            }
        }
    }

    fun applyImport(overwrite: Boolean) {
        val pack: ScorePostPackage = pendingImport ?: return
        pendingImport = null
        // The editor is back on screen before the import is stored: its fields start over afterwards, so they
        // do not keep the old texts and write them over the imported ones
        mutate(after = { restores++ }) { current ->
            history.clear()
            val result: ImportResult = LibraryImport(current, pack, overwrite, store::read).run()
            store.save(result.library, result.newFiles)
            message = result.report.text()
            result.library
        }
    }

    /** Writes the whole library to the file the user chose. */
    fun exportPackage(uri: Uri) {
        viewModelScope.launch {
            lock.withLock {
                val current: Library = library ?: return@withLock
                val resolver: ContentResolver = getApplication<Application>().contentResolver
                message = try {
                    withContext(Dispatchers.IO) {
                        val data: ByteArray = current.toPackage(store::read).toBytes()
                        checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
                    }
                    "Package exported."
                } catch (e: Exception) {
                    discard(resolver, uri)
                    "Export failed: ${e.message}"
                } catch (e: OutOfMemoryError) {
                    discard(resolver, uri)
                    "The library is too large to export on this device."
                }
            }
        }
    }

    /** Removes the empty or partial file left by a failed export. */
    private fun discard(resolver: ContentResolver, uri: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: Exception) {
            // Some providers cannot delete; the message already says that the export failed
        }
    }

    private val history = StyleHistory()
    private var historyVersion: Int by mutableStateOf(0)
    private var looksVersion: Int by mutableStateOf(0)

    /** Counts up with every undo, redo and import, so text fields take over the stored texts. */
    var restores: Int by mutableStateOf(0)
        private set

    /** A change from the Post screen; changes of the look can be undone. */
    fun edit(layoutChange: (Library) -> Library) = mutate { current ->
        val next: Library = layoutChange(current)
        store.save(next)
        val league: String? = activeLeague?.id
        if (league != null) {
            // A deleted overlay or icon takes its file with it, so nothing before that can be brought back
            if (next.manifest.overlays != current.manifest.overlays || next.manifest.icons != current.manifest.icons) {
                history.clear()
            } else if (next.styleSnapshot(league) != current.styleSnapshot(league)) {
                history.note(league, current.styleSnapshot(league), SystemClock.elapsedRealtime())
            }
            historyVersion++
        }
        next
    }

    fun canUndo(leagueId: String): Boolean = historyVersion >= 0 && history.canUndo(leagueId)
    fun canRedo(leagueId: String): Boolean = historyVersion >= 0 && history.canRedo(leagueId)
    fun undo(leagueId: String) = travel(leagueId) { current -> history.undo(leagueId, current) }
    fun redo(leagueId: String) = travel(leagueId) { current -> history.redo(leagueId, current) }

    private fun travel(leagueId: String, step: (StyleSnapshot) -> StyleSnapshot?) {
        var moved = false
        mutate(after = { if (moved) restores++ }) { current ->
            val snapshot: StyleSnapshot? = step(current.styleSnapshot(leagueId))
            historyVersion++
            if (snapshot == null) return@mutate current
            moved = true
            current.restoreStyle(leagueId, snapshot).also { store.save(it) }
        }
    }

    /* Saved looks stay on this device, as on iOS */

    fun savedLooks(leagueId: String): List<SavedLook> =
        if (looksVersion < 0) emptyList() else savedLooksOf(preferences.getString("savedLooks.$leagueId", null))

    private fun storeLooks(leagueId: String, looks: List<SavedLook>) {
        preferences.edit().putString("savedLooks.$leagueId", looks.toJsonText()).apply()
        looksVersion++
    }

    fun saveLook(leagueId: String, kind: PostKind, name: String) {
        val entry: SavedLook = library?.captureLook(leagueId, kind, name, UUID.randomUUID().toString()) ?: return
        storeLooks(leagueId, savedLooks(leagueId) + entry)
    }

    fun deleteLook(leagueId: String, id: String) = storeLooks(leagueId, savedLooks(leagueId).filterNot { it.id == id })

    /** An overlay being imported ([data] set) or edited. */
    var overlayDraft: OverlayDraft? by mutableStateOf<OverlayDraft?>(null)

    fun openOverlay(uri: Uri) {
        viewModelScope.launch {
            try {
                overlayDraft = withContext(Dispatchers.IO) { OverlayDraft.read(getApplication<Application>().contentResolver, uri) }
            } catch (e: Exception) {
                message = e.message ?: "Could not read the image."
            } catch (e: OutOfMemoryError) {
                message = "The image is too large for this device."
            }
        }
    }

    fun editOverlay(entry: OverlayEntry) {
        val name: String = library?.fileName(entry.file) ?: return
        viewModelScope.launch {
            val preview: Bitmap? = withContext(Dispatchers.IO) { OverlayDraft.preview(store.file(name)) }
            val format: CanvasFormat = CanvasFormat.of(entry.format) ?: CanvasFormat.PORTRAIT_4X5
            val orientation: Orientation = Orientation.of(entry.orientation) ?: Orientation.HORIZONTAL
            if (preview == null) message = "The overlay image cannot be read."
            else overlayDraft = OverlayDraft(entry.id, null, preview, entry.name, format, orientation, entry.box)
        }
    }

    /** Stores the draft. A new overlay is used right away for the post it was imported from. */
    fun saveOverlay(draft: OverlayDraft, leagueId: String, kind: PostKind,
                    follow: (Library, Library) -> Library = { _, next -> next }) {
        overlayDraft = null
        mutate { current ->
            history.clear()
            val data: ByteArray? = draft.data
            if (data == null) {
                current.updateOverlay(draft.id, draft.name, draft.format, draft.orientation, draft.box).also { store.save(it) }
            } else {
                val fileName = "${UUID.randomUUID()}.png"
                val next: Library = current.addOverlay(draft.id, draft.name, draft.format, draft.orientation, draft.box, fileName)
                    .useOverlay(leagueId, kind, draft.id)
                    .let { follow(current, it) }
                store.save(next, mapOf(fileName to data))
                next
            }
        }
    }

    fun addSponsor(uri: Uri, name: String) = mutate { current ->
        val data: ByteArray = LogoProcessor.trimmedPng(getApplication<Application>().contentResolver, uri)
        val fileName = "${UUID.randomUUID()}.png"
        val next: Library = current.addSponsor(UUID.randomUUID().toString(), name, fileName)
        store.save(next, mapOf(fileName to data))
        next
    }

    /** Stores an own icon and puts it in front of the Game Day text [item]. */
    fun importIcon(uri: Uri, leagueId: String, item: String) = mutate { current ->
        val resolver: ContentResolver = getApplication<Application>().contentResolver
        val data: ByteArray = LogoProcessor.trimmedPng(resolver, uri)
        val display: String = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "Icon"
        val id: String = UUID.randomUUID().toString().uppercase()
        val fileName = "${UUID.randomUUID()}.png"
        val next: Library = current.addIcon(id, display.substringBeforeLast('.'), fileName)
            .setItemValue(leagueId, item, "icon", JsonPrimitive("icon:$id"))
        store.save(next, mapOf(fileName to data))
        next
    }

    /** Copies a TrueType or OpenType font into the library. */
    fun importFont(uri: Uri) = mutate { current ->
        val resolver: ContentResolver = getApplication<Application>().contentResolver
        val fileName: String = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "font.ttf"
        val extension: String = fileName.substringAfterLast('.', "").lowercase()
        require(extension == "ttf" || extension == "otf") { "A font must be a .ttf or .otf file." }
        val data: ByteArray = checkNotNull(resolver.openInputStream(uri)) { "Could not open the file." }.use { it.readBytes() }
        val name: String = requireNotNull(FontName.postScript(data)) { "This font has no usable name." }

        val temporary = File(getApplication<Application>().cacheDir, "import.$extension")
        temporary.writeBytes(data)
        val typeface: Typeface? = Typeface.Builder(temporary).build()
        temporary.delete()
        requireNotNull(typeface) { "Android cannot read this font." }

        val storedName = "${UUID.randomUUID()}.$extension"
        val next: Library = current.addFont(fileName, storedName)
        store.save(next, mapOf(storedName to data))
        message = "Font $name imported."
        next
    }

    private fun change(edit: (Library) -> Library) = mutate { current -> edit(current).also { store.save(it) } }

    /** One change at a time, off the main thread. */
    private fun mutate(after: () -> Unit = {}, work: (Library) -> Library) {
        viewModelScope.launch {
            lock.withLock {
                val current: Library = library ?: return@withLock
                try {
                    library = withContext(Dispatchers.IO) { work(current) }
                    after()
                } catch (e: Exception) {
                    message = e.message ?: "That did not work."
                }
            }
        }
    }
}
