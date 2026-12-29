package eu.hansolo.scorepost

import android.app.Application
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.hansolo.scorepost.core.carriedOffsets
import eu.hansolo.scorepost.core.toJsonText
import eu.hansolo.scorepost.core.itemGroupsOf
import eu.hansolo.scorepost.core.Selection
import eu.hansolo.scorepost.core.ItemGroups
import eu.hansolo.scorepost.core.CanvasFormat
import eu.hansolo.scorepost.core.DrawItem
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.PhotoInfo
import eu.hansolo.scorepost.core.PhotoTransform
import eu.hansolo.scorepost.core.Post
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.PostRequest
import eu.hansolo.scorepost.core.TextMeasurer
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which post is being edited. */
data class Target(val league: String, val kind: PostKind, val owner: String? = null) {
    /** Scores and format are kept per league and kind of post. */
    val key: String get() = "$league.${kind.key}"

    /** Photo, zoom and note; Game Day keeps them per home team, like iOS. */
    val photoKey: String get() = if (kind == PostKind.GAME_DAY && owner != null) "$key.$owner" else key
}

data class Inputs(val homeScore: Int, val awayScore: Int, val format: CanvasFormat, val transform: PhotoTransform)

/** Photo, scores, format and zoom of the posts. Teams and layouts live in the library. */
class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences: SharedPreferences = application.getSharedPreferences("editor", Context.MODE_PRIVATE)
    private val photos: File = File(application.filesDir, "photos").apply { mkdirs() }
    private val images = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private var cachedPhoto: Pair<String, Bitmap>? = null
    private var cachedAdjusted: Pair<String, Bitmap>? = null
    private var cachedBackdrop: Pair<String, Bitmap>? = null
    private var cachedFonts: Pair<List<String>, Fonts>? = null
    @Volatile private var cachedDenoised: Pair<String, Bitmap>? = null
    private var denoiseKey: String? = null
    private var denoiseJob: Job? = null
    private var moveHintJob: Job? = null
    /** ISO of the picked photos, as far as the files said; not kept for the next start. */
    private var isoByPhoto: Map<String, Int> by mutableStateOf(emptyMap<String, Int>())

    fun photoIso(target: Target): Int? = isoByPhoto[target.photoKey]

    /** True for a moment after one of the first photos was picked: it can be moved and zoomed. */
    var moveHint: Boolean by mutableStateOf(false)
        private set

    /** Counts up when a noise reduced photo is ready, so the preview is rebuilt. */
    var denoiseVersion: Int by mutableStateOf(0)
        private set

    var kind: PostKind by mutableStateOf(PostKind.HALFTIME)
    var status: String? by mutableStateOf(null)

    /** Counts up when a new photo was picked, so the preview is rebuilt. */
    var photoVersion: Int by mutableStateOf(0)
        private set
    private var inputs: Map<String, Inputs> by mutableStateOf(emptyMap())
    private var transforms: Map<String, PhotoTransform> by mutableStateOf(emptyMap())
    private val settings: SharedPreferences = preferences

    /* What the user set up, remembered for the next start */
    var designMode: Boolean by mutableStateOf(settings.getBoolean("designMode", false))
        private set
    var safeZone: Boolean by mutableStateOf(settings.getBoolean("safeZone", false))
        private set
    var jpeg: Boolean by mutableStateOf(settings.getBoolean("jpeg", false))
        private set
    var grid: Boolean by mutableStateOf(settings.getBoolean("grid", false))
        private set
    var gridStep: Double by mutableStateOf(settings.getFloat("gridStep", 0.05f).toDouble())
        private set
    var panelSize: Int by mutableStateOf(settings.getInt("panelSize", 0))
        private set

    /** The item picked in the preview while arranging. */
    /* The selected item (its settings are shown) and the ones picked in addition */
    private var primary: String? by mutableStateOf<String?>(null)
    private var extra: Set<String> by mutableStateOf(emptySet<String>())
    private var groupCache: Map<String, ItemGroups> by mutableStateOf(emptyMap<String, ItemGroups>())
    /** While on, a tap adds an item to the selection or takes it out. */
    var multiSelect: Boolean by mutableStateOf(false)

    /** Setting it drops what was picked in addition. */
    var selected: String?
        get() = primary
        set(value) { primary = value; extra = emptySet() }

    val pickedSeveral: Boolean get() = extra.isNotEmpty()

    fun selection(league: String, kind: PostKind, existing: List<String>): Set<String> =
        Selection(primary, extra).effective(groups(league, kind), existing)

    fun toggleSelection(league: String, kind: PostKind, name: String) {
        val next: Selection = Selection(primary, extra).toggled(name, groups(league, kind))
        primary = next.primary
        extra = next.extra
    }

    /** Groups are kept on this device, per league and kind of post. */
    fun groups(league: String, kind: PostKind): ItemGroups {
        val key = "groups.$league.${kind.key}"
        return groupCache[key] ?: itemGroupsOf(preferences.getString(key, null))
    }

    fun setGroups(league: String, kind: PostKind, groups: ItemGroups) {
        val key = "groups.$league.${kind.key}"
        preferences.edit().putString(key, groups.toJsonText()).apply()
        groupCache = groupCache + (key to groups)
    }
    var saving: Boolean by mutableStateOf(false)
        private set

    /** While true the preview shows the photo without overlay and texts. */
    var comparing: Boolean by mutableStateOf(false)

    /** Halftime is over: the final starts with the same score and, if it has no photo yet, the same photo. */
    fun continueAsFinal(league: String) {
        val half = Target(league, PostKind.HALFTIME)
        val full = Target(league, PostKind.FINAL)
        val score: Inputs = inputs(half)
        setScores(full, score.homeScore, score.awayScore)
        viewModelScope.launch {
            if (!hasPhoto(full) && hasPhoto(half)) {
                val transform: PhotoTransform = inputs(half).transform
                try {
                    withContext(Dispatchers.IO) { File(photos, half.photoKey).copyTo(File(photos, full.photoKey)) }
                    preferences.edit().putString("${full.photoKey}.note", photoNote(half)).apply()
                    setTransform(full, transform)
                    photoVersion++
                } catch (e: Exception) {
                    status = "The photo could not be copied."
                }
            }
            kind = PostKind.FINAL
        }
    }

    fun chooseDesignMode(on: Boolean) { designMode = on; settings.edit().putBoolean("designMode", on).apply() }
    fun chooseSafeZone(on: Boolean) { safeZone = on; settings.edit().putBoolean("safeZone", on).apply() }
    fun chooseJpeg(on: Boolean) { jpeg = on; settings.edit().putBoolean("jpeg", on).apply() }
    fun chooseGrid(on: Boolean) { grid = on; settings.edit().putBoolean("grid", on).apply() }
    fun chooseGridStep(step: Double) { gridStep = step; settings.edit().putFloat("gridStep", step.toFloat()).apply() }
    fun choosePanelSize(size: Int) { panelSize = size.coerceIn(0, 2); settings.edit().putInt("panelSize", panelSize).apply() }

    fun inputs(target: Target): Inputs {
        val kept: Inputs = inputs[target.key] ?: stored(target.key)
        return kept.copy(transform = transforms[target.photoKey] ?: storedTransform(target))
    }

    fun setScores(target: Target, home: Int, away: Int) =
        update(target, inputs(target).copy(homeScore = home.coerceIn(0, 199), awayScore = away.coerceIn(0, 199)))

    fun setFormat(target: Target, format: CanvasFormat) = update(target, inputs(target).copy(format = format))

    /**
     * Another overlay, or none: what the user moved follows the new layout, and without an imported overlay the
     * format is 4:5 again (the format of an overlay only belongs to the overlay).
     */
    fun chooseOverlay(model: LibraryViewModel, target: Target, hadOverlay: Boolean, custom: Boolean,
                      change: (Library) -> Library) {
        val before: CanvasFormat = inputs(target).format
        val after: CanvasFormat = if (hadOverlay && !custom) CanvasFormat.PORTRAIT_4X5 else before
        if (after != before) setFormat(target, after)
        model.edit { current: Library -> followed(model, target.league, target.kind, current, change(current), before, after) }
    }

    /** [next] with the moved items carried over from the layout of [current]. */
    fun followed(model: LibraryViewModel, leagueId: String, kind: PostKind, current: Library, next: Library,
                 before: CanvasFormat, after: CanvasFormat): Library {
        // Only the frames matter here, and they do not depend on the measured text (except for a turned title)
        val measurer = TextMeasurer { text, _, size -> text.length * size * 0.5 }
        fun post(library: Library, format: CanvasFormat): Post? {
            val league: LeagueEntry = library.manifest.leagues.find { it.id == leagueId } ?: return null
            return PostComposer.compose(
                PostRequest(library, league, kind, 0, 0, format) { name: String ->
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(model.logoFile(name).path, options)
                    if (options.outHeight > 0) options.outWidth.toDouble() / options.outHeight else null
                }, measurer
            )
        }
        val old: Post = post(current, before) ?: return next
        val new: Post = post(next, after) ?: return next
        return next.carriedOffsets(leagueId, kind, old, new)
    }

    fun setTransform(target: Target, transform: PhotoTransform) {
        transforms = transforms + (target.photoKey to transform)
        preferences.edit()
            .putFloat("${target.photoKey}.scale", transform.scale.toFloat())
            .putFloat("${target.photoKey}.x", transform.centerX.toFloat())
            .putFloat("${target.photoKey}.y", transform.centerY.toFloat())
            .apply()
    }

    private fun update(target: Target, value: Inputs) {
        inputs = inputs + (target.key to value)
        preferences.edit()
            .putInt("${target.key}.home", value.homeScore)
            .putInt("${target.key}.away", value.awayScore)
            .putString("${target.key}.format", value.format.key)
            .apply()
    }

    private fun stored(key: String): Inputs = Inputs(
        preferences.getInt("$key.home", 0),
        preferences.getInt("$key.away", 0),
        CanvasFormat.of(preferences.getString("$key.format", null)) ?: CanvasFormat.PORTRAIT_4X5,
        PhotoTransform()
    )

    private fun storedTransform(target: Target): PhotoTransform {
        // A photo from before 0.18 has its zoom under the key without the team
        val key: String = if (preferences.contains("${target.photoKey}.scale") || File(photos, target.photoKey).exists()) target.photoKey
                          else target.key
        return PhotoTransform(preferences.getFloat("$key.scale", 1f).toDouble(),
                              preferences.getFloat("$key.x", 0.5f).toDouble(),
                              preferences.getFloat("$key.y", 0.5f).toDouble())
    }

    /** Before 0.18 Game Day had one photo per league. It goes to the home team that is chosen first. */
    private fun adopt(target: Target) {
        val old = File(photos, target.key)
        val new = File(photos, target.photoKey)
        if (target.photoKey == target.key || new.exists() || !old.isFile) return
        val transform: PhotoTransform = storedTransform(target)
        val note: String? = preferences.getString("${target.key}.note", null)
        if (old.renameTo(new)) {
            preferences.edit()
                .putFloat("${target.photoKey}.scale", transform.scale.toFloat())
                .putFloat("${target.photoKey}.x", transform.centerX.toFloat())
                .putFloat("${target.photoKey}.y", transform.centerY.toFloat())
                .putString("${target.photoKey}.note", note)
                .apply()
        }
    }

    fun hasPhoto(target: Target): Boolean {
        photoVersion   // read, so the screen follows a new pick
        return File(photos, target.photoKey).isFile || File(photos, target.key).isFile
    }

    fun removePhoto(target: Target) {
        adopt(target)
        File(photos, target.photoKey).delete()
        isoByPhoto = isoByPhoto - target.photoKey
        preferences.edit().remove("${target.photoKey}.note").apply()
        setTransform(target, PhotoTransform())
        cachedPhoto = null
        cachedAdjusted = null
        cachedBackdrop = null
        cachedDenoised = null
        photoVersion++
    }

    /** A note about the current photo of this post, kept with the photo. */
    fun photoNote(target: Target): String? {
        photoVersion   // read, so the screen follows a new pick
        return preferences.getString("${target.photoKey}.note", null)
    }

    /** Keeps a copy of the picked photo, so it is still there after the app was closed. */
    fun pickPhoto(target: Target, uri: Uri, name: String = "") {
        viewModelScope.launch {
            var iso: Int? = null
            try {
                withContext(Dispatchers.IO) {
                    val temporary = File(photos, "${target.photoKey}.tmp")
                    val resolver: ContentResolver = getApplication<Application>().contentResolver
                    var note: String? = null
                    iso = PhotoFiles.iso(resolver, uri)
                    if (PhotoFiles.isRaw(name)) {
                        // Only the embedded preview is kept, not the RAW data
                        val picture: Bitmap = PhotoFiles.rawImage(resolver, uri, MAX_PHOTO)
                        if (PhotoInfo.isSmallPreview(picture.width, picture.height)) {
                            note = "This RAW file only has a small preview (${picture.width} × ${picture.height}). " +
                                   "The post may look soft; a JPEG from the camera is sharper."
                        }
                        temporary.outputStream().use { check(picture.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                    } else {
                        resolver.openInputStream(uri)!!.use { input -> temporary.outputStream().use { input.copyTo(it) } }
                    }
                    check(temporary.renameTo(File(photos, target.photoKey)))
                    preferences.edit().putString("${target.photoKey}.note", note).apply()
                }
                cachedPhoto = null
                cachedAdjusted = null
                cachedBackdrop = null
                cachedDenoised = null
                setTransform(target, PhotoTransform())
                status = null
                isoByPhoto = iso?.let { isoByPhoto + (target.photoKey to it) } ?: (isoByPhoto - target.photoKey)
                photoVersion++
                showMoveHint()
            } catch (e: Exception) {
                status = "The photo could not be read."
            } catch (e: OutOfMemoryError) {
                status = "Not enough memory for this photo."
            }
        }
    }

    private fun showMoveHint() {
        val shown: Int = preferences.getInt("moveHintCount", 0)
        if (shown >= MOVE_HINTS) return
        preferences.edit().putInt("moveHintCount", shown + 1).apply()
        moveHint = true
        moveHintJob?.cancel()
        moveHintJob = viewModelScope.launch {
            delay(2400)
            moveHint = false
        }
    }

    fun hideMoveHint() { moveHint = false }

    /** Composes the post and loads its images. Call off the main thread. */
    @Synchronized
    fun scene(library: Library, league: LeagueEntry, target: Target, home: Int, away: Int, format: CanvasFormat,
              file: (String) -> File): Scene {
        val fontFiles: List<String> = library.manifest.fonts.mapNotNull { library.fileName(it.file) }
        val fonts: Fonts = cachedFonts?.takeIf { it.first == fontFiles }?.second
            ?: Fonts.load(getApplication<Application>().assets, library, file).also { cachedFonts = Pair(fontFiles, it) }
        val measurer = TextMeasurer { text, font, size -> fonts.paint(font, size).measureText(text).toDouble() }
        val post: Post = PostComposer.compose(
            PostRequest(library, league, target.kind, home, away, format) { name: String ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file(name).path, options)
                if (options.outHeight > 0) options.outWidth.toDouble() / options.outHeight else null
            }, measurer
        )
        // A turned text may carry an icon of its own
        val flat: List<DrawItem> = post.items.flatMap { if (it is DrawItem.Turned) it.items else listOf(it) }
        val used: List<String> = flat.mapNotNull {
            when (it) {
                is DrawItem.Overlay -> it.file
                is DrawItem.Picture -> it.file
                is DrawItem.Icon    -> it.file
                else                -> null
            }
        }
        val bitmaps: Map<String, Bitmap> = used.mapNotNull { name ->
            val bitmap: Bitmap? = images.get(name) ?: BitmapFactory.decodeFile(file(name).path)?.also { images.put(name, it) }
            bitmap?.let { name to it }
        }.toMap()
        val original: Bitmap? = photo(target)
        // Noise reduction takes a moment: until it is ready the preview shows the photo without it
        val key = "${target.photoKey}.$photoVersion.${post.denoise}"
        val wanted: Boolean = post.denoise > 0.004
        val cleaned: Bitmap? = cachedDenoised?.takeIf { wanted && it.first == key }?.second
        if (wanted && cleaned == null && original != null) requestDenoise(key, original, post.denoise)
        val photo: Bitmap? = original?.let { adjusted(target, cleaned ?: it, post.brightness, post.contrast) }
        val finished: (() -> Bitmap)? = if (!wanted || cleaned != null || original == null) null else {
            { PhotoAdjusted.of(PhotoAdjusted.denoised(original, post.denoise) { true }!!, post.brightness, post.contrast) }
        }
        // The blurred backdrop is made from the photo as it was taken, as on iOS
        val backdrop: Bitmap? = original?.let {
            val key = "${target.photoKey}.$photoVersion.${post.format.key}.${post.photoMono}"
            cachedBackdrop?.takeIf { cached -> cached.first == key }?.second
                ?: PostRenderer.backdrop(it, post.format.width, post.format.height, post.photoMono)
                    .also { made -> cachedBackdrop = Pair(key, made) }
        }
        return Scene(post, bitmaps, photo, backdrop, fonts, finished)
    }

    /** The same scene with the layout of [library], reusing the loaded images. Cheap enough while dragging. */
    fun recompose(scene: Scene, library: Library, league: LeagueEntry, target: Target, home: Int, away: Int,
                  format: CanvasFormat): Scene {
        val measurer = TextMeasurer { text, font, size -> scene.fonts.paint(font, size).measureText(text).toDouble() }
        val current: LeagueEntry = library.manifest.leagues.find { it.id == league.id } ?: league
        val post: Post = PostComposer.compose(
            PostRequest(library, current, target.kind, home, away, format) { name: String ->
                scene.images[name]?.let { it.width.toDouble() / it.height }
            }, measurer
        )
        return Scene(post, scene.images, scene.photo, scene.backdrop, scene.fonts, scene.finished)
    }

    /** A changed copy of the photo; the picked photo itself stays as it is. */
    private fun adjusted(target: Target, photo: Bitmap, brightness: Double, contrast: Double): Bitmap {
        if (brightness == 0.0 && contrast == 0.0) {
            cachedAdjusted = null
            return photo
        }
        val key = "${target.photoKey}.$photoVersion.$brightness.$contrast.${System.identityHashCode(photo)}"
        cachedAdjusted?.let { if (it.first == key) return it.second }
        return PhotoAdjusted.of(photo, brightness, contrast).also { cachedAdjusted = Pair(key, it) }
    }

    /** Calculates in the background after a short pause, so that only the last setting of a slider is worked on. */
    private fun requestDenoise(key: String, photo: Bitmap, strength: Double) {
        viewModelScope.launch {
            if (denoiseKey == key && denoiseJob?.isActive == true) return@launch
            denoiseJob?.cancel()
            denoiseKey = key
            denoiseJob = viewModelScope.launch {
                delay(250)
                try {
                    val result: Bitmap? = withContext(Dispatchers.Default) {
                        PhotoAdjusted.denoised(photo, strength) { isActive }
                    }
                    if (result != null) {
                        cachedDenoised = Pair(key, result)
                        denoiseVersion++
                    }
                } catch (e: OutOfMemoryError) {
                    status = "Not enough memory for the noise reduction."
                }
            }
        }
    }

    private fun photo(target: Target): Bitmap? {
        adopt(target)
        val key = "${target.photoKey}.$photoVersion"
        cachedPhoto?.let { if (it.first == key) return it.second }
        val stored = File(photos, target.photoKey)
        if (!stored.isFile) return null
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(stored)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest: Int = max(info.size.width, info.size.height)
                if (longest > MAX_PHOTO) {
                    decoder.setTargetSize(info.size.width * MAX_PHOTO / longest, info.size.height * MAX_PHOTO / longest)
                }
            }.also { cachedPhoto = Pair(key, it) }
        } catch (e: Exception) {
            null
        }
    }

    /** Draws the post at full size and stores it as PNG or JPEG in Pictures/ScorePost. */
    fun save(scene: Scene, transform: PhotoTransform) {
        if (saving) return
        saving = true
        val jpeg: Boolean = this.jpeg
        viewModelScope.launch {
            status = try {
                // The saved picture always has exactly the chosen noise reduction
                val ready: Scene = withContext(Dispatchers.Default) {
                    scene.finished?.let {
                        Scene(scene.post, scene.images, it(), scene.backdrop, scene.fonts)
                    } ?: scene
                }
                withContext(Dispatchers.IO) { write(ready, transform, jpeg) }
                "Saved to Pictures/ScorePost."
            } catch (e: Exception) {
                "Saving failed: ${e.message}"
            } catch (e: OutOfMemoryError) {
                "Saving failed: not enough memory."
            } finally {
                saving = false
            }
        }
    }

    private fun write(scene: Scene, transform: PhotoTransform, jpeg: Boolean) {
        val bitmap: Bitmap = Bitmap.createBitmap(scene.post.format.width, scene.post.format.height, Bitmap.Config.ARGB_8888)
        PostRenderer.draw(Canvas(bitmap), scene, transform)
        val resolver: ContentResolver = getApplication<Application>().contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ScorePost-${UUID.randomUUID().toString().take(8)}.${if (jpeg) "jpg" else "png"}")
            put(MediaStore.Images.Media.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ScorePost")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri: Uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { val type: Bitmap.CompressFormat = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                check(bitmap.compress(type, if (jpeg) 95 else 100, it)) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private companion object {
        const val MAX_PHOTO: Int = 4096
        const val MOVE_HINTS: Int = 4
    }
}
