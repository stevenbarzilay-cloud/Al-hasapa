package app.couch.alhasapa.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.couch.alhasapa.R
import app.couch.alhasapa.catalog.Catalog
import app.couch.alhasapa.data.CouchState
import app.couch.alhasapa.data.PieceStyle
import app.couch.alhasapa.data.PiecesConfig
import app.couch.alhasapa.scoring.Standing
import app.couch.alhasapa.tv.LocalTv
import app.couch.alhasapa.tv.Zone
import app.couch.alhasapa.tv.tvTarget
import app.couch.alhasapa.ui.PieceIcon
import app.couch.alhasapa.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One game on the TV's home: what its cushion shows, and what is said about it while it is in focus. */
data class HomeCard(
    val id: String,
    val title: String,
    /** What kind of game it is, in words: the catalogue's own, or the symbol's own name where the catalogue has none (the film games). */
    val kind: String,
    val description: String,
    val siteName: String,
    val played: Boolean,
    /** Which symbol the cushion wears. */
    val category: Category,
    /** The cushion's fabric and colours: from the game's id and the two people's colours, so it is the same wherever it stands. */
    val look: CushionLook,
    /** Its site (2.1.1: a site that gathers several games is a filter of its own over the shelves). */
    val site: String = "",
    /** One of our favourites (2.2: marked in the game's settings, on the phone). */
    val fav: Boolean = false,
    /** Not played for two weeks or more, or never (2.2: "מזמן לא שיחקנו"). */
    val old: Boolean = false,
)

/** Everything the TV's home shows, built from the state, the catalogue and the pieces each time the state changes. */
data class HomeModel(
    val day: String,
    val done: Int,
    val total: Int,
    /** The evening's couch points, and how they stand against our other evenings (2.3). */
    val standing: Standing,
    val nameA: String,
    val nameB: String,
    val pieceA: PieceStyle,
    val pieceB: PieceStyle,
    /** The shelf: what is left to play tonight first, then what was played. */
    val tonight: List<HomeCard>,
    /** The rest of the catalogue: the suggestions we picked first, in their order. */
    val more: List<HomeCard>,
    /** The wall behind the shelves: cream with a breath of the two people's colours. */
    val wall: Color,
    /** The couch this TV is of, by name (2.0): said at the top of its home, so a guest knows whose couch they sit on. */
    val couch: String = "",
    /** The sites that gather several games (2.1.1), id to name, in the catalogue's order: filters over the shelves beside the kinds. */
    val families: List<Pair<String, String>> = emptyList(),
) {
    companion object {
        private val HEBREW = Locale.forLanguageTag("he")

        fun from(state: JSONObject, catalog: Catalog, pieces: PiecesConfig, date: LocalDate): HomeModel {
            val day = CouchState.dayKey(date)
            val pieceA = pieces.styleFor(state, "a")
            val pieceB = pieces.styleFor(state, "b")
            val favs = state.optJSONObject("favs")
            val last = HomeSearch.lastPlayed(state)
            val oldBefore = CouchState.dayKey(date.minusDays(HomeSearch.OLD_DAYS))
            // The cushions' looks are made here, once for a state: a press of the remote only moves the focus from one to the next.
            fun card(g: app.couch.alhasapa.catalog.Game): HomeCard {
                val category = Category.of(g.k, g.cat)
                return HomeCard(
                    id = g.id, title = g.n, kind = category.ownLabel?.takeIf { g.cat == category.id } ?: g.k, description = g.d,
                    siteName = catalog.siteOf(g)?.name.orEmpty(), played = CouchState.entry(state, day, g.id) != null,
                    category = category, look = CushionColors.look(g.id, pieceA.base, pieceB.base), site = g.s,
                    fav = favs?.optBoolean(g.id) == true, old = last[g.id]?.let { it < oldBefore } ?: true,
                )
            }
            // Only the games played on a TV (2.1: LinkedIn's are each played on our own phone).
            val (lib, rest) = catalog.games.filter { catalog.onTv(it) }.partition { catalog.inLib(it, state) }
            val shelf = lib.map(::card)
            val (a, b) = CouchState.names(state)
            return HomeModel(
                day = date.format(DateTimeFormatter.ofPattern("EEEE, d 'ב'MMMM", HEBREW)),
                done = shelf.count { it.played },
                total = shelf.size,
                standing = Standing.of(state, day),
                nameA = a, nameB = b, couch = app.couch.alhasapa.data.Couches.name(state),
                pieceA = pieceA, pieceB = pieceB,
                tonight = shelf.filter { !it.played } + shelf.filter { it.played },
                more = Catalog.offered(rest).map(::card),
                wall = CushionColors.wall(pieceA.base, pieceB.base),
                families = catalog.sites.values.filter { s -> s.family && s.onTv && lib.any { it.s == s.id } }.map { it.id to it.name },
            )
        }
    }
}

/** The margin at the sides: the logo, the names, the picture, the titles and the first cushion all start from it. */
private val Side = 48.dp

