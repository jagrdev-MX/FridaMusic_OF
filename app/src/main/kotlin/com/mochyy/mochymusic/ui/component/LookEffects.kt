// a look theme's shaders over covers and over the whole screen; both read what's drawn under them, which only android 13+ can hand a shader, so older phones keep plain covers and a plain screen

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.modules.skin.SkinProgram

/** a cover drawn through the look theme's cover shader, its video included since the shader works on whatever the cover drew */
@Composable
fun Modifier.lookCover(): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val theme = ActiveSkin.theme ?: return this
    val program = theme.cover ?: return this
    return shaderEffect(program, theme.coverUniforms, theme.color { ink } ?: Color.White, theme.color { background } ?: Color.Black)
}

/** the whole app drawn through the look theme's screen shader; its clock only runs while the app is on screen and the shader asks for time */
@Composable
fun Modifier.lookScreen(): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val theme = ActiveSkin.theme ?: return this
    val program = theme.screen ?: return this
    val clock = if ("time" in program.declared) rememberScreenClock() else null
    val ink = theme.color { ink } ?: Color.White
    val paper = theme.color { background } ?: Color.Black
    return shaderEffect(program, theme.screenUniforms, ink, paper, time = clock?.let { { it.floatValue } })
}

// seconds since the screen shader came on, stepped at about 30 a second: an old screen's roll and flicker read fine at that pace, and the whole screen's pass runs a quarter as often as at 120 hz
@Composable
private fun rememberScreenClock(): androidx.compose.runtime.MutableFloatState {
    val clock = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val start = withFrameNanos { it }
            var last = -1L
            while (true) {
                withFrameNanos { now ->
                    val step = (now - start) / ScreenTickNanos
                    if (step != last) {
                        last = step
                        clock.floatValue = (step * ScreenTickNanos / 1_000_000_000.0).toFloat() % ScreenClockWrap
                    }
                }
            }
        }
    }
    return clock
}

private class LookEffectCache {
    var program: SkinProgram? = null
    var uniforms: Map<String, Float>? = null
    var width = -1f
    var height = -1f
    var time = -1f
    var ink = 0
    var paper = 0
    var effect: RenderEffect? = null
}

/** whatever this draws, run through a module's shader that reads it as content; android 13+, older phones get it plain */
@Composable
fun Modifier.shaderEffect(program: SkinProgram, uniforms: Map<String, Float>, ink: Color, paper: Color, time: (() -> Float)? = null): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !program.isNative) return this
    val cache = remember { LookEffectCache() }
    val density = LocalDensity.current.density
    val inkArgb = ink.toArgb()
    val paperArgb = paper.toArgb()
    return graphicsLayer {
        // read here, so the clock only rebuilds the effect and never recomposes anything
        val now = time?.invoke() ?: 0f
        if (cache.effect == null || cache.program !== program || cache.uniforms !== uniforms || cache.width != size.width ||
            cache.height != size.height || cache.time != now || cache.ink != inkArgb || cache.paper != paperArgb
        ) {
            cache.effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) themeEffect(program, uniforms, size, density, now, inkArgb, paperArgb) else null
            cache.program = program
            cache.uniforms = uniforms
            cache.width = size.width
            cache.height = size.height
            cache.time = now
            cache.ink = inkArgb
            cache.paper = paperArgb
        }
        renderEffect = cache.effect
    }
}

// mochy's uniforms first, then the module's own; a name the shader doesn't declare is skipped, so a shader only takes what it uses
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun themeEffect(program: SkinProgram, uniforms: Map<String, Float>, size: Size, density: Float, time: Float, ink: Int, paper: Int): RenderEffect? {
    if (size.width < 1f || size.height < 1f) return null
    val shader = program.shader
    val declared = program.declared
    fun set(name: String, block: () -> Unit) {
        if (name in declared) runCatching(block)
    }
    set("size") { shader.setAgslUniform("size", size.width, size.height) }
    set("density") { shader.setAgslUniform("density", density) }
    set("time") { shader.setAgslUniform("time", time) }
    set("ink") { shader.setAgslColorUniform("ink", ink) }
    set("paper") { shader.setAgslColorUniform("paper", paper) }
    uniforms.forEach { (name, value) -> set(name) { shader.setAgslUniform(name, value) } }
    return runCatching { agslRenderEffect(shader, "content").asComposeRenderEffect() }.getOrNull()
}

private const val ScreenTickNanos = 33_333_333L

// the clock wraps so a phone left on for days doesn't lose a float's precision inside the shader
private const val ScreenClockWrap = 3_600f
