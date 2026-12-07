// the curtain between the welcome and the terms: a light panel with mochy's name in outline riding its right edge, sweeping in from the left and on off the right in one unbroken move

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.mochyy.mochymusic.ui.theme.InterFontFamily

private val CurtainFill = Color(0xFFD9D9D9)
private val CurtainOutline = Color(0xFFB4B4B4)
private const val CurtainWord = "MOCHYMOCHYMOCHY"

/** the curtain's width in screens: wider than the page, so it covers everything for a moment without ever stopping */
internal const val CurtainSpan = 1.45f

/** the whole sweep in screen widths travelled by the curtain's right edge: in from the left, across, and off the right */
internal const val CurtainTravel = 1f + CurtainSpan

/** [progress] is how far the curtain's right edge has gone, in screens: 0 to 1 covers the page, [CurtainSpan] to [CurtainTravel] uncovers it; read only while drawing */
@Composable
internal fun WipeCurtain(progress: () -> Float, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                // big enough that the name runs the whole height of the page and stands as wide as the concept's
                val style = TextStyle(
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.width * 0.44f).toSp(),
                    letterSpacing = (-0.03).em,
                )
                val word = measurer.measure(CurtainWord, style, softWrap = false)
                val outline = Stroke(width = 1.6.dp.toPx())
                onDrawBehind {
                    val p = progress()
                    if (p <= 0f || p >= CurtainTravel) return@onDrawBehind
                    val right = size.width * p
                    val left = right - size.width * CurtainSpan
                    clipRect(left = left.coerceAtLeast(0f), right = right.coerceAtMost(size.width)) {
                        drawRect(CurtainFill)
                        // reads bottom to top like a book's spine, held just inside the curtain's right edge so it travels in, across and out with it
                        val drift = p / CurtainTravel * size.height * 0.12f
                        val edge = right - word.size.height - size.width * 0.06f
                        translate(left = edge, top = size.height + word.size.width * 0.04f - drift) {
                            rotate(degrees = -90f, pivot = Offset.Zero) {
                                drawText(word, color = CurtainOutline, drawStyle = outline)
                            }
                        }
                    }
                }
            },
    )
}
