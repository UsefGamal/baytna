package com.baytna.app.ui.house

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.baytna.app.ui.theme.HouseColors
import com.baytna.app.ui.theme.HouseTokens

private val Leaf = Color(0xFF1E6B3A)
private val LeafLight = Color(0xFF4FA860)

/** Rooftops against the evening sun down to [ground], then the sill, then the wall that holds the goals' names. */
fun DrawScope.roofView(c: HouseColors, ground: Float, sill: Float) {
    val w = size.width
    fun d(v: Int) = v.dp.toPx()
    drawCircle(c.duskSun, d(46), Offset(w * 0.8f, ground - d(118)))
    val step = w / 9
    val tops = listOf(58, 82, 34, 92, 46, 72, 38, 66, 50)
    tops.forEachIndexed { i, h -> drawRect(c.duskline, Offset(i * step, ground - d(h)), Size(step + 1f, d(h))) }
    // One minaret.
    drawRect(c.duskline, Offset(step * 3.3f, ground - d(120)), Size(d(14), d(120)))
    drawPath(Path().apply {
        moveTo(step * 3.3f - d(2), ground - d(120)); lineTo(step * 3.3f + d(7), ground - d(138)); lineTo(step * 3.3f + d(16), ground - d(120)); close()
    }, c.duskline)
    drawRect(HouseTokens.Trim, Offset(0f, ground), Size(w, sill))
    drawRect(c.wall, Offset(0f, ground + sill), Size(w, size.height - ground - sill))
}

/** A potted plant in the middle of the canvas, [grown] from 0 to 1. A reached goal is in [flower]. */
fun DrawScope.plant(grown: Float, pot: Color, flower: Boolean) {
    val u = 1.dp.toPx() * 0.92f
    val x = size.width / 2
    val rim = size.height - 46 * u
    val full = (rim - 40 * u)
    val stem = 8 * u + full * grown.coerceIn(0f, 1f)
    drawLine(Leaf, Offset(x, rim + 4 * u), Offset(x, rim - stem), 6 * u, StrokeCap.Round)
    // More leaves as it grows; the top two are always there.
    val pairs = when { stem > 78 * u -> 3; stem > 34 * u -> 2; else -> 1 }
    val young = if (grown < 0.08f) 0.6f else 1f
    repeat(pairs) { i ->
        val at = rim - stem * (1f - i / pairs.toFloat())
        leaf(x, at + 4 * u, u * young, right = true, LeafLight)
        leaf(x, at + 14 * u.coerceAtMost(stem / 14), u * young, right = false, Leaf)
    }
    if (flower) {
        val top = Offset(x, rim - stem - 2 * u)
        listOf(Offset(0f, -9f), Offset(8.5f, -2.8f), Offset(5.3f, 7.3f), Offset(-5.3f, 7.3f), Offset(-8.5f, -2.8f)).forEach {
            drawCircle(HouseTokens.Lamp, 7.5f * u, top + it * u)
        }
        drawCircle(HouseTokens.Red, 5.5f * u, top)
    }
    drawPath(potPath(x, rim, u), pot)
    drawPath(Path().apply { moveTo(x + 6 * u, rim); lineTo(x + 28 * u, rim); lineTo(x + 20 * u, size.height); lineTo(x + 6 * u, size.height); close() }, HouseTokens.Ink, alpha = 0.14f)
    drawRoundRect(HouseTokens.Trim, Offset(x - 32 * u, rim - 6 * u), Size(64 * u, 12 * u), CornerRadius(3 * u))
}

private fun DrawScope.leaf(x: Float, y: Float, u: Float, right: Boolean, color: Color) {
    val s = if (right) u else -u
    drawPath(Path().apply {
        moveTo(x, y)
        quadraticTo(x + 34 * s, y - 6 * u, x + 40 * s, y - 32 * u)
        quadraticTo(x + 4 * s, y - 32 * u, x, y)
        close()
    }, color)
}

private fun DrawScope.potPath(x: Float, rim: Float, u: Float) = Path().apply {
    moveTo(x - 28 * u, rim); lineTo(x + 28 * u, rim); lineTo(x + 20 * u, size.height); lineTo(x - 20 * u, size.height); close()
}

/** A pot still to be planted: a dashed outline with a plus. */
fun DrawScope.emptyPot() {
    val u = 1.dp.toPx() * 0.92f
    val x = size.width / 2
    val rim = size.height - 46 * u
    val line = Stroke(3 * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * u, 5 * u)))
    drawPath(Path().apply {
        moveTo(x - 32 * u, rim - 6 * u); lineTo(x + 32 * u, rim - 6 * u); lineTo(x + 20 * u, size.height - 2 * u); lineTo(x - 20 * u, size.height - 2 * u); close()
    }, HouseTokens.Trim, style = line)
    drawLine(HouseTokens.Trim, Offset(x - 8 * u, rim + 18 * u), Offset(x + 8 * u, rim + 18 * u), 3.5f * u, StrokeCap.Round)
    drawLine(HouseTokens.Trim, Offset(x, rim + 10 * u), Offset(x, rim + 26 * u), 3.5f * u, StrokeCap.Round)
}
