// what the look's theme asks of mochy's own screens, read where each thing is drawn (docs/notes/modules.md, a whole-app theme)

package com.mochyy.mochymusic.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.modules.skin.ThemeDetailLayout
import kotlin.math.floor

object LookTheme {
    /** taps flash and flicker out instead of mochy's soft highlight */
    val flickerPress: Boolean get() = ActiveSkin.theme?.flickerPress == true

    /** pages, the player and fades flicker in instead of sliding and springing */
    val flickerMotion: Boolean get() = ActiveSkin.theme?.flickerMotion == true

    /** broken-tube low-fps glitch cut with horizontal sync jitter and blackout frames */
    val glitchMotion: Boolean get() = ActiveSkin.theme?.glitchMotion == true

    /** stepped frame rate for glitch/flicker transitions (4..30 fps) */
    val motionFps: Int get() = ActiveSkin.theme?.motionFps ?: 12

    /** hides mochy's top app bar */
    val hideTopBar: Boolean get() = ActiveSkin.theme?.hideTopBar == true

    /** disables frosted, element and backdrop blur so pure outlines stay crisp */
    val noBlur: Boolean get() = ActiveSkin.theme?.noBlur == true

    /** disables cover-extracted background gradients and home glow */
    val noCoverTint: Boolean get() = ActiveSkin.theme?.noCoverTint == true

    /** terminal-style lyrics page */
    val terminalLyrics: Boolean get() = ActiveSkin.theme?.terminalLyrics == true

    /** module config for terminal lyrics */
    val lyricsConfig: com.mochyy.mochymusic.modules.skin.ThemeLyricsConfig
        get() = ActiveSkin.theme?.theme?.lyricsConfig ?: com.mochyy.mochymusic.modules.skin.ThemeLyricsConfig()

    /** functional ASCII tree queue page */
    val treeQueue: Boolean get() = ActiveSkin.theme?.treeQueue == true

    /** module config for functional queue tree */
    val queueConfig: com.mochyy.mochymusic.modules.skin.ThemeQueueConfig
        get() = ActiveSkin.theme?.theme?.queueConfig ?: com.mochyy.mochymusic.modules.skin.ThemeQueueConfig()

    /** playlist & album detail layout mode */
    val detailLayout: ThemeDetailLayout get() = ActiveSkin.theme?.detailLayout ?: ThemeDetailLayout.Mochy

    /** themed outlined dropdown menus and chevrons across all pages */
    val outlinedDropdown: Boolean get() = ActiveSkin.theme?.outlinedDropdown == true

    /** module config for themed dropdown chevrons */
    val dropdownConfig: com.mochyy.mochymusic.modules.skin.ThemeDropdownConfig
        get() = ActiveSkin.theme?.theme?.dropdownConfig ?: com.mochyy.mochymusic.modules.skin.ThemeDropdownConfig()

    /** how wide the line is on things drawn as outlines, zero while they keep mochy's fills */
    val outline: Dp get() = ActiveSkin.theme?.theme?.outline ?: 0.dp

    /** true when the theme replaces filled cards/pills/bars with pure outlines */
    val pureOutline: Boolean get() = outline > 0.dp

    /** true when the theme replaces mochy's neutral dark/grey surfaces with its own palette */
    val noGrey: Boolean
        get() = ActiveSkin.theme?.let {
            it.theme.outline > 0.dp || it.color { background } != null || it.color { surface } != null
        } == true

    /** theme background, null when left to mochy */
    val background: Color? get() = ActiveSkin.theme?.color { background }

    /** theme surface, falling back to its background */
    val surface: Color? get() = ActiveSkin.theme?.let { it.color { surface } ?: it.color { background } }

    /** theme ink (primary text/icons) */
    val ink: Color? get() = ActiveSkin.theme?.color { ink }

    /** theme muted text/icons */
    val muted: Color? get() = ActiveSkin.theme?.color { muted }

    /** theme accent, falling back to ink */
    val accent: Color? get() = ActiveSkin.theme?.let { it.color { accent } ?: it.color { ink } }

    /** the theme's line colour for outlines, else its ink */
    val line: Color? get() = ActiveSkin.theme?.let { it.color { line } ?: it.color { ink } }

    /** the flash a tap leaves, else the line colour */
    val press: Color? get() = ActiveSkin.theme?.color { press } ?: line

    /** the line round a card while the theme draws things as lines, null for mochy's borderless cards */
    val border: BorderStroke? get() = line?.takeIf { outline > 0.dp }?.let { BorderStroke(outline, it) }

    /** [color] for a card's fill, or the theme's own surface while it draws cards as lines or suppresses grey */
    fun cardFill(color: Color): Color = if (border != null || noGrey) surface ?: background ?: color else color

