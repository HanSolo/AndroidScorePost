package eu.hansolo.scorepost.core

/** Everything that makes up the look of the posts of one league, as stored. */
data class StyleSnapshot(val looks: String?, val textOffsets: String?, val gameDaySetups: String?)

private val STYLE_KEYS: List<String> =
    listOf(SettingsRepair.LOOKS, SettingsRepair.TEXT_OFFSETS, SettingsRepair.GAME_DAY_SETUPS)

fun Library.styleSnapshot(leagueId: String): StyleSnapshot {
    val settings: Map<String, String> = manifest.leagues.find { it.id == leagueId }?.settings.orEmpty()
    return StyleSnapshot(settings[STYLE_KEYS[0]], settings[STYLE_KEYS[1]], settings[STYLE_KEYS[2]])
}

fun Library.restoreStyle(leagueId: String, snapshot: StyleSnapshot): Library =
    copy(manifest = manifest.copy(leagues = manifest.leagues.map { league ->
        if (league.id != leagueId) return@map league
        var settings: Map<String, String> = league.settings
        STYLE_KEYS.zip(listOf(snapshot.looks, snapshot.textOffsets, snapshot.gameDaySetups)).forEach { (key, value) ->
            settings = if (value == null) settings - key else settings + (key to value)
        }
        league.copy(settings = settings)
    }))

/** Undo and redo of the look of one league. Changes that follow each other within [window] ms count as one step. */
class StyleHistory(private val window: Long = 600, private val limit: Int = 60) {
    private var league: String? = null
    private val undoSteps: ArrayDeque<StyleSnapshot> = ArrayDeque()
    private val redoSteps: ArrayDeque<StyleSnapshot> = ArrayDeque()
    /** The state before the running series of changes. */
    private var pending: StyleSnapshot? = null
    private var last: Long = 0

    fun canUndo(leagueId: String): Boolean = league == leagueId && (pending != null || undoSteps.isNotEmpty())
    fun canRedo(leagueId: String): Boolean = league == leagueId && redoSteps.isNotEmpty()

    fun clear() {
        league = null
        pending = null
        undoSteps.clear()
        redoSteps.clear()
    }

    /** A change was made: [before] is the state it started from. */
    fun note(leagueId: String, before: StyleSnapshot, now: Long) {
        if (league != leagueId) {
            clear()
            league = leagueId
        }
        if (pending != null && now - last > window) flush(before)
        if (pending == null) pending = before
        last = now
        redoSteps.clear()
    }

    private fun flush(current: StyleSnapshot) {
        val start: StyleSnapshot = pending ?: return
        pending = null
        if (start == current) return
        undoSteps.addLast(start)
        if (undoSteps.size > limit) undoSteps.removeFirst()
    }

    /** The state to go back to, or null. */
    fun undo(leagueId: String, current: StyleSnapshot): StyleSnapshot? {
        if (league != leagueId) return null
        flush(current)
        val previous: StyleSnapshot = undoSteps.removeLastOrNull() ?: return null
        redoSteps.addLast(current)
        return previous
    }

    fun redo(leagueId: String, current: StyleSnapshot): StyleSnapshot? {
        if (league != leagueId) return null
        flush(current)
        val next: StyleSnapshot = redoSteps.removeLastOrNull() ?: return null
        undoSteps.addLast(current)
        return next
    }
}
