// a look theme's own cold start in place of mochy's intro: black, the theme's shader warming up like an old tube, its lines typed a letter at a time, then the app flickers in (docs/notes/modules.md, a whole-app theme)

package com.mochyy.mochymusic.ui.launch

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.modules.skin.ActiveTheme
import com.mochyy.mochymusic.modules.skin.SkinProgram
import com.mochyy.mochymusic.modules.skin.ThemeStartup
import com.mochyy.mochymusic.ui.component.asAgslPaintShader
import com.mochyy.mochymusic.ui.component.setAgslColorUniform
import com.mochyy.mochymusic.ui.component.setAgslUniform
import com.mochyy.mochymusic.ui.theme.LookFont
import com.mochyy.mochymusic.ui.theme.flickerOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object LookStartup {
    private const val Prefs = "look_startup"
    private const val ArmedKey = "armed"

    /** whether a look theme was on last time; the looks load after the first frame, so a cold start has to know from here */
    fun armed(context: Context): Boolean =
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).getBoolean(ArmedKey, false)

    internal fun arm(context: Context, on: Boolean) {
        context.getSharedPreferences(Prefs, Context.MODE_PRIVATE).edit { putBoolean(ArmedKey, on) }
    }
}

/** keeps the flag in step with the looks once they've loaded, so the next cold start holds the screen for the theme */
@Composable
fun KeepLookStartupArmed() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        snapshotFlow { if (ActiveSkin.ready) ActiveSkin.theme != null else null }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { on -> withContext(Dispatchers.IO) { LookStartup.arm(context, on) } }
    }
}

// sits over the whole app from the first frame, black like the splash, so mochy's own look never shows before the theme's; then plays the theme's startup if it has one, a tap skips to the end
@Composable
fun LookStartupOverlay(plays: Boolean, hold: Boolean) {
    var done by remember { mutableStateOf(!plays) }
    if (done) return
    val currentHold by rememberUpdatedState(hold)
    val power = remember { Animatable(0f) }
    val typed = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val clock = remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf<ActiveTheme?>(null) }
    val skip = remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { clock.floatValue = (it - start) / 1_000_000_000f }
        }
        // the looks load a moment after the first frame; a look turned off since last time never comes, and the app just shows
        withTimeoutOrNull(ThemeWaitMillis) { snapshotFlow { ActiveSkin.ready }.first { it } }
        val theme = ActiveSkin.theme
        val startup = theme?.startup
        if (startup != null) {
            shown = theme
            if (currentHold) snapshotFlow { !currentHold }.first { it }
            coroutineScope {
                val play = launch {
                    power.animateTo(1f, tween(startup.powerMs, easing = LinearEasing))
                    typed.animateTo(startup.letters.toFloat(), tween(startup.letters * startup.typeMs, easing = LinearEasing))
                    delay(startup.holdMs.toLong())
                }
                val skipper = launch {
                    snapshotFlow { skip.value }.first { it }
                    play.cancel()
                }
                play.join()
                skipper.cancel()
            }
            power.snapTo(1f)
            typed.snapTo(startup.letters.toFloat())
        }
        exit.animateTo(1f, tween(if (startup != null) ExitMillis else 220, easing = LinearEasing))
        done = true
    }

    val measurer = rememberTextMeasurer()
    val theme = shown
    val ink = theme?.color { ink } ?: Color.White
    val paper = theme?.color { background } ?: Color.Black
    val font = theme?.let { ActiveSkin.playerFont(it.skin.moduleId) } ?: LookFont.family ?: FontFamily.Monospace
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // nothing under it gets a tap until the app shows, and a tap means "get on with it"
                        if (exit.value < 0.5f) {
                            event.changes.forEach { it.consume() }
                            skip.value = true
                        }
                    }
                }
            }
            .drawWithCache {
                val startup = theme?.startup
                val style = TextStyle(fontFamily = font, fontSize = 22.sp, color = ink, letterSpacing = 1.sp)
                // measured once per size, every frame after only clips them to the letters typed so far
                val layouts = startup?.lines.orEmpty().map { measurer.measure(it, style) }
                val lineHeight = layouts.firstOrNull()?.size?.height?.toFloat() ?: 0f
                val left = 26.dp.toPx()
                val top = size.height * 0.2f
                onDrawBehind {
                    val shownAlpha = 1f - flickerOf(exit.value)
                    if (shownAlpha <= 0f) return@onDrawBehind
                    drawRect(paper.copy(alpha = shownAlpha))
                    val program = theme?.startupShader
                    if (program != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        drawStartupShader(program, clock.floatValue, power.value, ink, paper, shownAlpha)
                    }
                    if (startup == null || power.value < 1f) return@onDrawBehind
                    var remaining = typed.value.toInt()
                    var cursorAt: Offset? = null
                    layouts.forEachIndexed { index, layout ->
                        val count = remaining.coerceIn(0, layout.layoutInput.text.length)
                        remaining -= layout.layoutInput.text.length
                        val y = top + index * lineHeight * LineGap
                        if (count > 0) {
                            val right = left + layout.getHorizontalPosition(count, usePrimaryDirection = true)
                            clipRect(left = 0f, top = y, right = right, bottom = y + lineHeight) {
                                drawText(layout, topLeft = Offset(left, y), alpha = shownAlpha)
                            }
                        }
                        if (count < layout.layoutInput.text.length && cursorAt == null) {
                            cursorAt = Offset(left + layout.getHorizontalPosition(count, usePrimaryDirection = true), y)
                        }
                    }
                    if (startup.cursor) {
                        // typing holds the block steady, once it's done it blinks like a prompt waiting for you
                        val at = cursorAt ?: Offset(left, top + layouts.size * lineHeight * LineGap)
                        val blinkOn = cursorAt != null || (clock.floatValue * 2f).toInt() % 2 == 0
                        if (blinkOn) drawRect(ink.copy(alpha = shownAlpha), topLeft = at, size = Size(lineHeight * 0.55f, lineHeight * 0.9f))
                    }
                }
            },
    )
}

// mochy's uniforms on the theme's startup shader, then the module's own; each is set only when the shader declares it
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DrawScope.drawStartupShader(program: SkinProgram, time: Float, progress: Float, ink: Color, paper: Color, alpha: Float) {
    val shader = program.shader
    val declared = program.declared
    fun set(name: String, block: () -> Unit) {
        if (name in declared) runCatching(block)
    }
    set("size") { shader.setAgslUniform("size", size.width, size.height) }
    set("time") { shader.setAgslUniform("time", time) }
    set("progress") { shader.setAgslUniform("progress", progress) }
    set("density") { shader.setAgslUniform("density", density) }
    set("ink") { shader.setAgslColorUniform("ink", ink.toArgb()) }
    set("paper") { shader.setAgslColorUniform("paper", paper.toArgb()) }
    ActiveSkin.theme?.theme?.startup?.shader?.uniforms?.forEach { (name, value) -> set(name) { shader.setAgslUniform(name, value) } }
    drawRect(ShaderBrush(shader.asAgslPaintShader()), alpha = alpha)
}

private val ThemeStartup.letters: Int get() = lines.sumOf { it.length }

// the looks usually load well inside this; past it the app shows rather than keep a black screen up
private const val ThemeWaitMillis = 2_500L
private const val ExitMillis = 420
private const val LineGap = 1.35f
