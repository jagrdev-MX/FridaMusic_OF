// broken-CRT low-fps glitch & flicker transition modifier for route and page cuts: zero scrolling/sliding, stepped frames, horizontal sync tear, blackout flicker and scan-bar glitch slices

package com.mochyy.mochymusic.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.flickerOf
import com.mochyy.mochymusic.ui.theme.glitchJitterDp
import com.mochyy.mochymusic.ui.theme.glitchScaleY

/**
 * Fires a discrete low-FPS broken-CRT glitch burst whenever [triggerKey] changes while
 * [LookTheme.flickerMotion] or [LookTheme.glitchMotion] is active.
 * Zero sliding or scrolling: steps through quantized frames (~10-14 fps) with horizontal sync
 * tears, brief blackout dropouts, raster squash, and horizontal glitch bands.
 */
@Composable
fun Modifier.lookTransitionGlitch(triggerKey: Any?): Modifier {
    val activeMotion = LookTheme.flickerMotion || LookTheme.glitchMotion
    if (!activeMotion) return this

    val fps = LookTheme.motionFps.coerceIn(4, 30)
    val durationMs = if (LookTheme.glitchMotion) 360L else 280L
    val totalSteps = ((durationMs / 1000f) * fps).toInt().coerceIn(3, 12)

    // -1 means settled (idle, zero overhead); kept as state object so only graphicsLayer and draw phases read it
    val stepState = remember { mutableIntStateOf(-1) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(triggerKey, activeMotion) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        val stepNanos = (1_000_000_000L / fps).coerceAtLeast(33_000_000L)
        var last = -1
        while (true) {
            var done = false
            withFrameNanos { now ->
                val idx = ((now - start) / stepNanos).toInt()
                if (idx >= totalSteps) {
                    stepState.intValue = -1
                    done = true
                } else if (idx != last) {
                    last = idx
                    stepState.intValue = idx
                }
            }
            if (done) break
        }
    }

    val ink = LookTheme.line ?: LookTheme.ink ?: Color.White
    val flash = LookTheme.press ?: ink
    val paper = LookTheme.background ?: Color.Black
    val glitch = LookTheme.glitchMotion
    val keyHash = triggerKey?.hashCode() ?: 13

    return this
        .graphicsLayer {
            val step = stepState.intValue
            if (step < 0) return@graphicsLayer
            val progress = ((step + 0.5f) / totalSteps.toFloat()).coerceIn(0f, 1f)
            alpha = flickerOf(progress)
            translationX = (glitchJitterDp(progress) * if (glitch) 1.35f else 0.75f).dp.toPx()
            translationY = 0f
            scaleY = glitchScaleY(progress)
        }
        .drawWithContent {
            drawContent()
            val step = stepState.intValue
            if (step < 0) return@drawWithContent
            // horizontal broken-CRT tear bands & scan noise slices on stepped glitch frames
            val h = size.height
            val w = size.width
            if (h <= 0f || w <= 0f) return@drawWithContent
            val seed = (step + 1) * 37 + keyHash
            val bandCount = if (glitch) 5 else 3
            for (i in 0 until bandCount) {
                val hash = ((seed * (i + 3) * 1103515245 + 12345) ushr 16) and 0x7FFF
                val yFrac = (hash % 1000) / 1000f
                val bandH = ((hash % 18) + 3).dp.toPx()
                val bandColor = when (i % 3) {
                    0 -> paper.copy(alpha = 0.88f) // dead-signal blackout strip
                    1 -> flash.copy(alpha = if (glitch) 0.28f else 0.16f) // phosphor surge bar
                    else -> ink.copy(alpha = 0.18f) // horizontal scan tear
                }
                val xOffset = if (i % 2 == 0) 0f else ((hash % 40) - 20).dp.toPx()
                drawRect(
                    color = bandColor,
                    topLeft = Offset(xOffset, yFrac * h),
                    size = Size(w, bandH),
                )
            }
            // thin sync-loss line across screen
            val syncY = (((step * 173 + 41) % 100) / 100f) * h
            drawRect(
                color = flash.copy(alpha = 0.55f),
                topLeft = Offset(0f, syncY),
                size = Size(w, 2.dp.toPx()),
            )
        }
}