/**
 * How tall the cushion in focus stands (2.4). It comes forward on the shelf and grows; all the others are of one size (see [CushionFit]), so
 * the one that is larger is the chosen one and nothing else.
 */
internal const val FORWARD = 97f

/** How much larger than the others that is. */
internal const val GROWN = FORWARD / CushionFit.H

/** The space between two cushions. */
private val Between = 16.dp

/** A shelf: the cushion in focus with its threads, and the plank. A cushion stands on the middle of the plank; in focus, on its front. */
private val ShelfHeight = 106.dp
private val StandsAt = 10.dp
private val ComesForward = 6.dp

private val LogoHeight = 38.dp
/** (2.3: 77, as tall as the home still fits one screen with: the evening's points stand beside it, and a sentence may take two lines.) */
private val PictureHeight = 77.dp

const val CARD_PREFIX = "home-"
/** The search at the top (2.1; a bar of its own in the top line since 2.2), the on-screen keyboard, and clearing it. */
const val SEARCH_ID = "home:search"
const val KEYBOARD_ID = "home:keyboard"
const val SEARCH_CLEAR_ID = "home:search-clear"
/** The filters over the shelves (2.2): a row of kinds, and a row of how we played them and of the sites that gather several games. */
const val TOPIC_PREFIX = "home:topic:"
const val STATUS_PREFIX = "home:status:"
const val SITE_PREFIX = "home:site:"
fun topicId(kind: String) = TOPIC_PREFIX + kind
fun statusId(status: String) = STATUS_PREFIX + status
fun siteId(site: String) = SITE_PREFIX + site
/** The paw (the mouse) from the home with the remote alone (2.2). */
const val PAW_ID = "home:paw"
const val ACCOUNTS_ID = "home:accounts"
const val MORE_ID = "home:more"
const val INFO_ID = "home:info"
const val SETTINGS_ID = "home:tv-settings"

/** For the tests: the name, the kind and the words about what is in focus. */
const val DETAIL_TITLE = "home:detail-title"
const val DETAIL_KICKER = "home:detail-kicker"
const val DETAIL_SUMMARY = "home:detail-summary"

fun cardId(gameId: String) = CARD_PREFIX + gameId

/** What the top of the home says about the button in focus; one of the app's own buttons has no [kicker]. */
private data class Detail(val kicker: String, val title: String, val summary: String)

/**
 * The TV's home. Native, so it is there at once (the web hub took four to six seconds to be ready on the TV box), with no dock
 * (nothing here to point at or type into): the whole width is the games'.
 *
 * How it looks (1.9.5; until then it was plain cards, pared down to run well on the box): our logo at the top right, the two of us
 * and our pieces at the top left with the picture of us on the couch under the names, and at its side what the button in focus is.
 * Under that the games, each a cushion on a shelf: the shelf of the evening, then the rest. At the foot the app's own buttons and
 * the line about the phone. The look came as a demo page; the cushions are drawn here from its shapes (see Cushion.kt), the logo and
 * the picture are the app's original ones (see HomeArt).
 *
 * What did not change with the look: the remote moves by the home's shape ([HomeNav]): Left and Right along a shelf, to its very end;
 * Up and Down between shelves and the buttons, each row keeping its place. The shelf moves so that the cushion in focus stands at its
 * start, like the rows of a TV's own home screen, with a sliver of the one before it. OK opens the game. After a game was played the
 * focus is on the next one left. Only the cushions near the screen exist (a lazy row). (1.9.0 drew every card in a plain row and
 * moved by where buttons are on the screen; a card out of sight is nowhere, so the arrows never got past the fifth card.)
 *
 * The full web hub (the links, adding a game, the backup) is one button away, "הגדרות ועוד".
 */
