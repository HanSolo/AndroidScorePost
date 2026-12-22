package eu.hansolo.scorepost.core

import java.util.UUID

data class ImportReport(var added: Int = 0, var overwritten: Int = 0, var kept: Int = 0, var failed: Int = 0) {
    fun text(): String = buildList {
        add("$added added")
        if (overwritten > 0) add("$overwritten overwritten")
        if (kept > 0) add("$kept kept as they were")
        if (failed > 0) add("$failed could not be imported")
    }.joinToString(prefix = "Import finished: ", postfix = ".")
}

class ImportResult(val library: Library, val newFiles: Map<String, ByteArray>, val report: ImportReport)

/**
 * Port of TransferService.apply (iOS): match by id, else by name, and adopt the imported id.
 * Difference: whenever an entry is skipped or gets another id, the settings that point to it are rewritten.
 */
class LibraryImport(
    private val library   : Library,
    private val pack      : ScorePostPackage,
    private val overwrite : Boolean,
    private val readFile  : (String) -> ByteArray?
) {
    private val files    : MutableList<String>           = library.files.toMutableList()
    private val newFiles : MutableMap<String, ByteArray> = mutableMapOf()
    private val remap    : MutableMap<String, String>    = mutableMapOf()
    private val report   : ImportReport                  = ImportReport()

    fun run(): ImportResult {
        val overlays: List<OverlayEntry> = merge(
            library.manifest.overlays, pack.manifest.overlays,
            id = { it.id }, name = { "${normalized(it.name)}|${it.format}|${it.orientation}" }, file = { it.file },
            stored = { item, index -> item.copy(file = index) }, valid = { it.box.size == 4 }
        )
        val sponsors: List<SponsorEntry> = merge(
            library.manifest.sponsors, pack.manifest.sponsors,
            id = { it.id }, name = { normalized(it.name) }, file = { it.file },
            stored = { item, index -> item.copy(file = index) }
        )
        val icons: List<IconEntry> = merge(
            library.manifest.icons.orEmpty(), pack.manifest.icons.orEmpty(),
            id = { it.id }, name = { normalized(it.name) }, file = { it.file },
            stored = { item, index -> item.copy(file = index) }
        )
        val fonts: List<FontEntry> = mergeFonts()
        val leagues: List<LeagueEntry> = mergeLeagues().map { league ->
            league.copy(settings = league.settings.mapValues { SettingsReferences.remap(it.key, it.value, remap) })
        }

        val manifest: Manifest = library.manifest.copy(
            leagues  = leagues,
            overlays = overlays,
            sponsors = sponsors,
            icons    = icons.takeIf { it.isNotEmpty() },
            fonts    = fonts
        )
        val result: Library = Library(manifest, files).compact()
        return ImportResult(result, newFiles.filterKeys { it in result.files }, report)
    }

    private fun normalized(text: String): String = text.trim().lowercase()

    private fun addFile(data: ByteArray, extension: String): Int {
        val name = "${UUID.randomUUID()}.$extension"
        newFiles[name] = data
        files.add(name)
        return files.size - 1
    }

    /** The bytes of an image in the package (PNG or JPEG), null if it is something else. */
    private fun image(index: Int?): ByteArray? = pack.blob(index)?.takeIf { data ->
        data.size > 4 && ((data[0] == 0x89.toByte() && data[1] == 'P'.code.toByte()) ||
                          (data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()))
    }

    private fun addImage(index: Int?): Int? = image(index)?.let { addFile(it, "png") }

    /** Overlays, sponsors and own icons. */
    private fun <T> merge(
        existing : List<T>,
        imported : List<T>,
        id       : (T) -> String,
        name     : (T) -> String,
        file     : (T) -> Int,
        stored   : (T, Int) -> T,
        valid    : (T) -> Boolean = { true }
    ): List<T> {
        val result: MutableList<T> = existing.toMutableList()
        val importedIds: Set<String> = imported.map(id).toSet()
        val claimed: MutableSet<String> = mutableSetOf()
        /* Name, image and final id of what was handled already */
        val handled: MutableList<Triple<String, ByteArray, String>> = mutableListOf()

        for (item in imported) {
            val data: ByteArray? = image(file(item))
            if (data == null || !valid(item)) { report.failed++; continue }
            var known: T? = existing.find { id(it) == id(item) }
            if (known == null) {
                val twin = handled.find { it.first == name(item) && it.second.contentEquals(data) }
                if (twin != null) { remap[id(item)] = twin.third; report.kept++; continue }
                val candidate: T? = existing.find { name(it) == name(item) && id(it) !in claimed }
                if (candidate != null && id(candidate) !in importedIds) {
                    known = candidate
                    claimed.add(id(candidate))
                } else if (candidate != null && readFile(library.fileName(file(candidate)).orEmpty())?.contentEquals(data) == true) {
                    remap[id(item)] = id(candidate)
                    report.kept++
                    continue
                }
            }
            val match: T? = known
            if (match == null) {
                result.add(stored(item, addFile(data, "png")))
                report.added++
                handled.add(Triple(name(item), data, id(item)))
            } else if (overwrite) {
                val position: Int = result.indexOfFirst { id(it) == id(match) }
                result[position] = stored(item, addFile(data, "png"))
                if (id(match) != id(item)) remap[id(match)] = id(item)
                report.overwritten++
                handled.add(Triple(name(item), data, id(item)))
            } else {
                if (id(match) != id(item)) remap[id(item)] = id(match)
                report.kept++
                handled.add(Triple(name(item), data, id(match)))
            }
        }
        return result
    }

    private fun mergeFonts(): List<FontEntry> {
        val result: MutableList<FontEntry> = library.manifest.fonts.toMutableList()
        for (item in pack.manifest.fonts) {
            val data: ByteArray? = pack.blob(item.file)
            val extension: String = item.fileName.substringAfterLast('.', "").lowercase()
            if (data == null || extension !in setOf("ttf", "otf")) { report.failed++; continue }
            val position: Int = result.indexOfFirst { it.fileName == item.fileName }
            if (position < 0) {
                result.add(item.copy(file = addFile(data, extension)))
                report.added++
            } else if (overwrite) {
                result[position] = item.copy(file = addFile(data, extension))
                report.overwritten++
            } else {
                report.kept++
            }
        }
        return result
    }

    private fun mergeLeagues(): List<LeagueEntry> {
        val leagues: MutableList<LeagueEntry> = library.manifest.leagues.toMutableList()
        val importedIds: Set<String> = pack.manifest.leagues.map { it.id }.toSet()
        val claimed: MutableSet<String> = mutableSetOf()

        for (entry in pack.manifest.leagues) {
            var position: Int = leagues.indexOfFirst { it.id == entry.id }
            if (position < 0) {
                position = leagues.indexOfFirst {
                    normalized(it.name) == normalized(entry.name) && it.id !in importedIds && it.id !in claimed
                }
                if (position >= 0) {
                    claimed.add(leagues[position].id)
                    if (!overwrite) { report.kept++; continue }
                    leagues[position] = leagues[position].copy(id = entry.id)
                }
            }

            val isNew: Boolean = position < 0
            if (isNew) {
                val order: Int = (leagues.maxOfOrNull { it.sortOrder } ?: -1) + 1
                leagues.add(entry.copy(sortOrder = order, icon = addImage(entry.icon), teams = emptyList(),
                                       settings = emptyMap(), gameDayDate = null, homeTeam = null, awayTeam = null))
                position = leagues.size - 1
                report.added++
            } else if (overwrite) {
                leagues[position] = leagues[position].copy(name = entry.name, icon = addImage(entry.icon) ?: leagues[position].icon)
                report.overwritten++
            } else {
                report.kept++
            }

            mergeTeams(leagues, position, entry)

            if (isNew || overwrite) {
                val teamIds: Set<String> = leagues.flatMap { league -> league.teams.map { it.id } }.toSet()
                val league: LeagueEntry = leagues[position]
                leagues[position] = league.copy(
                    settings    = league.settings + entry.settings,
                    homeTeam    = entry.homeTeam?.takeIf { it in teamIds } ?: league.homeTeam,
                    awayTeam    = entry.awayTeam?.takeIf { it in teamIds } ?: league.awayTeam,
                    gameDayDate = entry.gameDayDate ?: league.gameDayDate
                )
            }
        }
        return leagues
    }

    private fun mergeTeams(leagues: MutableList<LeagueEntry>, position: Int, entry: LeagueEntry) {
        val importedIds: Set<String> = entry.teams.map { it.id }.toSet()
        val claimed: MutableSet<String> = mutableSetOf()

        for (item in entry.teams) {
            var from: Int = leagues.indexOfFirst { league -> league.teams.any { it.id == item.id } }
            var known: TeamEntry? = if (from < 0) null else leagues[from].teams.first { it.id == item.id }
            if (known == null) {
                known = leagues[position].teams.find {
                    normalized(it.name) == normalized(item.name) && normalized(it.city) == normalized(item.city) &&
                    it.id !in importedIds && it.id !in claimed
                }
                if (known != null) { claimed.add(known.id); from = position }
            }

            if (known == null) {
                val team: TeamEntry = item.copy(logo = addImage(item.logo))
                leagues[position] = leagues[position].copy(teams = leagues[position].teams + team)
                report.added++
            } else if (overwrite) {
                val team: TeamEntry = item.copy(logo = addImage(item.logo) ?: known.logo)
                val oldId: String = known.id
                if (from == position) {
                    leagues[from] = leagues[from].copy(teams = leagues[from].teams.map { if (it.id == oldId) team else it })
                } else {
                    leagues[from] = leagues[from].copy(teams = leagues[from].teams.filterNot { it.id == oldId })
                    leagues[position] = leagues[position].copy(teams = leagues[position].teams + team)
                }
                report.overwritten++
            } else {
                report.kept++
            }
        }
    }
}
