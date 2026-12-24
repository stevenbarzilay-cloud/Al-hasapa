package app.couch.alhasapa.player

import androidx.core.net.toUri

import android.widget.Toast
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.couch.alhasapa.R
import app.couch.alhasapa.diag.Diag
import app.couch.alhasapa.tv.CouchWebView
import app.couch.alhasapa.tv.LocalTv
import app.couch.alhasapa.tv.tvPage
import app.couch.alhasapa.tv.VideoChrome
import app.couch.alhasapa.display.DisplayLayout
import app.couch.alhasapa.home.CROWN_HIGH
import app.couch.alhasapa.home.PointsCushion
import app.couch.alhasapa.home.PointsStamp
import app.couch.alhasapa.home.pointsSaying
import app.couch.alhasapa.scoring.Standing
import app.couch.alhasapa.display.DisplayMode
import app.couch.alhasapa.display.ScaledFrame
import app.couch.alhasapa.display.DisplayProfile
import app.couch.alhasapa.display.DisplayProfiles
import app.couch.alhasapa.display.LeanCanvas
import app.couch.alhasapa.display.UiPlace
import app.couch.alhasapa.results.CaptureGate
import app.couch.alhasapa.results.Couple
import app.couch.alhasapa.results.ResultDraft
import app.couch.alhasapa.results.ResultInput
import app.couch.alhasapa.results.ResultSheet
import app.couch.alhasapa.results.ResultSupport
import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.edit
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject
import app.couch.alhasapa.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** After this long in a game, it is marked as played by itself. */
const val AUTO_PLAYED_MS = 30_000L

/** How long "save the result" waits for the page to say where its share button is. */
private const val PAGE_ANSWER_MS = 800L

/** How long "save the result" waits for the game to hand its result over after its share button was pressed for us. */
private const val CAPTURE_WAIT_MS = 1_800L

/** How long the celebration of a saved result stays, and of one that broke our record (2.3: there is more to see). */
private const val CHEER_MS = 2_800L
private const val CHEER_RECORD_MS = 4_800L

/** The dock's "save the result" button, where the focus goes when a game's end screen comes up. */
const val RESULT_ID = "dock:result"

/** The first look at a page's sound, and how often after that. */
private const val SOUND_FIRST_LOOK_MS = 10_000L
private const val SOUND_LOOK_MS = 20_000L

private val ALL_ITEMS = BarItem.entries
private val TOP_OF_BOTH = listOf(BarItem.MENU, BarItem.BACK, BarItem.TITLE, BarItem.CLOCK, BarItem.ZOOM, BarItem.MODE, BarItem.UI)
private val BOTTOM_OF_BOTH = listOf(BarItem.PROGRESS, BarItem.POINTS, BarItem.PIECES, BarItem.RESULT, BarItem.PLAYED)

/**
 * A game, full screen, in its own browser profile. What is on screen follows the site's display profile: the page as it is
 * (native), as a desktop window (wide), or as a phone held upright with the couch panels at its sides (portrait-fit).
 *
 * The couch UI is always on screen, never behind a menu that vanishes: panels beside the game, bars above and below it, or at the
 * least a floating hamburger (see UiPlace). The hamburger opens the settings and the quick actions. Everything else is the game's.
 */