@Composable
fun TvHome(
    model: HomeModel,
    phoneConnected: Boolean,
    nav: HomeNav,
    /** A connected phone runs another version of the app (see RemoteKeys.Ui): the older one's name ("" unknown), or the newer one's. */
    phoneOlder: String? = null,
    phoneNewer: String? = null,
    onPlay: (String) -> Unit,
    onAccounts: () -> Unit,
    onMore: () -> Unit,
    onInfo: () -> Unit,
    /** The TV's own settings: the picture's size, the writing's, the cursor (see TvSettingsPanel). */
    onSettings: () -> Unit = {},
) {
    val tv = LocalTv.current
    // Search and filters (2.1, 2.2): what the two shelves show. The search is typed on the phone (its keyboard mode) whenever the home
    // is in front, or on the TV's own keyboard when it is asked for. Each row of filters holds one choice; a second press lets it go.
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    var site by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    val queryState = rememberSaveable { mutableStateOf("") }
    val query = queryState.value
    val folded = remember(query) { HomeSearch.fold(query.trim()) }
    val filter = HomeFilter(topic, site, status, folded)
    val tonight = remember(model.tonight, filter) { model.tonight.filter { HomeSearch.matches(it, filter) } }
    val more = remember(model.more, filter) { model.more.filter { HomeSearch.matches(it, filter) } }
    val kinds = remember(model.tonight, model.more) { (model.tonight + model.more).map { it.kind }.filter(String::isNotBlank).distinct() }
    val tonightIds = remember(tonight) { tonight.map { cardId(it.id) } }
    val moreIds = remember(more) { more.map { cardId(it.id) } }
    val pillIds = remember { listOf(ACCOUNTS_ID, MORE_ID, SETTINGS_ID, PAW_ID, INFO_ID) }
    val searchIds = remember(query.isNotEmpty()) { listOfNotNull(SEARCH_ID, KEYBOARD_ID, SEARCH_CLEAR_ID.takeIf { query.isNotEmpty() }) }
    val topicIds = remember(kinds) { kinds.map(::topicId) }
    val filterIds = remember(model.families) { HomeSearch.STATUSES.map(::statusId) + model.families.map { siteId(it.first) } }
    val ok: (String) -> Unit = { id ->
        when {
            id == ACCOUNTS_ID -> onAccounts()
            id == MORE_ID -> onMore()
            id == INFO_ID -> onInfo()
            id == SETTINGS_ID -> onSettings()
            id == PAW_ID -> tv?.togglePaw()
            id == SEARCH_ID -> tv?.tell(app.couch.alhasapa.tv.TvHint.SEARCH)
            id == KEYBOARD_ID -> tv?.openKeyboard()
            id == SEARCH_CLEAR_ID -> { queryState.value = ""; tv?.closeKeyboard(); tv?.focus(SEARCH_ID) }
            id.startsWith(TOPIC_PREFIX) -> id.removePrefix(TOPIC_PREFIX).let { topic = if (topic == it) null else it }
            id.startsWith(SITE_PREFIX) -> id.removePrefix(SITE_PREFIX).let { site = if (site == it) null else it }
            id.startsWith(STATUS_PREFIX) -> id.removePrefix(STATUS_PREFIX).let { status = if (status == it) null else it }
            else -> onPlay(id.removePrefix(CARD_PREFIX))
        }
    }
    // The home's shape, for the remote: read when a key comes, so it is simply kept up to date. The focus begins on the shelf.
    val rows = listOf(searchIds, topicIds, filterIds, tonightIds, moreIds, pillIds)
    SideEffect { nav.rows = rows; nav.onOk = ok; nav.startRow = SHELF_ROW }
    if (tv != null) {
        DisposableEffect(tv, nav) {
            nav.rows = rows; nav.onOk = ok; nav.startRow = SHELF_ROW
            tv.screenNav = nav
            tv.dockHidden = true
            // While the home is in front, what is typed (on the TV's keyboard or the phone) is the search's. Enter ends it: the keyboard
            // goes, and the focus goes to the first game found.
            tv.textSink = { d ->
                val next = HomeSearch.typed(queryState.value, d)
                if (next == null) {
                    tv.closeKeyboard()
                    (nav.rows.getOrNull(SHELF_ROW)?.firstOrNull() ?: nav.rows.getOrNull(SHELF_ROW + 1)?.firstOrNull())?.let { tv.focus(it) }
                } else queryState.value = next
            }
            onDispose { if (tv.screenNav === nav) tv.screenNav = null; tv.dockHidden = false; tv.textSink = null; tv.closeKeyboard() }
        }
    }
    val focusedId = tv?.focusedId?.takeIf { tv.zone == Zone.NATIVE }
    val panel = tv?.panel
    // Never without a focus while the home is in front: when it opens, when the information panel closes, back from the hub.
    LaunchedEffect(focusedId, panel, tonightIds, moreIds) {
        if (tv != null && panel == null && nav.position(tv.focusedId) == null) nav.home()?.let { tv.focus(it) }
    }
    LaunchedEffect(focusedId) { nav.note(focusedId) }
    // A game was played (the shelf puts it after the ones still left): the focus goes on to the next one left.
    var doneSeen by remember { mutableIntStateOf(model.done) }
    LaunchedEffect(model.done) {
        if (tv != null && model.done > doneSeen) tonightIds.firstOrNull()?.let { tv.focus(it) }
        doneSeen = model.done
    }
    val focusRow = nav.position(focusedId)?.first

    // What is said at the top about the button in focus: a game, or one of the app's own buttons. While the focus is somewhere that
    // is not the home's (the information panel's own button), what was said last stays.
    val played = stringResource(R.string.home_played)
    val abouts = mapOf(
        ACCOUNTS_ID to Detail("", stringResource(R.string.home_accounts), stringResource(R.string.home_about_accounts)),
        MORE_ID to Detail("", stringResource(R.string.home_more_settings), stringResource(R.string.home_about_more)),
        INFO_ID to Detail("", stringResource(R.string.tv_info_title), stringResource(R.string.home_about_info)),
        SETTINGS_ID to Detail("", stringResource(R.string.home_tv_settings), stringResource(R.string.home_about_tv_settings)),
        PAW_ID to Detail("", stringResource(R.string.home_paw), stringResource(R.string.home_about_paw)),
    )
    val said = remember { arrayOfNulls<Detail>(1) }
    val now = remember(focusedId, model) {
        val card = (model.tonight + model.more).firstOrNull { cardId(it.id) == focusedId } ?: if (focusedId == null) model.tonight.firstOrNull() else null
        card?.let { Detail(listOf(it.kind, it.siteName, if (it.played) played else "").filter(String::isNotEmpty).joinToString(" · "), it.title, it.description) }
            ?: abouts[focusedId]
    }
    if (now != null) said[0] = now                      // only remembered: writing it starts nothing over
    val detail = now ?: said[0]

    // Everything fits a TV screen; on a smaller window the page scrolls to the row in focus.
    val sections = remember { List(6) { BringIntoViewRequester() } }
    LaunchedEffect(focusRow) {
        if (focusRow == null) return@LaunchedEffect
        // Up to the evening's shelf there is room for the whole top as well, also when written as large as it gets: the points and the
        // words about the game in focus come back with it, not only the shelf.
        if (focusRow <= 3) sections[0].bringIntoView()
        sections[focusRow].bringIntoView()
    }
    val wall = model.wall
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            Modifier
                .fillMaxSize()
                // The wall: cream at the left, warming towards the two of us's colours at the right.
                .drawBehind { drawRect(Brush.horizontalGradient(0f to WallLight, 0.8f to wall, 1f to wall)) }
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 8.dp),
        ) {
            Masthead(model, query, ok, Modifier.bringIntoViewRequester(sections[0]))
            Hero(detail, model)
            FilterRow(kinds.map { Triple(topicId(it), it, topic == it) }, ok, Modifier.bringIntoViewRequester(sections[1]))
            FilterRow(
                HomeSearch.STATUSES.map { Triple(statusId(it), stringResource(statusLabel(it)), status == it) } +
                    model.families.map { (id, name) -> Triple(siteId(id), name, site == id) },
                ok, Modifier.bringIntoViewRequester(sections[2]), gapAfter = HomeSearch.STATUSES.size,
            )
            val finding = filter.any
            // With the paw out nothing is in focus: its next press is wherever it points, and no cushion stands forward.
            val chosen = focusedId?.takeIf { tv.mode != app.couch.alhasapa.tv.InputMode.PAW }
            Column(Modifier.bringIntoViewRequester(sections[3])) {
                ShelfTitle(
                    stringResource(R.string.home_tonight),
                    (if (model.couch.isNotEmpty()) model.couch + " · " else "") + model.day + " · " + stringResource(R.string.home_progress, model.done, model.total),
                )
                if (tonight.isEmpty()) {
                    val none = if (finding) stringResource(if (more.isEmpty()) R.string.home_found_none else R.string.home_found_none_here) else stringResource(R.string.home_empty)
                    Text(none, fontSize = 18.sp, color = Palette.Ink2, modifier = Modifier.padding(horizontal = Side, vertical = 12.dp).testTag(FOUND_NONE_TAG))
                } else {
                    Shelf(tonight, tonightIds.indexOf(chosen), onPlay)
                }
            }
            if (more.isNotEmpty()) {
                Column(Modifier.bringIntoViewRequester(sections[4])) {
                    ShelfTitle(stringResource(R.string.home_more), null)
                    Shelf(more, moreIds.indexOf(chosen), onPlay)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Side).padding(top = 4.dp).bringIntoViewRequester(sections[5]),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill(ACCOUNTS_ID, stringResource(R.string.home_accounts), onAccounts)
                Pill(MORE_ID, stringResource(R.string.home_more_settings), onMore)
                Pill(SETTINGS_ID, stringResource(R.string.home_tv_settings), onSettings)
                // The paw (the mouse) with the remote alone, on the home too (2.2): on here, off here or with Back.
                val pawOn = tv?.mode == app.couch.alhasapa.tv.InputMode.PAW
                Pill(PAW_ID, stringResource(if (pawOn) R.string.home_paw_on else R.string.home_paw), { tv?.togglePaw() }, chosen = pawOn)
                Pill(INFO_ID, stringResource(R.string.tv_info_title), onInfo)
                Spacer(Modifier.width(4.dp))
                // The phone's app and this one are built together: when one of them was left behind, say which (it is easy to miss).
                val line = when {
                    phoneConnected && phoneOlder != null ->
                        if (phoneOlder.isEmpty()) stringResource(R.string.home_phone_old) else stringResource(R.string.home_phone_old_named, phoneOlder)
                    phoneConnected && phoneNewer != null -> stringResource(R.string.home_phone_newer, phoneNewer)
                    phoneConnected -> stringResource(R.string.home_phone_on)
                    else -> stringResource(R.string.home_phone_off)
                }
                Text(
                    line, fontSize = 15.sp, color = if (phoneConnected) Palette.Red else Palette.Ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (phoneConnected && (phoneOlder != null || phoneNewer != null)) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.End, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private val WallLight = Color(0xFFF9EFDF)
private val Hairline = Color(0xFFAD8B7A)

/** The top line: our logo at the right, the two of us and our pieces at the left, and a hairline under both. */
@Composable
private fun Masthead(model: HomeModel, query: String, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = Side).height(LogoHeight), verticalAlignment = Alignment.CenterVertically) {
        Picture(HomeArt.Picture.LOGO, LogoHeight, stringResource(R.string.app_name), Modifier.semantics { heading() })
        Spacer(Modifier.width(24.dp))
        // The search (2.2): a bar of its own, always there; typed on the phone, or on the TV's keyboard (⌨) when that is asked for.
        SearchBar(query, Modifier.weight(1f)) { onPick(SEARCH_ID) }
        Spacer(Modifier.width(8.dp))
        Pill(KEYBOARD_ID, stringResource(R.string.home_keyboard), { onPick(KEYBOARD_ID) }, small = true, description = stringResource(R.string.home_keyboard_desc))
        if (query.isNotEmpty()) { Spacer(Modifier.width(8.dp)); Pill(SEARCH_CLEAR_ID, stringResource(R.string.home_search_clear), { onPick(SEARCH_CLEAR_ID) }, small = true) }
        Spacer(Modifier.width(24.dp))
        HomeClock()
        Spacer(Modifier.width(28.dp))
        Person(model.pieceA, model.nameA)
        Spacer(Modifier.width(16.dp))
        Person(model.pieceB, model.nameB)
    }
    Box(Modifier.padding(horizontal = Side).padding(top = 5.dp).fillMaxWidth().height(1.dp).background(Hairline))
}

/** The time of day on the TV's home (2.1), read again when the minute changes; only this redraws. */
@Composable
private fun HomeClock() {
    val time by produceState(app.couch.alhasapa.player.Clock.now()) {
        while (true) { kotlinx.coroutines.delay(app.couch.alhasapa.player.Clock.untilNextMinute()); value = app.couch.alhasapa.player.Clock.now() }
    }
    val said = stringResource(R.string.home_clock, time)
    Text(
        time, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, letterSpacing = 0.02.em,
        modifier = Modifier.testTag(CLOCK_TAG).semantics { contentDescription = said },
    )
}

const val CLOCK_TAG = "home:clock"

@Composable
private fun Person(style: PieceStyle, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PieceIcon(style, 26.dp)
        Text(name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    }
}

/** One line of writing, given [tall] and no more: the font asks for a third over its size, air that this row needs for its words. */
private fun Modifier.line(tall: Dp) = fillMaxWidth().height(tall).wrapContentHeight(Alignment.CenterVertically, unbounded = true)

/**
 * Under the top line: at the right what the button in focus is (its kind and site, its name, a sentence about it), and at the left,
 * under the names and starting at the same margin as they do, the picture of the two of us on the couch. Between them, since 2.3, the
 * evening's points: they were a few small words over the shelf. Whatever is said beside them is whole, on two lines if it has to be.
 */
@Composable
private fun Hero(detail: Detail?, model: HomeModel) {
    // Written larger than designed (the TV's settings) there is less room beside the points: a line more, in a taller row. (The home is
    // longer than the screen then in any case, and moves to the row in focus.)
    val larger = (LocalTv.current?.uiScale ?: 1f) > 1f
    val kicker = detail?.kicker.orEmpty()
    val title = detail?.title.orEmpty()
    // The app's own buttons have no kind and no site; what they are for takes that line's room as well.
    val lines = if (!larger) 2 else if (kicker.isEmpty()) 4 else 3
    val row = PictureHeight + if (larger) 26.dp else 4.dp
    Row(Modifier.fillMaxWidth().padding(horizontal = Side).padding(top = 2.dp).height(row), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 20.dp)) {
            if (kicker.isNotEmpty()) Text(
                kicker, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink2, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Right, modifier = Modifier.line(16.dp).testTag(DETAIL_KICKER),
            )
            Text(
                title, fontSize = if (larger && title.length > 16) 18.sp else 24.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, maxLines = 1,
                overflow = TextOverflow.Ellipsis, letterSpacing = (-0.02).em, textAlign = TextAlign.Right, modifier = Modifier.line(26.dp).testTag(DETAIL_TITLE),
            )
            Text(
                detail?.summary.orEmpty(), fontSize = 15.sp, lineHeight = 18.sp, color = Palette.Ink2, maxLines = lines, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Right, modifier = Modifier.fillMaxWidth().testTag(DETAIL_SUMMARY),
            )
        }
        PointsTag(model.standing, PictureHeight + 2.dp)
        Spacer(Modifier.width(14.dp))
        Picture(HomeArt.Picture.COUPLE, PictureHeight, stringResource(R.string.home_couple, model.nameA, model.nameB), pieces = model.pieceA to model.pieceB)
    }
}

