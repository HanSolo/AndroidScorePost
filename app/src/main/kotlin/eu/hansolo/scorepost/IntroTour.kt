package eu.hansolo.scorepost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private data class IntroPage(val symbol: String, val title: String, val text: String)

private val PAGES: List<IntroPage> = listOf(
    IntroPage("👥", "Set up your teams",
              "Open the Library tab. Create a league, add your teams with their logos and, if you like, your sponsors. " +
              "Already using ScorePost on another device? Just import your .scorepost package."),
    IntroPage("📷", "Choose post and photo",
              "On the Post tab choose Halftime, Final, Game Day or Player. Then pick a picture on the Photo tab, " +
              "or use Files to browse a folder with star ratings and camera RAW files."),
    IntroPage("✏️", "Make it yours",
              "Quick mode is all you need during a game. Design mode adds Layout, Text and, for Game Day, Design. " +
              "On Layout or Design tap a logo or text, then drag it where you want it. " +
              "Double tap a slider's name to reset it."),
    IntroPage("💾", "Save and share",
              "Save stores the image in Pictures/ScorePost. ScorePost never posts anything itself: " +
              "you share the image from your social media app.")
)

/** A few pages shown on the first start, and again on request. */
@Composable
fun IntroTour(onDone: () -> Unit) {
    var index: Int by rememberSaveable { mutableIntStateOf(0) }
    val page: IntroPage = PAGES[index]
    Dialog(onDismissRequest = { if (index > 0) index-- else onDone() },
           properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                       horizontalAlignment = Alignment.CenterHorizontally,
                       verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text(page.symbol, Modifier.padding(top = 48.dp), fontSize = 72.sp)
                    Text(page.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Text(page.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
                Text("${index + 1} of ${PAGES.size}", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onDone) { Text("Skip") }
                    Row {
                        if (index > 0) TextButton(onClick = { index-- }) { Text("Back") }
                        Button(onClick = { if (index < PAGES.lastIndex) index++ else onDone() }) {
                            Text(if (index < PAGES.lastIndex) "Next" else "Get started")
                        }
                    }
                }
            }
        }
    }
}
