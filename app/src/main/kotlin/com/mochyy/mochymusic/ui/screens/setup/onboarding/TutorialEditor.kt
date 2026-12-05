// the tutorial's player editor: holding the cover shrinks the player into its card among the other styles, laid out with the real selector's own sums, and nothing in it answers a tap

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.ui.player.studio.CardCorner
import com.mochyy.mochymusic.ui.player.studio.CardGap
import com.mochyy.mochymusic.ui.player.studio.StudioSpring
import com.mochyy.mochymusic.ui.player.studio.StudioType
import com.mochyy.mochymusic.ui.player.studio.cardCenterYFor
import com.mochyy.mochymusic.ui.player.studio.cardScaleFor
import com.mochyy.mochymusic.ui.player.studio.studioText
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.LookShapes
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** the player, until [holding] asks for a hold on its cover; then the cards come up and stay, for looking at only */
@Composable
internal fun TutorialEditor(songs: List<TutorialSong>, holding: Boolean, onHeld: () -> Unit, hintScale: Float) {
    val scope = rememberCoroutineScope()
    // 0 the full player, 1 the cards, like the real selector's own progress
    val open = remember { Animatable(0f) }
    val cardsUp by remember { derivedStateOf { open.value > 0.001f } }
    val density = LocalDensity.current
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val gap = with(density) { CardGap.toPx() }
        val geometry = remember(w, h, gap) { EditorGeometry(w, h, gap) }
        val restingBottom = geometry.bottom(1f)

        // the style after the flagship in the real selector, sliding in from the right as the cards come up
        if (cardsUp) {
            TutorialPlayer(
                songs = songs,
                hintScale = hintScale,
                coverStyleOverride = PlayerCoverStyle.TURNTABLE,
                modifier = Modifier.editorCard(geometry, column = 1) { open.value },
            )
        }
        TutorialPlayer(
            songs = songs,
            hintScale = hintScale,
            coverHint = GestureHint.Hold.takeIf { holding },
            onHold = if (holding) {
                {
                    onHeld()
                    scope.launch { open.animateTo(1f, StudioSpring) }
                }
            } else {
                null
            },
            modifier = Modifier.editorCard(geometry, column = 0) { open.value },
        )

        if (cardsUp) {
            // the hairline round every card, as the selector draws it
            Canvas(modifier = Modifier.fillMaxSize()) {
                val e = open.value.coerceIn(0f, 1f)
                val stroke = 1.dp.toPx()
                val scale = geometry.scale(e)
                val cardW = w * scale
                val cardH = h * scale
                for (column in 0..1) {
                    val cx = geometry.centerX(column, e)
                    val cy = geometry.centerY(e)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.16f * e),
                        topLeft = Offset(cx - cardW / 2f + stroke / 2f, cy - cardH / 2f + stroke / 2f),
                        size = Size(cardW - stroke, cardH - stroke),
                        cornerRadius = CornerRadius(CardCorner.toPx() * e),
                        style = Stroke(stroke),
                    )
                }
            }
            // the dark under the cards, so the dots and the buttons always read
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val from = restingBottom + 2.dp.toPx()
                        val scrim = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f), startY = from, endY = from + 64.dp.toPx())
                        onDrawBehind { drawRect(scrim, topLeft = Offset(0f, from), alpha = open.value.coerceIn(0f, 1f)) }
                    },
            )
            EditorHeader(statusTop) { open.value }
            EditorFooter(restingBottom) { open.value }
        }
    }
}

// the selector's card at progress e on a w by h screen, with the real one's scale, centre and gap
private class EditorGeometry(val w: Float, val h: Float, val gap: Float) {
    private val restScale = cardScaleFor(w, h)
    private val restCenterY = cardCenterYFor(w, h)
    fun scale(e: Float) = 1f + (restScale - 1f) * e
    fun centerX(column: Int, e: Float) = w / 2f + column * (w * scale(e) + gap)
    fun centerY(e: Float) = h / 2f + (restCenterY * h - h / 2f) * e
    fun bottom(e: Float) = centerY(e) + h * scale(e) / 2f
}

// a whole player shrunk into its card: the live one in the middle, the next style a card and a gap to the right
private fun Modifier.editorCard(geometry: EditorGeometry, column: Int, progress: () -> Float): Modifier = graphicsLayer {
    val e = progress()
    val s = geometry.scale(e)
    scaleX = s
    scaleY = s
    translationX = geometry.centerX(column, e) - geometry.w / 2f
    translationY = geometry.centerY(e) - geometry.h / 2f
    // the corner is drawn before the shrink, so it's divided by it to land at the card's real size
    shape = editorCornerShape(CardCorner.toPx() * e.coerceIn(0f, 1f) / s.coerceAtLeast(0.01f))
    clip = e > 0.001f
}

// quantized so the open spring doesn't build a new shape every frame
private val cornerShapes = HashMap<Int, CornerBasedShape>()

private fun editorCornerShape(radiusPx: Float): CornerBasedShape {
    // a square theme's shape is one shared object anyway, and caching it would keep it after the theme goes
    if (LookShapes.square) return RoundedCornerShape(0)
    val key = radiusPx.roundToInt()
    return cornerShapes.getOrPut(key) { RoundedCornerShape(key.toFloat()) }
}

// back, and "Styles" with the style in view under it, sliding down from above like the real header
@Composable
private fun EditorHeader(statusTop: Dp, progress: () -> Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = statusTop + 10.dp, start = 22.dp, end = 22.dp)
            .height(40.dp)
            .graphicsLayer {
                val e = progress().coerceIn(0f, 1f)
                translationY = -(1f - e) * (statusTop.toPx() + 70.dp.toPx())
                alpha = e
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_back_ios),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp).offset(x = 2.dp),
            )
        }
        Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.ps_studio_styles), color = Color.White, style = studioText(StudioType.Title, FontWeight.Bold))
            Text(PlayerStyle.FLAGSHIP.selectorName, color = Color.White.copy(alpha = 0.6f), style = studioText(StudioType.Subtitle, FontWeight.Medium))
        }
    }
}

// under the cards: a dot for every style, the flagship's lit, then edit and set, looking like the real ones but never pressed
@Composable
private fun EditorFooter(restingBottom: Float, progress: () -> Float) {
    val columns = PlayerStyle.selectorColumns.size
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints.copy(minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    p.placeWithLayer(0, (restingBottom + 18.dp.toPx()).roundToInt()) {
                        val e = progress().coerceIn(0f, 1f)
                        translationY = (1f - e) * 160.dp.toPx()
                        alpha = e
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.size(width = (columns * 11).dp, height = 5.dp)) {
            val dot = 5.dp.toPx()
            val step = 11.dp.toPx()
            val start = (size.width - (columns - 1) * step - dot) / 2f
            repeat(columns) { i ->
                drawCircle(
                    color = Color.White.copy(alpha = if (i == 0) 1f else 0.32f),
                    radius = dot / 2f,
                    center = Offset(start + i * step + dot / 2f, size.height / 2f),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp),
        ) {
            EditorButton(stringResource(R.string.ps_studio_edit), Modifier.weight(1f))
            EditorButton(stringResource(R.string.ps_studio_set), Modifier.weight(1f))
        }
    }
}

@Composable
private fun EditorButton(label: String, modifier: Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.15f)),
    ) {
        Text(label, color = Color.White, style = studioText(StudioType.Button))
    }
}
