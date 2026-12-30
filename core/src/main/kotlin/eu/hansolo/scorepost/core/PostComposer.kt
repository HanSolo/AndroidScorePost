package eu.hansolo.scorepost.core

import kotlin.math.max
import kotlin.math.min

/** Measures a line of text without outline. [font] is a PostScript name, empty = system style. */
fun interface TextMeasurer {
    fun width(text: String, font: String, size: Double): Double
}

/** Everything drawn on top of the photo, bottom to top. File names are those of the library. */
sealed interface DrawItem {
    /** The built-in overlay: a gradient from (x0, y0), strong, to (x1, y1), transparent, plus soft plates. */
    data class Gradient(val color: String, val alpha: Double, val x0: Double, val y0: Double, val x1: Double, val y1: Double,
                        val plates: List<Box>, val plateRadius: Double, val endAlpha: Double = 0.0) : DrawItem
    /** An imported overlay, stretched to the canvas. */
    data class Overlay(val file: String) : DrawItem
    data class Fill(val box: Box, val color: String) : DrawItem
    /** An image fitted into the box, aspect ratio kept. */
    data class Picture(val box: Box, val file: String) : DrawItem
    /** One line, centered in the box. [outline] is the radius around the glyphs, [hollow] = outline only. */
    data class Label(val box: Box, val text: String, val font: String, val size: Double, val color: String,
                     val outlineColor: String?, val outline: Double, val hollow: Boolean,
                     /** Extra space after each letter, in pixels. */
                     val tracking: Double = 0.0, val shadow: Boolean = false, val alpha: Double = 1.0,
                     val glow: Glow? = null,
                     /** Vertical gradient in the fill from the top of the digits to the baseline. null = plain. */
                     val shade: Shade? = null,
                     /** The text also shrinks until its line fits the height of the box (as on iOS, not for scores). */
                     val fitHeight: Boolean = false) : DrawItem
    /** Light at the top, [Label.color] in the middle, dark at the bottom; [light] and [dark] are "#RRGGBB". */
    data class Shade(val light: String, val dark: String) {
        companion object {
            /** [amount]: how far the ends move from [color] towards white and black. */
            fun of(color: String, amount: Double): Shade? {
                val rgb: String = color.removePrefix("#")
                val value: Int = rgb.take(6).toIntOrNull(16)?.takeIf { rgb.length == 6 || rgb.length == 8 } ?: return null
                val t: Double = amount.coerceIn(0.0, 1.0)
                fun mix(target: Int): String = "#" + listOf(16, 8, 0).joinToString("") { shift: Int ->
                    val part: Int = (value shr shift) and 0xFF
                    "%02X".format(Math.round(part + (target - part) * t).toInt())
                }
                return Shade(mix(255), mix(0))
            }
        }
    }
    /** A soft halo behind a score: three blurred layers of [color] without offset. [radius] is that of iOS. */
    data class Glow(val color: String, val radius: Double, val spread: Double, val strength: Double) {
        /** Radius and opacity of each layer, the tightest first. */
        val layers: List<Pair<Double, Double>>
            get() = listOf(radius to strength, radius * (1 + 1.2 * spread) to strength * 0.8,
                           radius * (1 + 3 * spread) to strength * 0.55)
    }
    /** Items drawn rotated by [turns] quarter turns clockwise around [x], [y]. */
    data class Turned(val x: Double, val y: Double, val turns: Int, val items: List<DrawItem>) : DrawItem
    /** The shape behind a Game Day text: a parallelogram ([slant] pixels) or a pill. */
    data class Plate(val box: Box, val color: String, val alpha: Double, val slant: Double, val pill: Boolean,
                     val border: String?, val borderWidth: Double, val shadow: Double) : DrawItem
    /** A built-in symbol ([name], see IconArt) or an own image ([file]), tinted unless [original]. */
    data class Icon(val box: Box, val name: String, val color: String, val file: String?, val original: Boolean) : DrawItem
}

data class SponsorImage(val file: String, val aspect: Double)

/** From the layout before any text style: the title frame times its font factor, against 5 % of the height times 0.85. */
fun titleSizeUnit(slots: List<Slot>, format: CanvasFormat): Double {
    val slot: Slot = slots.find { it.kind == SlotKind.TITLE } ?: return 1.0
    return max(0.05, slot.box.height * slot.fontScale / (format.height * 0.05 * 0.85))
}