/**
 * One of the home's two pictures, [height] tall and as wide as the drawing in it. Its place is kept from the first frame; the picture
 * itself is read off the main thread and appears when it is ready (at once, when the app read it while starting: see [warmHomeArt]).
 */
@Composable
private fun Picture(
    picture: HomeArt.Picture, height: Dp, description: String, modifier: Modifier = Modifier,
    /** The two people's pieces, for a picture in their colours (1.12); null: as drawn. */
    pieces: Pair<app.couch.alhasapa.data.PieceStyle, app.couch.alhasapa.data.PieceStyle>? = null,
) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { height.roundToPx() }
    val colours = pieces?.let { it.first.colorId + "|" + it.second.colorId }
    val art by produceState(HomeArt.cached(picture), picture, colours) {
        if (value == null) value = withContext(Dispatchers.IO) { HomeArt.load(context, picture, px) }
        if (pieces != null) withContext(Dispatchers.IO) { HomeArt.tinted(context, picture, px, pieces.first, pieces.second) }?.let { value = it }
    }
    val aspect = art?.aspect ?: picture.aspect
    Canvas(modifier.height(height).width(height * aspect).semantics { contentDescription = description; role = Role.Image }) {
        val a = art ?: return@Canvas
        drawImage(a.image, srcOffset = a.bounds.topLeft, srcSize = a.bounds.size, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
    }
}

