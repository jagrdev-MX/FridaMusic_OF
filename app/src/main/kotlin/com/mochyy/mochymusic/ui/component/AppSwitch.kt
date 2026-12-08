// AppSwitch.kt

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

private val TrackWidth = 52.dp
private val TrackHeight = 32.dp
private val ThumbSize = 24.dp
private val ThumbInset = (TrackHeight - ThumbSize) / 2
private val Grey = Color(0xFF8E8E93)

@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    thumbContent: (@Composable () -> Unit)? = null,
) {
    val interactionTick = rememberInteractionHaptic()
    val alpha = if (enabled) 1f else 0.38f
    val animSpec = tween<Color>(150)
    // a theme that draws things as lines gets an outlined track, and a thumb that lights up in its colour when on
    val line = LookTheme.line?.takeIf { LookTheme.outline > 0.dp }
    val borderWidth = if (line != null) LookTheme.outline else 1.dp

    val trackColor by animateColorAsState(
        targetValue = when {
            line != null -> if (checked) line.copy(alpha = 0.18f * alpha) else Color.Transparent
            checked -> Grey.copy(alpha = alpha)
            else -> Color.Transparent
        },
        animationSpec = animSpec,
        label = "trackColor"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            line != null -> line.copy(alpha = alpha)
            checked -> Color.Transparent
            else -> Grey.copy(alpha = 0.45f * alpha)
        },
        animationSpec = animSpec,
        label = "borderColor"
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            line != null -> line.copy(alpha = if (checked) alpha else 0.4f * alpha)
            checked -> Color.White.copy(alpha = alpha)
            else -> Grey.copy(alpha = alpha)
        },
        animationSpec = animSpec,
        label = "thumbColor"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) TrackWidth - ThumbSize - ThumbInset else ThumbInset,
        animationSpec = tween(150),
        label = "thumbOffset"
    )

    Box(
        modifier = modifier
            .size(TrackWidth, TrackHeight)
            .toggleable(
                value = checked,
                enabled = enabled && onCheckedChange != null,
                role = Role.Switch,
                onValueChange = { interactionTick(); onCheckedChange?.invoke(it) },
            )
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .border(borderWidth, borderColor, RoundedCornerShape(50)),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = thumbOffset)
                .size(ThumbSize)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center,
        ) {
            thumbContent?.invoke()
        }
    }
}