/** Played alone (1.11): the strip's tick says "played alone", not "we played". */
val LocalSolo = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun PlayerScreen(
    session: PlaySession,
    played: Boolean,
    info: PlayerInfo,
    profiles: DisplayProfiles,
    overrides: JSONObject?,
    onTogglePlayed: () -> Unit,
    onSaveDisplay: (key: String, profile: DisplayProfile) -> Unit,
    onResetDisplay: (key: String) -> Unit,
    /** Null for the login screens and anything else that is not a game: no result to record. */
    result: ResultSupport? = null,
    /** Saves a result; on a TV what it returns is shown as a little celebration (null: nothing to show, the caller said it). */
    onSaveResult: (ResultInput) -> app.couch.alhasapa.results.Cheer? = { null },
    /** The game was played long enough to count as played (it is marked by itself, see [AUTO_PLAYED_MS]). */
    onAutoPlayed: () -> Unit = {},
    /** On a TV, after a result is saved and celebrated: the notes one of us left the other for this game (1.9.9), and one was read. */
    notesFor: () -> List<app.couch.alhasapa.tv.NoteView> = { emptyList() },
    onNoteSeen: (String) -> Unit = {},
    onClearResult: () -> Unit = {},
    onClose: () -> Unit,
    onOpenInChrome: (String) -> Unit,
    reduceMotion: Boolean = false,
    dndSignals: app.couch.alhasapa.dnd.DndSignals? = null,
    /** Played alone (1.11): saving a result answers with the solo card (sealed, or the reveal) instead of a celebration. */
    onSaveSolo: ((ResultInput) -> app.couch.alhasapa.results.SoloOutcome?)? = null,
    /** Who a sealed result waits for, by name (the other one of the two of us), for the solo card. */
    soloOther: String? = null,
    /** The solo card as it is now, asked again whenever the state changes ([revision]): the other's result may come in meanwhile. */
    soloAgain: () -> app.couch.alhasapa.results.SoloOutcome? = { null },
    /** Played alone (2.0): where the result goes, on the button that saves it, and who, which couch and which day's puzzle it is for. */
    soloSaveLabel: String? = null,
    soloWhere: String? = null,
    /** Leaving the contest without a result. */
    onSoloWithdraw: (() -> Unit)? = null,
    revision: Long = 0,
) {
    val tv = LocalTv.current
    val activity = LocalContext.current.findActivity()
    val video = remember(activity) { VideoChrome(activity) }
    val enter = if (reduceMotion) androidx.compose.animation.EnterTransition.None else fadeIn()
    val exit = if (reduceMotion) androidx.compose.animation.ExitTransition.None else fadeOut()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var injector by remember { mutableStateOf<DisplayInjector?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // When the page's process ended (a crash, or the box out of memory), and when: a second time soon after is not reloaded again by itself.
    val pageDeaths = remember { ArrayList<Long>() }
    var usedProfile by remember { mutableStateOf(session.profile) }

    // The page being shown decides how it is shown; a navigation to another game of the same site can change it.
    var currentUrl by remember { mutableStateOf(session.url) }
    // How long the game took to be ready after it was chosen (once, to the flight recorder): the per-game check of 1.9.
    val openedAt = remember { android.os.SystemClock.uptimeMillis() }
    val loadTold = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val resolved = remember(currentUrl, overrides?.toString()) { profiles.resolve(currentUrl, overrides) }
    var draft by remember(resolved.key) { mutableStateOf<DisplayProfile?>(null) }
    var justSaved by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    // Logging in is always shown as it is: the sign-in forms are made for a whole screen, and a shrunk box hides half of them.
    val profile = (draft ?: resolved.profile).let { if (session.loginMode) it.copy(mode = DisplayMode.NATIVE) else it }

    // What the page believes the screen is, shown in the display sheet so a wrong layout is a number, not a guess.
    var pageSees by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sheetOpen, profile.mode, profile.zoom, webView) {
        if (sheetOpen) {
            delay(500)                                       // let the page re-lay itself out first
            webView?.evaluateJavascript("innerWidth+'x'+innerHeight") { pageSees = it?.trim('"')?.replace('x', '×') }
        }
    }

    // The result sheet: opened by the button, or by the game's own Share / Copy.
    var resultOpen by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf("") }
    var resultCaptured by remember { mutableStateOf(false) }
    // The text was read off the end screen (1.9.10), not copied by the game.
    var resultFromScreen by remember { mutableStateOf(false) }
    val gate = remember { CaptureGate(session.allowedHosts) }
    val latestResult by androidx.compose.runtime.rememberUpdatedState(result)
    // "Save the result" pressed the game's own share button for us: whatever it copies next is the result.
    var awaitingCapture by remember { mutableStateOf(false) }
    val openWith: (CaptureGate.Captured) -> Unit = { c ->
        val r = latestResult
        if (r != null && !resultOpen) {
            val log = r.state.optJSONObject("log") ?: org.json.JSONObject()
            // A Share press is always a result; a bare copy only when it reads as one (people copy links and words too).
            val reads = ResultDraft.evaluate(r.game, c.text, "", false, log, r.day).result != null
            // (What the game handed over is never written down, only that it came and whether it reads as a result: 2.0.2.)
            if (awaitingCapture) app.couch.alhasapa.diag.Flight.log("result: the game handed over its ${c.kind}; ${if (reads) "it reads as a result" else "no result read in it"}")
            if (awaitingCapture || c.kind == "share" || reads) {
                awaitingCapture = false
                resultText = c.text; resultCaptured = true; resultOpen = true
            }
        }
    }
    val onCaptured by androidx.compose.runtime.rememberUpdatedState(openWith)

    // A second route for games that copy some other way: text that lands on the clipboard while the game is in front.
    val context = LocalContext.current
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            val text = runCatching { cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
            val r = latestResult
            if (r != null && !resultOpen && text != null && text.length <= app.couch.alhasapa.results.CaptureScript.MAX_TEXT) {
                val log = r.state.optJSONObject("log") ?: org.json.JSONObject()
                if (ResultDraft.evaluate(r.game, text, "", false, log, r.day).result != null) gate.acceptClipboard(text)?.let { onCaptured(it) }
            }
        }
        cm?.addPrimaryClipChangedListener(listener)
        onDispose { cm?.removePrimaryClipChangedListener(listener) }
    }

    // The time of day. On a phone the bars show it, read again when the minute changes. On a TV the dock's clock ticks by itself, so
    // this screen (and the game's frame around the WebView) is not composed again on a slow box.
    var clock by remember { mutableStateOf(Clock.now()) }
    LaunchedEffect(tv) { if (tv == null) while (true) { delay(Clock.untilNextMinute()); clock = Clock.now() } }

    // On a TV a game can have the whole screen: its frame put away (Back brings it back), remembered for this game.
    val framePrefs = remember { context.getSharedPreferences("tv", Context.MODE_PRIVATE) }
    val frameKey = remember { "frame-hidden:" + (session.gameId ?: session.url.toUri().host.orEmpty()) }
    if (tv != null && !session.loginMode) {
        DisposableEffect(tv) {
            if (framePrefs.getBoolean(frameKey, false)) tv.hideFrame(true)
            onDispose { tv.hideFrame(false) }
        }
    }
    val hideFrame: (Boolean) -> Unit = { hidden -> tv?.hideFrame(hidden); framePrefs.edit { putBoolean(frameKey, hidden) } }

    // On a TV: what the page's sound was given and whether it had gaps, to the report every so often and when the game closes.
    // A site where gaps were counted gets the longest buffer from the next time it opens.
    val soundHost = remember { session.url.toUri().host.orEmpty() }
    if (tv != null && !session.loginMode) {
        val view = webView
        val watch = remember(view) { SoundProbe.Watch(soundHost) }
        val busy = remember(view) { PageBusy.Watch(soundHost) }
        val lean = remember(view) { LeanCanvas.Watch(soundHost) }
        // A site made lighter for the box, minute by minute (see ByTheMinute), and what came of its sounds from memory (SoundBank).
        val minutes = remember(view) { if (profile.tvLean || profile.tvLightSound) ByTheMinute(soundHost, android.os.SystemClock.uptimeMillis()) else null }
        val bank = remember(view) { arrayOfNulls<SoundBank.Reading>(1) }
        LaunchedEffect(view) {
            if (view == null) return@LaunchedEffect
            delay(SOUND_FIRST_LOOK_MS)
            while (true) {
                minutes?.onBox(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ByTheMinute.box(context) }, android.os.SystemClock.uptimeMillis())
                if (tv?.phoneTouch == true) minutes?.onPhone(android.os.SystemClock.uptimeMillis())
                runCatching {
                    view.evaluateJavascript(SoundScript.TAKE) { raw ->
                        val now = android.os.SystemClock.uptimeMillis()
                        val reading = SoundProbe.parse(raw) ?: return@evaluateJavascript
                        minutes?.onSound(reading, now)
                        val step = watch.onReading(reading, now)
                        step.lines.forEach { app.couch.alhasapa.diag.Flight.log(it) }
                        if (step.useLong) SoundPolicy.useLong(context, soundHost)
                    }
                    // And how hard the page works the box (see PageBusy).
                    view.evaluateJavascript(PageBusy.TAKE) { raw ->
                        PageBusy.parse(raw)?.let { busy.onSample(it) }?.let { app.couch.alhasapa.diag.Flight.log(it) }
                    }
                    // And, for a world drawn the lean way, how many pictures a second came of it (see LeanCanvas).
                    if (profile.tvLean) view.evaluateJavascript(LeanCanvas.TAKE) { raw ->
                        val sample = LeanCanvas.parse(raw) ?: return@evaluateJavascript
                        minutes?.onPictures(sample, android.os.SystemClock.uptimeMillis())
                        lean.onSample(sample)?.let { app.couch.alhasapa.diag.Flight.log(it) }
                    }
                    if (profile.tvLightSound) view.evaluateJavascript(SoundBank.TAKE) { raw -> SoundBank.parse(raw)?.let { bank[0] = it } }
                }
                minutes?.due(android.os.SystemClock.uptimeMillis())?.let { app.couch.alhasapa.diag.Flight.log(it) }
                delay(SOUND_LOOK_MS)
            }
        }
        DisposableEffect(view) {
            onDispose {
                watch.closing()?.let { app.couch.alhasapa.diag.Flight.log(it) }
                busy.closing()?.let { app.couch.alhasapa.diag.Flight.log(it) }
                lean.closing()?.let { app.couch.alhasapa.diag.Flight.log(it) }
                minutes?.closing()?.let { app.couch.alhasapa.diag.Flight.log(it) }
                bank[0]?.let { SoundBank.line(it, soundHost) }?.let { app.couch.alhasapa.diag.Flight.log(it) }
            }
        }
    }

    // The zoom buttons are for quick use while playing, so they keep what they set for this site without a second step.
    val keep: (DisplayProfile) -> Unit = { next ->
        draft = next
        onSaveDisplay(profiles.keyFor(currentUrl, resolved), next)
        justSaved = true
    }
    val quickZoom: (Int) -> Unit = { direction -> keep(profile.copy(zoom = zoomBy(profile.zoom, direction))) }
    // Phone-shaped or wide, one press (a page shown as it is becomes phone-shaped first).
    val toggleMode: () -> Unit = {
        keep(profile.copy(mode = if (profile.mode == DisplayMode.PORTRAIT_FIT) DisplayMode.WIDE else DisplayMode.PORTRAIT_FIT))
    }
    // The always-visible UI to its next place: sides (phone-shaped only), top, bottom, both, a button.
    val cycleUi: () -> Unit = {
        val order = buildList {
            if (profile.mode == DisplayMode.PORTRAIT_FIT) add(UiPlace.SIDES)
            addAll(listOf(UiPlace.TOP, UiPlace.BOTTOM, UiPlace.BOTH, UiPlace.MINIMAL))
        }
        keep(profile.copy(ui = order[(order.indexOf(profile.place) + 1).mod(order.size)]))
    }

    val openResult: () -> Unit = { resultText = ""; resultCaptured = false; resultFromScreen = false; resultOpen = true }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Nothing to press, or nothing came of pressing it: what the end screen says in words (Haaretz's games copy nothing), read once
    // and turned into numbers at once (HebrewResult); the sheet opens with them, or empty when the screen said nothing of a result.
    val fromScreen: () -> Unit = fromScreen@{
        val view = webView
        val support = result
        if (view == null || support == null) { openResult(); return@fromScreen }
        var done = false
        scope.launch { delay(PAGE_ANSWER_MS); if (!done && !resultOpen) { done = true; openResult() } }
        view.evaluateJavascript(app.couch.alhasapa.results.ResultWatch.LINES) { raw ->
            if (done || resultOpen) return@evaluateJavascript
            done = true
            val lines = app.couch.alhasapa.results.ResultWatch.lines(raw)
            val reading = app.couch.alhasapa.results.HebrewResult.read(lines)
            val kind = app.couch.alhasapa.results.ResultDraft.kindOf(support.game)
            val text = if (reading.any) app.couch.alhasapa.results.HebrewResult.summary(reading, kind, if (kind == "guesses") 6 else null) else ""
            app.couch.alhasapa.diag.Flight.log(
                "result: ${lines.lines().count { it.isNotBlank() }} short lines of the end screen read; " + if (text.isEmpty()) "no result in them" else "a result in them",
            )
            if (text.isEmpty()) openResult() else { resultText = text; resultCaptured = true; resultFromScreen = true; resultOpen = true }
        }
    }
    /**
     * On a TV, "save the result" (1.9.7): presses the game's own share or copy button, as a finger would (see ResultWatch), so the game
     * hands its result over the way it always does and the sheet opens with it. With no such button, or when nothing comes, the end
     * screen's words are read (1.9.10, see fromScreen), and the sheet opens with what they said, or to be filled in with the remote or
     * the phone.
     */
    val saveNow: () -> Unit = saveNow@{
        val view = webView
        if (result == null || resultOpen) return@saveNow
        if (tv == null || view == null) { openResult(); return@saveNow }
        // A page that does not answer (hung, or busy) must not keep the sheet away: without an answer soon, it opens as it is.
        var answered = false
        scope.launch { delay(PAGE_ANSWER_MS); if (!answered && !resultOpen) { awaitingCapture = false; openResult() } }
        view.evaluateJavascript(app.couch.alhasapa.results.ResultWatch.AT) { raw ->
            if (answered) return@evaluateJavascript
            answered = true
            val at = app.couch.alhasapa.results.ResultWatch.at(raw)
            if (at == null) { app.couch.alhasapa.diag.Flight.log("result: no share or copy button of the game's on the screen"); fromScreen(); return@evaluateJavascript }
            awaitingCapture = true
            app.couch.alhasapa.diag.Flight.log("result: pressing the game's own share button for us")
            // Whether this page hears the game's share or copy at all (2.0.2: said in the report, for when nothing comes).
            runCatching {
                view.evaluateJavascript("(function(){return window.__couchCapture===true?'1':'0'})()") { hook ->
                    if (hook?.contains('1') != true) app.couch.alhasapa.diag.Flight.log("result: this page does not hear the game's share or copy (the WebView may be too old)")
                }
            }
            tv.pageNav.tap(at.first, at.second)
            scope.launch {
                delay(CAPTURE_WAIT_MS)
                if (awaitingCapture && !resultOpen) {
                    awaitingCapture = false
                    app.couch.alhasapa.diag.Flight.log("result: nothing came from the game's button within ${CAPTURE_WAIT_MS / 1000.0} s")
                    fromScreen()
                }
            }
        }
    }
    val resultReady = tv?.resultReady == true
    val chrome = ChromeData(
        title = session.title, clock = clock, info = info, played = played,
        showPlayed = !session.loginMode, zoom = if (profile.mode != DisplayMode.NATIVE) profile.zoom else null,
        portrait = profile.mode == DisplayMode.PORTRAIT_FIT, resultReady = resultReady,
    )
    // Marked by hand (either way): it is not marked by itself any more in this visit.
    var markedByHand by remember { mutableStateOf(false) }
    val actions = ChromeActions(
        onMenu = { sheetOpen = true }, onBack = onClose, onResult = if (result != null) (if (tv != null) saveNow else openResult) else null,
        onTogglePlayed = { markedByHand = true; onTogglePlayed() }, onZoom = quickZoom, onToggleMode = toggleMode, onCycleUi = cycleUi,
        onHideFrame = { hideFrame(true) },
    )

    // Entering a game and staying in it is playing it (1.9.7): after a while it is marked as played by itself, as a tick by hand
    // would. Only for the games we play together, only once a visit, and never after it was ticked or unticked by hand.
    val playedNow by androidx.compose.runtime.rememberUpdatedState(played)
    val autoPlayed by androidx.compose.runtime.rememberUpdatedState(onAutoPlayed)
    if (result != null && !result.game.isDuel && !session.loginMode) {
        var resumed by remember { mutableStateOf(true) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed = true }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { resumed = false }
        var inGameMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        LaunchedEffect(resumed, markedByHand) {
            while (resumed && !markedByHand && inGameMs < AUTO_PLAYED_MS) { delay(1_000); inGameMs += 1_000 }
            if (inGameMs >= AUTO_PLAYED_MS && !markedByHand && !playedNow) {
                markedByHand = true
                autoPlayed()
                tv?.playedByItself()
            }
        }
    }

    // On a TV: the game's end screen (its own share button on the screen) is looked for every few seconds once it has settled, and
    // "save the result" offered when it is up (see ResultWatch); the phone that is the keyboard is told too.
    if (tv != null && result != null) {
        DisposableEffect(tv) {
            tv.onSaveResult = { saveNow() }
            onDispose { tv.onSaveResult = null; tv.resultScreen(false, null) }
        }
        val view = webView
        LaunchedEffect(view) {
            if (view == null) return@LaunchedEffect
            delay(app.couch.alhasapa.results.ResultWatch.SETTLE_MS)
            while (true) {
                runCatching {
                    view.evaluateJavascript(app.couch.alhasapa.results.ResultWatch.READY) { raw ->
                        tv.resultScreen(app.couch.alhasapa.results.ResultWatch.ready(raw), RESULT_ID)
                    }
                }
                delay(app.couch.alhasapa.results.ResultWatch.LOOK_MS)
            }
        }
    }

    // The little celebration when a result is saved on the TV: the points, a word about them, the evening so far.
    var cheer by remember { mutableStateOf<app.couch.alhasapa.results.Cheer?>(null) }
    // Whether the report already says where the game's link led (see onUrl).
    var movedTold by remember { mutableStateOf(false) }
    // After the celebration, the notes left for this game, one by one.
    var notes by remember { mutableStateOf<List<app.couch.alhasapa.tv.NoteView>>(emptyList()) }
    val latestNotesFor by androidx.compose.runtime.rememberUpdatedState(notesFor)
    LaunchedEffect(cheer) { if (cheer != null) { delay(if (cheer?.broke == true) CHEER_RECORD_MS else CHEER_MS); cheer = null; if (tv != null) notes = latestNotesFor() } }
    // A game played alone (1.11): its card after the result is saved, until it is put away.
    var solo by remember { mutableStateOf<app.couch.alhasapa.results.SoloOutcome?>(null) }
    val latestSoloAgain by androidx.compose.runtime.rememberUpdatedState(soloAgain)
    LaunchedEffect(revision) { if (solo != null) latestSoloAgain()?.let { solo = it } }

    // On a TV the game's frame lives in the dock at the left edge.
    if (tv != null) {
        SideEffect { tv.dockExtras = { slim -> PlayerTvDock(slim, tv, chrome, actions) }; tv.heavyGame = profile.tvLean }
        DisposableEffect(tv) { onDispose { tv.dockExtras = null; tv.heavyGame = false } }
    }

    BackHandler {
        val view = webView
        when {
            video.isShowing -> video.onHideCustomView()
            // The frame was put away: Back brings it back first (the game stays open).
            tv?.frameHidden == true -> hideFrame(false)
            resultOpen -> resultOpen = false
            sheetOpen -> sheetOpen = false
            view != null && view.canGoBack() -> view.goBack()
            else -> onClose()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        webView?.onPause()
        if (session.loginMode) PlayerWebView.flushCookies(usedProfile)          // a new login survives the app being killed
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { webView?.onResume() }

    // The cutout (the Pixel's camera hole) is respected first; the TV margin is on top of that.
    Box(Modifier.fillMaxSize().background(Palette.Cream).windowInsetsPadding(WindowInsets.displayCutout)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val (marginX, marginY) = DisplayLayout.safeInsets(profile, maxWidth.value, maxHeight.value)
            // On a TV the whole frame (clock, score, controls) is the dock at the left edge, so no bars and no panels around the game.
            // A phone in touch mode held upright (2.0.2): the game shaped like that phone meanwhile, so it fills the phone's screen
            // (nothing of it is kept: on its side again, the game is shown as it was).
            val up = tv?.phoneUpright ?: 0f
            val shown = if (up > 0f && !session.loginMode) DisplayLayout.phoneShaped(profile, up) else profile
            val layout = DisplayLayout.compute(
                if (tv != null) shown.copy(ui = UiPlace.MINIMAL) else shown,
                (maxWidth.value - 2 * marginX).coerceAtLeast(1f),
                (maxHeight.value - 2 * marginY).coerceAtLeast(1f),
            )
            LaunchedEffect(injector, profile) { injector?.apply(profile) }

            // Left and right here are the screen's own, whatever the language direction: the panels are placed by hand.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(Modifier.fillMaxSize().padding(horizontal = marginX.dp, vertical = marginY.dp)) {
                if (layout.topBar > 0f) {
                    PlayerBar(if (layout.place == UiPlace.BOTH) TOP_OF_BOTH else ALL_ITEMS, layout.size, chrome, actions)
                }
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (layout.hasPanels) {
                        ProgressPanel(layout.panelWidth.dp, info, compact = layout.compactPanels) {
                            if (result != null) PanelButton(stringResource(R.string.player_result)) { openResult() }
                            if (!session.loginMode) {
                                Spacer(Modifier.height(8.dp))
                                val label = stringResource(if (LocalSolo.current) R.string.player_played_solo else R.string.player_played)
                                PanelButton(if (played) "✓ $label" else label, primary = played, onClick = onTogglePlayed)
                            }
                        }
                    }
                    Box(Modifier.size(layout.webWidth.dp, layout.webHeight.dp).tvPage()) {
                        key(generation) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    val web = CouchWebView(ctx).apply {
                                        // On a TV the app's own keyboard types (it opens from its button only), into this screen's page.
                                        ownKeyboard = tv != null
                                        tv?.web = this
                                        webChromeClient = video          // a game's full-screen video
                                        usedProfile = PlayerWebView.configure(this, session.profile)
                                        Diag.log("player: webview created, profile ${session.profile} -> $usedProfile, display ${profile.mode.id}")
                                        val inj = DisplayInjector(this, DisplayInjector.originRules(session.allowedHosts, session.roaming), tv = tv != null)
                                        if (tv != null && profile.tvStorage.isNotEmpty()) {
                                            app.couch.alhasapa.diag.Flight.log("player: on the TV this site's own lighter graphics are asked for (${profile.tvStorage.keys.joinToString()})")
                                        }
                                        inj.apply(profile)                          // before the first load, so the first page is already right
                                        injector = inj
                                        // On a TV a page that makes its own sound gets a longer buffer (see SoundScript), and its sound is counted;
                                        // a site whose sound is more than the box can compute gets it made the lighter way, its notes from memory.
                                        val sound = if (tv != null && !session.loginMode) SoundPolicy.mode(ctx, soundHost, light = profile.tvLightSound) else null
                                        val soundScript = sound?.let { SoundScript.build(it, light = profile.tvLightSound, lift = profile.tvLift) }
                                        val soundAtStart = soundScript != null && SoundInjector.install(this, soundScript, withResultWatch = result != null)
                                        if (sound == SoundScript.Mode.LONG && !profile.tvLightSound) app.couch.alhasapa.diag.Flight.log("player: $soundHost had gaps in its sound before: the longest buffer this time")
                                        if (sound != null && profile.tvLightSound) app.couch.alhasapa.diag.Flight.log("player: the sound of $soundHost is made the lighter way on the TV, from memory, with the longest buffer, ${profile.tvLift} times as loud")
                                        if (result != null) CaptureInjector.install(this, session, gate) { c -> onCaptured(c) }
                                        webViewClient = PlayerWebViewClient(
                                            session = session,
                                            onBlocked = { d ->
                                                val msg = when (d) {
                                                    is NavigationPolicy.Decision.OffDomain -> ctx.getString(R.string.player_blocked_site, d.host ?: "?")
                                                    else -> ctx.getString(R.string.player_blocked_app)
                                                }
                                                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                            },
                                            onStarted = { loadError = null },
                                            onFinished = { url ->
                                                if (tv != null) PageProbe.later(this)
                                                // A site drawn lighter on the TV: how many of its blurs and frosted glass went, in the report.
                                                if (tv != null && profile.tvLight) postDelayed({
                                                    evaluateJavascript("window.__couchLightCount?String(window.__couchLightCount()):'-'") { n ->
                                                        app.couch.alhasapa.diag.Flight.log("player: ${url.toUri().host} drawn lighter on the TV: ${n?.trim('"')} blurs taken out so far")
                                                    }
                                                }, 8_000)
                                                if (loadTold.compareAndSet(false, true)) {
                                                    val s = (android.os.SystemClock.uptimeMillis() - openedAt) / 1000.0
                                                    app.couch.alhasapa.diag.Flight.log(
                                                        "player: ${url.toUri().host} ready " + String.format(java.util.Locale.US, "%.1f", s) + " s after it was chosen",
                                                    )
                                                }
                                            },
                                            onLoadError = { loadError = it },
                                            onRenderGone = {
                                                // A new WebView, the same game. Twice within two minutes is likely the box running out of memory:
                                                // then the error panel says so and waits, instead of reloading forever.
                                                val now = android.os.SystemClock.uptimeMillis()
                                                pageDeaths.removeAll { now - it > 120_000 }; pageDeaths += now
                                                // (The panel's "try again" builds the new WebView; a new one started here would clear the panel.)
                                                if (pageDeaths.size >= 2) loadError = ctx.getString(R.string.player_page_died) else generation++
                                            },
                                            onUrl = { u ->
                                                currentUrl = u
                                                // The game's own link led somewhere else (a site that sends its games to its main page): said
                                                // once, as host and path only, so a link that went stale shows in the report.
                                                if (!movedTold) {
                                                    val asked = session.url.toUri()
                                                    val got = u.toUri()
                                                    if (got.host != null && (got.host?.removePrefix("www.") != asked.host?.removePrefix("www.") || got.path?.trimEnd('/') != asked.path?.trimEnd('/'))) {
                                                        movedTold = true
                                                        app.couch.alhasapa.diag.Flight.log("player: ${asked.host}${asked.path} led to ${got.host}${got.path}")
                                                    }
                                                }
                                            },
                                            onPageBegan = {
                                                inj.onPageStarted()
                                                if (soundScript != null && !soundAtStart) {
                                                    evaluateJavascript(soundScript, null); evaluateJavascript(PageBusy.INSTALL, null)
                                                    if (result != null) evaluateJavascript(app.couch.alhasapa.results.ResultWatch.INSTALL, null)
                                                }
                                            },
                                        )
                                        loadUrl(session.url)
                                        webView = this
                                    }
                                    // The WebView lives inside a frame that makes it phone-sized (or desktop-sized) and shrinks it to the box.
                                    ScaledFrame(ctx).apply {
                                        addView(web)
                                        virtualWidthDp = layout.virtualWidth
                                        magnify = layout.magnify
                                        setFocus(profile.panX.toFloat(), profile.panY.toFloat())
                                    }
                                },
                                update = { frame ->
                                    frame.virtualWidthDp = layout.virtualWidth
                                    frame.magnify = layout.magnify
                                    frame.setFocus(profile.panX.toFloat(), profile.panY.toFloat())
                                },
                                onRelease = { frame ->
                                    val view = frame.getChildAt(0) as? WebView
                                    if (view != null && webView === view) { webView = null; injector = null }
                                    if (view != null) tv?.releaseWeb(view)
                                    view?.destroy()
                                },
                            )
                        }
                    }
                    if (layout.hasPanels) {
                        IdentityPanel(
                            layout.panelWidth.dp, session.title, chrome.clock, compact = layout.compactPanels,
                            onMenu = actions.onMenu, onBack = onClose, zoom = chrome.zoom, onZoom = quickZoom,
                            portrait = chrome.portrait, onMode = toggleMode, onUi = cycleUi,
                        )
                    }
                }
                if (layout.bottomBar > 0f) {
                    PlayerBar(if (layout.place == UiPlace.BOTH) BOTTOM_OF_BOTH else ALL_ITEMS, layout.size, chrome, actions)
                }
                }
            }

            // The minimal UI is one button; it floats over the game's corner and is never taken away.
            if (layout.place == UiPlace.MINIMAL && tv == null) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    FloatingMenuButton(actions.onMenu, Modifier.align(Alignment.TopEnd).padding(12.dp))
                }
            }

            if (tv == null) app.couch.alhasapa.dnd.DndChipHost(
                Modifier.align(Alignment.TopCenter).padding(top = (layout.topBar + 12f).dp),
                dndSignals ?: app.couch.alhasapa.dnd.DndSignals.real(androidx.compose.ui.platform.LocalContext.current),
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                AnimatedVisibility(
                    visible = sheetOpen,
                    modifier = Modifier.align(Alignment.CenterStart),
                    enter = enter, exit = exit,
                ) {
                    TuningSheet(
                        profile = profile,
                        saved = justSaved,
                        pageSees = pageSees,
                        magnified = layout.magnify > 1f,
                        onChange = { draft = it; justSaved = false },
                        onSave = {
                            onSaveDisplay(profiles.keyFor(currentUrl, resolved), profile)
                            draft = null; justSaved = true
                        },
                        onReset = {
                            onResetDisplay(profiles.keyFor(currentUrl, resolved))
                            draft = null; justSaved = false
                        },
                        onClose = { sheetOpen = false },
                        onBack = { sheetOpen = false; onClose() },
                        onResult = if (result != null) ({ sheetOpen = false; openResult() }) else null,
                        played = played,
                        showPlayed = !session.loginMode,
                        onTogglePlayed = onTogglePlayed,
                    )
                }
            }
        }

        if (resultOpen && result != null) {
            Box(Modifier.fillMaxSize().background(Palette.Ink.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
                key(resultText) {
                    // The sheet is right to left, like the rest of the app, whatever the player does with left and right.
                    ResultSheet(
                        support = result,
                        couple = Couple(info.nameA, info.nameB, info.pieceA, info.pieceB, info.others),
                        who = session.who,
                        initialText = resultText.ifEmpty { if (session.solo) "" else existingRaw(result, session.who) },
                        captured = resultCaptured,
                        fromScreen = resultFromScreen,
                        solo = session.solo,
                        saveLabel = soloSaveLabel.takeIf { session.solo }, whereNote = soloWhere.takeIf { session.solo },
                        onSave = {
                            markedByHand = true
                            val alone = onSaveSolo
                            if (session.solo && alone != null) solo = alone(it) else cheer = onSaveResult(it)
                            resultOpen = false
                        },
                        onClear = { onClearResult(); resultOpen = false },
                        onCancel = { resultOpen = false },
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
        }

        // A game played alone (1.11): sealed in its envelope, or the reveal.
        solo?.let { o ->
            Box(Modifier.fillMaxSize().background(Palette.Ink.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
                app.couch.alhasapa.results.SoloCard(
                    o, soloOther, reduceMotion, onDone = { solo = null }, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    onWithdraw = onSoloWithdraw?.let { w -> { w(); solo = latestSoloAgain() } },
                )
            }
        }

        // A saved result on the TV: the points and a word about them, in the middle, for a moment.
        AnimatedVisibility(visible = cheer != null && tv != null, modifier = Modifier.align(Alignment.Center), enter = enter, exit = exit) {
            val c = cheer
            if (c != null) CheerCard(c, reduceMotion)
        }

        // Then a note one of us left the other for this game, if there is one (each read once).
        notes.firstOrNull()?.let { v ->
            app.couch.alhasapa.tv.NoteCard(v) { onNoteSeen(v.note.id); notes = notes.drop(1) }
        }

        if (loadError != null) {
            LoadErrorPanel(
                detail = loadError.orEmpty(),
                onRetry = { loadError = null; generation++ },
                onChrome = { onOpenInChrome(session.url) },
                onClose = onClose,
            )
        }
    }
}

/**
 * What a saved result is worth and a word about it, and under them (2.3) the evening's points on their cushion, as on the home, with how
 * the record stands. When this result broke the record, the crown comes down on the cushion's corner.
 */
@Composable
internal fun CheerCard(c: app.couch.alhasapa.results.Cheer, reduceMotion: Boolean) {
    val crown = remember(c) { Animatable(if (c.broke && !reduceMotion) 0f else 1f) }
    LaunchedEffect(crown) { if (crown.value < 1f) { delay(CROWN_AFTER_MS); crown.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 220f)) } }
    val saying = pointsSaying(c.evening)
    Column(
        Modifier.clip(RoundedCornerShape(28.dp)).background(Palette.Ink.copy(alpha = 0.95f)).padding(horizontal = 40.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.cheer_points, c.points), fontSize = 46.sp, fontWeight = FontWeight.Bold, color = Palette.Cream)
        Text(stringResource(c.line), fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Palette.Cream)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                PointsCushion(c.evening.points, crowned = c.evening.kind == Standing.Kind.RECORD, height = 92.dp, crownTop = CROWN_HIGH, crownAt = { crown.value })
                Column {
                    Text(stringResource(R.string.points_label), fontSize = 18.sp, color = Palette.Cream.copy(alpha = 0.8f))
                    if (saying.stamp) PointsStamp(saying.text, 26.sp) else Text(saying.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Palette.Cream)
                    saying.after?.let { Text(it, fontSize = 18.sp, color = Palette.Pink) }
                }
            }
        }
    }
}