/** Reads the home's two pictures ahead of the first frame, at the size the home draws them. Call off the main thread. */
fun warmHomeArt(context: android.content.Context) {
    val density = context.resources.displayMetrics.density
    HomeArt.load(context, HomeArt.Picture.LOGO, (LogoHeight.value * density).roundToInt())
    HomeArt.load(context, HomeArt.Picture.COUPLE, (PictureHeight.value * density).roundToInt())
}

/** A shelf's name at the right and, for the evening's shelf, the day and the count at the left. */
@Composable
private fun ShelfTitle(text: String, meta: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Side).padding(top = 2.dp, bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.weight(1f))
        if (meta != null) Text(meta, fontSize = 15.sp, lineHeight = 24.sp, color = Palette.Ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * One shelf: the plank, which stays where it is, and on it the row of cushions, which moves. Only the cushions near the screen exist
 * (a lazy row: the two shelves hold some seventy games), and the row moves to the cushion in focus ([focusIndex], -1 when the focus is
 * on another row), which then stands at the row's start with a sliver of the one before it showing.
 */
@Composable
private fun Shelf(cards: List<HomeCard>, focusIndex: Int, onPlay: (String) -> Unit) {
    val state = rememberLazyListState()
    val forward = remember { Forward() }
    LaunchedEffect(focusIndex) {
        launch { forward.to(focusIndex) }
        if (focusIndex >= 0) state.animateScrollToItem(focusIndex)
    }
    Box(Modifier.fillMaxWidth().padding(bottom = 2.dp).height(ShelfHeight).drawBehind { plank() }) {
        // No keys: when a played game moves to the end of the shelf, the row stays where it is and the next game takes its place.
        LazyRow(
            state = state,
            modifier = Modifier.fillMaxSize(),
            // At the row's end there is room for the last cushion when it grows.
            contentPadding = PaddingValues(start = Side, end = Side + (CushionFit.W * (GROWN - 1f)).dp, bottom = StandsAt),
            horizontalArrangement = Arrangement.spacedBy(Between),
            verticalAlignment = Alignment.Bottom,
        ) {
            items(cards.size) { i -> Cushion(cards[i], { onPlay(cards[i].id) }) { forward.place(this, i) } }
        }
    }
}

/**
 * Which cushion of a shelf has come forward (2.4). One number walks along the shelf after the focus: at rest it is the place of the
 * cushion in focus, and on its way from one place to the next the first shrinks back by as much as the second grows, however quickly the
 * remote is pressed. All of it is done to the finished pictures of the cushions (their size and place), so nothing is composed, laid out
 * or drawn again on the way.
 */
private class Forward {
    private val at = Animatable(0f)
    private val on = Animatable(0f)

    suspend fun to(index: Int) = coroutineScope {
        if (index < 0) { on.animateTo(0f, PACE); return@coroutineScope }
        if (on.value == 0f) at.snapTo(index.toFloat()) else launch { at.animateTo(index.toFloat(), PACE) }
        on.animateTo(1f, PACE)
    }

    /** Puts the cushion [i] where it is now: grown from its foot and its right edge, and aside for the ones before it that have grown. */
    fun place(layer: GraphicsLayerScope, i: Int) = with(layer) {
        val mine = on.value * (1f - abs(i - at.value)).coerceAtLeast(0f)     // how far forward it is: 0 at its place, 1 in focus
        val before = on.value * (i - at.value).coerceIn(0f, 1f)              // and the ones before it, together
        transformOrigin = TransformOrigin(1f, 1f)
        scaleX = 1f + (GROWN - 1f) * mine; scaleY = scaleX
        translationY = (ComesForward.toPx() * mine).roundToInt().toFloat()
        // (The home is right to left: the next ones are at the left.)
        translationX = -((CushionFit.W * (GROWN - 1f)).dp.toPx() * before).roundToInt().toFloat()
    }

    private companion object { val PACE = spring<Float>(stiffness = Spring.StiffnessMedium) }
}

private val PlankTop = Color(0xFFBC8F74)
private val PlankFace = Color(0xFFEDC3A0)
private val PlankEdge = Color(0xFF947462)
private val PlankFront = Color(0xFFAB795F)
private val PlankUnder = Color(0xFF87624E)
private val PlankShadow = Color(0x3049271F)

/** The plank, across the whole width, at the foot of the shelf's box: its top face, its front edge, and a little shadow under it. */
private fun DrawScope.plank() {
    val face = 15.dp.toPx(); val lift = 4.6f.dp.toPx(); val front = 5.dp.toPx(); val line = 1.dp.toPx()
    val top = size.height - lift - face
    drawRect(Brush.verticalGradient(listOf(PlankTop, PlankFace), startY = top, endY = top + face), topLeft = Offset(0f, top), size = Size(size.width, face))
    drawRect(PlankEdge, topLeft = Offset(0f, top), size = Size(size.width, line))
    drawRect(PlankFront, topLeft = Offset(0f, size.height - front), size = Size(size.width, front))
    drawRect(PlankUnder, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
    val shadow = 4.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(PlankShadow, Color.Transparent), startY = size.height, endY = size.height + shadow), topLeft = Offset(0f, size.height), size = Size(size.width, shadow))
}

