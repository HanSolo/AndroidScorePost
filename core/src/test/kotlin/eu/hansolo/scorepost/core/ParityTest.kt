package eu.hansolo.scorepost.core

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The functions added with the iOS update of 24.12.2026. */
class ParityTest {
    private val format: CanvasFormat = CanvasFormat.PORTRAIT_4X5
    private val measurer = TextMeasurer { text: String, _: String, size: Double -> text.length * size * 0.6 }

    private fun library(): Library = Library.empty().addLeague("L", "Test").setPlayer("L") {
        it.copy(firstName = "Ann", lastName = "Smith", number = "7", values = listOf("12", "3", "4", "5", "6", "7"))
    }

    private fun Library.compose(kind: PostKind = PostKind.PLAYER): Post {
        val league: LeagueEntry = manifest.leagues.first()
        return PostComposer.compose(PostRequest(this, league, kind, 1, 2, format) { null }, measurer)
    }

    private fun Post.label(text: String): DrawItem.Label = items.filterIsInstance<DrawItem.Label>().first { it.text == text }

    @Test
    fun eachPlayerPartCanHaveItsOwnColor() {
        val post: Post = library().setPlayerPart("L", "first", "fillHex", JsonPrimitive("#FF0000")).compose()
        assertEquals("#FF0000", post.label("Ann").color)
        assertEquals("#FFFFFF", post.label("Smith").color)
    }

    @Test
    fun theTitleOfThePlayerPostCanHaveABox() {
        val boxed: Library = library().setPlayerTitleItem("L", "plateHex", JsonPrimitive("#123456"))
        assertTrue(boxed.compose().items.any { it is DrawItem.Plate && it.color == "#123456" })
        val plain: Library = boxed.setPlayerTitleItem("L", "plateHex", null)
        assertTrue(plain.compose().items.none { it is DrawItem.Plate })
    }

    @Test
    fun brightnessIsKeptPerKindOfPostAndZeroIsNotStored() {
        val bright: Library = library().setPhotoAdjust("L", PostKind.FINAL, "photoBrightness", 0.5)
        assertEquals(0.5, bright.compose(PostKind.FINAL).brightness, 0.0001)
        assertEquals(0.0, bright.compose(PostKind.HALFTIME).brightness, 0.0001)
        val reset: Library = bright.setPhotoAdjust("L", PostKind.FINAL, "photoBrightness", 0.0)
        assertNull(lookValues(reset.manifest.leagues.first(), PostKind.FINAL).number("photoBrightness"))
    }

    @Test
    fun resettingTheTextSettingsRemovesColorsAndParts() {
        val changed: Library = library().setPlayerPart("L", "first", "fillHex", JsonPrimitive("#FF0000"))
        assertEquals("#FFFFFF", changed.resetTextSettings("L", PostKind.PLAYER).compose().label("Ann").color)
    }

    @Test
    fun aTeamMovesToAnotherLeagueAndCanLoseItsLogo() {
        val start: Library = Library.empty().addLeague("A", "One").addLeague("B", "Two")
            .putTeam("A", "T", "Lions", "Town", "logo.png").chooseTeams("A", "T", null)
        val moved: Library = start.moveTeam("A", "B", "T")
        assertTrue(moved.manifest.leagues.first { it.id == "A" }.teams.isEmpty())
        assertNull(moved.manifest.leagues.first { it.id == "A" }.homeTeam)
        assertEquals(1, moved.manifest.leagues.first { it.id == "B" }.teams.size)
        val bare: Library = moved.removeLogo("B", "T")
        assertTrue(bare.files.isEmpty())
    }

    @Test
    fun tappingAgainSelectsTheNextItem() {
        val post: Post = library().compose()
        val number: Movable = post.movables.first { it.name == "number" }
        val x: Double = number.box.midX
        val y: Double = number.box.midY
        val first: Movable = checkNotNull(post.tappedMovable(x, y, 1.0, null))
        val second: Movable = checkNotNull(post.tappedMovable(x, y, 1.0, first.name))
        assertTrue(first.name != second.name)
    }

