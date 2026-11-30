package app.couch.alhasapa.player

import androidx.compose.foundation.Image
import app.couch.alhasapa.tv.InputMode
import app.couch.alhasapa.tv.DockGroup
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.couch.alhasapa.R
import app.couch.alhasapa.tv.DockButton
import app.couch.alhasapa.tv.InfoButton
import app.couch.alhasapa.tv.ShapeIcon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import app.couch.alhasapa.tv.KeyboardButton
import app.couch.alhasapa.tv.PawButton
import app.couch.alhasapa.tv.TvController
import app.couch.alhasapa.ui.PieceIcon
import app.couch.alhasapa.ui.theme.Palette

/**
 * The game's frame on a TV, in the dock at the left edge: the time of day with the logo, the evening's score and the two of us; then the
 * game's controls in two groups (2.2), one open at a time and kept open from game to game:
 *  - "תצוגה", how the game is shown: zoom, phone-shaped or wide, the slim frame, and putting the frame away;
 *  - "שליטה", how it is played: the paw (a mouse) or the remote's own navigation, the keyboard, and the cursor's settings;
 * then the menu, back and the information; and the result and "we played", in words. The game keeps the whole middle. Narrow ("slim")
 * it keeps only the controls, as icons, each group's under its own.
 */
@Composable
fun ColumnScope.PlayerTvDock(slim: Boolean, tv: TvController, data: ChromeData, actions: ChromeActions) {
    val lit = Palette.Cream
    val ink = Palette.Ink
    // Slim, a little shorter: with "תצוגה" open its ten buttons still fit a TV's height.
    val h = if (slim) 46.dp else 52.dp
    if (!slim) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(44.dp))
            // The time of day, read again here when the minute changes: only these few characters are drawn again, not the game's screen.
            val clock by produceState(Clock.now()) { while (true) { delay(Clock.untilNextMinute()); value = Clock.now() } }
            val said = stringResource(R.string.clock_desc, clock)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(clock, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.semantics { contentDescription = said })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val d = stringResource(R.string.panel_progress_full, data.info.done, data.info.total)
            Text("${data.info.done}/${data.info.total}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Palette.Red, modifier = Modifier.semantics { contentDescription = d })
            Text(stringResource(R.string.panel_points_short, data.info.points), fontSize = 20.sp, color = ink)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((style, name, mine) in listOf(Triple(data.info.pieceA, data.info.nameA, "a"), Triple(data.info.pieceB, data.info.nameB, "b"))) {
                val playing = data.info.who == mine
                PieceIcon(
                    style, 34.dp,
                    Modifier.then(if (playing) Modifier.border(2.dp, ink, CircleShape).clip(CircleShape) else Modifier),
                    label = if (playing) "$name, ${stringResource(R.string.panel_playing)}" else name,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
    }

    // The two groups: side by side in the full frame, with the open one's controls under both; one under the other when slim.
    val open = tv.dockGroup
    if (slim) {
        GroupTab(DockGroup.DISPLAY, tv, true, Modifier.width(64.dp), h)
        if (open == DockGroup.DISPLAY) DisplayControls(true, tv, data, actions, h)
        GroupTab(DockGroup.CONTROL, tv, true, Modifier.width(64.dp), h)
        if (open == DockGroup.CONTROL) PlayControls(true, tv, h)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GroupTab(DockGroup.DISPLAY, tv, false, Modifier.weight(1f), h)
            GroupTab(DockGroup.CONTROL, tv, false, Modifier.weight(1f), h)
        }
        if (open != null) Column(
            Modifier.fillMaxWidth().border(1.dp, Palette.Line2, RoundedCornerShape(18.dp)).padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { if (open == DockGroup.DISPLAY) DisplayControls(false, tv, data, actions, h) else PlayControls(false, tv, h) }
    }

    // The menu, back, and the information (what to photograph when something does not work).
    val menu = stringResource(R.string.menu_open)
    val back = stringResource(R.string.player_back)
    val menuButton = @Composable { DockButton(menu, if (slim) Modifier.width(64.dp) else Modifier.weight(1f), height = h, onClick = actions.onMenu) { l -> Text("☰", fontSize = 28.sp, color = if (l) lit else ink) } }
    val backButton = @Composable { DockButton(back, if (slim) Modifier.width(64.dp) else Modifier.weight(1f), height = h, onClick = actions.onBack) { l -> Text("↩", fontSize = 28.sp, color = if (l) lit else ink) } }
    if (slim) { menuButton(); backButton(); InfoButton(tv, height = h) } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        menuButton(); backButton(); InfoButton(tv, Modifier.weight(1f), height = h)
    }

    // The result and "we played", with words (the two things a person does at the end of a game).
    if (!slim) {
        actions.onResult?.let { onResult ->
            // When the game's end screen is up it says so, and the focus comes to it (see ResultWatch): one OK saves the result.
            val label = stringResource(if (data.resultReady) R.string.result_save_now else R.string.player_result)
            DockButton(label, Modifier.fillMaxWidth(), id = RESULT_ID, calling = data.resultReady, onClick = onResult) { l ->
                Text(label, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (l) lit else ink)
            }
        }
        if (data.showPlayed) {
            val label = stringResource(R.string.player_played)
            DockButton(
                if (data.played) "✓ $label" else label, Modifier.fillMaxWidth(), selected = data.played, onClick = actions.onTogglePlayed,
            ) { l -> Text(if (data.played) "✓ $label" else label, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (l || data.played) lit else ink) }
        }
    }
}

