package app.couch.alhasapa.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.couch.alhasapa.catalog.Catalog
import app.couch.alhasapa.data.CouchState
import app.couch.alhasapa.data.PiecesConfig
import app.couch.alhasapa.ui.theme.Palette
import java.io.File
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A game's cushion on the TV's home: its colours (the demo's arithmetic, to the digit, and then made sure to be readable), which
 * symbol it wears, that it stays the same wherever it stands, and what is actually painted.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37])
class CushionTest {
    private val catalog = Catalog.parse(File("src/main/assets/games.json").readText())
    private val pieces = PiecesConfig.parse(File("src/main/assets/hub/pieces.json").readText())
    private val date = LocalDate.of(2026, 11, 23)
    private fun hex(s: String) = PiecesConfig.hex(s)
    private fun String.of(c: Color) = assertEquals(this, String.format("#%06x", c.toArgb() and 0xffffff))

    @Test
    fun theColoursAreTheDemosToTheDigit() {
        // Made by the demo page's own arithmetic (its colour rule, typed out and run): the game, the two colours, then its number, fabric
        // and letters. (The demo's prints are gone since 2.4; the fabrics are the ones each game always had.)
        class Golden(val key: String, val a: String, val b: String, val seed: Long, val base: String, val type: String)
        val golden = listOf(
            Golden("wordle", "#D94E38", "#E8A5B5", 3559438546, "#f9e5cf", "#2e1e2c"),
            Golden("connections", "#D94E38", "#E8A5B5", 4130653598, "#c15a52", "#ffffff"),
            Golden("framed", "#D94E38", "#E8A5B5", 1752241254, "#f2c5b1", "#2e1e2c"),
            Golden("hzsong", "#bc414f", "#9069a7", 2112708374, "#d58a8a", "#2e1e2c"),
            Golden("magsize", "#bc414f", "#9069a7", 1417654829, "#aa7aa2", "#2e1e2c"),
            Golden("originle", "#D94E38", "#D94E38", 3457253940, "#df6b54", "#2e1e2c"),
            Golden("איזה שיר", "#D94E38", "#E8A5B5", 3968507618, "#f1c0a9", "#2e1e2c"),
        )
        for (g in golden) {
            assertEquals(g.key, g.seed, CushionColors.seed(g.key).toUInt().toLong())
            val look = CushionColors.raw(g.key, hex(g.a), hex(g.b))
            g.base.of(look.base); g.type.of(look.type)
        }
    }

    @Test
    fun theNameAndTheSymbolCanBeReadOnEveryCushionWhateverTheTwoColours() {
        // Every pair of the colours the app offers, the same one twice too, for every game: the demo's rule alone leaves some two
        // hundred of these under the mark (the worst at 3.96 to 1).
        val colours = JSONObject(File("src/main/assets/hub/pieces.json").readText()).getJSONArray("colors").let { a -> (0 until a.length()).map { hex(a.getJSONObject(it).getString("base")) } }
        assertTrue(colours.size >= 6)
        var mended = 0
        for (a in colours) for (b in colours) for (g in catalog.games) {
            val raw = CushionColors.raw(g.id, a, b)
            val look = CushionColors.look(g.id, a, b)
            val contrast = CushionColors.contrast(look.type, look.base)
            assertTrue("${g.id}: $contrast", contrast >= CushionColors.MIN_CONTRAST)
            if (CushionColors.contrast(raw.type, raw.base) >= CushionColors.MIN_CONTRAST) assertEquals("a fabric that reads well is left as the demo has it", raw, look) else mended++
            assertEquals("only the fabric, its creases and the letters change", raw.copy(base = look.base, type = look.type, crease = CushionColors.crease(look.base)), look)
        }
        assertTrue("some needed it: $mended", mended in 50..400)
        // With our own two colours: Wordle is as the demo has it, Connections' fabric had to move a little.
        val (red, pink) = hex("#D94E38") to hex("#E8A5B5")
        assertEquals(CushionColors.raw("wordle", red, pink), CushionColors.look("wordle", red, pink))
        assertNotEquals(CushionColors.raw("connections", red, pink).base, CushionColors.look("connections", red, pink).base)
        "#f8e2cd".of(CushionColors.wall(red, pink))                      // the wall: cream, a tenth of the way to the two colours
    }