/** The card is there for a moment before the crown comes down. */
private const val CROWN_AFTER_MS = 450L

@Composable
private fun LoadErrorPanel(detail: String, onRetry: () -> Unit, onChrome: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Palette.Cream), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(32.dp).widthIn(max = 520.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.player_load_failed), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(detail, fontSize = 14.sp, color = Palette.Ink2, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onRetry) { Text(stringResource(R.string.player_retry)) }
                Button(onClick = onChrome) { Text(stringResource(R.string.player_open_chrome)) }
                Button(onClick = onClose) { Text(stringResource(R.string.player_back)) }
            }
        }
    }
}

/** What is already saved for this game today, so the sheet opens on it (the prototype does the same). */
private fun existingRaw(result: ResultSupport, who: String?): String {
    val e = app.couch.alhasapa.data.CouchState.entry(result.state, result.day, result.game.id) ?: return ""
    return if (result.game.isDuel) e.optJSONObject("d")?.optJSONObject(who ?: "")?.optString("raw").orEmpty()
    else e.optJSONObject("r")?.optString("raw").orEmpty()
}

private fun Context.findActivity(): android.app.Activity {
    var c: Context = this
    while (c is android.content.ContextWrapper) { if (c is android.app.Activity) return c; c = c.baseContext }
    error("no activity")
}
