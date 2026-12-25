package app.couch.alhasapa.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.couch.alhasapa.R
import app.couch.alhasapa.scoring.Standing
import app.couch.alhasapa.ui.theme.Palette
import app.couch.alhasapa.ui.theme.PlexSansHebrew
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The evening's couch points (2.3): the largest number on the TV's home, in the row of the picture of us, on a cushion in our two colours,
 * and beside it how the evening stands against our others, with a crown and a stamp when the record is broken. The phone's home has the
 * same (`pointsHTML` in the hub), and so has the celebration of a result in a game.
 */

/** For the tests: the points and what is said beside them. */
const val POINTS_TAG = "home:points"

private val NumberColor = Color(0xFFFFF9EC)

/** How the points' cushion leans: the games' cushions stand straight on their shelves, this one lies by the couch and is no button. */
private const val LEAN = -3f

/** Where the crown sits on the home, in heights of the cushion: on its corner, and no higher than the line over the row. */
private const val CROWN_LOW = -.05f

/** And where there is room above the cushion (as on the phone). */
internal const val CROWN_HIGH = -.17f

/**
 * The points on their cushion: the number as large as the cushion lets it be, and the cushion, as those of the games, as wide as the number
 * asks for (measured against the cushion's height, so larger writing on the TV does not push it over the edge). [crowned]: the record was
 * broken; [crownAt] brings the crown down from above, 0 to 1.
 *
 * Like the cushions on the shelves it is drawn once into a picture of its own: on the TV's home the words beside it change with every
 * press of the remote, and the box would otherwise paint all of it again each time. That picture reaches further than the cushion's
 * place, by half its height on every side, for the lean and for the crown on its way down (what is outside a picture is cut).
 */
@Composable
internal fun PointsCushion(
    points: Int, crowned: Boolean, height: Dp, modifier: Modifier = Modifier,
    crownTop: Float = CROWN_LOW, crownAt: () -> Float = { 1f },
) {
    // The colours of the two of us (they follow the pieces): the fabric in the first's, its border in the second's.
    val base = Palette.Red; val trim = Palette.Pink
    val density = LocalDensity.current
    val tall = if (points < 10) .74f else if (points < 100) .66f else if (points < 1000) .54f else .42f
    val measurer = rememberTextMeasurer()
    val number = remember(points, height, density, measurer) {
        val style = TextStyle(
            color = NumberColor, fontFamily = PlexSansHebrew, fontWeight = FontWeight.Bold,
            fontSize = with(density) { (height * tall).toSp() }, letterSpacing = (-0.03).em,
        )
        measurer.measure(points.toString(), style, softWrap = false, maxLines = 1)
    }
    val width = maxOf(height, with(density) { number.size.width.toDp() } + height * .3f)
    val shape = remember(width, height) { CushionShape(width.value, height.value) }
    Box(modifier.size(width, height), contentAlignment = Alignment.Center) {
        Canvas(Modifier.requiredSize(width + height, height * 2).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val h = height.toPx()
            inset(h / 2) {
                rotate(LEAN) {
                    withTransform({ scale(this@Canvas.density, this@Canvas.density, pivot = Offset.Zero) }) {
                        with(CushionArt) { fabric(shape, base, CushionColors.crease(base), trim) }
                    }
                    // In the middle by the digits themselves: they stand on the baseline, some 0.7 of the letter's size tall.
                    drawText(number, topLeft = Offset((size.width - number.size.width) / 2f, h / 2 + tall * h * 0.35f - number.firstBaseline))
                    if (crowned) {
                        val at = crownAt()
                        withTransform({
                            translate(size.width - .25f * h, (crownTop - (1f - at) * .27f) * h)
                            rotate(14f - (1f - at) * 24f, pivot = Offset.Zero)
                        }) { with(CushionArt) { crown(Offset.Zero, .33f * h / CushionArt.CROWN_W, alpha = (at * 2f).coerceIn(0f, 1f)) } }
                    }
                }
            }
        }
    }
}

/** What is said beside the points, in the words of the phone's home (the hub's POINTS_SAY): a line, and a smaller one after it. */
internal data class PointsSaying(val text: String, val after: String?, /** Something happened this evening: the line is a stamp. */ val stamp: Boolean)

