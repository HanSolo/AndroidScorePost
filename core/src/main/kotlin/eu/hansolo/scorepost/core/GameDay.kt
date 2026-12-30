package eu.hansolo.scorepost.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.JsonObject

/** Optional design of one Game Day text (GameDayStyle.swift). */
data class ItemStyle(
    val fillHex        : String? = null,
    val fill2Hex       : String? = null,
    val outline2       : Boolean = false,
    val plateHex       : String? = null,
    val plateBorderHex : String? = null,
    val plateOpacity   : Double  = 1.0,
    val skew           : Double  = 0.0,
    val pill           : Boolean = false,
    val plateWide      : Boolean = false,
    val tracking       : Double  = 0.0,
    val uppercase      : Boolean = false,
    val shadow         : Boolean = false,
    val icon           : String  = "",
    val iconOriginal   : Boolean = false,
    val iconAfter      : Boolean = false,
    val rules          : Boolean = false,
    val scale          : Double  = 1.0,
    /** Own font (PostScript name, empty = system font), null = the shared font. */
    val fontName       : String? = null,
    /** Outline instead of fill, and the dark edge around filled letters; null = the shared settings. */
    val outlined       : Boolean? = null,
    val border         : Boolean? = null,
    val strokeHex      : String? = null,
    /** Own width of the border (or of the line of outlined text) as a multiple; null = the shared setting. */
    val borderWidth    : Double? = null,
    /** Quarter turns clockwise; title and subtitle only. */
    val turns          : Int     = 0
) {
    /** Plain texts keep the simple drawing (needsStyledRendering on iOS). */
    val needsStyledDrawing: Boolean
        get() = plateHex != null || tracking > 0.001 || shadow || icon.isNotEmpty() || rules || fill2Hex != null || outline2

    companion object {
        internal fun of(json: JsonObject?): ItemStyle {
            val n = Node(json)
            return ItemStyle(
                n.string("fillHex"), n.string("fill2Hex"), n.bool("outline2") == true, n.string("plateHex"),
                n.string("plateBorderHex"), n.double("plateOpacity") ?: 1.0, n.double("skew") ?: 0.0, n.bool("pill") == true,
                n.bool("plateWide") == true, n.double("tracking") ?: 0.0, n.bool("uppercase") == true,
                n.bool("shadow") == true, n.string("icon").orEmpty(), n.bool("iconOriginal") == true,
                n.bool("iconAfter") == true, n.bool("rules") == true, n.double("scale") ?: 1.0,
                n.string("fontName"), n.bool("outlined"), n.bool("border"), n.string("strokeHex"), n.double("borderWidth"),
                n.double("turns")?.toInt() ?: 0
            )
        }
    }
}

/** Languages of the month and weekday names in the date. */
enum class DateLanguage(val key: String, val title: String, val locale: Locale) {
    EN("en", "English", Locale.US), DE("de", "German", Locale.GERMANY), NL("nl", "Dutch", Locale.forLanguageTag("nl-NL")),
    FR("fr", "French", Locale.FRANCE), ES("es", "Spanish", Locale.forLanguageTag("es-ES")), IT("it", "Italian", Locale.ITALY);

    companion object {
        fun of(key: String?): DateLanguage = entries.find { it.key == key } ?: EN
    }
}

enum class DateStyle(val key: String, private val pattern: String) {
    NUMERIC("numeric", "dd.MM.yyyy"), SHORT("short", "dd.MM."), US_NUMERIC("usNumeric", "MM/dd/yyyy"),
    US_SHORT("usShort", "MM/dd"), DAY_FIRST_SLASH("dayFirstSlash", "dd/MM/yyyy"), ISO("iso", "yyyy-MM-dd"),
    LONG("long", "MMMM d"), LONG_DAY_FIRST("longDayFirst", "d MMMM"), WEEKDAY_LONG("weekdayLong", "EEEE, MMMM d"),
    WEEKDAY_SHORT("weekdayShort", "EEE, MMM d"), DAY_MONTH_YEAR("dayMonthYear", "dd MMMM yyyy"),
    MONTH_DAY_YEAR("monthDayYear", "MMMM d, yyyy");

    fun format(time: ZonedDateTime, language: DateLanguage = DateLanguage.EN): String =
        DateTimeFormatter.ofPattern(pattern, language.locale).format(time)

