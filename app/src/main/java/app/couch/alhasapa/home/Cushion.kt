package app.couch.alhasapa.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.PathParser
import app.couch.alhasapa.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * The TV home's games are cushions on a shelf (1.9.5): the symbol in the middle says what kind of game it is, and the colours come from
 * the two colours the people chose for their pieces, a different mix for every game. Since 2.4 the cushions are plain fabric (until then
 * each had a print at its corners, as the cushions of our illustration have) and as good as square, as a couch's cushions are. They are all
 * of one size: the one in focus, which grows, is told from the others by that alone. Everything is drawn with the app's own canvas, so
 * nothing is loaded per game.
 */

/** What kind of game a cushion holds: one symbol each, the same for every game of the kind. */
enum class Category(val id: String, /** Its own name, where the catalogue's kinds have none for it. */ val ownLabel: String? = null) {
    WORDS("words"), LOGIC("logic"), TRIVIA("trivia"), CINEMA("cinema", "קולנוע"), MUSIC("music"), GEOGRAPHY("geography"), VISUAL("visual");

    companion object {
        /**
         * By the game's own hint (the catalogue's `cat`, for the film games: their kind is "ידע" like any quiz), else by its kind.
         * A kind nobody thought of gets the quiz's question mark, as the hub gives it the quiz's symbol.
         */
        fun of(kind: String, hint: String?): Category = entries.firstOrNull { it.id == hint } ?: when (kind) {
            "מילים" -> WORDS
            "היגיון", "מספרים" -> LOGIC
            "מוזיקה" -> MUSIC
            "גיאוגרפיה" -> GEOGRAPHY
            "חושים", "זיכרון" -> VISUAL
            else -> TRIVIA
        }
    }
}

/**
 * How one game's cushion looks: the fabric, the colour of its symbol and name, the darker tone of the creases at its corners, and how it was
 * sewn (a number: the little by which its sides differ from the next one's). Made once for a game from its id and the two people's colours
 * ([CushionColors.look]), so a game keeps its cushion wherever it stands on the shelf.
 */
data class CushionLook(val base: Color, val type: Color, val crease: Color, val sewn: Int)

/** The colours of a cushion, from a game's id and the two people's colours. Plain arithmetic, no Android. */
object CushionColors {
    private val CREAM = intArrayOf(251, 237, 214)
    private val INK = intArrayOf(46, 30, 44)
    private val WHITE = intArrayOf(255, 255, 255)
    private val TINTS = doubleArrayOf(-.16, .18, .42, .57, .71, .85, .95)

    /** Text of this size on a fabric needs at least this contrast to be read from a couch (WCAG AA for text). */
    const val MIN_CONTRAST = 4.5

    /** A number from a game's id that does not change (FNV-1a over its letters): what its cushion is chosen by. */
    fun seed(key: String): Int {
        var s = 2166136261L.toInt()
        var i = 0
        while (i < key.length) {
            val cp = key.codePointAt(i)
            s = (s xor key[i].code) * 16777619
            i += Character.charCount(cp)
        }
        return s
    }

    private fun rgb(c: Color): IntArray = intArrayOf((c.red * 255f).roundToInt(), (c.green * 255f).roundToInt(), (c.blue * 255f).roundToInt())
    private fun color(c: IntArray): Color = Color(c[0], c[1], c[2])
    private fun mix(a: IntArray, b: IntArray, amount: Double): IntArray = IntArray(3) { Math.round(a[it] * (1 - amount) + b[it] * amount).toInt() }