/**
 * A game, as a cushion: the same button it always was (the same id for the remote, the same press), with the drawing inside it. Its place
 * on the shelf is that of the cushion at rest; [place] puts it where it is now (see [Forward]).
 *
 * The cushion is drawn once into a picture of its own, which the box then only has to move while the shelf moves. That picture is drawn
 * as large as the cushion is about to be, in focus or out of it, so it is sharp where it comes to rest: a press of the remote draws two
 * cushions, once each, and everything on the way is their pictures growing and shrinking.
 */
@Composable
private fun Cushion(card: HomeCard, onClick: () -> Unit, place: GraphicsLayerScope.() -> Unit) {
    val tv = LocalTv.current
    val id = cardId(card.id)
    val played = stringResource(R.string.home_played)
    val fav = stringResource(R.string.home_fav)
    val fit = remember(card.title) { CushionFit.of(card.title) }
    val shape = remember(card.look.sewn) { CushionShape(CushionFit.W, CushionFit.H, card.look.sewn) }
    fun size() = if (tv?.isFocused(id) == true) GROWN else 1f
    Box(
        Modifier
            .size(CushionFit.W.dp, CushionFit.H.dp)
            .graphicsLayer { place() }
            .tvTarget(id, card.title, bring = false, paint = false, onClick = onClick)       // the shelf moves to the cushion itself (see Shelf)
            // What a screen reader is told: the whole name (a long one may be cut on the cushion), the kind of game (which the
            // cushion says with a symbol only), and that it was played. The drawing itself says nothing: it is decoration.
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = card.title + ", " + card.kind + (if (card.fav) ", $fav" else "") + if (card.played) ", $played" else ""
            }
            // The picture: room for the cushion in focus and its threads, over the cushion's place, foot on foot and right edge on right edge.
            .layout { picture, _ ->
                val around = Around.roundToPx()
                val w = (CushionFit.W * GROWN).dp.roundToPx() + 2 * around; val h = FORWARD.dp.roundToPx() + 2 * around
                val p = picture.measure(Constraints.fixed(w, h))
                val restW = CushionFit.W.dp.roundToPx(); val restH = CushionFit.H.dp.roundToPx()
                layout(restW, restH) { p.place(restW + around - w, restH + around - h) }
            }
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                transformOrigin = TransformOrigin(1f - Around.roundToPx() / size.width, 1f - Around.roundToPx() / size.height)
                scaleX = 1f / size(); scaleY = 1f / size()
            }
            .drawBehind {
                val large = size()
                val unit = density * large
                val around = Around.roundToPx()
                withTransform({
                    translate(size.width - around - CushionFit.W * unit, size.height - around - CushionFit.H * unit)
                    scale(unit, unit, pivot = Offset.Zero)
                }) {
                    with(CushionArt) {
                        if (large > 1f) threads(shape, large)
                        cushion(shape, card.look, fit, card.category, card.played, card.fav)
                    }
                }
            },
    )
}