class Post(val format: CanvasFormat, val items: List<DrawItem>, val slots: List<Slot>,
           val photoMono: Boolean, val tintColor: String?, val tintAmount: Double,
           val movables: List<Movable> = emptyList(),
           /** -1 to 1, applied to the photo itself, not to the blurred copy behind it. */
           val brightness: Double = 0.0, val contrast: Double = 0.0,
           /** Size of the title at a text scale of 1, compared with the title of a halftime post. */
           val titleSizeUnit: Double = 1.0,
           /** Noise reduction of the photo, 0 to 1. */
           val denoise: Double = 0.0)

data class PostRequest(
    val library   : Library,
    val league    : LeagueEntry,
    val kind      : PostKind,
    val homeScore : Int,
    val awayScore : Int,
    /** Used only without an imported overlay, which has its own format. */
    val format    : CanvasFormat,
    /** Width / height of a stored image, needed for sponsor logos. */
    val aspect    : (String) -> Double?
)

/** Home and away logo can each be bigger or smaller: the frame keeps its center. */
internal fun logoScaled(box: Box, kind: SlotKind, look: Node): Box {
    val stored: Double? = when (kind) {
        SlotKind.HOME_LOGO -> look.double("homeLogoScale")
        SlotKind.AWAY_LOGO -> look.double("awayLogoScale")
        else               -> null
    }
    val factor: Double = (stored ?: 1.0).coerceIn(0.4, 1.6)
    return Box(box.midX - box.width * factor / 2, box.midY - box.height * factor / 2, box.width * factor, box.height * factor)
}

/** Quarter turns clockwise, 0 to 3. */
internal fun quarterTurns(stored: Int?): Int = (((stored ?: 0) % 4) + 4) % 4

/**
 * The frame of a text turned by a quarter: around the same center, as wide as the old frame was high and as
 * high as the text is long (at least the old height, at most two canvas heights).
 */
internal fun turnedFrame(slot: Slot, turns: Int, text: String, font: String, tracking: Double,
                         format: CanvasFormat, measurer: TextMeasurer): Box {
    if (turns % 2 == 0) return slot.box
    val box: Box = slot.box
    val size: Double = box.height * slot.fontScale
    val natural: Double = measurer.width(text, font, size) + tracking * size * text.length + size * 0.3
    val length: Double = min(max(natural, box.height), format.height * 2.0)
    return Box(box.midX - box.height / 2, box.midY - length / 2, box.height, length)
}

/** [draw] lays a text out with the long side horizontal; a turned text is then rotated around the center of [frame]. */
internal fun turned(frame: Box, turns: Int, draw: (Box) -> List<DrawItem>): List<DrawItem> {
    if (turns == 0) return draw(frame)
    val layout: Box = if (turns % 2 == 0) frame
                      else Box(frame.midX - frame.height / 2, frame.midY - frame.width / 2, frame.height, frame.width)
    return listOf(DrawItem.Turned(frame.midX, frame.midY, turns, draw(layout)))
}

/** [base] is the edge the slot has anyway; an own setting switches it on or off or gives it another color. */
internal fun borderColor(base: String?, border: Boolean?, own: String?, shared: String): String? = when {
    border == true             -> own ?: shared
    border == false            -> null
    own != null && base != null -> own
    else                       -> base
}

/** Port of EditorProject.variant and CanvasView for halftime, final and player; Game Day is in GameDayComposer. */
object PostComposer {
    internal const val OUTLINE     = 0.035
    private const val BOX_FONT     = 0.60
    private const val BOX_WIDTH    = 0.72
    private const val BOX_PADDING  = 0.50
    private const val BOX_HEIGHT   = 1.35

    /** Where logos and scores sit without an imported overlay: x, y, width, height as fractions. */
    fun defaultContentBox(format: CanvasFormat, orientation: Orientation): List<Double> {
        val box: Box = ScoreLayout.defaultBox(format, orientation, false)
        return listOf(box.x / format.width, box.y / format.height, box.width / format.width, box.height / format.height)
    }