@Composable
internal fun pointsSaying(s: Standing): PointsSaying = when (s.kind) {
    Standing.Kind.NONE -> PointsSaying(stringResource(R.string.points_none), null, false)
    Standing.Kind.WAIT -> PointsSaying(stringResource(R.string.points_wait, s.best), s.bestDay?.let(::dayInWords), false)
    Standing.Kind.FIRST -> PointsSaying(stringResource(R.string.points_first), null, false)
    Standing.Kind.CHASE -> PointsSaying(toRecord(s.toRecord), null, false)
    Standing.Kind.MONTH -> PointsSaying(stringResource(R.string.points_month), toRecord(s.toRecord), true)
    Standing.Kind.TIE -> PointsSaying(stringResource(R.string.points_tie), stringResource(R.string.points_tie_more), true)
    Standing.Kind.RECORD -> PointsSaying(stringResource(R.string.points_record), stringResource(R.string.points_before, s.best), true)
}

@Composable
private fun toRecord(more: Int): String = if (more == 1) stringResource(R.string.points_to_one) else stringResource(R.string.points_to, more)

private val DAY = DateTimeFormatter.ofPattern("d 'ב'MMMM", Locale.forLanguageTag("he"))
private fun dayInWords(day: String): String? = runCatching { LocalDate.parse(day).format(DAY) }.getOrNull()

/** The points as the TV's home shows them: the cushion, [height] tall, and at its left what they are and how the record stands. */
@Composable
internal fun PointsTag(standing: Standing, height: Dp, modifier: Modifier = Modifier) {
    val saying = pointsSaying(standing)
    val chase = standing.kind == Standing.Kind.CHASE
    val best = stringResource(R.string.points_best, standing.best)
    // To a screen reader it is one thing, said in one go.
    val said = listOfNotNull(stringResource(R.string.points_said, standing.points), saying.text.trimEnd('!'), if (chase) best else saying.after).joinToString(". ")
    Row(
        modifier.testTag(POINTS_TAG).semantics(mergeDescendants = true) { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        PointsCushion(standing.points, crowned = standing.kind == Standing.Kind.RECORD, height = height)
        Column(Modifier.widthIn(min = 140.dp, max = 190.dp).width(IntrinsicSize.Max)) {
            Text(stringResource(R.string.points_label), fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink2, maxLines = 1)
            if (saying.stamp) PointsStamp(saying.text, 19.sp)
            else Text(
                saying.text, fontSize = if (saying.text.length > 17) 17.sp else 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = Palette.Ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (chase) Goal(standing)
            else saying.after?.let { Text(it, fontSize = 14.sp, lineHeight = 18.sp, color = Palette.Ink2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** The app's stamp (the hub's `.stamp`): in the first one's colour, a little crooked. */
@Composable
internal fun PointsStamp(text: String, size: TextUnit) {
    val shape = RoundedCornerShape(6.dp)
    Text(
        text, fontSize = size, lineHeight = size * 1.3f, fontWeight = FontWeight.Bold, color = Palette.Red, maxLines = 1,
        modifier = Modifier.padding(vertical = 3.dp).rotate(LEAN).background(Palette.Cream, shape).border(BorderStroke(2.dp, Palette.Red), shape).padding(horizontal = 9.dp),
    )
}

/** On the way to the record: how much of it there is, filling from the right, and the record itself under its crown. */
@Composable
private fun Goal(s: Standing) {
    val track = Palette.Tint
    val fill = Palette.Red
    Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.weight(1f).height(7.dp)) {
            val round = CornerRadius(size.height / 2)
            val part = size.width * (s.points / (s.best + 1f)).coerceIn(0f, 1f)
            drawRoundRect(track, cornerRadius = round)
            drawRoundRect(fill, topLeft = Offset(size.width - part, 0f), size = Size(part, size.height), cornerRadius = round)
        }
        Canvas(Modifier.size(20.dp, 16.dp)) { with(CushionArt) { crown(Offset.Zero, size.width / CushionArt.CROWN_W) } }
        Text("${s.best}", fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink2)
    }
}
