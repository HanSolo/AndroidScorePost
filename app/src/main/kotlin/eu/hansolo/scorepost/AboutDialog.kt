package eu.hansolo.scorepost

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val PRIVACY_POLICY: String = "https://hansolo.github.io/scorepost-site/privacy.html"

/** Version, a short privacy note, the licenses and the way back to the intro. */
@Composable
fun AboutDialog(onShowIntro: () -> Unit, onClose: () -> Unit) {
    val context: Context = LocalContext.current
    val uriHandler: UriHandler = LocalUriHandler.current
    var licenses: Boolean by rememberSaveable { mutableStateOf(false) }
    val version: String = remember {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "Version ${info.versionName} (${info.longVersionCode})"
    }
    Dialog(onDismissRequest = { if (licenses) licenses = false else onClose() },
           properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState()),
                   verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = { if (licenses) licenses = false else onClose() }) { Text(if (licenses) "Back" else "Close") }
                if (licenses) {
                    val text: String = remember {
                        runCatching { context.assets.open("fonts/FontLicenses.txt").bufferedReader().use { it.readText() } }
                            .getOrDefault("The license text is missing from this build.")
                    }
                    SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(R.drawable.app_icon), contentDescription = null, modifier = Modifier.size(96.dp))
                        Text("ScorePost", style = MaterialTheme.typography.headlineSmall)
                        Text(version, style = MaterialTheme.typography.bodySmall)
                        Text("Score images for team photographers.")
                    }
                    Text("Help", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = onShowIntro) { Text("Show the quick tour") }
                    Text("Privacy", style = MaterialTheme.typography.titleMedium)
                    Text("No account, no ads, no tracking. Your photos and logos stay on your device. ScorePost only adds " +
                         "finished images to Pictures/ScorePost and reads only the photos and folders you choose.",
                         style = MaterialTheme.typography.bodySmall)
                    // Google Play asks for the policy inside the app as well; the browser opens it
                    OutlinedButton(onClick = { runCatching { uriHandler.openUri(PRIVACY_POLICY) } }) { Text("Privacy policy") }
                    Text("Licenses", style = MaterialTheme.typography.titleMedium)
                    Text("ScorePost is open source under the Apache License 2.0.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { licenses = true }) { Text("Font licenses") }
                    Text("Team logos, sponsor logos and overlays belong to their owners. Add only what you are allowed to use.",
                         style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
