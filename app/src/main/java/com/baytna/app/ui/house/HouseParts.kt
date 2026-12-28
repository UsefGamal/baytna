package com.baytna.app.ui.house

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.baytna.app.ui.animatedFraction
import com.baytna.app.ui.theme.HouseColors
import com.baytna.app.ui.theme.HouseTokens

/** A round-topped opening: windows, the door and the + button are all this shape. */
fun arch(foot: Dp = 6.dp) = RoundedCornerShape(CornerSize(50), CornerSize(50), CornerSize(foot), CornerSize(foot))

/**
 * A category's window. The lamp is on inside and the shutter comes down as the limit is used: [shutter] is the part
 * used, 0 to 1. [over] closes it in red. A null [shutter] is a room without a limit, always open.
 */
@Composable
fun RoomWindow(icon: ImageVector, shutter: Float?, over: Boolean, modifier: Modifier = Modifier) {
    val down = animatedFraction(if (over) 1f else shutter ?: 0f)
    Box(
        modifier.aspectRatio(0.875f).background(HouseTokens.Trim, arch()).padding(5.dp).clip(arch(3.dp)).background(HouseTokens.Lamp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.fillMaxWidth(0.6f).aspectRatio(1f).padding(top = 4.dp), tint = HouseTokens.Ink)
        Canvas(Modifier.fillMaxSize()) { shutter(down, over) }
    }
}

private fun DrawScope.shutter(down: Float, over: Boolean) {
    val h = size.height * down
    if (h <= 0f) return
    drawRect(if (over) HouseTokens.Red else HouseTokens.Shutter, size = Size(size.width, h))
    val step = 7.dp.toPx()
    var y = h - 9.dp.toPx()
    while (y > 0f) {
        drawRect(if (over) HouseTokens.RedSlat else HouseTokens.ShutterSlat, Offset(0f, y), Size(size.width, 2.dp.toPx()))
        y -= step
    }
    drawRect(HouseTokens.Ink, Offset(0f, h - 3.dp.toPx()), Size(size.width, 3.dp.toPx()))
}

/** A window to choose: shut with its icon on the shutter, or lit when [selected], by default with a dark [frame]. */
@Composable
fun PickWindow(icon: ImageVector, selected: Boolean, modifier: Modifier = Modifier, frame: Color = if (selected) HouseTokens.Ink else HouseTokens.Trim) {
    Box(
        modifier.aspectRatio(0.875f).background(frame, arch()).padding(4.dp).clip(arch(3.dp))
            .background(if (selected) HouseTokens.Lamp else HouseTokens.Shutter),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.fillMaxWidth(0.62f).aspectRatio(1f).padding(top = 3.dp), tint = if (selected) HouseTokens.Ink else HouseTokens.Paper)
    }
}

/** A small lit window with an entry's icon, at the start of its row. */
@Composable
fun LitIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier.size(42.dp, 48.dp).background(HouseTokens.Lamp, arch(5.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.padding(top = 3.dp).size(25.dp), tint = HouseTokens.Ink)
    }
}

/** Shirts for the portraits; the letter on each keeps 4.5:1. */
private val Shirts = listOf(HouseTokens.Shutter, HouseTokens.Red, Color(0xFF4A3B8F), Color(0xFF8A5200))

/**
 * A member at a lit window, wearing their first letter. The figure is the same for everyone, because the app does not
 * know what anyone looks like; only the shirt's color changes.
 */
@Composable
fun PortraitWindow(name: String, index: Int, modifier: Modifier = Modifier) {
    val shirt = Shirts[index % Shirts.size]
    BoxWithConstraints(
        modifier.aspectRatio(0.875f).background(HouseTokens.Trim, arch()).padding(4.dp).clip(arch(3.dp)).background(HouseTokens.Lamp).drawBehind {
            val w = size.width
            drawRoundRect(shirt, Offset(w * 0.12f, size.height * 0.56f), Size(w * 0.76f, size.height), CornerRadius(w * 0.3f))
            drawCircle(shirt, w * 0.205f, Offset(w / 2, size.height * 0.36f))
        },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val letter = with(LocalDensity.current) { (maxWidth * 0.26f).toSp() }
        Text(name.trim().take(1).uppercase(), Modifier.padding(bottom = 4.dp), color = HouseTokens.Paper, fontSize = letter, lineHeight = letter * 1.2f, fontWeight = FontWeight.Bold)
    }
}