/** A group's button: its symbol and (in the full frame) its word, dark while its controls are open. */
@Composable
private fun GroupTab(group: DockGroup, tv: TvController, slim: Boolean, modifier: Modifier, height: Dp) {
    val open = tv.dockGroup == group
    val display = group == DockGroup.DISPLAY
    val word = stringResource(if (display) R.string.dock_display else R.string.dock_control)
    val desc = stringResource(if (display) R.string.dock_display_desc else R.string.dock_control_desc)
    DockButton(desc, modifier, selected = open, height = if (slim) height else 58.dp, onClick = { tv.toggleDockGroup(group) }) { lit ->
        val color = if (lit || open) Palette.Cream else Palette.Ink
        if (slim) { if (display) ScreenIcon(color) else RemoteIcon(color) } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (display) ScreenIcon(color, 22.dp) else RemoteIcon(color, 22.dp)
                Text(word + if (open) " ▴" else " ▾", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
            }
        }
    }
}

/** How the game is shown: zoom, phone-shaped or wide, the slim (or full) frame, and putting the frame away. */
@Composable
private fun DisplayControls(slim: Boolean, tv: TvController, data: ChromeData, actions: ChromeActions, h: Dp) {
    val lit = Palette.Cream
    val ink = Palette.Ink
    val one = Modifier.width(64.dp)
    if (data.zoom != null) {
        val out = stringResource(R.string.display_zoom_out)
        val inn = stringResource(R.string.display_zoom_in)
        if (slim) {
            DockButton(inn, one, height = h, onClick = { actions.onZoom(+1) }) { l -> Text("+", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = if (l) lit else ink) }
            DockButton(out, one, height = h, onClick = { actions.onZoom(-1) }) { l -> Text("−", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = if (l) lit else ink) }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DockButton(out, Modifier.weight(1f), onClick = { actions.onZoom(-1) }) { l -> Text("−", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = if (l) lit else ink) }
                Text(stringResource(R.string.display_zoom_value, data.zoom), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ink)
                DockButton(inn, Modifier.weight(1f), onClick = { actions.onZoom(+1) }) { l -> Text("+", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = if (l) lit else ink) }
            }
        }
    }
    val mode = stringResource(R.string.bar_mode_desc)
    val frame = stringResource(if (slim) R.string.tv_frame_full else R.string.tv_frame_slim)
    val hide = stringResource(R.string.tv_frame_hide)
    val buttons: @Composable (Modifier) -> Unit = { m ->
        if (data.zoom != null) DockButton(mode, m, height = h, onClick = actions.onToggleMode) { l -> ShapeIcon(portrait = data.portrait, color = if (l) lit else ink) }
        DockButton(frame, m, height = h, onClick = { tv.toggleSlim() }) { l -> Text(if (slim) "◧" else "▣", fontSize = 28.sp, color = if (l) lit else ink) }
        DockButton(hide, m, height = h, onClick = actions.onHideFrame) { l -> CornersIcon(if (l) lit else ink) }
    }
    if (slim) buttons(one) else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { buttons(Modifier.weight(1f)) }
}