    /** The imported overlay of this kind of post, if it is still in the library. */
    fun overlay(library: Library, league: LeagueEntry, kind: PostKind): OverlayEntry? {
        val look: Node = Node.ofSetting(league.settings[SettingsRepair.LOOKS]).child(kind.key)
        val id: String = look.child("mask").child("custom").child("_0").string("id")?.uppercase() ?: return null
        return library.manifest.overlays.find { it.id == id && it.box.size == 4 }
    }

    fun compose(request: PostRequest, measurer: TextMeasurer): Post {
        val library: Library = request.library
        val league: LeagueEntry = request.league
        val kind: PostKind = request.kind
        if (kind == PostKind.GAME_DAY) return GameDayComposer.compose(request, measurer)
        val look: Node = Node.ofSetting(league.settings[SettingsRepair.LOOKS]).child(kind.key)
        val text: Node = look.child("text")
        val offsets: Node = Node.ofSetting(league.settings[SettingsRepair.TEXT_OFFSETS])

        val custom: OverlayEntry? = overlay(library, league, kind)
        val format: CanvasFormat = custom?.let { CanvasFormat.of(it.format) } ?: request.format
        val player: PlayerInfo? = if (kind == PostKind.PLAYER) playerInfo(league) else null
        val orientation: Orientation = Orientation.of(custom?.orientation ?: look.string("orientation"))
            ?: if (kind == PostKind.PLAYER) Orientation.VERTICAL_LEFT else Orientation.HORIZONTAL
        val showLogos: Boolean = look.bool("showLogos") ?: true
        val logoSize: LogoSize = LogoSize.entries.find { it.name.lowercase() == look.string("logoSize") } ?: LogoSize.MEDIUM
        val logosAbove: Boolean = orientation.isHorizontal && showLogos && look.bool("logosAbove") == true
        val options = LayoutOptions(
            separator  = look.bool("separator") ?: (kind == PostKind.FINAL),
            logos      = if (showLogos) logoSize else null,
            showTitle  = look.bool("showTitle") ?: (custom == null && orientation.isHorizontal),
            logosAbove = logosAbove
        )
        val customBox: Box? = custom?.box?.let { Box(it[0] * format.width, it[1] * format.height, it[2] * format.width, it[3] * format.height) }
        var slots: List<Slot> = if (player != null) {
            PlayerLayout.slots(format, orientation, customBox, player.statCount, look.bool("showTitle") ?: true)
        } else {
            ScoreLayout.slots(format, orientation, customBox, options)
        }

        fun sponsor(idKey: String, scaleKey: String, second: Boolean): Pair<Slot, String>? {
            val id: String = look.string(idKey)?.uppercase() ?: return null
            val entry: SponsorEntry = library.manifest.sponsors.find { it.id == id } ?: return null
            val file: String = library.fileName(entry.file) ?: return null
            val aspect: Double = request.aspect(file) ?: return null
            return Pair(ScoreLayout.sponsor(format, orientation, aspect, look.double(scaleKey) ?: 0.22, second), file)
        }
        val first: Pair<Slot, String>? = sponsor("sponsorID", "sponsorScale", false)
        val second: Pair<Slot, String>? = sponsor("sponsor2ID", "sponsor2Scale", true)
        slots = slots + listOfNotNull(first?.first, second?.first)

        // Where the user moved things (fractions of the canvas), kept on the canvas
        val movedNames: MutableList<String> = mutableListOf()
        val bases: List<Box> = slots.map { it.box }
        slots = slots.map { slot ->
            var name: String = when (slot.kind) {
                SlotKind.HOME_LOGO  -> "homeLogo"
                SlotKind.AWAY_LOGO  -> "awayLogo"
                SlotKind.HOME_SCORE -> "homeScore"
                SlotKind.AWAY_SCORE -> "awayScore"
                SlotKind.TITLE      -> "title"
                SlotKind.VERSUS, SlotKind.SEPARATOR -> "divider"
                SlotKind.SPONSOR    -> "sponsor"
                SlotKind.SPONSOR2   -> "sponsor2"
                SlotKind.FIRST_NAME -> "firstName"
                SlotKind.LAST_NAME  -> "lastName"
                SlotKind.NUMBER     -> "number"
                in PlayerLayout.values -> "stat${PlayerLayout.values.indexOf(slot.kind) + 1}"
                in PlayerLayout.labels -> "stat${PlayerLayout.labels.indexOf(slot.kind) + 1}"
                else                -> error("Not a slot of this post")
            }
            if (name in listOf("homeLogo", "awayLogo", "homeScore", "awayScore", "divider")) {
                name += "|${orientation.key}${if (logosAbove) "A" else ""}"
            }
            movedNames.add(name)
            val offset: Node = offsets.child("${kind.key}|${format.key}|$name")
            val whole: Boolean = slot.kind in listOf(SlotKind.HOME_LOGO, SlotKind.AWAY_LOGO, SlotKind.SPONSOR, SlotKind.SPONSOR2)
            val r = Box(slot.box.x / format.width, slot.box.y / format.height, slot.box.width / format.width, slot.box.height / format.height)
            val dx: Double = offset.double("dx") ?: 0.0
            val dy: Double = offset.double("dy") ?: 0.0
            val cx: Double = if (whole) limit(dx, -r.x, 1 - r.right) else limit(dx, 0.05 - r.midX, 0.95 - r.midX)
            val cy: Double = if (whole) limit(dy, -r.y, 1 - r.bottom) else limit(dy, 0.03 - r.midY, 0.97 - r.midY)
            slot.copy(box = logoScaled(slot.box.moved(cx * format.width, cy * format.height), slot.kind, look))
        }

        val titleUnit: Double = titleSizeUnit(slots, format)

        // Text sizes
        val textScale: Double = text.double("textScale") ?: 1.0
        val scoreScale: Double = text.double("scoreScale") ?: 1.0
        val hasScoreBox: Boolean = player == null && text.bool("scoreBox") == true

        /* The player post has its own font, size and outline for each part */
        fun part(slot: SlotKind): Node = text.child("parts").child(partKey(slot))
        slots = slots.map { slot ->
            when (slot.kind) {
                SlotKind.HOME_SCORE, SlotKind.AWAY_SCORE ->
                    slot.copy(fontScale = slot.fontScale * scoreScale * if (hasScoreBox) BOX_FONT else 1.0)
                SlotKind.VERSUS -> slot.copy(fontScale = slot.fontScale * (text.double("vsScale") ?: 1.0))
                SlotKind.TITLE -> {
                    // The title grows from the edge next to the scores and may get wider than the margins
                    var r: Box = slot.box
                    val cx: Double = r.midX / format.width
                    val height: Double = r.height * textScale
                    val width: Double = if (textScale > 1) min(r.width * textScale, 2 * min(cx, 1 - cx) * format.width) else r.width
                    val y: Double = if (orientation != Orientation.HORIZONTAL_TOP) r.y + r.height - height else r.y
                    slot.copy(box = Box(r.midX - width / 2, y, width, height))
                }
                // Same frames, so the same percentage gives the same size. By default the first name keeps its ratio.
                SlotKind.FIRST_NAME, SlotKind.LAST_NAME -> {
                    val ratio: Double = if (slot.kind == SlotKind.FIRST_NAME) PlayerLayout.FIRST_NAME_RATIO else 1.0
                    val factor: Double = part(slot.kind).double("scale") ?: ((text.double("nameScale") ?: 1.0) * ratio)
                    // Above 100 % the frame grows in height around its center
                    if (factor <= 1) slot.copy(fontScale = slot.fontScale * factor)
                    else slot.copy(box = Box(slot.box.x, slot.box.midY - slot.box.height * factor / 2,
                                             slot.box.width, slot.box.height * factor))
                }
                SlotKind.NUMBER -> {
                    val factor: Double = part(slot.kind).double("scale") ?: 1.0
                    // Up to 100 % the text shrinks in its frame. Above, the frame grows around its center (the canvas
                    // cuts off what sticks out), so the number can cover the photo.
                    if (factor <= 1) slot.copy(fontScale = slot.fontScale * factor)
                    else slot.copy(box = Box(slot.box.midX - slot.box.width * factor / 2, slot.box.midY - slot.box.height * factor / 2,
                                             slot.box.width * factor, slot.box.height * factor))
                }
                in PlayerLayout.values -> slot.copy(fontScale = slot.fontScale * (part(slot.kind).double("scale") ?: scoreScale))
                in PlayerLayout.labels ->
                    slot.copy(fontScale = slot.fontScale * (part(slot.kind).double("scale") ?: text.double("labelScale") ?: 1.0))
                else -> slot
            }
        }

        val fill: String = text.string("fillHex") ?: "#FFFFFF"
        val sharedStroke: String = text.string("strokeHex") ?: "#000000"
        val stroke: String? = if (text.bool("outline") == false) null else sharedStroke
        val textFont: String = text.string("fontName") ?: ""
        val scoreFont: String = text.string("scoreFontName") ?: textFont

        // Both scores share one size: the one at which the wider score fits
        val scoreSlots: List<Slot> = slots.filter { it.kind == SlotKind.HOME_SCORE || it.kind == SlotKind.AWAY_SCORE }
        val scores: List<String> = listOf(request.homeScore.toString(), request.awayScore.toString())
        // Width of borders and of outlined letters: an own multiple of a part, else the shared one
        val sharedBorder: Double = text.double("borderWidth") ?: 1.0
        var scoreSize: Double = Double.MAX_VALUE
        for (slot in scoreSlots) {
            val homeSide: Boolean = slot.kind == SlotKind.HOME_SCORE
            val drawn: Boolean = !hasScoreBox && (text.bool("outline") != false ||
                text.bool(if (homeSide) "homeScoreOutlined" else "awayScoreOutlined") == true)
            for (score in scores) {
                val perPoint: Double = measurer.width(score, scoreFont, 100.0) / 100 + 2 * OUTLINE * if (drawn) sharedBorder else 1.0
                val width: Double = slot.box.width * if (hasScoreBox) BOX_WIDTH else 1.0
                val wanted: Double = slot.box.height * slot.fontScale
                scoreSize = min(scoreSize, min(wanted, width / perPoint * 0.97))
            }
        }
        val widestScore: Double = scores.maxOf { measurer.width(it, scoreFont, scoreSize) }

        fun shrunk(value: String, font: String, size: Double, width: Double): Double {
            val measured: Double = measurer.width(value, font, size)
            return if (measured > width && measured > 0) size * max(0.2, width / measured) else size
        }

        fun string(slot: SlotKind): String {
            val info: PlayerInfo = player ?: return ""
            return when (slot) {
                SlotKind.FIRST_NAME    -> info.firstName
                SlotKind.LAST_NAME     -> info.lastName
                SlotKind.NUMBER        -> info.number
                in PlayerLayout.values -> info.values[PlayerLayout.values.indexOf(slot)]
                in PlayerLayout.labels -> info.labels[PlayerLayout.labels.indexOf(slot)]
                else                   -> ""
            }
        }

        /* Each part can have its own look: all parts of the player post, title and "vs" of halftime and final */
        fun own(slot: SlotKind): Node = text.child("parts").child(partKey(slot))
        fun fontOf(slot: SlotKind): String = own(slot).string("fontName")
            ?: if (slot == SlotKind.NUMBER || slot in PlayerLayout.values) scoreFont else textFont
        fun isHollow(slot: SlotKind): Boolean = own(slot).bool("outlined") ?: (text.bool("textOutlined") == true)
        fun edge(slot: Slot): String? = borderColor(if (slot.outlined) stroke else null, own(slot.kind).bool("border"),
                                                    own(slot.kind).string("strokeHex"), sharedStroke)

        fun borderFactor(slot: Slot): Double =
            if (edge(slot) == null && !isHollow(slot.kind)) 1.0 else own(slot.kind).double("borderWidth") ?: sharedBorder

        // All values share one size, and so do all labels
        fun sharedSize(group: List<SlotKind>): Double = slots.filter { it.kind in group && string(it.kind).isNotEmpty() }
            .minOfOrNull { slot ->
                val perPoint: Double = measurer.width(string(slot.kind), fontOf(slot.kind), 100.0) / 100 + 2 * OUTLINE * borderFactor(slot)
                min(slot.box.height * slot.fontScale, slot.box.width / perPoint * 0.97)
            } ?: 0.0
        val valueSize: Double = sharedSize(PlayerLayout.values)
        val labelSize: Double = sharedSize(PlayerLayout.labels)

        val items: MutableList<DrawItem> = mutableListOf()
        if (custom != null) {
            // With an own overlay the colored gradient is a layer of its own, under the overlay
            look.string("overlayHex")?.let { hex: String ->
                items.add(gradient(format, orientation, hex, look.double("dim") ?: 1.0, emptyList(), hasScoreBox))
            }
            library.fileName(custom.file)?.let { items.add(DrawItem.Overlay(it)) }
        } else if (look.child("mask").has("builtIn") || !look.child("mask").has("noOverlay")) {
            items.add(gradient(format, orientation, look.string("overlayHex") ?: "#000000", look.double("dim") ?: 1.0, slots, hasScoreBox))
        } else {
            look.string("overlayHex")?.let { hex: String ->
                items.add(gradient(format, orientation, hex, look.double("dim") ?: 1.0, emptyList(), hasScoreBox))
            }
        }

        fun teamLogo(id: String?): String? = league.teams.find { it.id == id }?.let { library.fileName(it.logo) }

        val names: Map<SlotKind, FittedName> = TeamName.standIns(
            slots, league.teams.find { it.id == league.homeTeam }, league.teams.find { it.id == league.awayTeam },
            library, textFont, measurer)

        fun logoOrName(slot: Slot, team: String?) {
            teamLogo(team)?.let { items.add(DrawItem.Picture(slot.box, it)) }
            names[slot.kind]?.let { name: FittedName ->
                name.rows.forEachIndexed { index: Int, row: String ->
                    items.add(DrawItem.Label(name.boxes[index], row, textFont, name.size, fill, stroke,
                                             name.size * TeamName.STROKE, false))
                }
            }
        }

        fun ink(slot: SlotKind): String = own(slot).string("fillHex") ?: fill
        val titleItem: ItemStyle = ItemStyle.of(text.child("titleItem").json)

        // A title on its side gets a frame that fits its text, also for touching and moving it
        val titleTurns: Int = quarterTurns(text.child("parts").child("title").double("turns")?.toInt())
        val title: String = look.string("title") ?: kind.defaultTitle
        slots = slots.map { slot ->
            if (slot.kind != SlotKind.TITLE || titleTurns == 0) return@map slot
            val upper: Boolean = player != null && titleItem.uppercase
            val tracking: Double = if (player != null) titleItem.tracking else 0.0
            slot.copy(box = turnedFrame(slot, titleTurns, if (upper) title.uppercase() else title,
                                        fontOf(slot.kind), tracking, format, measurer))
        }

        // First and last name keep their size ratio: the stronger shrink of the two applies to both
        val nameShrink: Double = slots
            .filter { it.kind == SlotKind.FIRST_NAME || it.kind == SlotKind.LAST_NAME }
            .filter { string(it.kind).isNotEmpty() }
            .minOfOrNull { slot ->
                val wanted: Double = slot.box.height * slot.fontScale
                if (wanted > 0) shrunk(string(slot.kind), fontOf(slot.kind), wanted, slot.box.width) / wanted else 1.0
            } ?: 1.0

        for (slot in slots) {
            when (slot.kind) {
                SlotKind.HOME_LOGO -> logoOrName(slot, league.homeTeam)
                SlotKind.AWAY_LOGO -> logoOrName(slot, league.awayTeam)
                SlotKind.SPONSOR -> first?.let { items.add(DrawItem.Picture(slot.box, it.second)) }
                SlotKind.SPONSOR2 -> second?.let { items.add(DrawItem.Picture(slot.box, it.second)) }
                SlotKind.SEPARATOR -> items.add(DrawItem.Fill(slot.box, fill))
                SlotKind.HOME_SCORE, SlotKind.AWAY_SCORE -> {
                    val home: Boolean = slot.kind == SlotKind.HOME_SCORE
                    val color: String = text.string(if (home) "homeScoreFillHex" else "awayScoreFillHex")
                        ?: text.string("scoreFillHex") ?: fill
                    val hollow: Boolean = !hasScoreBox && text.bool(if (home) "homeScoreOutlined" else "awayScoreOutlined") == true
                    if (hasScoreBox) {
                        val boxColor: String = text.string(if (home) "homeScoreBoxHex" else "awayScoreBoxHex")
                            ?: text.string("scoreBoxHex") ?: "#FFE600"
                        val width: Double = min(widestScore + scoreSize * BOX_PADDING, slot.box.width)
                        val height: Double = min(scoreSize * BOX_HEIGHT, slot.box.height)
                        items.add(DrawItem.Fill(Box(slot.box.midX - width / 2, slot.box.midY - height / 2, width, height), boxColor))
                    }
                    val outlineColor: String? = if (hasScoreBox) null else stroke
                    val glow: DrawItem.Glow? = text.string(if (home) "homeScoreGlowHex" else "awayScoreGlowHex")?.let { hex ->
                        DrawItem.Glow(hex, scoreSize * 0.07 * (text.double("scoreGlowSize") ?: 1.0),
                                      (text.double("scoreGlowSpread") ?: 1.0).coerceIn(0.2, 2.0),
                                      (text.double("scoreGlowOpacity") ?: 0.6).coerceIn(0.05, 1.0))
                    }
                    val graded: Boolean = text.bool(if (home) "homeScoreGradient" else "awayScoreGradient") == true
                    val shade: DrawItem.Shade? =
                        if (graded && !hollow) DrawItem.Shade.of(color, text.double("scoreGradientAmount") ?: 0.4) else null
                    items.add(DrawItem.Label(slot.box, scores[if (home) 0 else 1], scoreFont, scoreSize, color,
                                             outlineColor,
                                             scoreSize * OUTLINE * if (outlineColor != null || hollow) sharedBorder else 1.0,
                                             hollow, glow = glow, shade = shade))
                }
                SlotKind.TITLE, SlotKind.VERSUS -> {
                    val value: String = if (slot.kind == SlotKind.VERSUS) "vs" else title
                    val font: String = fontOf(slot.kind)
                    val color: String = ink(slot.kind)
                    val outlineColor: String? = edge(slot)
                    val turns: Int = if (slot.kind == SlotKind.TITLE) titleTurns else 0
                    items.addAll(turned(slot.box, turns) { box: Box ->
                        if (player != null && slot.kind == SlotKind.TITLE && titleItem.needsStyledDrawing) {
                            val shown: String = if (titleItem.uppercase) value.uppercase() else value
                            GameDayComposer.styled(library, shown, box, box.height * slot.fontScale,
                                GameDayComposer.TextLook(font, color, outlineColor, isHollow(slot.kind), titleItem,
                                    borderFactor(slot)), measurer)
                        } else {
                            val size: Double = shrunk(value, font, box.height * slot.fontScale, box.width)
                            val shown: String = if (player != null && titleItem.uppercase && slot.kind == SlotKind.TITLE)
                                value.uppercase() else value
                            listOf(DrawItem.Label(box, shown, font, size, color, outlineColor,
                                                  size * OUTLINE * borderFactor(slot), isHollow(slot.kind),
                                                  fitHeight = true))
                        }
                    })
                }
                SlotKind.FIRST_NAME, SlotKind.LAST_NAME, SlotKind.NUMBER, in PlayerLayout.values, in PlayerLayout.labels -> {
                    val value: String = string(slot.kind)
                    if (value.isEmpty()) continue
                    val font: String = fontOf(slot.kind)
                    val wanted: Double = when (slot.kind) {
                        in PlayerLayout.values -> valueSize
                        in PlayerLayout.labels -> labelSize
                        else                   -> slot.box.height * slot.fontScale
                    }
                    val size: Double = if (slot.kind == SlotKind.FIRST_NAME || slot.kind == SlotKind.LAST_NAME) wanted * nameShrink
                                       else shrunk(value, font, wanted, slot.box.width)
                    items.add(DrawItem.Label(
                        slot.box, value, font, size, ink(slot.kind), edge(slot), size * OUTLINE * borderFactor(slot),
                        isHollow(slot.kind),
                        alpha = if (slot.kind == SlotKind.NUMBER) text.double("numberOpacity") ?: 0.3 else 1.0,
                        fitHeight = true
                    ))
                }
                else -> Unit
            }
        }
        // Parts that share a name move together
        val movables: List<Movable> = slots.indices.groupBy { movedNames[it] }.map { (name, indices) ->
            val block: Boolean = slots[indices.first()].kind in
                listOf(SlotKind.HOME_LOGO, SlotKind.AWAY_LOGO, SlotKind.SPONSOR, SlotKind.SPONSOR2)
            Movable(name, block, union(indices.map { bases[it] }), union(indices.map { slots[it].box }))
        }.filter { movable -> isVisible(movable.name, league) }
        return Post(format, items, slots, look.bool("photoMono") == true, look.string("photoTintHex"),
                    look.double("photoTintAmount") ?: 0.6, movables,
                    look.double("photoBrightness") ?: 0.0, look.double("photoContrast") ?: 0.0, titleSizeUnit = titleUnit,
                    denoise = look.double("photoDenoise") ?: 0.0)
    }