    private fun luminance(c: IntArray): Double {
        fun lin(n: Int): Double { val v = n / 255.0; return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4) }
        return .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2])
    }

    private fun contrast(a: IntArray, b: IntArray): Double {
        val x = luminance(a); val y = luminance(b)
        return (max(x, y) + .05) / (min(x, y) + .05)
    }

    /** How well [a] reads on [b], 1 (not at all) to 21 (black on white). */
    fun contrast(a: Color, b: Color): Double = contrast(rgb(a), rgb(b))

    /** Ink or white, whichever reads better on [base]. */
    private fun inkOn(base: IntArray): IntArray = if (contrast(base, INK) >= contrast(base, WHITE)) INK else WHITE

    /** The creases of a fabric: its own colour, on the way to the ink. */
    fun crease(base: Color): Color = color(mix(rgb(base), INK, .42))

    /** The demo's rule, to the digit (see the tests' golden values). */
    internal fun raw(key: String, a: Color, b: Color): CushionLook {
        val s = seed(key).toUInt()
        val players = arrayOf(rgb(a), rgb(b))
        val at = (s % 2u).toInt()
        val pigment = mix(players[at], players[1 - at], ((s shr 8) % 29u).toInt() / 100.0)
        val tint = TINTS[((s shr 16) % TINTS.size.toUInt()).toInt()]
        return of(mix(pigment, if (tint < 0) INK else CREAM, abs(tint)), (s shr 3).toInt())
    }

    private fun of(base: IntArray, sewn: Int): CushionLook = color(base).let { CushionLook(it, color(inkOn(base)), crease(it), sewn) }

    /**
     * The cushion of the game [key] for the people's colours [a] and [b]. As [raw], and then the name and the symbol are made sure of:
     * where neither ink nor white reads well enough on the fabric (a middling tone, which two similar colours make more of), the
     * fabric goes lighter or darker, a little at a time, until one of them does.
     */
    fun look(key: String, a: Color, b: Color): CushionLook {
        val r = raw(key, a, b)
        var base = rgb(r.base)
        var steps = 0
        while (contrast(base, inkOn(base)) < MIN_CONTRAST && steps < 12) {
            base = mix(base, if (inkOn(base) === INK) CREAM else INK, .1)
            steps++
        }
        return if (steps == 0) r else of(base, r.sewn)
    }

    /** The wall behind the shelves: cream, with a breath of the two colours. */
    fun wall(a: Color, b: Color): Color = color(mix(CREAM, mix(rgb(a), rgb(b), .5), .10))
}

/**
 * How a name sits on its cushion, in dp. The cushions are all [W] by [H], so the name makes do with the room there is: on one line or, cut
 * where its lines come out most alike, on two, in letters as large as that allows, and a hair narrower before they are made too small to be
 * read from a couch. The symbol has the same place on every cushion, and the name stands in the middle of what is left under it, so along a
 * shelf the symbols are on one line and so are the names.
 */
internal class CushionFit private constructor(val lines: List<String>, val letters: Float, /** The letters' width, of their own (1). */ val narrow: Float) {
    /** The symbol's size and where it begins, from the cushion's top. (Three lines, for a name longer than any of ours, leave it less.) */
    val icon: Float get() = if (lines.size > 2) 19f else 24f
    val top: Float get() = if (lines.size > 2) 9.5f else 11.5f
    val line: Float get() = letters * LINE
    /** The baseline of the name's line [i]. */
    fun baseline(i: Int): Float = (if (lines.size > 2) 49f else 51.5f) + line * (i + .79f - lines.size / 2f)

    companion object {
        /** Every cushion's size. */
        const val W = 80f
        const val H = 76f
        /** The room for the name at each side of the cushion. */
        const val SIDE = 7f
        /** The largest letters: on one line, on two, and on three. */
        private val LARGEST = floatArrayOf(14f, 13f, 10.5f)
        /** Letters are not made smaller than this while making them a little narrower will do, */
        private const val KEEP = 12f
        /** down to this part of their own width. */
        const val NARROWEST = .92f
        /** The least there is; what is still too long is cut. (The whole name is said at the top while the cushion is in focus.) */
        const val LEAST = 9f
        private const val LINE = 1.1f
        private const val ROOM = W - 2 * SIDE

        private val known = HashMap<String, CushionFit>()

        /** How this name sits, measured with the letters it is drawn with; worked out once. (Main thread.) */
        fun of(name: String): CushionFit = known.getOrPut(name) { of(name, CushionArt::widthOf) }

        /** As above, with [width] saying how wide a text is in letters of size 1. */
        fun of(name: String, width: (String) -> Float): CushionFit {
            val words = name.trim().split(Regex("\\s+"))
            // "Dialed · צבע": the family over the game, without the dot.
            val family = name.trim().split(" · ").takeIf { it.size == 2 }
            var best: CushionFit? = null
            var most = 0f
            for (n in 1..3) {
                val ways = if (family == null) ways(words, n) else if (n == 2) listOf(family) else if (n == 3) ways(words - "·", n) else continue
                val lines = ways.minByOrNull { it.maxOf(width) } ?: continue
                val wide = lines.maxOf(width).coerceAtLeast(.1f)
                val letters = min(LARGEST[n - 1], max(ROOM / wide, min(KEEP, ROOM / (wide * NARROWEST))))
                // One line rather than two, unless two let the letters be clearly larger; three only for what has no room on two.
                val worth = letters - (n - 1) * .5f
                if (worth > most) { most = worth; best = CushionFit(lines, letters, min(1f, ROOM / (wide * letters))) }
            }
            return best!!.takeIf { it.letters >= LEAST } ?: CushionFit(best.lines.map { cut(it, width) }, LEAST, NARROWEST)
        }

        /** Every way to write [words] on [n] lines. */
        private fun ways(words: List<String>, n: Int): List<List<String>> =
            if (n == 1) listOf(listOf(words.joinToString(" ")))
            else (1..words.size - n + 1).flatMap { i -> ways(words.drop(i), n - 1).map { listOf(words.take(i).joinToString(" ")) + it } }

        /** As much of a line as there is room for, in the smallest letters. */
        private fun cut(line: String, width: (String) -> Float): String {
            fun fits(t: String) = width(t) * LEAST * NARROWEST <= ROOM
            if (fits(line)) return line
            // (Never through the middle of a letter written as two, an emoji.)
            return (line.length - 1 downTo 1).filterNot { line[it - 1].isHighSurrogate() }.map { line.take(it).trimEnd() + "…" }.firstOrNull(::fits) ?: "…"
        }
    }
}

