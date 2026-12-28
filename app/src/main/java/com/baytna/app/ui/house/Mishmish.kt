package com.baytna.app.ui.house

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import com.baytna.app.ui.rememberReduceMotion
import com.baytna.app.ui.theme.CatTokens
import com.baytna.app.ui.theme.HouseTokens
import kotlinx.coroutines.delay

/** What Mishmish is doing. There is no sad or sick mood on purpose: spending never hurts the cat. */
enum class CatMood { LOOKING, HAPPY, ASLEEP }

private const val CAT_WIDTH = 280f
private const val CAT_HEIGHT = 306f
private const val HEAD_WIDTH = 220f
private const val HEAD_HEIGHT = 172f

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private object CatPaths {
    val tail = path("M190 286Q262 292 258 226Q256 200 236 206")
    val body = path("M78 150Q40 220 54 300H206Q220 220 182 150z")
    val belly = path("M102 170Q92 240 104 298H156Q168 240 158 170z")
    val bodyStripes = path("M56 220h22M54 242h20M204 220h-22M206 242h-20")
    val legs = path("M92 300V250M168 300V250")
    val paws = path("M60 300q0 -22 26 -22t26 22zM148 300q0 -22 26 -22t26 22z")
    val head = path("M52 66L50 18Q52 8 62 14L98 42Q130 34 162 42L198 14Q208 8 210 18L208 66Q226 96 214 128Q196 168 130 168T46 128Q34 96 52 66z")
    val ears = path("M64 50L63 30L82 45zM196 50L197 30L178 45z")
    val headStripes = path("M130 40V66M112 42V58M148 42V58M44 104h18M44 122h16M216 104h-18M216 122h-16")
    val eyesHappy = path("M88 112q10 -14 20 0M152 112q10 -14 20 0")
    val eyesClosed = path("M86 108q12 12 24 0M150 108q12 12 24 0")
    val nose = path("M122 126h16l-8 9z")
    val mouth = path("M130 136q-2 12 -14 11M130 136q2 12 14 11")
    val whiskers = path("M70 132L30 126M70 142L32 148M190 132L230 126M190 142L228 148")
}

/** The sitting cat. Decorative: the words beside it say everything it means. It blinks now and then while awake. */
@Composable
fun Mishmish(mood: CatMood, modifier: Modifier = Modifier) {
    val still = rememberReduceMotion()
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(mood, still) {
        blink = false
        while (mood == CatMood.LOOKING && !still) {
            delay(4_200)
            blink = true
            delay(140)
            blink = false
        }
    }
    Canvas(modifier.aspectRatio(CAT_WIDTH / CAT_HEIGHT)) {
        scale(size.width / CAT_WIDTH, pivot = Offset.Zero) { drawCat(if (blink) CatMood.ASLEEP else mood) }
    }
}

/** Only the head, for peeking over an edge. */
@Composable
fun MishmishHead(mood: CatMood, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(HEAD_WIDTH / HEAD_HEIGHT)) {
        scale(size.width / HEAD_WIDTH, pivot = Offset.Zero) { translate(left = -20f) { drawHead(mood) } }
    }
}

private fun line(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.shape(path: Path, fill: Color) {
    drawPath(path, fill)
    drawPath(path, HouseTokens.Ink, style = line(5f))
}

private fun DrawScope.drawCat(mood: CatMood) = with(CatPaths) {
    val ink = HouseTokens.Ink
    drawPath(tail, ink, style = line(32f))
    drawPath(tail, CatTokens.Fur, style = line(22f))
    shape(body, CatTokens.Fur)
    drawPath(belly, CatTokens.Light)
    drawPath(bodyStripes, CatTokens.Stripe, style = line(9f))
    drawPath(legs, ink, style = line(5f))
    shape(paws, CatTokens.Light)
    drawHead(mood)
}

private fun DrawScope.drawHead(mood: CatMood) = with(CatPaths) {
    val ink = HouseTokens.Ink
    shape(head, CatTokens.Fur)
    drawPath(ears, CatTokens.Pink)
    drawPath(headStripes, CatTokens.Stripe, style = line(8.5f))
    drawOval(CatTokens.Light, Offset(96f, 116f), Size(68f, 44f))
    when (mood) {
        CatMood.LOOKING -> listOf(98f, 162f).forEach { x ->
            drawOval(ink, Offset(x - 12f, 94f), Size(24f, 28f))
            drawCircle(Color.White, 4.5f, Offset(x + 4f, 103f))
        }
        CatMood.HAPPY -> drawPath(eyesHappy, ink, style = line(6f))
        CatMood.ASLEEP -> drawPath(eyesClosed, ink, style = line(6f))
    }
    shape(nose, ink)
    drawPath(mouth, ink, style = line(5f))
    drawPath(whiskers, ink, style = line(4f))
    listOf(74f, 186f).forEach { drawCircle(CatTokens.Pink, 9f, Offset(it, 132f), alpha = 0.75f) }
}
