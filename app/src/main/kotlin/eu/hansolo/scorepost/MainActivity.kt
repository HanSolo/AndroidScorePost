package eu.hansolo.scorepost

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val library: LibraryViewModel by viewModels()
    private val editor: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not again when the screen is only rebuilt
        if (savedInstanceState == null) open(intent)
        val preferences: SharedPreferences = getSharedPreferences("app", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var showLibrary: Boolean by rememberSaveable { mutableStateOf(false) }
                var showIntro: Boolean by rememberSaveable { mutableStateOf(!preferences.getBoolean("introSeen", false)) }
                Scaffold(
                    modifier  = Modifier.imePadding(),
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(selected = !showLibrary, onClick = { showLibrary = false },
                                              icon = { Text("▣") }, label = { Text("Post") })
                            NavigationBarItem(selected = showLibrary, onClick = { showLibrary = true },
                                              icon = { Text("☰") }, label = { Text("Library") })
                        }
                    }
                ) { insets ->
                    Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
                        // The question how to import is asked on the library screen
                        if (showLibrary || library.pendingImport != null) LibraryScreen(library, onShowIntro = { showIntro = true }) else EditorScreen(library, editor)
                    }
                }
                if (showIntro) {
                    IntroTour {
                        preferences.edit().putBoolean("introSeen", true).apply()
                        showIntro = false
                    }
                }
                library.message?.let { text: String ->
                    AlertDialog(
                        onDismissRequest = { library.message = null },
                        text             = { Text(text) },
                        confirmButton    = { TextButton(onClick = { library.message = null }) { Text("OK") } }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    /** A .scorepost file chosen in another app. */
    private fun open(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        intent.data?.let { library.openPackage(it) }
    }
}