/**
 * The shape of a cushion [w] by [h] (in dp on the home): four rounded tips and sides that fall in a little between them, the shading along
 * its foot, and a crease at each tip. [sewn] moves the sides by a hair, so no two cushions are quite the same.
 */
internal class CushionShape(val w: Float, val h: Float, sewn: Int = 0) {
    val edge = Path()
    val shade = Path()
    val creases = Path()

    init {
        fun off(i: Int) = ((sewn ushr (i * 3)) % 7 - 3) / 3f * .6f
        val c = TIP; val r = ROUND; val d = FALL; val o = .6f
        // The four sides, each from tip to tip: x and y of its two ends and of the two points that bend it.
        val top = floatArrayOf(c + r, c, w * .28f, d + off(0), w * .72f, d + off(1), w - c - r, c)
        val right = floatArrayOf(w - c, c + r, w - d + off(2), h * .28f, w - d + off(3), h * .72f, w - c, h - c - r)
        val foot = floatArrayOf(w - c - r, h - c, w * .72f, h - d + off(4), w * .28f, h - d + off(5), c + r, h - c)
        val left = floatArrayOf(c, h - c - r, d + off(6), h * .72f, d + off(7), h * .28f, c, c + r)
        fun Path.along(s: FloatArray) = cubicTo(s[2], s[3], s[4], s[5], s[6], s[7])
        edge.apply {
            moveTo(c, c + r)
            quadraticTo(c - o, c - o, c + r, c); along(top)
            quadraticTo(w - c + o, c - o, w - c, c + r); along(right)
            quadraticTo(w - c + o, h - c + o, w - c - r, h - c); along(foot)
            quadraticTo(c - o, h - c + o, c, h - c - r); along(left)
            close()
        }
        // The shading, exactly inside the edge: it follows the edge's own lower part, and closes with a soft wave over the cushion's foot.
        // (Cutting a shape to the edge while drawing is the dearest thing a cushion could ask of a TV box.)
        val lowRight = part(right, .5f, 1f); val lowLeft = part(left, 0f, .28f)
        shade.apply {
            moveTo(lowRight[0], lowRight[1]); along(lowRight)
            quadraticTo(w - c + o, h - c + o, w - c - r, h - c); along(foot)
            quadraticTo(c - o, h - c + o, c, h - c - r); along(lowLeft)
            quadraticTo(w * .05f, h * .89f, w * .26f, h * .915f)
            quadraticTo(w * .47f, h * .94f, w * .52f, h * .935f)
            quadraticTo(w * .57f, h * .93f, w * .80f, h * .90f)
            quadraticTo(w * .94f, h * .85f, lowRight[0], lowRight[1])
            close()
        }
        for (x in listOf(0f, w)) for (y in listOf(0f, h)) {
            fun inX(v: Float) = abs(x - v)
            fun inY(v: Float) = abs(y - v)
            creases.moveTo(inX(6.6f), inY(6.8f))
            creases.quadraticTo(inX(10.4f), inY(8.8f), inX(13f), inY(12.2f))
        }
    }

