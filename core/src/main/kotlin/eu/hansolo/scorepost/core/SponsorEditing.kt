package eu.hansolo.scorepost.core

/** [fileName] is the name of the newly stored PNG. */
fun Library.addSponsor(id: String, name: String, fileName: String): Library {
    val entry = SponsorEntry(id.uppercase(), name, files.size)
    return Library(manifest.copy(sponsors = manifest.sponsors + entry), files + fileName)
}

fun Library.renameSponsor(id: String, name: String): Library =
    copy(manifest = manifest.copy(sponsors = manifest.sponsors.map { if (it.id == id) it.copy(name = name) else it }))

/** Also takes the sponsor out of every post that shows it. */
fun Library.deleteSponsor(id: String): Library {
    var result: Library = copy(manifest = manifest.copy(sponsors = manifest.sponsors.filterNot { it.id == id }))
    for (league in manifest.leagues) {
        for (kind in PostKind.entries) {
            for (key in listOf("sponsorID", "sponsor2ID")) {
                if (id.equals(lookValues(league, kind).string(key), ignoreCase = true)) {
                    result = result.setLookString(league.id, kind, key, null)
                }
            }
        }
    }
    return result.compact()
}