/** An unbuilt window: a dashed outline with a plain icon, for an action beside the rooms. */
@Composable
fun EmptyWindow(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) {
    val shape = arch()
    Box(
        modifier.aspectRatio(0.875f).clip(shape).drawBehind {
            val stroke = 3.dp.toPx()
            val outline: Outline = shape.createOutline(Size(size.width - stroke, size.height - stroke), layoutDirection, this)
            drawContext.transform.translate(stroke / 2, stroke / 2)
            drawOutline(outline, HouseTokens.Trim, style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
            drawContext.transform.translate(-stroke / 2, -stroke / 2)
        },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.fillMaxWidth(0.36f).aspectRatio(1f), tint = tint) }
}

/** The front door, lit from inside at night. */
@Composable
fun FrontDoor(colors: HouseColors, modifier: Modifier = Modifier) {
    val shape = arch(0.dp)
    Box(modifier.border(5.dp, HouseTokens.Trim, shape).padding(4.dp).background(colors.door, shape))
}

/** How much of the header's height the roof takes; the header's text stays above it. */
val RoofHeight = 62.dp

/**
 * The sky with a few rooftops of the city behind, and the roof of the house along the bottom: parapet, washing line,
 * water tank and dish. Mirrored in Arabic, so the text side always stays clear.
 */
@Composable
fun SkyAndRoof(colors: HouseColors, night: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (layoutDirection == LayoutDirection.Rtl) scale(-1f, 1f) { skyAndRoof(colors, night) } else skyAndRoof(colors, night)
    }
}

private fun DrawScope.skyAndRoof(c: HouseColors, night: Boolean) {
    val w = size.width
    val b = size.height
    fun d(v: Int) = v.dp.toPx()
    fun box(color: Color, x: Float, up: Int, width: Float, height: Int, radius: Int = 0) =
        drawRoundRect(color, Offset(x, b - d(up)), Size(width, d(height)), CornerRadius(d(radius)))

    val sun = Offset(w - d(64), b - d(142))
    drawCircle(c.sun, d(36), sun)
    if (night) drawCircle(c.sky, d(31), sun + Offset(-d(15), -d(9)))
    // The city.
    box(c.skyline, 0f, 48, w, 48)
    box(c.skyline, 0f, 62, d(92), 62)
    box(c.skyline, w * 0.52f, 78, d(54), 78)
    box(c.skyline, w - d(80), 108, d(18), 108)
    drawPath(Path().apply { moveTo(w - d(82), b - d(108)); lineTo(w - d(71), b - d(128)); lineTo(w - d(60), b - d(108)); close() }, c.skyline)
    // Washing line.
    val left = d(46); val right = d(146)
    listOf(left, right).forEach { drawRect(HouseTokens.Ink, Offset(it, b - d(58)), Size(d(2), d(24))) }
    drawPath(Path().apply { moveTo(left, b - d(57)); quadraticTo((left + right) / 2, b - d(50), right + d(2), b - d(57)) }, HouseTokens.Ink, style = Stroke(d(2)))
    box(HouseTokens.Red, d(58), 54, d(19), 18, 2)
    box(HouseTokens.Trim, d(87), 52, d(21), 14, 3)
    box(HouseTokens.ShutterSlat, d(118), 54, d(16), 18, 2)
    // Water tank.
    val tank = w - d(152)
    listOf(d(5), d(31)).forEach { drawRect(HouseTokens.Ink, Offset(tank + it, b - d(46)), Size(d(3), d(12))) }
    box(HouseTokens.Trim, tank, 78, d(39), 33, 4)
    box(HouseTokens.TrimHighest, tank, 68, d(39), 3)
    // Dish.
    val dish = Offset(w - d(74), b - d(54))
    drawLine(HouseTokens.Ink, dish, Offset(dish.x - d(4), b - d(34)), d(3))
    rotate(35f, dish) { drawArc(HouseTokens.Trim, 0f, 180f, true, Offset(dish.x - d(17), dish.y - d(17)), Size(d(34), d(34))) }
    // Parapet and cornice.
    drawRect(c.wall, Offset(d(26), b - d(36)), Size(w - d(52), d(26)))
    val hole = d(13); val gap = d(31)
    val count = ((w - d(52) - hole) / gap).toInt()
    val start = (w - (count - 1) * gap - hole) / 2
    repeat(count) { i ->
        val x = start + i * gap
        drawPath(Path().apply {
            moveTo(x, b - d(14)); lineTo(x, b - d(24)); arcTo(androidx.compose.ui.geometry.Rect(x, b - d(30), x + hole, b - d(30) + hole), 180f, 180f, false)
            lineTo(x + hole, b - d(14)); close()
        }, c.skyline)
    }
    drawRect(HouseTokens.Trim, Offset(d(10), b - d(11)), Size(w - d(20), d(11)))
}
