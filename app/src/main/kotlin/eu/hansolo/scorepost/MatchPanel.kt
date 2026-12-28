package eu.hansolo.scorepost

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.delay
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.hansolo.scorepost.core.LeagueEntry
import eu.hansolo.scorepost.core.Library
import eu.hansolo.scorepost.core.LookValues
import eu.hansolo.scorepost.core.PostComposer
import eu.hansolo.scorepost.core.PostKind
import eu.hansolo.scorepost.core.TeamEntry
import eu.hansolo.scorepost.core.gameDaySettings
import eu.hansolo.scorepost.core.layoutSettings
import eu.hansolo.scorepost.core.lookValues
import eu.hansolo.scorepost.core.setGameDayFlag
import eu.hansolo.scorepost.core.setLookFlag
import eu.hansolo.scorepost.core.setShowTitle

/** The Match tab: everything that changes from game to game. */
@Composable
fun MatchPanel(model: LibraryViewModel, library: Library, league: LeagueEntry, target: Target, inputs: Inputs,
               editor: EditorViewModel) {
    val kind: PostKind = target.kind
    val scores: Boolean = kind == PostKind.HALFTIME || kind == PostKind.FINAL
    if (kind != PostKind.PLAYER) Teams(model, league, target, inputs, editor)
    if (scores) {
        val teams: Map<String, TeamEntry> = league.teams.associateBy { it.id }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ScoreColumn(teams[league.homeTeam]?.city?.ifEmpty { null } ?: "Home", inputs.homeScore, Modifier.weight(1f)) {
                editor.setScores(target, it, inputs.awayScore)
            }
            ScoreColumn(teams[league.awayTeam]?.city?.ifEmpty { null } ?: "Opponent", inputs.awayScore, Modifier.weight(1f)) {
                editor.setScores(target, inputs.homeScore, it)
            }
        }
    }
    TitleField(model, library, league, kind)
    when (kind) {
        PostKind.PLAYER   -> PlayerMatch(model, league)
        PostKind.GAME_DAY -> {
            DateAndTime(model, league)
            AddressField(model, league)
            Text("Text lines", style = MaterialTheme.typography.titleSmall)
            repeat(5) { index: Int -> TextLine(model, league, index) }
            InfoNote("Layout, address and text lines are saved for the home team. Empty or switched-off lines are not shown.")
        }
        PostKind.HALFTIME -> OutlinedButton(onClick = { editor.continueAsFinal(league.id) }, modifier = Modifier.fillMaxWidth()) {
            Text("Continue as Final")
        }
        PostKind.FINAL    -> Unit
    }
    if (editor.designMode) Section("Show on the post", "match.show", open = false) { Shown(model, library, league, kind) }
}

/** Home and away, on halftime and final with a button that swaps them together with the scores. */
@Composable
private fun Teams(model: LibraryViewModel, league: LeagueEntry, target: Target, inputs: Inputs, editor: EditorViewModel) {
    val teams: List<TeamEntry> = league.teams.sortedBy { it.name.lowercase() }
    val options: List<Pair<String, String>> = teams.map { it.id to "${it.name} (${it.city})" }
    Setting("Home") {
        Choice(teams.find { it.id == league.homeTeam }?.name ?: "Home team", options) { id: String ->
            model.chooseTeams(league.id, id, league.awayTeam)
        }
    }
    Setting("Away") {
        Choice(teams.find { it.id == league.awayTeam }?.name ?: "Away team", options) { id: String ->
            model.chooseTeams(league.id, league.homeTeam, id)
        }
    }
    if (target.kind == PostKind.HALFTIME || target.kind == PostKind.FINAL) {
        OutlinedButton(onClick = {
            model.chooseTeams(league.id, league.awayTeam, league.homeTeam)
            editor.setScores(target, inputs.awayScore, inputs.homeScore)
        }) { Text("⇄ Swap home and away") }
    }
}

/** A score you can type, with large minus and plus buttons. */
@Composable
private fun ScoreColumn(label: String, score: Int, modifier: Modifier, onScore: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    fun step(by: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onScore((score + by).coerceIn(0, 199))
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        // A tap selects the old number, so the first digit replaces it
        val shown: String = if (score == 0) "" else score.toString()
        var focused: Boolean by remember { mutableStateOf(false) }
        var field: TextFieldValue by remember { mutableStateOf(TextFieldValue(shown)) }
        LaunchedEffect(shown) { if (field.text != shown) field = TextFieldValue(shown, TextRange(shown.length)) }
        LaunchedEffect(focused) {
            if (focused) {
                delay(50)
                field = field.copy(selection = TextRange(0, field.text.length))
            }
        }
        OutlinedTextField(
            value           = field,
            onValueChange   = { value: TextFieldValue ->
                val digits: String = value.text.filter { it.isDigit() }.take(3)
                field = if (digits == value.text) value else TextFieldValue(digits, TextRange(digits.length))
                onScore(digits.toIntOrNull() ?: 0)
            },
            placeholder     = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text("0") } },
            textStyle       = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center),
            singleLine      = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
            modifier        = Modifier.width(110.dp).onFocusChanged { focused = it.isFocused }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { step(-1) }, modifier = Modifier.size(64.dp, 48.dp)
                .semantics { contentDescription = "$label minus one" }) { Text("−", style = MaterialTheme.typography.headlineSmall) }
            FilledTonalButton(onClick = { step(1) }, modifier = Modifier.size(64.dp, 48.dp)
                .semantics { contentDescription = "$label plus one" }) { Text("+", style = MaterialTheme.typography.headlineSmall) }
        }
    }
}

/** Show or hide the parts of the post. */
@Composable
private fun Shown(model: LibraryViewModel, library: Library, league: LeagueEntry, kind: PostKind) {
    val look: LookValues = lookValues(league, kind)

    @Composable
    fun part(label: String, on: Boolean, change: (Boolean) -> Unit) =
        FilterChip(selected = on, onClick = { change(!on) }, label = { Text(label) })
    fun flag(key: String, value: Boolean) = model.edit { it.setLookFlag(league.id, kind, key, value) }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (kind != PostKind.PLAYER) part("Logos", look.flag("showLogos") ?: true) { flag("showLogos", it) }
        part("Title", library.layoutSettings(league, kind).showTitle) { show: Boolean ->
            model.edit { it.setShowTitle(league.id, kind, show) }
        }
        if (kind == PostKind.GAME_DAY) {
            part("Date", look.flag("showDateTime") ?: true) { flag("showDateTime", it) }
            part("Time", look.flag("showTime") ?: true) { flag("showTime", it) }
            part("Address", look.flag("showAddress") ?: true) { flag("showAddress", it) }
            val setup = gameDaySettings(league)
            if (setup.logosFree) part("vs", setup.freeVersus) { value: Boolean ->
                model.edit { it.setGameDayFlag(league.id, "freeVersus", value) }
            }
        } else if (kind != PostKind.PLAYER) {
            val above: Boolean = PostComposer.logosAboveActive(library, league, kind)
            part(if (above) "vs" else "Line", look.flag("separator") ?: (kind == PostKind.FINAL)) { flag("separator", it) }
        }
    }
}