/** How the game is played: the paw (a mouse) or the remote's own navigation (one of the two), the keyboard, the cursor's settings. */
@Composable
private fun PlayControls(slim: Boolean, tv: TvController, h: Dp) {
    val one = Modifier.width(64.dp)
    val settings = stringResource(R.string.tv_cursor_settings)
    val settingsButton = @Composable { m: Modifier ->
        DockButton(settings, m, height = h, onClick = { tv.openPanel(app.couch.alhasapa.tv.TvPanel.SETTINGS) }) { l -> SlidersIcon(if (l) Palette.Cream else Palette.Ink) }
    }
    if (slim) {
        PawButton(tv, one, height = h); NavButton(tv, one, h); KeyboardButton(tv, one, height = h); settingsButton(one)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { PawButton(tv, Modifier.weight(1f), height = h); NavButton(tv, Modifier.weight(1f), h) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { KeyboardButton(tv, Modifier.weight(1f), height = h); settingsButton(Modifier.weight(1f)) }
    }
}

/** The remote's own navigation, from button to button with no cursor: dark while it is the way (the paw's other side). */
@Composable
private fun NavButton(tv: TvController, modifier: Modifier, height: Dp) {
    val nav = tv.mode == InputMode.NAV
    DockButton(stringResource(R.string.tv_nav_choose), modifier, selected = nav, height = height, onClick = { if (!nav) tv.togglePaw() }) { lit ->
        DpadIcon(if (lit || nav) Palette.Cream else Palette.Ink)
    }
}

/** A screen on its stand: "how it is shown". Drawn, so it never shows as a missing letter. */
@Composable
private fun ScreenIcon(color: Color, size: Dp = 28.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension; val w = s * 0.09f
        drawRoundRect(color, topLeft = Offset(s * 0.06f, s * 0.14f), size = Size(s * 0.88f, s * 0.58f), cornerRadius = CornerRadius(s * 0.08f), style = Stroke(w))
        drawLine(color, Offset(s * 0.5f, s * 0.72f), Offset(s * 0.5f, s * 0.86f), strokeWidth = w)
        drawLine(color, Offset(s * 0.3f, s * 0.88f), Offset(s * 0.7f, s * 0.88f), strokeWidth = w)
    }
}

/** A remote control: "how it is played". */
@Composable
private fun RemoteIcon(color: Color, size: Dp = 28.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension; val w = s * 0.09f
        drawRoundRect(color, topLeft = Offset(s * 0.3f, s * 0.04f), size = Size(s * 0.4f, s * 0.92f), cornerRadius = CornerRadius(s * 0.16f), style = Stroke(w))
        drawCircle(color, radius = s * 0.1f, center = Offset(s * 0.5f, s * 0.3f), style = Stroke(w * 0.9f))
        drawCircle(color, radius = s * 0.045f, center = Offset(s * 0.5f, s * 0.58f))
        drawCircle(color, radius = s * 0.045f, center = Offset(s * 0.5f, s * 0.76f))
    }
}

/** The remote's four arrows around its OK: "from button to button". */
@Composable
private fun DpadIcon(color: Color, size: Dp = 28.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension; val c = s / 2f; val a = s * 0.16f
        drawCircle(color, radius = s * 0.12f, center = Offset(c, c))
        for ((dx, dy) in listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f)) {
            val tip = Offset(c + dx * s * 0.47f, c + dy * s * 0.47f)
            val base = Offset(c + dx * s * 0.26f, c + dy * s * 0.26f)
            val p = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x + dy * a, base.y + dx * a)
                lineTo(base.x - dy * a, base.y - dx * a)
                close()
            }
            drawPath(p, color)
        }
    }
}

/** The four corners of a screen: "the whole screen for the game". Drawn, so it never shows as a missing letter. */
@Composable
private fun CornersIcon(color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
        val s = size.minDimension; val a = s * 0.34f; val w = s * 0.11f
        for ((x, y) in listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)) {
            val cx = x * s; val cy = y * s; val dx = if (x == 0f) 1f else -1f; val dy = if (y == 0f) 1f else -1f
            drawLine(color, androidx.compose.ui.geometry.Offset(cx, cy + dy * w / 2), androidx.compose.ui.geometry.Offset(cx + dx * a, cy + dy * w / 2), strokeWidth = w)
            drawLine(color, androidx.compose.ui.geometry.Offset(cx + dx * w / 2, cy), androidx.compose.ui.geometry.Offset(cx + dx * w / 2, cy + dy * a), strokeWidth = w)
        }
    }
}

/** Three sliders: "settings". */
@Composable
private fun SlidersIcon(color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
        val s = size.minDimension; val w = s * 0.09f
        for ((i, k) in listOf(0.3f, 0.7f, 0.45f).withIndex()) {
            val y = s * (0.2f + i * 0.3f)
            drawLine(color, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(s, y), strokeWidth = w)
            drawCircle(color, radius = s * 0.13f, center = androidx.compose.ui.geometry.Offset(s * k, y))
        }
    }
}