    /** Logos above the scores exist only in horizontal arrangements; then there is a "vs" to design. */
    fun logosAboveActive(library: Library, league: LeagueEntry, kind: PostKind): Boolean {
        if (kind != PostKind.HALFTIME && kind != PostKind.FINAL) return false
        val look: Node = Node.ofSetting(league.settings[SettingsRepair.LOOKS]).child(kind.key)
        val orientation: Orientation = Orientation.of(overlay(library, league, kind)?.orientation ?: look.string("orientation"))
            ?: Orientation.HORIZONTAL
        return orientation.isHorizontal && look.bool("showLogos") != false && look.bool("logosAbove") == true
    }

    /** The key of iOS for the own settings of a part of a post. */
    private fun partKey(slot: SlotKind): String = when (slot) {
        SlotKind.TITLE         -> "title"
        SlotKind.FIRST_NAME    -> "first"
        SlotKind.LAST_NAME     -> "last"
        SlotKind.NUMBER        -> "number"
        SlotKind.VERSUS        -> "versus"
        in PlayerLayout.values -> "value"
        in PlayerLayout.labels -> "label"
        else                   -> ""
    }

    private fun union(boxes: List<Box>): Box {
        val x: Double = boxes.minOf { it.x }
        val y: Double = boxes.minOf { it.y }
        return Box(x, y, boxes.maxOf { it.right } - x, boxes.maxOf { it.bottom } - y)
    }