    companion object {
        fun of(key: String?): DateStyle = entries.find { it.key == key } ?: NUMERIC
    }
}

enum class TimeStyle(val key: String, private val pattern: String) {
    H24("h24", "HH:mm"), H12("h12", "h:mm a");

    /** The time styles stay English, whatever the date language is. */
    fun format(time: ZonedDateTime): String = DateTimeFormatter.ofPattern(pattern, Locale.US).format(time)

    companion object {
        fun of(key: String?): TimeStyle = entries.find { it.key == key } ?: H24
    }
}

/** An own date or time pattern; null if there is none, it is not valid or it gives nothing, so the style applies. */
fun formatPattern(time: ZonedDateTime, pattern: String?, language: DateLanguage): String? {
    val own: String = pattern?.trim().orEmpty()
    if (own.isEmpty()) return null
    return try {
        DateTimeFormatter.ofPattern(own, language.locale).format(time).ifEmpty { null }
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.time.DateTimeException) {
        null
    }
}

/** The match time of a league, now if none was set. */
fun gameDayTime(league: LeagueEntry, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime =
    (league.gameDayDate?.let { Instant.ofEpochMilli((it * 1000).toLong()) } ?: Instant.now()).atZone(zone)

/** Splits a long address into two balanced rows, preferably after a comma (AddressWrap.swift). */
internal fun splitAddress(text: String): Pair<String, String>? {
    var best: Pair<String, String>? = null
    var bestScore = Double.MAX_VALUE
    for (i in text.indices) {
        if (text[i] != ' ') continue
        var first: String = text.substring(0, i).trim()
        val second: String = text.substring(i + 1).trim()
        if (first.isEmpty() || second.isEmpty()) continue
        if (first.last() in "·-|") first = first.dropLast(1).trim()
        if (first.isEmpty()) continue
        var score: Double = kotlin.math.abs(first.length - second.length).toDouble()
        if (first.endsWith(",")) score -= 4
        if (score < bestScore) { best = Pair(first, second); bestScore = score }
    }
    return best
}

/** Port of gameDaySlots, EditorProject.variant and StyledText for the Game Day post. */
internal object GameDayComposer {
    private const val OUTLINE = 0.035

    private val LogoSize.edge: Double get() = when (this) { LogoSize.SMALL -> 0.20; LogoSize.MEDIUM -> 0.30; LogoSize.LARGE -> 0.36 }
    private val LogoSize.between: Double get() = if (this == LogoSize.LARGE) 0.14 else 0.20

    private fun slots(f: CanvasFormat, setup: GameDaySettings, logos: LogoSize?, title: Boolean, showDate: Boolean, showTime: Boolean,
                      address: Boolean, versus: Boolean): List<Slot> {
        val w: Double = f.width.toDouble()
        val h: Double = f.height.toDouble()
        val margin: Double = w * 0.06
        val landscape: Boolean = f == CanvasFormat.LANDSCAPE || f == CanvasFormat.WIDE_16X9
        val dateH: Double = h * (if (landscape) 0.06 else 0.05)
        val blockH: Double = 2 * dateH
        val addrH: Double = h * (if (landscape) 0.05 else 0.045)
        val preset: LogoSize = logos ?: LogoSize.MEDIUM
        val result: MutableList<Slot> = mutableListOf()
        fun add(kind: SlotKind, box: Box, scale: Double = 0.9, stroked: Boolean = false) = result.add(Slot(kind, box, scale, stroked))

        val titleY: Double
        val titleH: Double
        val dateY: Double
        val addrY: Double
        if (!setup.logosVertical) {
            val logo: Double = min(w * preset.edge, h * preset.edge)
            val gap: Double = w * preset.between
            titleH = h * (if (landscape) 0.18 else 0.11)
            titleY = h * 0.08
            val logoY: Double = h * 0.33
            val base: Double = if (logos == null) logoY + logo / 2 - blockH / 2 else logoY + logo + h * 0.05
            dateY = base + if (logos != null && setup.namesMode == "below") logo * 0.30 else 0.0
            addrY = dateY + blockH + h * 0.012
            if (title) add(SlotKind.TITLE, Box(margin, titleY, w - 2 * margin, titleH), stroked = true)
            if (logos != null) {
                add(SlotKind.HOME_LOGO, Box(w / 2 - gap / 2 - logo, logoY, logo, logo))
                if (versus) add(SlotKind.VERSUS, Box(w / 2 - gap / 2, logoY + logo * 0.30, gap, logo * 0.40), 0.85, true)
                add(SlotKind.AWAY_LOGO, Box(w / 2 + gap / 2, logoY, logo, logo))
                if (setup.namesMode != "off") {
                    val nameW: Double = min(logo * 1.5, w / 2 - margin)
                    val nameH: Double = logo * 0.30
                    val nameY: Double = if (setup.namesMode == "below") logoY + logo + logo * 0.02 else logoY - nameH - logo * 0.02
                    add(SlotKind.HOME_NAME, Box(w / 2 - gap / 2 - logo / 2 - nameW / 2, nameY, nameW, nameH))
                    add(SlotKind.AWAY_NAME, Box(w / 2 + gap / 2 + logo / 2 - nameW / 2, nameY, nameW, nameH))
                }
            }
        } else {
            titleY = h * 0.05
            titleH = h * (if (landscape) 0.16 else 0.09)
            val top: Double = titleY + titleH + h * 0.025
            val g: Double = h * 0.015
            val room: Double = (h * 0.78 - top - 2 * g) / 2.4
            val logo: Double = min(w * preset.edge, room)
            val vsH: Double = logo * 0.40
            val column: Double = 2 * logo + vsH + 2 * g
            dateY = if (logos == null) top + column / 2 - blockH / 2 else top + column + h * 0.03
            addrY = dateY + blockH + h * 0.012
            val x: Double = w / 2 - logo / 2
            if (title) add(SlotKind.TITLE, Box(margin, titleY, w - 2 * margin, titleH), stroked = true)
            if (logos != null) {
                add(SlotKind.HOME_LOGO, Box(x, top, logo, logo))
                if (versus) add(SlotKind.VERSUS, Box(x, top + logo + g, logo, vsH), 0.85, true)
                add(SlotKind.AWAY_LOGO, Box(x, top + logo + g + vsH + g, logo, logo))
            }
        }
        if (showDate) add(SlotKind.DATE, Box(margin, dateY, w - 2 * margin, dateH))
        // Without the date the time takes its place
        if (showTime) add(SlotKind.TIME, Box(margin, if (showDate) dateY + dateH else dateY, w - 2 * margin, dateH))
        if (address) add(SlotKind.ADDRESS, Box(margin, addrY, w - 2 * margin, addrH))

        val lineH: Double = h * 0.04
        val belowY: Double = min(addrY + addrH + h * 0.01, h * 0.90)
        val tops: List<Double> = listOf(h * 0.022, titleY + titleH + h * 0.004, belowY, h * 0.93, min(belowY + h * 0.054, h * 0.88))
        listOf(SlotKind.TEXT1, SlotKind.TEXT2, SlotKind.TEXT3, SlotKind.TEXT4, SlotKind.TEXT5).forEachIndexed { i, kind ->
            if (setup.extraOn[i] && setup.extraTexts[i].isNotBlank()) add(kind, Box(margin, tops[i], w - 2 * margin, lineH))
        }
        return result
    }

    private fun itemKey(kind: SlotKind): String? = when (kind) {
        SlotKind.TITLE                          -> "title"
        SlotKind.DATE                           -> "date"
        SlotKind.TIME                           -> "time"
        SlotKind.ADDRESS                        -> "address"
        SlotKind.VERSUS                         -> "versus"
        SlotKind.HOME_NAME, SlotKind.AWAY_NAME -> "names"
        SlotKind.TEXT1                          -> "text1"
        SlotKind.TEXT2                          -> "text2"
        SlotKind.TEXT3                          -> "text3"
        SlotKind.TEXT4                          -> "text4"
        SlotKind.TEXT5                          -> "text5"
        else                                    -> null
    }

    /** The key under which iOS stores the position of what this slot belongs to. */
    private fun moveName(kind: SlotKind, setup: GameDaySettings): String {
        val suffix: String = if (setup.logosVertical) "|V" else "|H"
        val group: String = if (setup.logosVertical) "logoGroupV" else "logoGroup"
        return when (kind) {
            SlotKind.HOME_LOGO, SlotKind.HOME_NAME -> if (setup.logosFree) "homeLogo$suffix" else group
            SlotKind.AWAY_LOGO, SlotKind.AWAY_NAME -> if (setup.logosFree) "awayLogo$suffix" else group
            SlotKind.VERSUS                         -> if (setup.logosFree) "divider$suffix" else group
            SlotKind.DATE                           -> "dateTime"
            SlotKind.SPONSOR                        -> "sponsor"
            else                                    -> itemKey(kind)!!
        }
    }

    fun compose(request: PostRequest, measurer: TextMeasurer): Post {
        val library: Library = request.library
        val league: LeagueEntry = request.league
        val look: Node = Node.ofSetting(league.settings[SettingsRepair.LOOKS]).child(PostKind.GAME_DAY.key)
        val text: Node = look.child("text")
        val setup: GameDaySettings = gameDaySettings(league)
        val offsets = Node(setupOf(league)).child("offsets")

        val custom: OverlayEntry? = PostComposer.overlay(library, league, PostKind.GAME_DAY)
        val format: CanvasFormat = custom?.let { CanvasFormat.of(it.format) } ?: request.format
        val w: Double = format.width.toDouble()
        val h: Double = format.height.toDouble()
        val logos: LogoSize? = if (look.bool("showLogos") == false) null
                               else LogoSize.entries.find { it.name.lowercase() == look.string("logoSize") } ?: LogoSize.MEDIUM
        var slots: List<Slot> = slots(
            format, setup, logos,
            title    = look.bool("showTitle") ?: true,
            showDate = look.bool("showDateTime") ?: true,   // the date row only, name kept for stored looks
            showTime = look.bool("showTime") ?: true,
            address  = (look.bool("showAddress") ?: true) && setup.address.isNotBlank(),
            versus   = !setup.logosFree || setup.freeVersus
        )
        val sponsor: String? = look.string("sponsorID")?.uppercase()
            ?.let { id -> library.manifest.sponsors.find { it.id == id } }?.let { library.fileName(it.file) }
        sponsor?.let { file: String ->
            request.aspect(file)?.let { aspect: Double ->
                slots = slots + ScoreLayout.sponsor(format, Orientation.HORIZONTAL_TOP, aspect, look.double("sponsorScale") ?: 0.22, false)
                    .let { it.copy(box = it.box.copy(y = w * 0.04, x = w - w * 0.04 - it.box.width)) }
            }
        }

        // Where the user moved things; parts with the same name move together
        val names: List<String> = slots.map { moveName(it.kind, setup) }
        val bases: List<Box> = slots.map { it.box }
        val groups: Map<String, List<Int>> = slots.indices.groupBy { names[it] }
        val blocks: Set<String> = groups.keys.filter { it == "sponsor" || it.startsWith("logoGroup") || "Logo" in it }.toSet()
        val shifts: Map<String, Offset> = groups.mapValues { (name, indices) ->
            val r: Box = union(indices.map { bases[it] })
            // A time that was never moved on its own stays with the date
            val own: String = if (name == "time" && !offsets.has("${format.key}|time")) "dateTime" else name
            val stored: Node = offsets.child("${format.key}|$own")
            var dx: Double = stored.double("dx") ?: 0.0
            var dy: Double = stored.double("dy") ?: 0.0
            if (name in blocks) {
                dx = min(max(dx, -r.x / w), 1 - r.right / w)
                dy = min(max(dy, -r.y / h), 1 - r.bottom / h)
            } else {
                dx = min(max(dx, 0.05 - r.midX / w), 0.95 - r.midX / w)
                dy = min(max(dy, 0.03 - r.midY / h), 0.97 - r.midY / h)
            }
            Offset(dx, dy)
        }
        val titleUnit: Double = titleSizeUnit(slots, format)
        val textScale: Double = text.double("textScale") ?: 1.0
        slots = slots.mapIndexed { i, slot ->
            val shift: Offset = shifts.getValue(names[i])
            var box: Box = slot.box.moved(shift.dx * w, shift.dy * h)
            var scale: Double = slot.fontScale * when (slot.kind) {
                SlotKind.DATE, SlotKind.TIME -> text.double("dateScale") ?: 1.0
                SlotKind.VERSUS              -> text.double("vsScale") ?: 1.0
                SlotKind.ADDRESS             -> text.double("addressScale") ?: 1.0
                else                         -> 1.0
            }
            if (slot.kind == SlotKind.TITLE) {
                val cx: Double = box.midX / w
                val height: Double = box.height * textScale
                val width: Double = if (textScale > 1) min(box.width * textScale, 2 * min(cx, 1 - cx) * w) else box.width
                box = Box(box.midX - width / 2, box.midY - height / 2, width, height)
            }
            itemKey(slot.kind)?.let { scale *= setup.style(it).scale }
            slot.copy(box = logoScaled(box, slot.kind, look), fontScale = scale)
        }

        val font: String = text.string("fontName").orEmpty()
        val time: ZonedDateTime = gameDayTime(league)
        val language: DateLanguage = DateLanguage.of(text.string("dateLanguage"))
        fun fontOf(kind: SlotKind): String = itemKey(kind)?.let { setup.style(it).fontName } ?: font
        val home: TeamEntry? = league.teams.find { it.id == league.homeTeam }
        val away: TeamEntry? = league.teams.find { it.id == league.awayTeam }
        fun value(kind: SlotKind): String = when (kind) {
            SlotKind.TITLE     -> look.string("title") ?: PostKind.GAME_DAY.defaultTitle
            SlotKind.DATE      -> setup.dateText.trim().ifEmpty {
                formatPattern(time, text.string("datePattern"), language)
                    ?: DateStyle.of(text.string("dateStyle")).format(time, language)
            }
            SlotKind.TIME      -> setup.timeText.trim().ifEmpty {
                formatPattern(time, text.string("timePattern"), language) ?: TimeStyle.of(text.string("timeStyle")).format(time)
            }
            SlotKind.ADDRESS   -> setup.address
            SlotKind.HOME_NAME -> home?.name.orEmpty()
            SlotKind.AWAY_NAME -> away?.name.orEmpty()
            SlotKind.VERSUS    -> when (setup.versusMode) {
                "at"     -> "at"
                "symbol" -> "@"
                "custom" -> setup.versusCustom.trim().ifEmpty { "vs" }
                else     -> "vs"
            }
            SlotKind.TEXT1     -> setup.extraTexts[0]
            SlotKind.TEXT2     -> setup.extraTexts[1]
            SlotKind.TEXT3     -> setup.extraTexts[2]
            SlotKind.TEXT4     -> setup.extraTexts[3]
            SlotKind.TEXT5     -> setup.extraTexts[4]
            else               -> ""
        }
        fun shown(kind: SlotKind, style: ItemStyle): String =
            value(kind).let { if (style.uppercase) it.uppercase() else it }

        // Title and subtitle can stand on their side
        fun turnsOf(kind: SlotKind): Int =
            if (kind == SlotKind.TITLE || kind == SlotKind.TEXT2) quarterTurns(setup.style(itemKey(kind)!!).turns) else 0
        slots = slots.map { slot ->
            val turns: Int = turnsOf(slot.kind)
            if (turns == 0) return@map slot
            val style: ItemStyle = setup.style(itemKey(slot.kind)!!)
            slot.copy(box = turnedFrame(slot, turns, shown(slot.kind, style), fontOf(slot.kind), style.tracking, format, measurer))
        }

        // Both team names share the size at which the longer one fits
        val names2: ItemStyle = setup.style("names")
        var nameSize = Double.MAX_VALUE
        for (slot in slots.filter { it.kind == SlotKind.HOME_NAME || it.kind == SlotKind.AWAY_NAME }) {
            val string: String = shown(slot.kind, names2)
            if (string.isEmpty()) continue
            var wide: Double = measurer.width(string, fontOf(slot.kind), 100.0) + names2.tracking * 100 * string.length +
                100 * OUTLINE * 2 * if (text.bool("outline") != false || names2.border == true ||
                    (names2.outlined ?: (text.bool("textOutlined") == true)))
                    names2.borderWidth ?: text.double("borderWidth") ?: 1.0 else 1.0
            if (names2.plateHex != null) wide += 100.0
            if (names2.icon.isNotEmpty()) wide += 125.0
            val room: Double = if (names2.rules) slot.box.width * 0.7 else slot.box.width
            nameSize = min(nameSize, min(slot.box.height * slot.fontScale, room / wide * 100 * 0.97))
        }

        val fill: String = text.string("fillHex") ?: "#FFFFFF"
        val sharedStroke: String = text.string("strokeHex") ?: "#000000"
        val stroke: String? = if (text.bool("outline") == false) null else sharedStroke
        val items: MutableList<DrawItem> = mutableListOf()
        val builtIn: Boolean = custom == null &&
            (look.child("mask").has("builtIn") || !look.child("mask").has("noOverlay"))
        // The colored gradient is part of the built-in overlay; otherwise it lies under the own one, or stands alone
        val scrim: String? = look.string("overlayHex") ?: if (builtIn) "#000000" else null
        if (scrim != null) {
            val dim: Double = look.double("dim") ?: 0.4
            items.add(DrawItem.Gradient(scrim, 0.80 * dim, 0.0, h, 0.0, 0.0, emptyList(), 0.0, endAlpha = 0.40 * dim))
        }
        if (custom != null) library.fileName(custom.file)?.let { items.add(DrawItem.Overlay(it)) }

        val standIns: Map<SlotKind, FittedName> = TeamName.standIns(slots, home, away, library, font, measurer)

        fun logoOrName(slot: Slot, team: TeamEntry?) {
            library.fileName(team?.logo)?.let { items.add(DrawItem.Picture(slot.box, it)) }
            standIns[slot.kind]?.let { name: FittedName ->
                name.rows.forEachIndexed { index: Int, row: String ->
                    items.add(DrawItem.Label(name.boxes[index], row, font, name.size, fill, stroke,
                                             name.size * TeamName.STROKE, false))
                }
            }
        }

        for (slot in slots) {
            when (slot.kind) {
                SlotKind.HOME_LOGO -> logoOrName(slot, home)
                SlotKind.AWAY_LOGO -> logoOrName(slot, away)
                SlotKind.SPONSOR   -> sponsor?.let { items.add(DrawItem.Picture(slot.box, it)) }
                else               -> {
                    val style: ItemStyle = setup.style(itemKey(slot.kind)!!)
                    val string: String = shown(slot.kind, style)
                    if (string.isBlank()) continue
                    val isName: Boolean = slot.kind == SlotKind.HOME_NAME || slot.kind == SlotKind.AWAY_NAME
                    val size: Double = if (isName && nameSize < Double.MAX_VALUE) nameSize else slot.box.height * slot.fontScale
                    val own: String = fontOf(slot.kind)
                    val edge: String? = borderColor(if (slot.outlined) stroke else null, style.border, style.strokeHex, sharedStroke)
                    val hollow: Boolean = style.outlined ?: (text.bool("textOutlined") == true)
                    val border: Double = if (edge == null && !hollow) 1.0
                                         else style.borderWidth ?: text.double("borderWidth") ?: 1.0
                    val look2 = TextLook(own, style.fillHex ?: fill, edge, hollow, style, border)
                    val rows: Pair<String, String>? = if (slot.kind != SlotKind.ADDRESS) null else {
                        val natural: Double = measurer.width(string, own, size)
                        if (natural > 0 && slot.box.width / natural < 0.7) splitAddress(string) else null
                    }
                    if (rows == null) {
                        items.addAll(turned(slot.box, turnsOf(slot.kind)) { styled(library, string, it, size, look2, measurer) })
                    } else {
                        val upper = Box(slot.box.x, slot.box.y - slot.box.height, slot.box.width, slot.box.height)
                        items.addAll(styled(library, rows.first, upper, size, look2, measurer))
                        items.addAll(styled(library, rows.second, slot.box, size, look2, measurer))
                    }
                }
            }
        }

        val movables: List<Movable> = groups.map { (name, indices) ->
            Movable(name, name in blocks, union(indices.map { bases[it] }), union(indices.map { slots[it].box }))
        }.filter { movable ->
            !(movable.name.startsWith("homeLogo") && home?.logo == null && SlotKind.HOME_LOGO !in standIns) &&
                !(movable.name.startsWith("awayLogo") && away?.logo == null && SlotKind.AWAY_LOGO !in standIns)
        }
        return Post(format, items, slots, look.bool("photoMono") == true, look.string("photoTintHex"),
                    look.double("photoTintAmount") ?: 0.6, movables,
                    look.double("photoBrightness") ?: 0.0, look.double("photoContrast") ?: 0.0, titleSizeUnit = titleUnit,
                    denoise = look.double("photoDenoise") ?: 0.0)
    }

    private fun union(boxes: List<Box>): Box {
        val x: Double = boxes.minOf { it.x }
        val y: Double = boxes.minOf { it.y }
        return Box(x, y, boxes.maxOf { it.right } - x, boxes.maxOf { it.bottom } - y)
    }

    internal class TextLook(val font: String, val fill: String, val stroke: String?, val hollow: Boolean, val item: ItemStyle,
                            val border: Double = 1.0)

    /** One line with its plate, icon, side lines and two-colored last word, shrunk to fit [box]. */
    internal fun styled(library: Library, string: String, box: Box, wanted: Double, look: TextLook,
                       measurer: TextMeasurer): List<DrawItem> {
        val item: ItemStyle = look.item
        val words: List<String> = string.split(" ").filter { it.isNotEmpty() }
        val twoColors: Boolean = (item.fill2Hex != null || item.outline2) && words.size >= 2
        val pieces: List<String> = if (twoColors) listOf(words.dropLast(1).joinToString(" "), words.last()) else listOf(string)
        val widths: List<Double> = pieces.map {
            measurer.width(it, look.font, wanted) + item.tracking * wanted * it.length + wanted * OUTLINE * look.border * 2
        }
        val space: Double = wanted * 0.28
        val natural: Double = widths.sum() + space * (pieces.size - 1)
        val iconW: Double = if (item.icon.isNotEmpty()) wanted * 1.25 else 0.0
        val plated: Boolean = item.plateHex != null
        val padX: Double = if (plated) wanted * 0.5 else 0.0
        val total: Double = natural + iconW + 2 * padX
        val room: Double = max(10.0, box.width - if (item.rules) box.width * 0.30 else 0.0)
        val factor: Double = if (total > room && total > 0) room / total else 1.0
        val size: Double = wanted * factor

        val content: Double = (natural + iconW) * factor
        val plateH: Double = size * 1.3
        val plateW: Double = when {
            item.plateWide -> room
            item.pill      -> max(content + 2 * padX * factor, plateH)
            else           -> content + 2 * padX * factor
        }
        val top: Double = box.midY - plateH / 2
        val result: MutableList<DrawItem> = mutableListOf()
        if (item.rules) {
            val length: Double = (box.width - plateW) / 2 - size * 0.8
            val thick: Double = max(2.0, size * 0.05)
            if (length > 0) {
                result.add(DrawItem.Fill(Box(box.x + size * 0.4, box.midY - thick / 2, length, thick), look.fill))
                result.add(DrawItem.Fill(Box(box.right - size * 0.4 - length, box.midY - thick / 2, length, thick), look.fill))
            }
        }
        if (plated) {
            result.add(DrawItem.Plate(Box(box.midX - plateW / 2, top, plateW, plateH), item.plateHex!!, item.plateOpacity,
                                      item.skew.coerceIn(0.0, 0.6) * plateH, item.pill, item.plateBorderHex,
                                      max(2.0, size * 0.06), if (item.shadow) size * 0.12 else 0.0))
        }
        var x: Double = box.midX - content / 2
        fun icon() {
            val edge: Double = size * 0.9
            val own: String? = item.icon.takeIf { it.startsWith("icon:") }?.removePrefix("icon:")?.uppercase()
            val file: String? = own?.let { id -> library.manifest.icons?.find { it.id == id } }?.let { library.fileName(it.file) }
            if (own == null || file != null) {
                result.add(DrawItem.Icon(Box(x + (iconW * factor - edge) / 2, box.midY - edge / 2, edge, edge),
                                         item.icon, look.fill, file, item.iconOriginal))
            }
            x += iconW * factor
        }
        if (item.icon.isNotEmpty() && !item.iconAfter) icon()
        pieces.forEachIndexed { index: Int, piece: String ->
            val width: Double = widths[index] * factor
            val second: Boolean = twoColors && index == 1
            result.add(DrawItem.Label(
                Box(x, top, width, plateH), piece, look.font, size, if (second) item.fill2Hex ?: look.fill else look.fill,
                look.stroke, size * OUTLINE * look.border, look.hollow || (second && item.outline2), item.tracking * size, item.shadow,
                fitHeight = !item.needsStyledDrawing
            ))
            x += width + if (index < pieces.lastIndex) space * factor else 0.0
        }
        if (item.icon.isNotEmpty() && item.iconAfter) icon()
        return result
    }
}
