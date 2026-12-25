package app.couch.alhasapa.home

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.couch.alhasapa.catalog.Catalog
import app.couch.alhasapa.data.CouchState
import app.couch.alhasapa.data.PiecesConfig
import app.couch.alhasapa.tv.TvController
import app.couch.alhasapa.tv.TvLayer
import app.couch.alhasapa.tv.TvPanel
import app.couch.alhasapa.ui.theme.AlHasapaTheme
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * How the TV's home is laid out (1.9.5), measured on a TV-sized screen: the logo at the top right, the two of us at the top left with
 * the picture under the names from the same margin, the cushions in a row on a common line at even gaps, the one in focus the largest, and
 * everything the home had before still on it. And what the brief asked to be tried with the remote on the new look: quick presses,
 * a shorter shelf, the buttons at the foot, one of us changing colour.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w960dp-h540dp-television-xhdpi")
class TvHomeLookTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val catalog = Catalog.parse(File("src/main/assets/games.json").readText())
    private val pieces = PiecesConfig.parse(File("src/main/assets/hub/pieces.json").readText())
    private val date = LocalDate.of(2026, 11, 23)
    private val c = TvController(true, 2f)
    private val nav = HomeNav()
    private val played = ArrayList<String>()
    private var state by mutableStateOf(app.couch.alhasapa.TestCouch.state())
    private var older by mutableStateOf<String?>(null)

    private fun model() = HomeModel.from(state, catalog, pieces, date)

    private fun show() {
        warmHomeArt(context)                                  // as the app does while it starts
        rule.setContent {
            AlHasapaTheme {
                TvLayer(c) {
                    TvHome(model(), phoneConnected = older != null, nav = nav, phoneOlder = older, onPlay = { played += it }, onAccounts = {}, onMore = {}, onInfo = { c.openPanel(TvPanel.INFO) })
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(code: Int) {
        rule.runOnIdle { c.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, code)); c.handleKey(KeyEvent(KeyEvent.ACTION_UP, code)) }
        rule.waitForIdle()
    }
    private fun left() = press(KeyEvent.KEYCODE_DPAD_LEFT)
    private fun right() = press(KeyEvent.KEYCODE_DPAD_RIGHT)
    private fun up() = press(KeyEvent.KEYCODE_DPAD_UP)
    private fun down() = press(KeyEvent.KEYCODE_DPAD_DOWN)
    private fun focusedGame(): String? = c.focusedId?.removePrefix(CARD_PREFIX)

    /** Where a game's cushion is on the screen (the whole button), or null when it is not there. */
    private fun cushion(card: HomeCard): Rect? =
        rule.onAllNodes(hasContentDescription(spoken(card))).fetchSemanticsNodes().firstOrNull()?.boundsInWindow?.takeIf { it.width > 0f }

    /** What a screen reader is told about a cushion: the whole name, the kind of game, and that it was played. */
    private fun spoken(card: HomeCard) = card.title + ", " + card.kind + if (card.played) ", שיחקנו הערב" else ""

    /** How large a game's cushion is on a TV, in pixels: the one size of all of them, and larger when it is the one in focus. */
    private fun sizeOf(card: HomeCard): Pair<Float, Float> = (if (focusedGame() == card.id) GROWN else 1f).let { CushionFit.W * it * 2 to CushionFit.H * it * 2 }

    /** Whether all of a game's cushion is on the screen (what is beyond its edge is not in what the screen says of it). */
    private fun whole(card: HomeCard, r: Rect? = cushion(card)): Boolean =
        r != null && r.left >= 0f && r.right <= 1920f && sizeOf(card).let { (w, h) -> abs(r.width - w) < 2.5f && abs(r.height - h) < 2.5f }

    @Test
    fun theLogoIsAtTheTopRightAndThePictureUnderTheNamesFromTheSameMargin() {
        show()
        val logo = rule.onNode(hasContentDescription("על הספה שלנו")).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        val picture = rule.onNode(hasContentDescription("משחקים יחד על הספה", substring = true)).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        val names = listOf("סטיב", "רוני").map { rule.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInWindow }
        val margin = 96f                                       // 48 dp at each side
        assertEquals("the logo's right edge is the margin", 1920f - margin, logo.right, 1f)
        assertTrue("at the top: $logo", logo.top < 60f && logo.bottom < 130f)
        // The originals, in their own proportions (the drawing itself, without the empty margin of its file).
        assertEquals(872f / 379f, logo.width / logo.height, 0.03f)
        assertEquals(1096f / 703f, picture.width / picture.height, 0.03f)
        val leftName = names.minOf { it.left }
        assertEquals("the names begin at the left margin", margin, leftName, 1f)
        assertEquals("and so does the picture", leftName, picture.left, 1f)
        assertTrue("the picture is under the names: $picture, ${names.maxOf { it.bottom }}", picture.top >= names.maxOf { it.bottom })
        assertTrue("the names are at the left, the logo at the right", names.maxOf { it.right } < 960f && logo.left > 960f)
        // Both pictures really are the app's own files, read small.
        for (p in HomeArt.Picture.entries) {
            val art = HomeArt.cached(p)
            assertNotNull(p.name, art)
            assertEquals(p.name, p.aspect, art!!.aspect, 0.02f)
            assertTrue("${p.name} was read no larger than the screen needs: ${art.image.height} px tall", art.image.height < 2 * 2 * 110 + 200)
        }
    }

    @Test
    fun theCushionsStandOnOneLineAtEvenGapsAndTheOneInFocusComesForwardAsTheLargest() {
        show()
        val shelf = model().tonight
        val rest = model().more
        fun shown(cards: List<HomeCard>) = cards.mapNotNull { card -> cushion(card)?.let { card to it } }
        /** What is whole of a shelf is as it should be: [chosen] is the place of the one in focus, or none of them is. */
        fun asItShould(cards: List<HomeCard>, chosen: String?) {
            val all = shown(cards)
            val wholes = all.filter { (card, r) -> whole(card, r) }
            assertTrue("whole cushions: ${wholes.size}", wholes.size >= 7)
            // Right to left, the same space between every two of them, also beside the one in focus: they move aside for it.
            val gaps = wholes.zipWithNext { a, b -> a.second.left - b.second.right }
            assertTrue("even gaps: $gaps", gaps.all { abs(it - 32f) <= 3f })
            val others = wholes.filter { it.first.id != chosen }.map { it.second }
            assertTrue("on one line: ${others.map { it.bottom }}", others.all { abs(it.bottom - others[0].bottom) < 1f })
            for (r in others) assertTrue("all of one size: ${r.size}", abs(r.width - CushionFit.W * 2) <= 1f && abs(r.height - CushionFit.H * 2) <= 1f)
            val one = wholes.firstOrNull { it.first.id == chosen }?.second
            if (chosen == null) return
            assertNotNull(one)
            // The one in focus: the only one that is larger, and by a good quarter, both ways; its foot is nearer.
            assertEquals(FORWARD * 2, one!!.height, 1.5f)
            assertTrue("larger than any other: ${one.size} of ${others.map { it.size }}", others.all { one.height > it.height * 1.25f && one.width > it.width * 1.25f })
            assertEquals("a step forward on the shelf", 12f, one.bottom - others[0].bottom, 1.5f)
        }
        assertEquals(shelf[0].id, focusedGame())
        asItShould(shelf, shelf[0].id); asItShould(rest, null)
        // Part of another one at the left of each shelf, to say there is more.
        for (cards in listOf(shelf, rest)) assertTrue(shown(cards).last().let { (card, r) -> !whole(card, r) && r.left == 0f })
        val first = cushion(shelf[0])!!
        // Along the shelf, long names and short ones: each in its turn is the large one, and the one left behind is as the others again.
        for (i in 1..5) { left(); assertEquals(shelf[i].id, focusedGame()); asItShould(shelf, shelf[i].id) }
        repeat(5) { right() }
        assertEquals("back as it was", first, cushion(shelf[0]))
        // Down to the other shelf: the one that was in focus goes back among the others, and one there comes forward.
        val evening = shown(shelf).first { it.first.id == shelf[1].id }.second
        down()
        assertEquals(rest[0].id, focusedGame())
        asItShould(shelf, null); asItShould(rest, rest[0].id)
        assertTrue("the ones after it are back in their places", cushion(shelf[1])!!.right > evening.right)
        assertTrue("under the first shelf", cushion(rest[0])!!.top > cushion(shelf[0])!!.bottom)
        // With the paw out nothing is in focus, and no cushion is larger than another.
        press(KeyEvent.KEYCODE_DPAD_UP)
        rule.runOnIdle { c.togglePaw() }; rule.waitForIdle()
        assertTrue(shown(shelf).none { it.second.height > CushionFit.H * 2 + 1f })
        rule.runOnIdle { c.togglePaw() }; rule.waitForIdle()
        asItShould(shelf, shelf[0].id)
    }

    @Test
    fun theLastCushionOfAShelfHasRoomToGrow() {
        show()
        val shelf = model().tonight
        repeat(shelf.size + 2) { left() }                       // (it stops at the shelf's end)
        assertEquals(shelf.last().id, focusedGame())
        val last = cushion(shelf.last())!!
        assertTrue("whole: $last", whole(shelf.last()))
        assertTrue("within the margin at the left: $last", last.left >= 96f - 1f)
        // And the one before it, when it is the one in focus: the last one moves aside, and is still whole.
        right()
        assertTrue(whole(shelf[shelf.size - 2]) && whole(shelf.last()))
        assertTrue("${cushion(shelf.last())}", cushion(shelf.last())!!.left >= 90f)
    }

    @Test
    fun theTopOfTheHomeSaysWhatIsInFocusAGameOrOneOfTheButtons() {
        show()
        val first = model().tonight.first()
        rule.onNodeWithTag(DETAIL_TITLE).assertIsDisplayed().assertTextEquals(first.title)
        rule.onNodeWithTag(DETAIL_KICKER).assertTextEquals(first.kind + " · " + first.siteName)
        rule.onNodeWithTag(DETAIL_SUMMARY).assertTextEquals(first.description)
        // A long name is whole here, and in what a screen reader is told, even where the cushion has no room for all of it.
        val long = model().tonight.first { it.title.length > 20 }
        repeat(model().tonight.indexOf(long)) { left() }
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals(long.title)
        assertEquals(
            "the whole name and the kind of game, in words", long.title + ", " + long.kind,
            rule.onNode(hasContentDescription(spoken(long))).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.single(),
        )
        // The buttons at the foot say what they are for.
        down(); down()
        assertEquals(ACCOUNTS_ID, c.focusedId)
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals("התחברות לאתרים")
        rule.onNodeWithTag(DETAIL_SUMMARY).assertIsDisplayed()
        left()
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals("הגדרות ועוד")
        left()
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals("גדלים וסמן")
        left()
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals("🐾 עכבר בשלט")
        left()
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals("מידע לתיקון תקלות")
        // With the information panel over the home the focus is on the panel's own button; the home says what it said.
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(TvPanel.INFO, c.panel)
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals("מידע לתיקון תקלות")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        // A game played this evening says so there too.
        up(); up()
        rule.runOnIdle { state = CouchState.copy(state).also { CouchState.setEntry(it, CouchState.dayKey(date), long.id, JSONObject().put("w", "").put("t", 1L)) } }
        rule.waitForIdle()
        repeat(model().tonight.size) { left() }
        assertEquals(long.id, focusedGame())
        rule.onNodeWithTag(DETAIL_KICKER).assertTextEquals(long.kind + " · " + long.siteName + " · שיחקנו הערב")
    }

    @Test
    fun everythingTheHomeHadIsStillOnItAndOnOneScreen() {
        older = "1.9.0"
        show()
        val m = model()
        for (text in listOf("המדף של הערב", "עוד משחקים", "התחברות לאתרים", "הגדרות ועוד", "גדלים וסמן", "🐾 עכבר בשלט", "מידע לתיקון תקלות")) rule.onNodeWithText(text).assertIsDisplayed()
        rule.onNodeWithText("שיחקנו 0 מתוך ${m.total}", substring = true).assertIsDisplayed()      // the evening's count
        rule.onNodeWithText("נקודות ספה הערב").assertIsDisplayed()                                  // the score
        rule.onNodeWithText("נובמבר", substring = true).assertIsDisplayed()                         // the day
        rule.onNodeWithText("האפליקציה שבו ישנה (1.9.0)", substring = true).assertIsDisplayed()     // the line about the phone
        rule.runOnIdle { older = null }
        rule.onNodeWithText("להקליד מהטלפון", substring = true).assertIsDisplayed()                 // how to type from the phone
        // Nothing needs scrolling down for: the foot ends above the bottom of the screen with a margin for TVs that crop the picture.
        val foot = rule.onNodeWithText("התחברות לאתרים").fetchSemanticsNode().boundsInWindow
        assertTrue("$foot", foot.bottom <= 1080f - 40f)
    }

    /** An evening worth [pts] points: results of 2 and up to 10 each, on games of the shelf. */
    private fun evening(pts: Int): JSONObject = JSONObject().also { games ->
        var left = pts
        for (id in listOf("wordle", "connections", "krillion", "bandle", "strands", "catfishing", "hzconn", "dialed")) {
            val p = minOf(12, left)
            if (p < 3) break
            games.put(id, JSONObject().put("w", "").put("t", 1L).put("r", JSONObject().put("v", p - 2).put("max", 10).put("fail", false).put("kind", "score")))
            left -= p
        }
        check(left == 0) { "$pts" }
    }

    private fun evenings(tonight: Int) = app.couch.alhasapa.TestCouch.state().also { s ->
        val log = JSONObject().put("2026-11-20", evening(58)).put("2026-11-22", evening(36))
        if (tonight > 0) log.put(CouchState.dayKey(date), evening(tonight))
        s.put("log", log)
    }

    /** 2.3: the points were a few small words over the shelf; now the largest thing in the row of the picture of us, with the record. */
    @Test
    fun theEveningsPointsStandInThePicturesRowWithHowFarTheRecordIs() {
        state = evenings(35)
        show()
        fun box(tag: String) = rule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        fun said() = rule.onNodeWithTag(POINTS_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.single()
        val picture = rule.onNode(hasContentDescription("משחקים יחד על הספה", substring = true)).fetchSemanticsNode().boundsInWindow
        val points = box(POINTS_TAG)
        assertTrue("in the picture's row: $points, $picture", points.top < picture.bottom && points.bottom > picture.top)
        assertTrue("beside it, not over it: $points, $picture", points.left >= picture.right)
        assertTrue("and beside what is said about the game in focus: ${box(DETAIL_SUMMARY)}", box(DETAIL_SUMMARY).left >= points.right)
        assertTrue("large, as tall as the picture: $points", points.height >= picture.height)
        assertEquals("35 נקודות ספה הערב. עוד 24 לשיא חדש. השיא: 58", said())
        rule.onNodeWithText("עוד 24 לשיא חדש").assertIsDisplayed()
        // The day and the count stay over the shelf, without the points.
        rule.onNodeWithText("שיחקנו 3 מתוך", substring = true).assertIsDisplayed()
        // The remote passes over it: it is no button.
        assertTrue(nav.rows.flatten().none { it == POINTS_TAG })
        preview("tv-home-points.png")
        // One more game: as many as the record, then more than it; the focus stays on the games.
        rule.runOnIdle { state = evenings(58) }; rule.waitForIdle()
        assertEquals("58 נקודות ספה הערב. תיקו עם השיא. עוד נקודה ושוברים", said())
        rule.runOnIdle { state = evenings(71) }; rule.waitForIdle()
        assertEquals("71 נקודות ספה הערב. שיא חדש. הקודם: 58", said())
        rule.onNodeWithText("שיא חדש!").assertIsDisplayed()
        assertEquals("the row keeps its place whatever is said in it", points.top, box(POINTS_TAG).top, 1f)
        assertTrue(focusedGame() != null)
        preview("tv-home-record.png")
        // In another pair of colours, and before anything was played this evening.
        rule.runOnIdle {
            state = evenings(0).also { it.put("pieces", JSONObject().put("a", JSONObject().put("shape", "star").put("color", "teal")).put("b", JSONObject().put("shape", "heart").put("color", "mustard"))) }
            app.couch.alhasapa.ui.theme.Palette.follow(pieces.styleFor(state, "a"), pieces.styleFor(state, "b"))
        }
        rule.waitForIdle()
        assertEquals("0 נקודות ספה הערב. השיא שלנו: 58. 20 בנובמבר", said())
        preview("tv-home-points-teal.png")
        rule.runOnIdle { app.couch.alhasapa.ui.theme.Palette.follow(pieces.styleFor(null, "a"), pieces.styleFor(null, "b")) }
    }

    /** What is said about any game, and what an app's button is for, is whole beside the points: nothing ends in "…". */
    @Test
    fun everySentenceAtTheTopIsWholeBesideThePoints() {
        state = evenings(35)
        show()
        fun whole(what: String) {
            val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            for (tag in listOf(DETAIL_TITLE, DETAIL_SUMMARY)) {
                rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            }
            assertEquals(what, 2, layouts.size)
            assertTrue(
                "cut: $what: " + layouts.map { "${it.size}, ${it.lineCount} lines ${it.multiParagraph.height} px tall, too wide ${it.didOverflowWidth}, too tall ${it.didOverflowHeight}" },
                layouts.none { it.hasVisualOverflow },
            )
        }
        // The longest sentences of the catalogue, wherever they stand, and the longest name.
        val all = model().tonight + model().more
        val hard = all.sortedByDescending { it.description.length }.take(6) + all.maxBy { it.title.length }
        fun all(at: String) {
            for (id in listOf(ACCOUNTS_ID, MORE_ID, SETTINGS_ID, PAW_ID, INFO_ID)) { rule.runOnIdle { c.focus(id) }; rule.waitForIdle(); whole("$at: $id") }
            for (card in hard) { rule.runOnIdle { c.focus(cardId(card.id)) }; rule.waitForIdle(); rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals(card.title); whole("$at: ${card.title}") }
        }
        all("as designed")
        rule.runOnIdle { c.focus(cardId(hard.first().id)) }
        preview("tv-home-about.png")
        // And written at every other size the TV's settings let one choose, 85 to 125 percent.
        for (percent in 85..125 step 5) { rule.runOnIdle { c.uiScale = percent / 100f }; rule.waitForIdle(); all("at $percent%") }
        // At the largest the home is longer than the screen. Back from its foot to the evening's shelf, the whole top is there with it.
        rule.runOnIdle { c.focus(INFO_ID) }; rule.waitForIdle()
        rule.runOnIdle { c.focus(cardId(model().tonight.first().id)) }; rule.waitForIdle()
        for (tag in listOf(POINTS_TAG, DETAIL_KICKER, DETAIL_SUMMARY)) {
            val box = rule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().let { androidx.compose.ui.geometry.Rect(it.positionInWindow, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
            assertTrue("$tag is whole on the screen: $box", box.top >= 0f && box.bottom <= 1080f && box.left >= 0f && box.right <= 1920f)
        }
        val shelf = cushion(model().tonight.first())!!
        assertTrue("and the shelf: $shelf", shelf.top > 0f && shelf.bottom <= 1080f && shelf.height > 200f)
        preview("tv-home-large.png")
    }

    private fun preview(name: String) {
        rule.waitForIdle()
        val dir = File("build/previews").apply { mkdirs() }
        val img = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { img.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** 2.1: the home as it is drawn, with the row of search and kinds, and with a search typed (to look at: build/previews). */
    @Test
    fun theHomeWithItsSearchIsDrawnForALook() {
        // Two favourites (2.2): a heart on their cushions, and said to a screen reader.
        state = app.couch.alhasapa.TestCouch.state().also { it.put("favs", JSONObject().put("connections", true).put("strands", true)) }
        show()
        rule.onNodeWithContentDescription("Connections, מילים, מועדף").assertExists()
        fun save(name: String) {
            rule.waitForIdle()
            val dir = java.io.File("build/previews").apply { mkdirs() }
            val img = rule.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, name).outputStream().use { img.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        save("tv-home.png")
        // The keyboard on the screen, from ⌨ beside the search's bar at the top (2.2).
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_UP) }; press(KeyEvent.KEYCODE_DPAD_LEFT); press(KeyEvent.KEYCODE_DPAD_CENTER)
        rule.runOnIdle { for (ch in "word") c.press(app.couch.alhasapa.tv.KbKey.Ch(ch.toString())) }
        save("tv-home-search.png")
        rule.onNodeWithText("🔍 word").assertIsDisplayed()
        // The last kind, beyond the screen's edge at first, slides into view when the focus comes to it.
        rule.runOnIdle { c.press(app.couch.alhasapa.tv.KbKey.Close) }
        rule.waitForIdle()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(30) { press(KeyEvent.KEYCODE_DPAD_LEFT) }                       // (it stops at the row's end)
        val last = rule.onNodeWithText("גיאוגרפיה").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertTrue("the last kind is on the screen when in focus: $last", last.left >= 0f && last.right <= 1920f && last.width > 40f)
        save("tv-home-kinds-end.png")
    }

    @Test
    fun quickPressesAShorterShelfAndTheButtonsAtTheFoot() {
        // All but three games on the shelf: the second shelf is short.
        val keep = setOf("letterboxed", "tiles", "worldle")
        state = app.couch.alhasapa.TestCouch.state().also { s -> s.put("prefs", JSONObject().apply { catalog.games.filter { !it.lib && it.id !in keep }.forEach { put(it.id, "yes") } }) }
        show()
        val shelf = model().tonight.map { it.id }
        val more = model().more.map { it.id }
        assertEquals(3, more.size); assertTrue("${shelf.size}", shelf.size > 50)            // (LinkedIn's games are not on a TV: 2.1)
        // Twelve presses one after the other, with no time for the screen to settle between them.
        rule.runOnIdle { repeat(12) { c.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)); c.handleKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT)) } }
        rule.waitForIdle()
        assertEquals("every press counted", shelf[12], focusedGame())
        fun shownWhole(id: String) = whole((model().tonight + model().more).first { it.id == id })
        assertTrue("and the cushion in focus is on the screen, whole", shownWhole(shelf[12]))
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals(model().tonight[12].title)
        // Down to the short shelf: its first game (there is no thirteenth there); to its end and no further; then the buttons.
        down()
        assertEquals(more[0], focusedGame()); assertTrue(shownWhole(more[0]))
        left(); left(); left(); left()
        assertEquals("the short shelf ends at its third", more[2], focusedGame()); assertTrue(shownWhole(more[2]))
        down()
        assertEquals(ACCOUNTS_ID, c.focusedId)
        left(); left(); left(); left()
        assertEquals("the last button", INFO_ID, c.focusedId)
        up()
        assertEquals("back where the short shelf was left", more[2], focusedGame())
        up()
        assertEquals("and the long one, where it was left", shelf[12], focusedGame()); assertTrue(shownWhole(shelf[12]))
        // And back the other way, quickly.
        rule.runOnIdle { repeat(12) { c.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)); c.handleKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT)) } }
        rule.waitForIdle()
        assertEquals(shelf[0], focusedGame()); assertTrue(shownWhole(shelf[0]))
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(shelf[0]), played)
    }

    @Test
    fun holdingAnArrowWalksAlongTheShelfAtASteadyPace() {
        show()
        val shelf = model().tonight
        fun held(repeat: Int) = c.handleKey(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, repeat))
        // A remote repeats a held key many times a second. However many repeats arrive in one instant, the home takes one step...
        rule.runOnIdle { held(0); repeat(6) { held(it + 1) } }
        rule.waitForIdle()
        assertEquals(shelf[1].id, focusedGame())
        // ...and the next one when its time has come: cushion after cushion, each whole on the screen, past the first screenful.
        for (i in 2..10) {
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(TvController.REPEAT_MS + 5))
            rule.runOnIdle { held(20 + i); held(40 + i); held(60 + i) }
            rule.waitForIdle()
            assertEquals("step $i", shelf[i].id, focusedGame())
            assertTrue("step $i", whole(shelf[i]))
        }
        rule.runOnIdle { c.handleKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT)) }
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals(shelf[10].title)
    }

    @Test
    fun whenOneOfUsChangesColourTheCushionsChangeAndTheFocusStaysWhereItWas() {
        show()
        repeat(7) { left() }
        val at = focusedGame()!!
        val before = model().tonight.associate { it.id to it.look.base }
        rule.runOnIdle { state = CouchState.copy(state).also { it.put("pieces", JSONObject().put("b", JSONObject().put("shape", "triangle").put("color", "green"))) } }
        rule.waitForIdle()
        val after = model().tonight.associate { it.id to it.look.base }
        assertNotEquals(before, after)
        assertEquals(at, focusedGame())
        assertTrue(whole(model().tonight.first { it.id == at }))
        rule.onNodeWithTag(DETAIL_TITLE).assertTextEquals(model().tonight.first { it.id == at }.title)
        left()
        assertEquals(model().tonight[8].id, focusedGame())
    }

}
