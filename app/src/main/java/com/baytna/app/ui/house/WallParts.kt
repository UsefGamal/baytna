package com.baytna.app.ui.house

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.theme.HouseColors
import com.baytna.app.ui.theme.HouseNight
import com.baytna.app.ui.theme.HouseTokens
import com.baytna.app.ui.theme.LocalHouseColors

private val SceneHeight = 196.dp
private val WallTop = 117.dp
private val CatWidth = 60.dp

/** Where the door's own piece of wall starts, from the end edge. */
private val DoorStep = 58.dp

/**
 * Mishmish on the wall that leads to the month's last day. [today] and [end] are parts of the month from 0 to 1; the wall
 * stops at [end], and null means it reaches the door. Decorative: the words below it say the same.
 */
@Composable
fun WallScene(today: Float, end: Float?, speech: String?, todayLabel: String, endLabel: String?, endColor: Color, lastLabel: String, modifier: Modifier = Modifier) {
    val colors = LocalHouseColors.current
    val walked = animatedFraction(today)
    BoxWithConstraints(modifier.fillMaxWidth().height(SceneHeight).clip(RoundedCornerShape(18.dp)).background(colors.sky).clearAndSetSemantics {}) {
        val width = maxWidth
        fun x(part: Float): Dp = 16.dp + (width - 42.dp) * part
        // The wall always holds the cat, and always leaves a gap to see when it stops early.
        val wallEnd = end?.let { x(it).coerceIn(CatWidth, width - DoorStep - 22.dp) }
        val cat = (x(walked) - CatWidth / 2).coerceIn(0.dp, (wallEnd ?: (width - DoorStep)) - CatWidth + 6.dp)
        Canvas(Modifier.fillMaxSize()) { mirrored { wallScene(colors, colors === HouseNight, wallEnd?.toPx()) } }
        Mishmish(if (end == null) CatMood.HAPPY else CatMood.LOOKING, Modifier.offset(x = cat, y = WallTop - 64.dp).width(CatWidth))
        if (speech != null) {
            // Beside the head, on the side with more room.
            val after = cat + CatWidth / 2 < width / 2
            Box(if (after) Modifier.offset(x = cat + CatWidth - 4.dp, y = 16.dp) else Modifier.width(cat + 4.dp).offset(y = 16.dp), contentAlignment = Alignment.TopEnd) {
                Pill(speech, HouseTokens.Ink, MaterialTheme.typography.titleSmall, if (after) RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp) else RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp))
            }
        }
        DayLabels(
            listOf(x(today) to todayLabel, (wallEnd ?: 0.dp) to endLabel, (width - 28.dp) to lastLabel),
            listOf(HouseTokens.Ink, endColor, HouseTokens.Ink),
            Modifier.offset(y = WallTop + 23.dp),
        )
    }
}

/** Day names along the wall. The day the money ends always shows; the others give way when they would touch it. */
@Composable
private fun DayLabels(days: List<Pair<Dp, String?>>, colors: List<Color>, modifier: Modifier) {
    val shown = days.withIndex().filter { it.value.second != null }
    Layout(
        content = { shown.forEach { (i, d) -> Pill(d.second!!, colors[i], MaterialTheme.typography.labelMedium, RoundedCornerShape(7.dp)) } },
        modifier = modifier.fillMaxWidth(),
    ) { parts, limits ->
        val placed = parts.map { it.measure(limits.copy(minWidth = 0, minHeight = 0)) }
        val starts = placed.mapIndexed { i, p ->
            (shown[i].value.first.roundToPx() - p.width / 2).coerceIn(4.dp.roundToPx(), (limits.maxWidth - p.width - 4.dp.roundToPx()).coerceAtLeast(4.dp.roundToPx()))
        }
        // In order of importance: the end of the money, the end of the month, today (the cat stands there anyway).
        val order = placed.indices.sortedBy { when (shown[it].index) { 1 -> 0; 2 -> 1; else -> 2 } }
        val kept = mutableListOf<Int>()
        order.forEach { i -> if (kept.none { k -> starts[i] < starts[k] + placed[k].width + 4.dp.roundToPx() && starts[k] < starts[i] + placed[i].width + 4.dp.roundToPx() }) kept += i }
        layout(limits.maxWidth, placed.maxOfOrNull { it.height } ?: 0) { kept.forEach { placed[it].placeRelative(starts[it], 0) } }
    }
}

@Composable
private fun Pill(text: String, color: Color, style: androidx.compose.ui.text.TextStyle, shape: RoundedCornerShape) {
    Text(text, Modifier.background(HouseTokens.Trim, shape).padding(horizontal = 9.dp, vertical = 3.dp), color = color, style = style,
        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
}

/** Drawn for reading from the left; flipped for Arabic. */
private fun DrawScope.mirrored(draw: DrawScope.() -> Unit) = scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) { draw() }