    @Test
    fun arrowsMoveByOneStepAndStayOnTheCanvas() {
        val item: Movable = library().compose().movables.first { it.name == "firstName" }
        assertEquals(0.005, item.nudged(Offset(), 1, 0, format, null).dx, 0.00001)
        assertEquals(0.05, item.nudged(Offset(), 1, 0, format, 0.05).dx, 0.00001)
        assertTrue(item.nudged(Offset(5.0, 0.0), 1, 0, format, null).dx < 1.0)
    }

    private fun grid(width: Int, height: Int, opaque: (Int, Int) -> Boolean): BooleanArray =
        BooleanArray(width * height) { opaque(it % width, it / width) }

    @Test
    fun theAreaOfAnOverlayIsDetected() {
        val band: OverlayAnalysis = OverlayBox.analyze(grid(100, 125) { _, y -> y >= 100 }, 100, 125, format, null)
        assertEquals(Orientation.HORIZONTAL, band.orientation)
        assertEquals(0.824, band.box[1], 0.001)
        val column: OverlayAnalysis = OverlayBox.analyze(grid(100, 125) { x, _ -> x < 40 }, 100, 125, format, null)
        assertEquals(Orientation.VERTICAL_LEFT, column.orientation)
        assertEquals(0.34, column.box[2], 0.001)
        assertNull(OverlayBox.format(1000, 900))
        assertEquals(format, OverlayBox.format(2160, 2700))
    }

    @Test
    fun theLogoColorIgnoresWhiteAndGray() {
        val red: Int = 0xFFCC1111.toInt()
        assertEquals("#CC1111", LogoColor.dominantHex(intArrayOf(red, -1, -1, 0xFF777777.toInt())))
        assertNull(LogoColor.dominantHex(intArrayOf(-1, 0xFF000000.toInt())))
    }

    @Test
    fun overlaysAndIconsCanBeRenamed() {
        val start: Library = library()
            .addOverlay("O1", "Old", format, Orientation.HORIZONTAL, listOf(0.0, 0.8, 1.0, 0.2), "o.png")
            .useOverlay("L", PostKind.FINAL, "O1")
            .addIcon("I1", "Old", "i.png")
        val renamed: Library = start.renameOverlay("O1", "New").renameIcon("I1", "Ball")
        assertEquals("New", renamed.manifest.overlays.first().name)
        assertEquals("Ball", renamed.manifest.icons!!.first().name)
        assertEquals("New", renamed.layoutSettings(renamed.manifest.leagues.first(), PostKind.FINAL).overlay?.name)
        assertEquals(start.files, renamed.files)
    }

    @Test
    fun editingALookKeepsFieldsThisAppDoesNotKnow() {
        val looks = """{"final":{"later":7,"text":{"fontName":"","scoreFontName":"","alsoLater":true}}}"""
        val encoded: String = java.util.Base64.getEncoder().encodeToString(looks.encodeToByteArray())
        val start: Library = library().let { lib ->
            lib.copy(manifest = lib.manifest.copy(leagues = lib.manifest.leagues.map {
                it.copy(settings = it.settings + ("ScorePost.looks" to encoded))
            }))
        }
        val edited: Library = start.setTextNumber("L", PostKind.FINAL, "textScale", 1.5)
            .setPhotoAdjust("L", PostKind.FINAL, "photoBrightness", 0.5)
        val written: String = java.util.Base64.getDecoder()
            .decode(edited.manifest.leagues.first().settings.getValue("ScorePost.looks")).decodeToString()
        assertTrue(written.contains("\"later\":7"))
        assertTrue(written.contains("\"alsoLater\":true"))
    }