    /** image or box placeholder without grey when a look theme is active */
    fun placeholderFill(fallback: Color): Color = if (noGrey) surface ?: background ?: Color.Black else fallback
}

// a pill or a button's fill, or just its outline in the theme's line colour when the theme draws things as lines
fun Modifier.lookFill(color: Color, shape: Shape): Modifier {
    val width = LookTheme.outline
    val line = LookTheme.line
    if (width <= 0.dp || line == null) return background(color, shape)
    return background(LookTheme.surface ?: LookTheme.background ?: Color.Black, shape).border(width, line, shape)
}

// quantizes normalized progress [t] into discrete low-fps steps so transitions chop like an old display
fun stepProgress(t: Float, durationMs: Int = 320, fps: Int = LookTheme.motionFps): Float {
    val clamped = t.coerceIn(0f, 1f)
    if (clamped <= 0f) return 0f
    if (clamped >= 1f) return 1f
    val steps = ((durationMs / 1000f) * fps.coerceIn(4, 30)).toInt().coerceAtLeast(3)
    return floor(clamped * steps) / steps.toFloat()
}

// how an old screen comes on: hard-stepped blackout/catch/drop/catch frames like a dying CRT
private val FlickerSteps = floatArrayOf(0f, 0.92f, 0.08f, 1f, 0.22f, 0.96f, 0.45f, 1f)

// horizontal sync tear offsets (in dp) during a glitch cut; ends cleanly at 0
private val GlitchJitterDp = floatArrayOf(-12f, 9f, -6f, 14f, -4f, 5f, -2f, 0f)

// slight vertical raster instability during a glitch cut; ends cleanly at 1
private val GlitchScaleYSteps = floatArrayOf(0.94f, 1.03f, 0.97f, 1.02f, 0.99f, 1.01f, 1f, 1f)

/** the flicker at [t] from 0 to 1, stepped at low fps with broken-tube dropouts */
fun flickerOf(t: Float): Float {
    val clamped = t.coerceIn(0f, 1f)
    if (clamped <= 0f) return 0f
    if (clamped >= 1f) return 1f
    val idx = (clamped * FlickerSteps.size).toInt().coerceIn(0, FlickerSteps.lastIndex)
    return FlickerSteps[idx]
}

/** horizontal glitch tear in dp at normalized transition progress [t] (0 = hidden, 1 = settled) */
fun glitchJitterDp(t: Float): Float {
    val clamped = t.coerceIn(0f, 1f)
    if (clamped <= 0f || clamped >= 0.96f) return 0f
    val idx = (clamped * GlitchJitterDp.size).toInt().coerceIn(0, GlitchJitterDp.lastIndex)
    return GlitchJitterDp[idx]
}

/** vertical raster glitch scale at normalized transition progress [t] */
fun glitchScaleY(t: Float): Float {
    val clamped = t.coerceIn(0f, 1f)
    if (clamped <= 0f || clamped >= 0.96f) return 1f
    val idx = (clamped * GlitchScaleYSteps.size).toInt().coerceIn(0, GlitchScaleYSteps.lastIndex)
    return GlitchScaleYSteps[idx]
}

/** applies stepped low-fps broken-CRT flicker & glitch transform to a GraphicsLayerScope (zero scrolling/sliding) */
fun GraphicsLayerScope.applyLookTransition(progress: Float) {
    val q = stepProgress(progress, durationMs = 340)
    alpha = flickerOf(q)
    if (LookTheme.glitchMotion || LookTheme.flickerMotion) {
        translationX = glitchJitterDp(q).dp.toPx()
        translationY = 0f
        scaleY = glitchScaleY(q)
    }
}

val FlickerEasing = Easing { t ->
    val q = stepProgress(t, durationMs = 340)
    flickerOf(q)
}

val GlitchScaleEasing = Easing { t ->
    val q = stepProgress(t, durationMs = 340)
    if (q >= 0.92f) 1f else (0.5f + 0.5f * flickerOf(q))
}

/** a fade's strength as the theme shows it: stepped flickering when its motion flickers, else as it is */
fun lookFade(alpha: Float): Float = if (LookTheme.flickerMotion) flickerOf(stepProgress(alpha, 260)) else alpha

val FlickerEnter: EnterTransition =
    fadeIn(tween(340, easing = FlickerEasing)) +
        scaleIn(tween(340, easing = GlitchScaleEasing), initialScale = 0.985f)

val FlickerExit: ExitTransition =
    fadeOut(tween(220, easing = FlickerEasing)) +
        scaleOut(tween(220, easing = GlitchScaleEasing), targetScale = 1.015f)