    /** The part of a side from [t0] to [t1] of its way, as a side of its own. */
    private fun part(s: FloatArray, t0: Float, t1: Float): FloatArray {
        fun cut(p: FloatArray, t: Float, first: Boolean): FloatArray {
            val q = FloatArray(8)
            for (k in 0..1) {
                val a = p[k]; val b = p[2 + k]; val c = p[4 + k]; val d = p[6 + k]
                val ab = a + (b - a) * t; val bc = b + (c - b) * t; val cd = c + (d - c) * t
                val abc = ab + (bc - ab) * t; val bcd = bc + (cd - bc) * t; val at = abc + (bcd - abc) * t
                if (first) { q[k] = a; q[2 + k] = ab; q[4 + k] = abc; q[6 + k] = at } else { q[k] = at; q[2 + k] = bcd; q[4 + k] = cd; q[6 + k] = d }
            }
            return q
        }
        val upTo = if (t1 < 1f) cut(s, t1, first = true) else s
        return if (t0 > 0f) cut(upTo, t0 / t1, first = false) else upTo
    }

    private companion object {
        /** How far the tips are from the corners of the cushion's box, how round they are, and how far the sides bend in between them. */
        const val TIP = 2f
        const val ROUND = 3.4f
        const val FALL = 4.4f
    }
}

/** What is drawn of a cushion, in its own units (one to a dp on the home), and the seven symbols. */
internal object CushionArt {
    private val THREAD_DARK = Color(0xFF402C37)
    private val THREAD_LIGHT = Color(0xFFFFF6DD)
    private val LINE = Color(0xFF402B37)
    private val SHADE = Color(0xFF432035)

    private fun path(d: String): Path = PathParser.createPathFromPathData(d).asComposePath()
    private fun circle(cx: Float, cy: Float, r: Float) = oval(cx, cy, r, r)
    private fun oval(cx: Float, cy: Float, rx: Float, ry: Float) = "M${cx - rx} ${cy}a$rx $ry 0 1 0 ${2 * rx} 0a$rx $ry 0 1 0 ${-2 * rx} 0z"
    private fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
        "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

