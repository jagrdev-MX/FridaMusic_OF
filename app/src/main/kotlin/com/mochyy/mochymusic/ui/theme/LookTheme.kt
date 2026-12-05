// what the look's theme asks of mochy's own screens, read where each thing is drawn (docs/notes/modules.md, a whole-app theme)

package com.mochyy.mochymusic.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.modules.skin.ActiveSkin

object LookTheme {
    /** taps flash and flicker out instead of mochy's soft highlight */
    val flickerPress: Boolean get() = ActiveSkin.theme?.flickerPress == true

    /** pages, the player and fades flicker in instead of sliding and springing */
    val flickerMotion: Boolean get() = ActiveSkin.theme?.flickerMotion == true

    /** how wide the line is on things drawn as outlines, zero while they keep mochy's fills */
    val outline: Dp get() = ActiveSkin.theme?.theme?.outline ?: 0.dp

    /** the theme's line colour for outlines, else its ink */
    val line: Color? get() = ActiveSkin.theme?.let { it.color { line } ?: it.color { ink } }

    /** the flash a tap leaves, else the line colour */
    val press: Color? get() = ActiveSkin.theme?.color { press } ?: line

    /** the line round a card while the theme draws things as lines, null for mochy's borderless cards */
    val border: BorderStroke? get() = line?.takeIf { outline > 0.dp }?.let { BorderStroke(outline, it) }

    /** [color] for a card's fill, or the theme's own surface while it draws cards as lines */
    fun cardFill(color: Color): Color = if (border != null) ActiveSkin.theme?.color { surface } ?: ActiveSkin.theme?.color { background } ?: color else color
}

// a pill or a button's fill, or just its outline in the theme's line colour when the theme draws things as lines
fun Modifier.lookFill(color: Color, shape: Shape): Modifier {
    val width = LookTheme.outline
    val line = LookTheme.line
    if (width <= 0.dp || line == null) return background(color, shape)
    return border(width, line, shape)
}

// how an old screen comes on: it catches, drops, catches again and settles, read as a fade's progress
private val FlickerSteps = floatArrayOf(0f, 0.85f, 0.2f, 1f, 0.45f, 0.95f, 0.75f, 1f)

/** the flicker at [t] from 0 to 1, starting dark and ending fully on */
fun flickerOf(t: Float): Float {
    val x = t.coerceIn(0f, 1f) * (FlickerSteps.size - 1)
    val i = x.toInt().coerceAtMost(FlickerSteps.size - 2)
    val f = x - i
    return FlickerSteps[i] + (FlickerSteps[i + 1] - FlickerSteps[i]) * f
}

val FlickerEasing = Easing { flickerOf(it) }

/** a fade's strength as the theme shows it: flickering on the way through when its motion flickers, else as it is */
fun lookFade(alpha: Float): Float = if (LookTheme.flickerMotion) flickerOf(alpha) else alpha

val FlickerEnter: EnterTransition = fadeIn(tween(300, easing = FlickerEasing))

val FlickerExit: ExitTransition = fadeOut(tween(180, easing = FlickerEasing))
