package com.mochyy.mochymusic.ui.component

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R

// transport control appearance, the default keeps the existing oversized glyphs and the rest are drawn here, the material 3 variants take their colours from the caller so they can follow the artwork palette instead of the device theme
/** [displayName] is the plain English name; the UI shows [labelRes], which follows the app language. */
enum class ButtonStyle(val displayName: String, @StringRes val labelRes: Int) {
    DEFAULT("Default", R.string.pc_style_default),
    M3_EXPRESSIVE("Material 3 Expressive", R.string.pc_button_m3_expressive),
    M3_EXPRESSIVE_PLAIN("Material 3 Expressive - no label", R.string.pc_button_m3_expressive_plain),
    M3_TONAL("Material 3 tonal", R.string.pc_button_m3_tonal),
    LEGACY("Android legacy", R.string.pc_button_legacy),
}

// colours for the drawn button styles, the defaults are the neutral white on glass look and the player passes an artwork derived palette so material 3 styles pick up the cover instead of the wallpaper
data class TransportColors(
    val accent: Color = Color.White,
    val onAccent: Color = Color.Black,
    val container: Color = Color.White.copy(alpha = 0.15f),
    val onContainer: Color = Color.White,
)

// a button that taps or when held does something for as long as it's held, hold start fires when the long press lands and hold end when the finger lifts or the gesture is cancelled, a tap never fires after a hold, without hold start a long press is just a tap, and it feeds the interaction source the same press and release a clickable would
@Composable
fun Modifier.tapOrHold(
    enabled: Boolean,
    onTap: () -> Unit,
    onHoldStart: (() -> Unit)? = null,
    onHoldEnd: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
): Modifier {
    val tap by rememberUpdatedState(onTap)
    val holdStart by rememberUpdatedState(onHoldStart)
    val holdEnd by rememberUpdatedState(onHoldEnd)
    val haptic = LocalHapticFeedback.current
    val holdable = onHoldStart != null
    val (customHapticsEnabled) = com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.FullHapticsKey, defaultValue = true,
    )
    val customEnabledNow by rememberUpdatedState(customHapticsEnabled)
    return this
        .semantics {
            role = Role.Button
            if (enabled) {
                onClick { tap(); true }
                if (holdable) onLongClick { true }
            } else {
                disabled()
            }
        }
        .pointerInput(enabled, holdable, interactionSource) {
            if (!enabled) return@pointerInput
            var holding = false
            detectTapGestures(
                onPress = { offset ->
                    val press = PressInteraction.Press(offset)
                    interactionSource?.emit(press)
                    var released = false
                    try {
                        released = tryAwaitRelease()
                    } finally {
                        try {
                            // tryEmit may drop the terminal event while the collector is busy;
                            // that leaves collectIsPressedAsState latched until another press.
                            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                                interactionSource?.emit(if (released) PressInteraction.Release(press) else PressInteraction.Cancel(press))
                            }
                        } finally {
                            if (holding) {
                                holding = false
                                if (!customEnabledNow) haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                holdEnd?.invoke()
                            }
                        }
                    }
                },
                onLongPress = if (holdable) {
                    {
                        holding = true
                        if (!customEnabledNow) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        holdStart?.invoke()
                    }
                } else {
                    null
                },
                onTap = { tap() },
            )
        }
}

/** Hold callbacks for the skip buttons: next plays faster while held, previous slower. */
class TransportHold(
    val onPreviousHoldStart: () -> Unit,
    val onNextHoldStart: () -> Unit,
    val onHoldEnd: () -> Unit,
)

@Composable
fun PlayerTransportButtons(
    style: ButtonStyle,
    isPlaying: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    colors: TransportColors = TransportColors(),
    buttonSize: Dp = 74.dp,
    iconSize: Dp = 54.dp,
    gap: Dp = 30.dp,
    hold: TransportHold? = null,
) {
    when (style) {
        ButtonStyle.M3_EXPRESSIVE, ButtonStyle.M3_EXPRESSIVE_PLAIN, ButtonStyle.M3_TONAL ->
            M3Transport(
                style = style,
                isPlaying = isPlaying,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                colors = colors,
                modifier = modifier,
                hold = hold,
            )

        ButtonStyle.LEGACY -> LegacyTransport(
            isPlaying = isPlaying,
            canSkipPrevious = canSkipPrevious,
            canSkipNext = canSkipNext,
            onPrevious = onPrevious,
            onPlayPause = onPlayPause,
            onNext = onNext,
            colors = colors,
            modifier = modifier,
            hold = hold,
        )

        ButtonStyle.DEFAULT -> Unit // Drawn by the caller's existing animated glyphs.
    }
}