    /** The letters of the names: bold, with serifs, and a little close together. They are measured with the paint that draws them. */
    private val letters by lazy {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG or android.graphics.Paint.LINEAR_TEXT_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
            letterSpacing = -.035f
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    /** How wide a text is, in letters of size 1. */
    fun widthOf(text: String): Float { letters.textSize = 100f; letters.textScaleX = 1f; return letters.measureText(text) / 100f }

    /** A symbol on a grid of 24: its lines, and its filled dots. */
    private class Icon(val lines: Path, val dots: Path? = null)

    private val icons: Map<Category, Icon> by lazy {
        mapOf(
            Category.WORDS to Icon(path(box(3f, 3f, 18f, 18f, 3f) + "M8 7l9 10M10 9l-2 8M14 12l2-5")),
            Category.LOGIC to Icon(path(box(9f, 2f, 6f, 6f, 1f) + "M12 8v4M5 16v-4h14v4" + box(2f, 16f, 6f, 6f, 1f) + box(16f, 16f, 6f, 6f, 1f))),
            Category.TRIVIA to Icon(path(circle(12f, 12f, 10f) + "M9 9a3 3 0 1 1 4.7 2.5c-1.4.8-1.7 1.4-1.7 2.6"), path(circle(12f, 17f, 1f))),
            Category.CINEMA to Icon(path(box(2.5f, 5f, 19f, 14f, 2f) + "M7 5v14m10-14v14M3 10h4m-4 4h4m10-4h4m-4 4h4")),
            Category.MUSIC to Icon(path("M9 17V6l11-3v12M9 9l11-3" + oval(6f, 18f, 3f, 2.5f) + oval(17f, 16f, 3f, 2.5f))),
            Category.GEOGRAPHY to Icon(path(circle(12f, 12f, 9.5f) + oval(12f, 12f, 4f, 9.5f) + "M3 12h18")),
            Category.VISUAL to Icon(path("M2 12s3.8-7 10-7 10 7 10 7-3.8 7-10 7S2 12 2 12Z" + circle(12f, 12f, 3f))),
        )
    }

    /** How far the focus's threads reach beyond the cushion's edge, in dp: what the cushion in focus needs around it. */
    const val THREADS_REACH = 5.2f

    /**
     * The mark of the focus: a double thread around the cushion's edge, a dark one and inside it a light one, as the demo has it, and
     * outside those the app's red. Drawn under the cushion, so only what reaches beyond its edge shows. [grown]: how much larger than its
     * own units the cushion is drawn (the threads are as thick around any cushion).
     */
    fun DrawScope.threads(shape: CushionShape, grown: Float = 1f) {
        drawPath(shape.edge, Palette.Red, style = Stroke(2 * THREADS_REACH / grown, join = StrokeJoin.Round))
        drawPath(shape.edge, THREAD_DARK, style = Stroke(5.4f / grown, join = StrokeJoin.Round))
        drawPath(shape.edge, THREAD_LIGHT, style = Stroke(3.6f / grown, join = StrokeJoin.Round))
    }

    /** A game's cushion: the fabric, and in its middle the symbol over the name. [played]: with this evening's stamp; [fav]: with a heart. */
    fun DrawScope.cushion(shape: CushionShape, look: CushionLook, fit: CushionFit, category: Category, played: Boolean = false, fav: Boolean = false) {
        fabric(shape, look.base, look.crease)
        val s = fit.icon / 24f
        withTransform({ translate(shape.w / 2 - fit.icon / 2, fit.top); scale(s, s, pivot = Offset.Zero) }) {
            val icon = icons.getValue(category)
            drawPath(icon.lines, look.type, style = Stroke(1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            icon.dots?.let { drawPath(it, look.type) }
        }
        drawIntoCanvas {
            letters.textSize = fit.letters
            letters.textScaleX = fit.narrow
            letters.color = look.type.toArgb()
            fit.lines.forEachIndexed { i, line -> it.nativeCanvas.drawText(line, shape.w / 2, fit.baseline(i), letters) }
        }
        if (fav) withTransform({ translate(12.5f, 13f) }) {
            drawPath(heart, Palette.Cream, style = Stroke(3f, join = StrokeJoin.Round))
            drawPath(heart, Palette.Red)
        }
        if (played) {
            // Played this evening: the stamp the old card had, on the cushion's corner.
            val at = Offset(shape.w - 12.5f, 12.5f)
            drawCircle(Palette.Ink, radius = 7.6f, center = at)
            withTransform({ translate(at.x, at.y) }) { drawPath(tick, Palette.Cream, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }

    /** The cushion itself, with nothing on it: its fabric ([trim]: with a border of another), the shading, the edge and the creases. */
    fun DrawScope.fabric(shape: CushionShape, base: Color, crease: Color, trim: Color? = null) {
        drawPath(shape.edge, trim ?: base)
        if (trim != null) {
            val inner = CushionShape(shape.w - 2 * TRIM, shape.h - 2 * TRIM)
            withTransform({ translate(TRIM, TRIM) }) { drawPath(inner.edge, base) }
        }
        drawPath(shape.shade, SHADE, alpha = .13f)
        drawPath(shape.edge, LINE, style = Stroke(1.5f, join = StrokeJoin.Round))
        drawPath(shape.creases, crease, alpha = .75f, style = Stroke(1.05f, cap = StrokeCap.Round))
    }

    private const val TRIM = 4f

    private val tick: Path by lazy { path("M-3.8 .3l2.8 2.8 5-5.8") }
    /** A heart, drawn (never a missing letter), around 0, 0. */
    private val heart: Path by lazy { path("M0 6C-11 -.7 -5.2 -9.2 0 -3.2C5.2 -9.2 11 -.7 0 6Z") }

    /** The record's crown (2.3; the hub's CROWN, the same), in a box of [CROWN_W] by [CROWN_H]. */
    const val CROWN_W = 36f
    const val CROWN_H = 29f
    private val crown: Path by lazy { path("M5 25 2.5 8 11 14.5 18 3l7 11.5L33.5 8 31 25q-13 3.5-26 0Z") }
    private val GOLD = Color(0xFFE6B53A)

    /** The crown, its box's top left corner at [at], [unit] pixels to each of its units. */
    fun DrawScope.crown(at: Offset, unit: Float, alpha: Float = 1f) = withTransform({ translate(at.x, at.y); scale(unit, unit, pivot = Offset.Zero) }) {
        drawPath(crown, GOLD, alpha = alpha)
        drawPath(crown, Palette.Ink, alpha = alpha, style = Stroke(2.4f, join = StrokeJoin.Round))
        drawCircle(Palette.Ink, radius = 2f, center = Offset(18f, 18.5f), alpha = alpha)
    }
}
