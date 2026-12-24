package eu.hansolo.scorepost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamNameTest {
    private val measurer = TextMeasurer { text: String, _: String, size: Double -> text.length * size * 0.6 }
    private val library: Library = Library.empty().addLeague("L", "League")
        .putTeam("L", "H", "Uni Baskets Paderborn", "Paderborn", null)
        .putTeam("L", "A", "Lions", "Town", null)
        .chooseTeams("L", "H", "A")

    private fun labels(kind: PostKind): List<DrawItem.Label> {
        val league: LeagueEntry = library.manifest.leagues.first()
        return PostComposer.compose(PostRequest(library, league, kind, 0, 0, CanvasFormat.PORTRAIT_4X5) { null }, measurer)
            .items.filterIsInstance<DrawItem.Label>()
    }

    @Test
    fun longNamesAreSplitAndFitTheLogoBox() {
        val all: List<DrawItem.Label> = labels(PostKind.HALFTIME)
        assertTrue(all.none { it.text == "Uni Baskets Paderborn" })
        val names: List<DrawItem.Label> = all.filter { it.text.contains("Paderborn") || it.text.startsWith("Uni") }
        assertTrue(names.isNotEmpty())
        names.forEach { assertTrue(measurer.width(it.text, "", it.size) <= it.box.width) }
    }

    @Test
    fun aTeamWithoutLogoCanBeMoved() {
        val league: LeagueEntry = library.manifest.leagues.first()
        val post: Post = PostComposer.compose(
            PostRequest(library, league, PostKind.FINAL, 1, 2, CanvasFormat.PORTRAIT_4X5) { null }, measurer)
        assertTrue(post.movables.any { it.name.startsWith("homeLogo") })
    }
}