    @Test
    fun aGameKeepsItsCushionWhereverItStandsAndTheCushionsFollowThePeoplesColours() {
        val fresh = HomeModel.from(CouchState.empty(), catalog, pieces, date)
        val played = CouchState.empty().also { CouchState.setEntry(it, CouchState.dayKey(date), "wordle", JSONObject().put("w", "").put("t", 1L)) }
        val later = HomeModel.from(played, catalog, pieces, date)
        assertEquals("wordle", fresh.tonight.first().id); assertEquals("wordle", later.tonight.last().id)      // it moved to the end
        val before = (fresh.tonight + fresh.more).associate { it.id to it.look }
        for (c in later.tonight + later.more) assertEquals(c.id, before[c.id], c.look)
        // The same game on the other shelf (put there by the people) is still the same cushion.
        val moved = HomeModel.from(CouchState.empty().also { it.put("prefs", JSONObject().put("wordle", "no")) }, catalog, pieces, date)
        assertEquals(before["wordle"], moved.more.first { it.id == "wordle" }.look)
        // One of the two chose another colour: other fabrics and another wall, on cushions sewn the same.
        val teal = HomeModel.from(CouchState.empty().also { it.put("pieces", JSONObject().put("a", JSONObject().put("shape", "circle").put("color", "teal"))) }, catalog, pieces, date)
        assertNotEquals(fresh.wall, teal.wall)
        val changed = teal.tonight.count { it.look.base != before[it.id]!!.base }
        assertTrue("most fabrics changed: $changed of ${teal.tonight.size}", changed > teal.tonight.size / 2)
        for (c in teal.tonight) assertEquals(c.id, before[c.id]!!.sewn, c.look.sewn)
        // A shelf is not one colour, and neither is a kind of game: the colours are scattered over the shelf, game by game.
        assertTrue(fresh.tonight.map { it.look.base }.toSet().size >= 10)
        val words = fresh.tonight.filter { it.category == Category.WORDS }.map { it.look.base }
        assertTrue("the word games: ${words.toSet().size} fabrics for ${words.size}", words.toSet().size > words.size / 2)
    }

    @Test
    fun theSameKindOfGameWearsTheSameSymbol() {
        val m = HomeModel.from(CouchState.empty(), catalog, pieces, date)
        val all = (m.tonight + m.more).associateBy { it.id }
        fun cat(id: String) = all.getValue(id).category
        assertEquals(Category.WORDS, cat("wordle")); assertEquals(Category.WORDS, cat("hz5"))
        assertEquals(Category.LOGIC, cat("pips")); assertEquals(Category.LOGIC, cat("hzmath"))             // numbers are puzzles
        assertEquals(Category.TRIVIA, cat("krillion")); assertEquals(Category.TRIVIA, cat("dozen"))
        assertEquals(Category.MUSIC, cat("bandle")); assertEquals(Category.MUSIC, cat("hzsong"))
        assertEquals(Category.GEOGRAPHY, cat("originle")); assertEquals(Category.GEOGRAPHY, cat("timeguessr"))
        assertEquals(Category.VISUAL, cat("dialed")); assertEquals(Category.VISUAL, cat("hzsnake"))
        // The film games are quizzes in the catalogue; on the TV they wear the film strip and are called by its name.
        for (id in listOf("framed", "boxoffice", "cinematrix", "actorle", "flickle")) {
            assertEquals(id, Category.CINEMA, cat(id)); assertEquals(id, "קולנוע", all.getValue(id).kind)
            assertEquals("the catalogue's own kind is untouched (the phone shows it)", "ידע", catalog.game(id)!!.k)
        }
        // Everything else is called what the catalogue calls it, and every kind there is has a symbol.
        for (g in catalog.games.filter { it.cat == null && it.s != "li" }) assertEquals(g.id, g.k, all.getValue(g.id).kind)
        assertEquals(Category.TRIVIA, Category.of("משהו חדש", null)); assertEquals(Category.TRIVIA, Category.of("ידע", "no-such-symbol"))
        assertEquals("every symbol is worn by some game", Category.entries.toSet(), all.values.map { it.category }.toSet())
    }