    @Test
    fun titleAndVersusOfAFinalCanHaveTheirOwnLook() {
        val lib: Library = library()
            .setPartLook("L", PostKind.FINAL, "title", "fontName", JsonPrimitive("Own-Font"))
            .setPartLook("L", PostKind.FINAL, "title", "fillHex", JsonPrimitive("#FF0000"))
            .setPartLook("L", PostKind.FINAL, "title", "border", JsonPrimitive(true))
            .setPartLook("L", PostKind.FINAL, "title", "strokeHex", JsonPrimitive("#00FF00"))
            .setTextFlag("L", PostKind.FINAL, "outline", false)
            .setLookFlag("L", PostKind.FINAL, "showTitle", true)
        val title: DrawItem.Label = lib.compose(PostKind.FINAL).label("FINAL")
        assertEquals("Own-Font", title.font)
        assertEquals("#FF0000", title.color)
        assertEquals("#00FF00", title.outlineColor)
    }

    @Test
    fun gameDayTextsCanHaveTheirOwnLookAndAFifthLine() {
        val lib: Library = library()
            .setExtra("L", 4, "Come early", true)
            .setPartLook("L", PostKind.GAME_DAY, "text5", "fontName", JsonPrimitive("Own-Font"))
            .setPartLook("L", PostKind.GAME_DAY, "text5", "outlined", JsonPrimitive(true))
            .setPartLook("L", PostKind.GAME_DAY, "text5", "border", JsonPrimitive(false))
        val line: DrawItem.Label = lib.compose(PostKind.GAME_DAY).label("Come early")
        assertEquals("Own-Font", line.font)
        assertTrue(line.hollow)
        assertEquals(null, line.outlineColor)
        assertEquals(5, gameDaySettings(lib.manifest.leagues.first()).extraTexts.size)
    }

    @Test
    fun ownDatePatternWinsAndUsesTheLanguage() {
        val time: java.time.ZonedDateTime = java.time.ZonedDateTime.of(2026, 12, 19, 19, 30, 0, 0, java.time.ZoneOffset.UTC)
        assertEquals("19 Dezember 2026", formatPattern(time, "dd MMMM yyyy", DateLanguage.DE))
        assertEquals("19:30 Uhr", formatPattern(time, "HH:mm 'Uhr'", DateLanguage.EN))
        assertEquals("Samstag", formatPattern(time, "EEEE", DateLanguage.DE))
        assertEquals(null, formatPattern(time, "  ", DateLanguage.EN))
        assertEquals(null, formatPattern(time, "HH:mm Uhr", DateLanguage.EN))
        assertEquals("December 19, 2026", DateStyle.of("monthDayYear").format(time))
    }

    @Test
    fun dateAndTimeCanBeSwitchedOnTheirOwn() {
        val both: Post = library().compose(PostKind.GAME_DAY)
        val dateBox: Box = both.slots.first { it.kind == SlotKind.DATE }.box
        val timeOnly: Post = library().setLookFlag("L", PostKind.GAME_DAY, "showDateTime", false).compose(PostKind.GAME_DAY)
        assertTrue(timeOnly.slots.none { it.kind == SlotKind.DATE })
        assertEquals(dateBox, timeOnly.slots.first { it.kind == SlotKind.TIME }.box)
        val dateOnly: Post = library().setLookFlag("L", PostKind.GAME_DAY, "showTime", false).compose(PostKind.GAME_DAY)
        assertTrue(dateOnly.slots.none { it.kind == SlotKind.TIME })
        assertEquals(dateBox, dateOnly.slots.first { it.kind == SlotKind.DATE }.box)
    }

    @Test
    fun titleOfAFinalCanStandOnItsSide() {
        val upright: Box = library().compose(PostKind.FINAL).slots.first { it.kind == SlotKind.TITLE }.box
        val post: Post = library().setPartLook("L", PostKind.FINAL, "title", "turns", JsonPrimitive(1)).compose(PostKind.FINAL)
        val frame: Box = post.slots.first { it.kind == SlotKind.TITLE }.box
        assertEquals(upright.height, frame.width, 0.001)
        assertEquals(upright.midX, frame.midX, 0.001)
        assertEquals(upright.midY, frame.midY, 0.001)
        val turned: DrawItem.Turned = post.items.filterIsInstance<DrawItem.Turned>().single()
        assertEquals(1, turned.turns)
        val label: DrawItem.Label = turned.items.filterIsInstance<DrawItem.Label>().single()
        assertEquals(frame.height, label.box.width, 0.001)
        val grabbed: Box = post.movables.first { it.name == "title" }.box
        assertEquals(frame.height, grabbed.height, 0.001)
        assertEquals(frame.width, grabbed.width, 0.001)
    }