    /** A logo slot without a chosen team draws nothing, so there is nothing to grab. */
    private fun isVisible(name: String, league: LeagueEntry): Boolean {
        val team: String? = when {
            name.startsWith("homeLogo") -> league.homeTeam
            name.startsWith("awayLogo") -> league.awayTeam
            else                        -> return true
        }
        return league.teams.any { it.id == team }
    }

    private fun limit(value: Double, low: Double, high: Double): Double = min(max(value, low), high)

    private fun gradient(f: CanvasFormat, orientation: Orientation, color: String, dim: Double,
                         slots: List<Slot>, hasScoreBox: Boolean): DrawItem.Gradient {
        val w: Double = f.width.toDouble()
        val h: Double = f.height.toDouble()
        val line: List<Double> = when (orientation) {
            Orientation.HORIZONTAL     -> listOf(0.0, h, 0.0, h * 0.45)
            Orientation.HORIZONTAL_TOP -> listOf(0.0, 0.0, 0.0, h * 0.55)
            Orientation.VERTICAL_LEFT  -> listOf(0.0, 0.0, w * 0.55, 0.0)
            Orientation.VERTICAL_RIGHT -> listOf(w, 0.0, w * 0.45, 0.0)
        }
        val plates: List<Box> = slots.mapNotNull { slot ->
            when (slot.kind) {
                SlotKind.HOME_LOGO, SlotKind.AWAY_LOGO -> slot.box.inset(-w * 0.012, -w * 0.012)
                SlotKind.HOME_SCORE, SlotKind.AWAY_SCORE ->
                    if (hasScoreBox) null else slot.box.inset(-w * 0.012, slot.box.height * 0.12)
                else -> null
            }
        }
        return DrawItem.Gradient(color, 0.85 * dim, line[0], line[1], line[2], line[3], plates, w * 0.03)
    }
}