    /** The room a line of a name takes on its cushion. */
    private fun CushionFit.takes(line: String) = CushionArt.widthOf(line) * letters * narrow

    @Test
    fun everyNameIsWholeOnItsCushionAndAllOfThemStandAlike() {
        val m = HomeModel.from(CouchState.empty(), catalog, pieces, date)
        val names = (m.tonight + m.more).map { it.title }
        assertTrue(names.size > 60)
        assertEquals("the one size there is, is as good as square", 1f, CushionFit.W / CushionFit.H, .06f)
        for (name in names) {
            val fit = CushionFit.of(name)
            val at = "$name: ${fit.lines} ${fit.letters} by ${fit.narrow}"
            // The whole name, on one line or two, in letters that can be read from a couch, with room at both sides.
            assertEquals(at, name.replace(" · ", " "), fit.lines.joinToString(" "))
            assertTrue(at, fit.lines.size <= 2)
            assertTrue(at, fit.letters >= 11.5f && fit.narrow in CushionFit.NARROWEST - .001f..1f)
            for (line in fit.lines) assertTrue(at, fit.takes(line) <= CushionFit.W - 2 * CushionFit.SIDE + .01f)
            // Along a shelf the symbols are on one line and so are the names, each clear of the other and of the cushion's foot.
            assertEquals(at, 11.5f to 24f, fit.top to fit.icon)
            assertEquals(at, 51.5f, (fit.baseline(0) + fit.baseline(fit.lines.size - 1)) / 2 - .29f * fit.line, .01f)
            assertTrue(at, fit.baseline(0) - .72f * fit.letters >= fit.top + fit.icon + 2f)
            assertTrue(at, fit.baseline(fit.lines.size - 1) + .24f * fit.letters <= CushionFit.H - 7f)
        }
        // Letters as large as there is room for: most names in the largest there are, only the longest ones a hair narrower.
        for (name in listOf("Wordle", "Pips", "Strands", "The Mini", "השרשרת", "5 אותיות", "איזה שיר!")) assertEquals(name, listOf(name) to 14f, CushionFit.of(name).let { it.lines to it.letters })
        assertEquals(listOf("Spelling", "Bee") to 13f, CushionFit.of("Spelling Bee").let { it.lines to it.letters })
        assertTrue("${CushionFit.of("Connections").narrow}", CushionFit.of("Connections").let { it.letters == 12f && it.narrow < 1f })
        assertTrue(names.count { CushionFit.of(it).narrow < 1f } < names.size / 5)
        assertEquals("the family over the game", listOf("Dialed", "צבע מצויר"), CushionFit.of("Dialed · צבע מצויר").lines)
    }

    @Test
    fun aNameLongerThanAnyOfOursStillSitsOnItsCushion() {
        // The people's own games may have names of up to forty letters.
        val longest = "אבגדהוזחטיכלמנסעפצקרשתאבגדהוזחטיכלמנסעפצ"
        for (name in listOf("משחק הניחושים הגדול של ערב שבת", "Who Wants to Be a Millionaire, at home", "Supercalifragilistic", "משהו ארוך מאוד · ועוד משהו ארוך", longest, "🐾".repeat(20), "א", "")) {
            val fit = CushionFit.of(name)
            val at = "$name: ${fit.lines} ${fit.letters} by ${fit.narrow}"
            assertTrue(at, fit.lines.size in 1..3 && fit.letters >= CushionFit.LEAST)
            for (line in fit.lines) assertTrue(at, fit.takes(line) <= CushionFit.W - 2 * CushionFit.SIDE + .01f)
            assertTrue("clear of the symbol: $at", fit.baseline(0) - .72f * fit.letters >= fit.top + fit.icon + 1.5f)
            assertTrue("inside the cushion: $at", fit.top >= 9f && fit.baseline(fit.lines.size - 1) + .24f * fit.letters <= CushionFit.H - 5.5f)
        }
        assertEquals("three lines hold a long name, uncut", "משחק הניחושים הגדול של ערב שבת", CushionFit.of("משחק הניחושים הגדול של ערב שבת").lines.joinToString(" "))
        assertEquals("one long word is written smaller", listOf("Supercalif"), CushionFit.of("Supercalif").lines)
        assertTrue("and what cannot be on it is cut", CushionFit.of(longest).lines.single().endsWith("…"))
        assertTrue("never through the middle of an emoji", CushionFit.of("🐾".repeat(20)).lines.single().let { it.endsWith("…") && it.length % 2 == 1 })
    }

