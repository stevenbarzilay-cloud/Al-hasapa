package app.couch.alhasapa

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.couch.alhasapa.diag.CrashReport
import app.couch.alhasapa.diag.Flight
import app.couch.alhasapa.tv.CouchWebView
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The screen a TV opens first: its own native home (1.9), with the dock; the web hub one step away. Nothing here was covered before 1.5, so a mistake on this path (the TV theme, the
 * starting window, the dock without a game, the reports of the previous run) could have passed every other test.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37], application = CouchApp::class, qualifiers = "w960dp-h540dp-television-xhdpi")
class MainActivityTvTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var scenario: ActivityScenario<MainActivity>? = null

    @org.junit.Before fun ourCouch() { TestCouch.ours() }
    @After fun close() { scenario?.close() }

    private fun launch() { scenario = ActivityScenario.launch(MainActivity::class.java); rule.waitForIdle() }

    private fun webOf(v: View): WebView? = when (v) {
        is WebView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { webOf(v.getChildAt(it)) }
        else -> null
    }

    private fun remote(vararg codes: Int) {
        for (code in codes) {
            scenario!!.onActivity { a ->
                a.window.callback.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
                a.window.callback.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
            }
            rule.waitForIdle()
        }
    }

    private val inFocus = androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "נבחר")

    /** 1.11: a game both of us played alone today, revealed on the TV's home once both results are in, once. */
    @Test
    fun aGameBothPlayedAloneIsRevealedOnTheHomeOnce() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        val repo = (context as CouchApp).repo
        val day = app.couch.alhasapa.data.CouchState.dayKey(java.time.LocalDate.now())
        val now = System.currentTimeMillis()
        repo.update { st ->
            app.couch.alhasapa.data.Solo.put(st, day, "bandle", app.couch.alhasapa.data.SoloSide("a", 3.0, 6, false, "guesses", now - 2_000))
            app.couch.alhasapa.data.Solo.put(st, day, "bandle", app.couch.alhasapa.data.SoloSide("b", 2.0, 6, false, "guesses", now - 1_000))
        }
        launch()
        rule.mainClock.advanceTimeBy(3_000); rule.waitForIdle()
        rule.onNodeWithText("⚔️ חשיפה!").assertIsDisplayed()
        rule.onNodeWithText("👑 הכתר: רוני").assertIsDisplayed()
        // One OK puts it away, and it does not come back.
        remote(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("⚔️ חשיפה!").assertDoesNotExist()
        scenario!!.close(); launch()
        rule.mainClock.advanceTimeBy(3_000); rule.waitForIdle()
        rule.onNodeWithText("⚔️ חשיפה!").assertDoesNotExist()
        rule.onNodeWithText("המדף של הערב").assertIsDisplayed()
        repo.update { st -> st.remove("solo") }
    }

    @Test
    fun aNoteLeftForTheHomeIsReadWithOneOkAndNotShownAgain() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        val repo = (context as CouchApp).repo
        repo.update { st ->
            app.couch.alhasapa.data.Notes.add(st, app.couch.alhasapa.data.Note("n1", "a", null, "ערב נעים, אהובה", listOf(intArrayOf(100, 100, 900, 900)), at = 1_000))
            // One for a game not played since it was written: it waits.
            app.couch.alhasapa.data.Notes.add(st, app.couch.alhasapa.data.Note("n2", "b", "krillion", "אחרי הקריליון", emptyList(), at = 2_000))
        }
        launch()
        rule.onNodeWithText("ערב נעים, אהובה").assertIsDisplayed()
        rule.onNodeWithText("פתק מסטיב לרוני").assertIsDisplayed()
        rule.onNodeWithText("אחרי הקריליון").assertDoesNotExist()
        // The focus is on its button: one OK, and it is gone for good.
        rule.onNode(hasContentDescription("❤️ קראנו").and(inFocus)).assertIsDisplayed()
        remote(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("ערב נעים, אהובה").assertDoesNotExist()
        assertTrue(app.couch.alhasapa.data.Notes.all(repo.snapshot()).first { it.id == "n1" }.seen > 0)
        rule.onNodeWithText("המדף של הערב").assertIsDisplayed()
        repo.update { st -> st.remove("notes") }
    }

    @Test
    fun theTvOpensOnItsOwnHomeAndTheRemoteOpensAGame() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        launch()
        rule.onNodeWithText("המדף של הערב").assertIsDisplayed()
        rule.onNode(hasContentDescription("להפעיל כפה (עכבר)")).assertDoesNotExist()        // no dock on the home
        rule.onNode(hasContentDescription("q")).assertDoesNotExist()                          // and no keyboard
        scenario!!.onActivity { a -> assertNull("no web page behind the home: it is native", webOf(a.window.decorView)) }
        // The first game left to play has the focus from the start: one OK on the remote opens it.
        rule.onNode(hasContentDescription("Wordle, מילים").and(inFocus)).assertIsDisplayed()
        remote(android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        scenario!!.onActivity { a ->
            val started = org.robolectric.Shadows.shadowOf(a).nextStartedActivity
            assertEquals(app.couch.alhasapa.player.PlayerActivity::class.java.name, started.component!!.className)
            assertEquals("connections", started.getStringExtra(app.couch.alhasapa.player.PlayerActivity.EXTRA_GAME))
        }
    }

    /** 2.0.1: a couch begun on the TV with one press: what to do on the phone, at the foot of the home, until a phone joins. */
    @Test
    fun aTvWithNothingOnItsCouchSaysWhatToDoOnThePhone() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        (context as CouchApp).repo.update { s ->
            s.put("names", org.json.JSONObject().put("a", app.couch.alhasapa.data.CouchState.DEFAULT_A).put("b", app.couch.alhasapa.data.CouchState.DEFAULT_B))
            s.remove("idAt"); s.put("log", org.json.JSONObject())
            app.couch.alhasapa.data.Couches.set(s, "c9999999999999ee", "", 0L)
        }
        launch()
        rule.onNodeWithText("המדף של הערב").assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasTestTag(app.couch.alhasapa.couches.TV_BARE_HINT_TAG)).assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasText("לחבר אותה לספת הבית שלי", substring = true)).assertIsDisplayed()
        // Once anything is in it, it is a couch like any other, and the hint is gone.
        (context as CouchApp).repo.update { s -> app.couch.alhasapa.data.Couple.put(s, app.couch.alhasapa.data.Person("a", "נועה", "", "", 5)) }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasTestTag(app.couch.alhasapa.couches.TV_BARE_HINT_TAG)).assertDoesNotExist()
    }

    @Test
    fun comingBackFromAGameTheShelfAndTheFocusAreWhereTheyWereLeft() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        launch()
        val shelf = (context as CouchApp).catalog.games.filter { it.lib }
        val left = android.view.KeyEvent.KEYCODE_DPAD_LEFT
        // Seven steps along the shelf (beyond what a screen shows at first), and OK.
        remote(left, left, left, left, left, left, left, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        scenario!!.onActivity { a ->
            assertEquals(shelf[7].id, org.robolectric.Shadows.shadowOf(a).nextStartedActivity.getStringExtra(app.couch.alhasapa.player.PlayerActivity.EXTRA_GAME))
        }
        // The game covers the home, then closes: the home is back as it was left, the same cushion in focus and on the screen.
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        rule.waitForIdle()
        rule.onNode(hasContentDescription(shelf[7].n, substring = true).and(inFocus)).assertIsDisplayed()
        rule.onNodeWithText(shelf[7].d).assertIsDisplayed()                              // and the top of the home says what it is
        // The remote goes on from there, either way.
        remote(left)
        rule.onNode(hasContentDescription(shelf[8].n, substring = true).and(inFocus)).assertIsDisplayed()
        remote(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNode(hasContentDescription(shelf[6].n, substring = true).and(inFocus)).assertIsDisplayed()
    }

    @Test
    fun thePictureCanBeMadeSmallerFromTheHomeWhenTheTvCropsItAndItIsKept() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        context.getSharedPreferences("tv", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        launch()
        val before = rule.onNodeWithText("המדף של הערב").fetchSemanticsNode().boundsInWindow
        val logoBefore = rule.onNode(hasContentDescription("על הספה שלנו")).fetchSemanticsNode().boundsInWindow
        // Down to the buttons at the foot, two to the left: "גדלים וסמן"; OK opens the settings on the picture's "smaller".
        remote(android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("גודל התמונה").assertIsDisplayed()
        repeat(5) { remote(android.view.KeyEvent.KEYCODE_DPAD_CENTER) }
        rule.onNodeWithText("95%").assertIsDisplayed()
        assertEquals("kept on this TV", 95, context.getSharedPreferences("tv", android.content.Context.MODE_PRIVATE).getInt("picture", 100))
        remote(android.view.KeyEvent.KEYCODE_BACK)
        // Everything is drawn smaller, with a margin all round: the shelf's title is further from the right edge than it was.
        val after = rule.onNodeWithText("המדף של הערב").fetchSemanticsNode().boundsInWindow
        assertTrue("$before -> $after", after.right < before.right - 30f)
        val logo = rule.onNode(hasContentDescription("על הספה שלנו")).fetchSemanticsNode().boundsInWindow
        assertEquals("the logo is drawn at 95% of its size", logoBefore.width * 0.95f, logo.width, 2f)
        // And the next start begins that way.
        scenario!!.close(); launch()
        val again = rule.onNodeWithText("המדף של הערב").fetchSemanticsNode().boundsInWindow
        assertEquals(after.right, again.right, 1f)
    }

    @Test
    fun theFullHubIsOneStepFromTheHomeAndBackComesHome() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        launch()
        // Down to the other games, down to the buttons, along to "הגדרות ועוד", OK.
        remote(android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNode(hasContentDescription("הגדרות ועוד").and(inFocus)).assertIsDisplayed()
        remote(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        scenario!!.onActivity { a ->
            val web = webOf(a.window.decorView)
            assertNotNull("the hub's WebView is there", web)
            assertTrue(web is CouchWebView)
            // Coming back to the window (from a game) must not open anything.
            a.onWindowFocusChanged(false); a.onWindowFocusChanged(true)
            web!!.onCreateInputConnection(android.view.inputmethod.EditorInfo())
        }
        rule.waitForIdle()
        rule.onNode(hasContentDescription("להפעיל כפה (עכבר)")).assertIsDisplayed()         // the hub is a page: the dock is back
        rule.onNode(hasContentDescription("פתיחת מקלדת")).assertIsDisplayed()
        rule.onNode(hasContentDescription("q")).assertDoesNotExist()
        // Back leaves the hub for the home (the page gets a moment to answer first), and the focus is where it was.
        scenario!!.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        rule.waitForIdle()
        rule.onNodeWithText("המדף של הערב").assertIsDisplayed()
        rule.onNode(hasContentDescription("הגדרות ועוד").and(inFocus)).assertIsDisplayed()
        rule.onNode(hasContentDescription("להפעיל כפה (עכבר)")).assertDoesNotExist()
        scenario!!.onActivity { a -> assertNull(webOf(a.window.decorView)); assertFalse(a.isFinishing) }
    }

    @Test
    fun theInformationPanelOpensFromTheHomeWithTheRemote() {
        CrashReport.clear(context); Flight.acknowledgePrevious()
        launch()
        // (2.2: the paw's button stands between the sizes and the information.)
        remote(android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("אם משהו לא עובד", substring = true).assertIsDisplayed()
        rule.onNodeWithText("app ", substring = true).assertIsDisplayed()
        remote(android.view.KeyEvent.KEYCODE_BACK)
        rule.onNodeWithText("אם משהו לא עובד", substring = true).assertDoesNotExist()
        rule.onNode(hasContentDescription("מידע לתיקון תקלות").and(inFocus)).assertIsDisplayed()
    }

    @Test
    fun afterARunThatStoppedWhileInUseTheStartSaysSoAndThenGoesOn() {
        CrashReport.clear(context)
        Flight.drainForTests()
        File(context.filesDir, "session.txt").writeText("front 21:40:00.000 PlayerActivity")
        File(context.filesDir, "flight.txt").writeText("21:39:59.000 MAIN THREAD STUCK for 2600 ms, at:\n    at somewhere")
        Flight.start(context)
        launch()
        rule.onNodeWithText("בפעם הקודמת האפליקציה נעצרה באמצע").assertIsDisplayed()
        rule.onNodeWithText("MAIN THREAD STUCK", substring = true).assertIsDisplayed()
        // One OK on the remote goes on (the button has the focus from the start).
        scenario!!.onActivity { a ->
            a.window.callback.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_DPAD_CENTER))
            a.window.callback.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_DPAD_CENTER))
        }
        rule.waitForIdle()
        rule.onNodeWithText("בפעם הקודמת האפליקציה נעצרה באמצע").assertDoesNotExist()
        assertFalse(Flight.previous!!.endedInFront)
        rule.onNodeWithText("המדף של הערב").assertIsDisplayed()                 // and the home is there
    }

    @Test
    fun afterACrashTheStartShowsTheCrash() {
        File(context.filesDir, "last-crash.txt").writeText("crashed\njava.lang.IllegalStateException: boom")
        launch()
        rule.onNodeWithText("האפליקציה קרסה בפעם הקודמת").assertIsDisplayed()
        rule.onNode(hasContentDescription("להמשיך")).performClick(); rule.waitForIdle()
        assertFalse(File(context.filesDir, "last-crash.txt").exists())
    }
}