    @Test
    fun gameDaySubtitleTurnsButOtherLinesDoNot() {
        val lib: Library = library()
            .setExtra("L", 0, "Header", true).setExtra("L", 1, "Subtitle", true)
            .setPartLook("L", PostKind.GAME_DAY, "text1", "turns", JsonPrimitive(2))
            .setPartLook("L", PostKind.GAME_DAY, "text2", "turns", JsonPrimitive(2))
        val turned: DrawItem.Turned = lib.compose(PostKind.GAME_DAY).items.filterIsInstance<DrawItem.Turned>().single()
        assertEquals("Subtitle", turned.items.filterIsInstance<DrawItem.Label>().single().text)
    }

    @Test
    fun homeAndAwayLogoHaveTheirOwnSize() {
        fun box(lib: Library, kind: SlotKind): Box = lib.compose(PostKind.FINAL).slots.first { it.kind == kind }.box
        val start: Library = library()
        val bigger: Library = start.setLogoScale("L", PostKind.FINAL, "homeLogoScale", 1.5)
        val before: Box = box(start, SlotKind.HOME_LOGO)
        val after: Box = box(bigger, SlotKind.HOME_LOGO)
        assertEquals(before.width * 1.5, after.width, 0.001)
        assertEquals(before.midX, after.midX, 0.001)
        assertEquals(before.midY, after.midY, 0.001)
        assertEquals(box(start, SlotKind.AWAY_LOGO).width, box(bigger, SlotKind.AWAY_LOGO).width, 0.001)
    }

    @Test
    fun eachScoreCanGlow() {
        val lib: Library = library().setTextString("L", PostKind.FINAL, "homeScoreGlowHex", "#FF3B1F")
        val glows: List<DrawItem.Glow> = lib.compose(PostKind.FINAL).items.filterIsInstance<DrawItem.Label>().mapNotNull { it.glow }
        val glow: DrawItem.Glow = glows.single()
        assertEquals(0.6, glow.strength, 0.001)
        assertEquals(glow.radius * 4.0, glow.layers.last().first, 0.001)
    }

    @Test
    fun eachScoreCanHaveAGradient() {
        val lib: Library = library().setTextString("L", PostKind.FINAL, "scoreFillHex", "#804020")
            .setTextFlag("L", PostKind.FINAL, "awayScoreGradient", true)
        fun gradients(value: Library): List<DrawItem.Shade> =
            value.compose(PostKind.FINAL).items.filterIsInstance<DrawItem.Label>().mapNotNull { it.shade }
        assertEquals(DrawItem.Shade("#B38C79", "#4D2613"), gradients(lib).single())
        val strong: Library = lib.setTextNumber("L", PostKind.FINAL, "scoreGradientAmount", 0.8)
        assertEquals(DrawItem.Shade("#E6D9D2", "#1A0D06"), gradients(strong).single())
        // Outline-only digits have no fill
        assertEquals(0, gradients(lib.setTextFlag("L", PostKind.FINAL, "awayScoreOutlined", true)).size)
    }

    @Test
    fun logoSizeAlsoWorksOnGameDay() {
        fun width(lib: Library): Double = lib.compose(PostKind.GAME_DAY).slots.first { it.kind == SlotKind.AWAY_LOGO }.box.width
        val start: Library = library()
        assertEquals(width(start) * 0.5, width(start.setLogoScale("L", PostKind.GAME_DAY, "awayLogoScale", 0.5)), 0.001)
    }
}