    private val fit = CushionFit.of("Wordle")

    /** A cushion painted for real, two pixels to the unit. */
    private fun paint(look: CushionLook, focused: Boolean, played: Boolean = false, fav: Boolean = false): (Int, Int) -> Color {
        val shape = CushionShape(CushionFit.W, CushionFit.H, look.sewn)
        val wide = (CushionFit.W * 2).toInt() + 40; val tall = (CushionFit.H * 2).toInt() + 40
        val bitmap = ImageBitmap(wide, tall)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(wide.toFloat(), tall.toFloat())) {
            withTransform({ translate(20f, 20f); scale(2f, 2f, pivot = Offset.Zero) }) {
                with(CushionArt) {
                    if (focused) threads(shape)
                    cushion(shape, look, fit, Category.WORDS, played, fav)
                }
            }
        }
        val map = bitmap.toPixelMap()
        return { x, y -> map[x + 20, y + 20] }               // in the cushion's own box, two pixels to the unit
    }

    @Test
    fun whatIsPaintedIsPlainFabricItsEdgeAndInFocusTheThreadsAroundIt() {
        // Teal and blue, so nothing on the cushion is the red of the focus.
        val look = CushionColors.look("wordle", hex("#44A3AB"), hex("#5B84D0"))
        val plain = paint(look, focused = false)
        val w = (CushionFit.W * 2).toInt(); val h = (CushionFit.H * 2).toInt()
        assertEquals("nothing beyond the edge", 0f, plain(1, 1).alpha, 0f)
        assertEquals("nor at the far corner", 0f, plain(w - 2, h - 2).alpha, 0f)
        // Plain (2.4): beside the name and the symbol, over them, and between them and the edge there is nothing but the fabric.
        for (y in 30..(h * .55f).toInt()) for (x in listOf(13, 18, w - 19, w - 14)) assertEquals("at $x, $y", look.base, plain(x, y))
        for (x in 34..w - 34) for (y in listOf(13, 18)) assertEquals("at $x, $y", look.base, plain(x, y))
        fun count(px: (Int, Int) -> Color, c: Color): Int { var n = 0; for (y in -18 until h + 18 step 2) for (x in -18 until w + 18 step 2) if (px(x, y) == c) n++; return n }
        assertTrue("the symbol and the name", count(plain, look.type) > 60)
        val red = Palette.Red; val cream = Color(0xFFFFF6DD); val dark = Color(0xFF402C37)
        assertEquals("no thread on a cushion that is not in focus", 0, count(plain, red) + count(plain, cream))
        val focused = paint(look, focused = true)
        assertTrue("the light thread", count(focused, cream) > 80)
        assertTrue("the dark thread", count(focused, dark) > 30)
        assertTrue("and the red outside them", count(focused, red) > 200)
        assertEquals("the cushion itself is the same picture in and out of focus", look.base, focused(18, h / 3))
        // The threads go round the cushion: outwards from its left edge at mid height, the light one comes before the red.
        val row = (30 downTo -18).map { focused(it, h / 2) }
        val light = row.indexOfFirst { it == cream }; val redAt = row.indexOfFirst { it == red }
        assertTrue("light $light, red $redAt", light in 0 until redAt)
        // Played this evening: the stamp on its corner. A favourite: a heart on the other.
        val marked = paint(look, focused = false, played = true, fav = true)
        assertEquals("the stamp", Palette.Ink, marked(w - 25, 13)); assertNotEquals(Palette.Ink, plain(w - 25, 13))
        assertEquals("the heart", Palette.Red, marked(25, 27)); assertNotEquals(Palette.Red, plain(25, 27))
    }
}
