package eu.hansolo.scorepost.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Everything stored on the device. It has the same shape as a package manifest, so no field gets lost;
 * the blob indices (logo, icon, file) point into [files], the names of the stored files.
 */
data class Library(val manifest: Manifest, val files: List<String>) {

    fun fileName(index: Int?): String? = index?.let { files.getOrNull(it) }

    /** Drops files nothing points to and renumbers the references. */
    fun compact(): Library {
        val kept: MutableList<String> = mutableListOf()
        val moved: MutableMap<Int, Int> = mutableMapOf()
        fun move(index: Int): Int = moved.getOrPut(index) { kept.add(files[index]); kept.size - 1 }
        fun moveIfValid(index: Int?): Int? = index?.takeIf { it in files.indices }?.let(::move)

        val result: Manifest = manifest.copy(
            leagues  = manifest.leagues.map { league ->
                league.copy(icon = moveIfValid(league.icon), teams = league.teams.map { it.copy(logo = moveIfValid(it.logo)) })
            },
            overlays = manifest.overlays.map { it.copy(file = move(it.file)) },
            sponsors = manifest.sponsors.map { it.copy(file = move(it.file)) },
            icons    = manifest.icons?.map { it.copy(file = move(it.file)) },
            fonts    = manifest.fonts.map { it.copy(file = move(it.file)) }
        )
        return Library(result, kept)
    }

    // ---------------------------------------------------------------- exporting

    /** The whole library as a package. Fails if a stored file is gone, rather than leaving it out. */
    fun toPackage(readFile: (String) -> ByteArray?, created: String = ScorePostPackage.timestamp()): ScorePostPackage {
        val library: Library = compact()
        val blobs: List<ByteArray> = library.files.map { name ->
            readFile(name) ?: throw IllegalStateException("A stored file is missing: $name")
        }
        return ScorePostPackage(library.manifest.copy(created = created), blobs)
    }

    // ---------------------------------------------------------------- editing

    fun addLeague(id: String, name: String): Library {
        val order: Int = (manifest.leagues.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val league = LeagueEntry(id.uppercase(), name, order, null, emptyList(), emptyMap(), null, null, null)
        return copy(manifest = manifest.copy(leagues = manifest.leagues + league))
    }

    fun renameLeague(id: String, name: String): Library = changeLeague(id) { it.copy(name = name) }

    fun deleteLeague(id: String): Library =
        copy(manifest = manifest.copy(leagues = manifest.leagues.filterNot { it.id == id })).compact()

    /** Adds or changes a team. [logoFile] is the name of a newly stored logo, null keeps the old one. */
    fun putTeam(leagueId: String, teamId: String, name: String, city: String, logoFile: String?): Library {
        val index: Int? = logoFile?.let { files.size }
        val withFile: Library = if (logoFile == null) this else copy(files = files + logoFile)
        return withFile.changeLeague(leagueId) { league ->
            val old: TeamEntry? = league.teams.find { it.id == teamId }
            val team: TeamEntry = old?.copy(name = name, city = city, logo = index ?: old.logo)
                ?: TeamEntry(teamId.uppercase(), name, city, index)
            league.copy(teams = if (old == null) league.teams + team else league.teams.map { if (it.id == teamId) team else it })
        }.compact()
    }

    fun removeLogo(leagueId: String, teamId: String): Library = changeLeague(leagueId) { league ->
        league.copy(teams = league.teams.map { if (it.id == teamId) it.copy(logo = null) else it })
    }.compact()

    /** The team changes the league; the old league forgets it as home or away team. */
    fun moveTeam(fromId: String, toId: String, teamId: String): Library {
        val team: TeamEntry = manifest.leagues.find { it.id == fromId }?.teams?.find { it.id == teamId } ?: return this
        if (fromId == toId || manifest.leagues.none { it.id == toId }) return this
        return changeLeague(fromId) { league ->
            league.copy(teams = league.teams.filterNot { it.id == teamId },
                        homeTeam = league.homeTeam?.takeIf { it != teamId },
                        awayTeam = league.awayTeam?.takeIf { it != teamId })
        }.changeLeague(toId) { it.copy(teams = it.teams + team) }
    }

    /** [iconFile] is the name of a newly stored icon, null removes it. */
    fun setLeagueIcon(leagueId: String, iconFile: String?): Library {
        val index: Int? = iconFile?.let { files.size }
        val withFile: Library = if (iconFile == null) this else copy(files = files + iconFile)
        return withFile.changeLeague(leagueId) { it.copy(icon = index) }.compact()
    }

    fun renameIcon(id: String, name: String): Library =
        copy(manifest = manifest.copy(icons = manifest.icons?.map { if (it.id == id) it.copy(name = name) else it }))

    /** Texts that used the font fall back to the system font. */
    fun deleteFont(fileName: String): Library =
        copy(manifest = manifest.copy(fonts = manifest.fonts.filterNot { it.fileName == fileName })).compact()

    fun deleteTeam(leagueId: String, teamId: String): Library =
        changeLeague(leagueId) { league -> league.copy(teams = league.teams.filterNot { it.id == teamId }) }.compact()

    /** The teams of the next post; null = not chosen. */
    fun chooseTeams(leagueId: String, home: String?, away: String?): Library =
        changeLeague(leagueId) { it.copy(homeTeam = home, awayTeam = away) }

    private fun changeLeague(id: String, change: (LeagueEntry) -> LeagueEntry): Library =
        copy(manifest = manifest.copy(leagues = manifest.leagues.map { if (it.id == id) change(it) else it }))

    // ---------------------------------------------------------------- storing

    fun encode(): String = JsonObject(mapOf(
        "manifest" to ManifestJson.write(manifest, ScorePostPackage.FORMAT, emptyList()),
        "files"    to JsonArray(files.map { JsonPrimitive(it) })
    )).toString()

    companion object {
        fun empty(): Library = Library(
            Manifest(ScorePostPackage.timestamp(), emptyList(), emptyList(), emptyList(), null, emptyList()), emptyList()
        )

        fun decode(text: String): Library {
            val root: JsonObject = Json.parseToJsonElement(text) as JsonObject
            val files: List<String> = (root["files"] as JsonArray).map { (it as JsonPrimitive).content }
            return Library(ManifestJson.read(root["manifest"] as JsonObject), files)
        }
    }
}
