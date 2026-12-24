package eu.hansolo.scorepost

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.Slider
import android.provider.DocumentsContract
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val thumbnails = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
}

/** Only a few photos are decoded at the same time, so scrolling does not run out of memory. */
private val decoding = Dispatchers.IO.limitedParallelism(3)

/** A grid of the photos in a folder of the user's choice, with their stars. The folder is remembered. */
@Composable
fun PhotoBrowser(onPick: (Uri, String) -> Unit, onClose: () -> Unit) {
    val context: Context = LocalContext.current
    val resolver: ContentResolver = context.contentResolver
    val preferences: SharedPreferences = remember { context.getSharedPreferences("browser", Context.MODE_PRIVATE) }
    var tree: Uri? by remember { mutableStateOf(preferences.getString("tree", null)?.let { Uri.parse(it) }) }
    // The way from the chosen folder to the one shown: document id and name
    var path: List<Pair<String, String>> by remember { mutableStateOf(emptyList()) }
    var minimum: Int by remember { mutableStateOf(preferences.getInt("stars", 0)) }
    var thumbSize: Float by remember { mutableFloatStateOf(preferences.getFloat("thumbSize", 120f)) }

    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            preferences.edit().putString("tree", uri.toString()).apply()
            path = emptyList()
            tree = uri
        }
    }

    val folderId: String? = tree?.let { path.lastOrNull()?.first ?: DocumentsContract.getTreeDocumentId(it) }
    // null while loading
    val listing: Result<List<Entry>>? by produceState<Result<List<Entry>>?>(null, tree, folderId) {
        value = null
        val chosen: Uri = tree ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { PhotoFiles.list(resolver, chosen, folderId!!) } }
    }
    val entries: List<Entry> = listing?.getOrNull() ?: emptyList()
    val ratings = remember(tree, folderId) { mutableStateMapOf<String, Int>() }
    LaunchedEffect(entries) {
        entries.filter { !it.folder }.forEach { entry: Entry ->
            ratings[entry.id] = withContext(decoding) { PhotoFiles.rating(resolver, entry) }
        }
    }

    val photos: List<Entry> = entries.filter { !it.folder }
    val shown: List<Entry> = entries.filter { it.folder || minimum == 0 || (ratings[it.id] ?: 0) >= minimum }

    Dialog(onDismissRequest = { if (path.isEmpty()) onClose() else path = path.dropLast(1) },
           properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("Close") }
                    if (path.isNotEmpty()) TextButton(onClick = { path = path.dropLast(1) }) { Text("Up") }
                    Text(path.lastOrNull()?.second ?: "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    OutlinedButton(onClick = { chooser.launch(tree) }) { Text("Choose folder") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..5).forEach { stars: Int ->
                        FilterChip(selected = minimum == stars, onClick = {
                            minimum = stars
                            preferences.edit().putInt("stars", stars).apply()
                        }, label = {
                            Text(when (stars) { 0 -> "All"; 1 -> "Rated"; 5 -> "5★"; else -> "$stars★+" })
                        })
                    }
                }
                val note: String? = when {
                    tree == null                         -> "Choose the folder with your photos."
                    listing == null                      -> "Loading…"
                    listing!!.isFailure                  -> "The folder cannot be read. Choose it again."
                    ratings.size < photos.size           -> "Reading stars ${ratings.size}/${photos.size}"
                    shown.isEmpty() && minimum > 0       -> "No photos with that many stars."
                    shown.isEmpty()                      -> "No photos in this folder."
                    else                                 -> null
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                LazyVerticalGrid(GridCells.Adaptive(thumbSize.dp), Modifier.weight(1f),
                                 horizontalArrangement = Arrangement.spacedBy(4.dp),
                                 verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(shown, key = { it.id }, span = { GridItemSpan(if (it.folder) maxLineSpan else 1) }) { entry: Entry ->
                        if (entry.folder) {
                            TextButton(onClick = { path = path + (entry.id to entry.name) }) { Text("📁 ${entry.name}") }
                        } else {
                            Cell(resolver, entry, ratings[entry.id] ?: 0, if (thumbSize > 170f) 1000 else 500) { onPick(entry.uri, entry.name) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Size", style = MaterialTheme.typography.bodySmall)
                    Slider(value = thumbSize, onValueChange = { thumbSize = it }, valueRange = 80f..380f, modifier = Modifier.weight(1f),
                           onValueChangeFinished = { preferences.edit().putFloat("thumbSize", thumbSize).apply() })
                }
            }
        }
    }
}

@Composable
private fun Cell(resolver: ContentResolver, entry: Entry, stars: Int, pixels: Int, onClick: () -> Unit) {
    val key = "${entry.uri}.${entry.modified}.$pixels"
    val picture: Bitmap? by produceState<Bitmap?>(thumbnails.get(key), key) {
        if (value == null) {
            value = withContext(decoding) {
                runCatching { PhotoFiles.thumbnail(resolver, entry, pixels) }.getOrNull()?.also { thumbnails.put(key, it) }
            }
        }
    }
    Column(Modifier.clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            picture?.let {
                Image(it.asImageBitmap(), entry.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        Text("★".repeat(stars.coerceAtLeast(0)), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Text(entry.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