@Composable
private fun M3Transport(
    style: ButtonStyle,
    isPlaying: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    colors: TransportColors,
    modifier: Modifier = Modifier,
    hold: TransportHold? = null,
) {
    val showLabel = style == ButtonStyle.M3_EXPRESSIVE
    val tonal = style == ButtonStyle.M3_TONAL

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        M3RoundButton(
            icon = R.drawable.skip_previous,
            enabled = canSkipPrevious,
            onClick = onPrevious,
            container = colors.container,
            content = colors.onContainer,
            onHoldStart = hold?.onPreviousHoldStart,
            onHoldEnd = hold?.onHoldEnd,
        )

        // the play control is a pill rather than a circle, the shape difference is what makes it read as primary without needing to be larger than everything else
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val pillWidth by animateDpAsState(
            targetValue = if (pressed) 118.dp else 128.dp,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 700f),
            label = "m3PlayPill",
        )

        Row(
            modifier = Modifier
                .width(pillWidth)
                .height(56.dp)
                .clip(RoundedCornerShape(if (tonal) 18.dp else 28.dp))
                .background(if (tonal) colors.container else colors.accent)
                .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onPlayPause),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                tint = if (tonal) colors.onContainer else colors.onAccent,
                modifier = Modifier.size(22.dp),
            )
            if (showLabel) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(if (isPlaying) R.string.pause else R.string.play),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (tonal) colors.onContainer else colors.onAccent,
                )
            }
        }

        M3RoundButton(
            icon = R.drawable.skip_next,
            enabled = canSkipNext,
            onClick = onNext,
            container = colors.container,
            content = colors.onContainer,
            onHoldStart = hold?.onNextHoldStart,
            onHoldEnd = hold?.onHoldEnd,
        )
    }
}

@Composable
private fun M3RoundButton(
    icon: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    container: Color,
    content: Color,
    onHoldStart: (() -> Unit)? = null,
    onHoldEnd: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(container)
            .tapOrHold(enabled = enabled, onTap = onClick, onHoldStart = onHoldStart, onHoldEnd = onHoldEnd),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (enabled) content else content.copy(alpha = 0.38f),
            modifier = Modifier.size(22.dp),
        )
    }
}

/** The pre-Material look: flat evenly spaced glyphs with no containers. */
@Composable
private fun LegacyTransport(
    isPlaying: Boolean,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    colors: TransportColors,
    modifier: Modifier = Modifier,
    hold: TransportHold? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(36.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegacyGlyph(
            R.drawable.skip_previous, canSkipPrevious, onPrevious, colors.onContainer, 34.dp,
            onHoldStart = hold?.onPreviousHoldStart, onHoldEnd = hold?.onHoldEnd,
        )
        LegacyGlyph(
            icon = if (isPlaying) R.drawable.pause else R.drawable.play,
            enabled = true,
            onClick = onPlayPause,
            tint = colors.onContainer,
            size = 44.dp,
        )
        LegacyGlyph(
            R.drawable.skip_next, canSkipNext, onNext, colors.onContainer, 34.dp,
            onHoldStart = hold?.onNextHoldStart, onHoldEnd = hold?.onHoldEnd,
        )
    }
}

@Composable
private fun LegacyGlyph(
    icon: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    tint: Color,
    size: Dp,
    onHoldStart: (() -> Unit)? = null,
    onHoldEnd: (() -> Unit)? = null,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = if (enabled) tint else tint.copy(alpha = 0.38f),
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .tapOrHold(enabled = enabled, onTap = onClick, onHoldStart = onHoldStart, onHoldEnd = onHoldEnd),
    )
}