/** The room around a cushion for the threads it wears in focus. */
private val Around = 5.dp

/** The search's bar at the top (2.2): what was typed, or how to type; a press of OK on it says how. */
@Composable
private fun SearchBar(query: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tv = LocalTv.current
    val lit = tv?.isFocused(SEARCH_ID) == true
    val label = if (query.isEmpty()) stringResource(R.string.home_search_bar) else stringResource(R.string.home_search_for, query)
    Box(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (query.isNotEmpty()) Palette.Card else Palette.Tint)
            .tvTarget(SEARCH_ID, label, onClick)
            .border(BorderStroke(1.dp, if (query.isNotEmpty()) Palette.Ink2 else Palette.Line2), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp)
            .testTag(SEARCH_BAR_TAG)
            .semantics { role = Role.Button; contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            label, fontSize = 16.sp, fontWeight = if (query.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
            color = if (lit) Palette.Cream else if (query.isEmpty()) Palette.Ink2 else Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

const val SEARCH_BAR_TAG = "home:search-bar"

/**
 * A row of filters over the shelves (2.2): [items] are (id, label, chosen); one choice at a time, and a second press lets it go. Wider
 * than the screen, the row slides along with the focus (each button brings itself into view). [gapAfter]: a little more room after
 * that many, between two kinds of filter in one row.
 */
@Composable
private fun FilterRow(items: List<Triple<String, String, Boolean>>, onPick: (String) -> Unit, modifier: Modifier = Modifier, gapAfter: Int = -1) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Side).padding(top = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, (id, label, chosen) ->
            if (i == gapAfter && i > 0) Spacer(Modifier.width(14.dp))
            Pill(id, label, { onPick(id) }, chosen = chosen, small = true)
        }
    }
}