private fun DrawScope.wallScene(c: HouseColors, night: Boolean, end: Float?) {
    fun d(v: Int) = v.dp.toPx()
    fun box(color: Color, x: Float, y: Int, width: Float, height: Int, radius: Int = 0) =
        drawRoundRect(color, Offset(x, d(y)), Size(width, d(height)), CornerRadius(d(radius)))
    val w = size.width
    drawCircle(c.sun, d(19), Offset(d(40), d(38)))
    if (night) drawCircle(c.sky, d(16), Offset(d(48), d(33)))
    box(c.skyline, 0f, 92, w, 104)
    box(c.skyline, d(40), 72, d(38), 24)
    box(c.skyline, d(120), 80, d(30), 24)
    box(c.street, 0f, 182, w, 14)

    val step = w - DoorStep.toPx()
    if (end == null) {
        box(c.wall, 0f, 124, w, 58)
        bricks(c.ground, w)
        box(HouseTokens.Trim, 0f, 117, w, 11, 3)
    } else {
        drawPath(Path().apply {
            moveTo(0f, d(126)); lineTo(end, d(126)); lineTo(end - d(7), d(142)); lineTo(end + d(1), d(154)); lineTo(end - d(8), d(168)); lineTo(end - d(2), d(182)); lineTo(0f, d(182)); close()
        }, c.wall)
        bricks(c.ground, end - d(8))
        box(HouseTokens.Trim, 0f, 117, end + d(4), 11, 3)
        drawLine(c.onSky, Offset(end + d(10), d(122)), Offset(step - d(5), d(122)), d(2), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(d(3), d(6))))
        box(c.wall, step + d(2), 124, w - step, 58)
        box(HouseTokens.Trim, step - d(2), 117, w - step + d(4), 11, 3)
    }
    // The door, at the month's last day.
    val x = w - d(50)
    drawPath(doorway(x, d(54), d(117), d(42)), HouseTokens.Trim)
    drawPath(doorway(x + d(5), d(59), d(117), d(32)), c.door)
    drawCircle(if (night) HouseTokens.Ink else HouseTokens.Lamp, d(2), Offset(x + d(31), d(94)))
}

private fun doorway(x: Float, top: Float, bottom: Float, width: Float) = Path().apply {
    moveTo(x, bottom); lineTo(x, top + width / 2)
    arcTo(androidx.compose.ui.geometry.Rect(x, top, x + width, top + width), 180f, 180f, false)
    lineTo(x + width, bottom); close()
}

private fun DrawScope.bricks(color: Color, until: Float) {
    fun d(v: Int) = v.dp.toPx()
    listOf(136, 151, 166).forEachIndexed { row, y ->
        var x = d(6 + row % 2 * 16)
        while (x + d(24) < until) {
            drawRoundRect(color, Offset(x, d(y)), Size(d(24), d(9)), CornerRadius(d(2)))
            x += d(38)
        }
    }
}

/** Where the mark of the safe amount stands on every [WalkLine], so lines can be compared at a glance. */
private const val SAFE_MARK = 0.4f

/**
 * Mishmish's head walking along a limit's line. The mark is the amount a day to keep to and the head is at what is really
 * spent a day: [ratio] is the second over the first, null for a limit that is used up. Decorative, like [WallScene].
 */
@Composable
fun WalkLine(ratio: Float?, tooFast: Boolean, modifier: Modifier = Modifier) {
    val target = when {
        ratio == null -> 1f
        // Never on the wrong side of the mark because of rounding.
        tooFast -> (ratio * SAFE_MARK).coerceIn(SAFE_MARK + 0.02f, 0.98f)
        else -> (ratio * SAFE_MARK).coerceIn(0f, SAFE_MARK)
    }
    val walked = animatedFraction(target)
    val safe = if (LocalHouseColors.current === HouseNight) HouseTokens.ShutterSlat else HouseTokens.Shutter
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val mark = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(modifier.fillMaxWidth().height(42.dp).clearAndSetSemantics {}) {
        val head = 38.dp
        Canvas(Modifier.fillMaxSize()) {
            mirrored {
                val top = 27.dp.toPx()
                val thick = 9.dp.toPx()
                fun bar(color: Color, part: Float) = drawRoundRect(color, Offset(0f, top), Size(size.width * part, thick), CornerRadius(thick / 2))
                bar(track, 1f)
                bar(if (ratio == null) HouseTokens.Red else if (tooFast) HouseTokens.Amber else safe, walked)
                if (ratio != null) {
                    if (tooFast) bar(safe, minOf(walked, SAFE_MARK))
                    drawRoundRect(mark, Offset(size.width * SAFE_MARK - 1.5.dp.toPx(), 22.dp.toPx()), Size(3.dp.toPx(), 19.dp.toPx()), CornerRadius(2.dp.toPx()))
                }
            }
        }
        MishmishHead(if (ratio != null && !tooFast) CatMood.HAPPY else CatMood.LOOKING, Modifier.offset(x = (maxWidth * walked - head * 0.6f).coerceIn(0.dp, maxWidth - head)).width(head))
    }
}