private fun statusLabel(status: String): Int = when (status) {
    HomeSearch.LEFT -> R.string.home_status_left
    HomeSearch.FAV -> R.string.home_status_fav
    else -> R.string.home_status_old
}

/** The row of the shelf of the evening among the home's rows (search, kinds, how and where, the evening, the rest, the buttons). */
const val SHELF_ROW = 3

/** What the shelves show (2.2): a kind, a site, how we played it (see [HomeSearch.STATUSES]), and what was typed (already folded). */
data class HomeFilter(val topic: String? = null, val site: String? = null, val status: String? = null, val q: String = "") {
    val any: Boolean get() = topic != null || site != null || status != null || q.isNotEmpty()
}

const val FOUND_NONE_TAG = "home:found-none"

/** What the home's search and filters go by (2.1, 2.2): a game's name, its words, its kind and its site; no case, accents or niqqud. */
object HomeSearch {
    private val MARKS = Regex("[\\u0591-\\u05C7\\u0300-\\u036f]")

    /** How we played a game (2.2): not yet this evening, one of our favourites, not for two weeks or more. */
    const val LEFT = "left"
    const val FAV = "fav"
    const val OLD = "old"
    val STATUSES = listOf(LEFT, FAV, OLD)

    /** "A long time": this many days or more since a game was last played (or never). */
    const val OLD_DAYS = 14L

    fun fold(s: String): String = MARKS.replace(java.text.Normalizer.normalize(s.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFKD), "")

    fun matches(card: HomeCard, f: HomeFilter): Boolean =
        (f.topic == null || card.kind == f.topic) && (f.site == null || card.site == f.site) &&
            when (f.status) { LEFT -> !card.played; FAV -> card.fav; OLD -> card.old; else -> true } &&
            (f.q.isEmpty() || fold(card.title + " " + card.description + " " + card.kind + " " + card.siteName).contains(f.q))

    /** The evening each game was last played on, together or alone (2.2), by its id. */
    fun lastPlayed(state: JSONObject): Map<String, String> {
        val out = HashMap<String, String>()
        for (name in listOf("log", "solo")) {
            val days = state.optJSONObject(name) ?: continue
            for (day in days.keys()) {
                val games = days.optJSONObject(day) ?: continue
                for (id in games.keys()) if ((out[id] ?: "") < day) out[id] = day
            }
        }
        return out
    }

    /** [query] after the key [d]; null for Enter (the search is done). */
    fun typed(query: String, d: app.couch.alhasapa.tv.Delivery): String? = when (d) {
        is app.couch.alhasapa.tv.Delivery.Text -> (query + d.text).take(MAX)
        is app.couch.alhasapa.tv.Delivery.Code -> when (val k = d.keyCode) {
            in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z -> (query + ('a' + (k - android.view.KeyEvent.KEYCODE_A))).take(MAX)
            in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> (query + ('0' + (k - android.view.KeyEvent.KEYCODE_0))).take(MAX)
            android.view.KeyEvent.KEYCODE_SPACE -> (query + " ").take(MAX)
            android.view.KeyEvent.KEYCODE_DEL -> query.dropLast(1)
            android.view.KeyEvent.KEYCODE_ENTER -> null
            android.view.KeyEvent.KEYCODE_ESCAPE -> ""
            else -> query
        }
        is app.couch.alhasapa.tv.Delivery.Hold -> query
    }

    const val MAX = 30
}

@Composable
private fun Pill(id: String, label: String, onClick: () -> Unit, chosen: Boolean = false, small: Boolean = false, description: String = label) {
    val tv = LocalTv.current
    val lit = tv?.isFocused(id) == true
    Box(
        Modifier
            .heightIn(min = if (small) 30.dp else 40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (chosen) Palette.Ink else Palette.Tint)
            .tvTarget(id, label, onClick)                       // in focus it takes the red, like every button of the app
            .border(BorderStroke(1.dp, Palette.Line2), RoundedCornerShape(14.dp))
            .padding(horizontal = if (small) 16.dp else 13.dp)
            .semantics { role = Role.Button; contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = if (small) 14.sp else 16.sp, fontWeight = FontWeight.SemiBold, color = if (lit || chosen) Palette.Cream else Palette.Ink, maxLines = 1)
    }
}
