// Shared support and donation sheet art, sizing and pill buttons.

package com.mochyy.mochymusic.ui.screens.donate

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.FridaMascot
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.theme.CircleShape

// Original PNG proportions.
internal const val CharacterAspect = 499f / 475f

// gap between the sheet's handle row and the top of her hair
internal val CharacterTop = 24.dp

internal val DonateSoftText = Color.White.copy(alpha = 0.72f)

/** about half the sheet wide like the mocks, but small enough on a short or sideways screen that the words still fit */
internal fun characterWidth(maxWidth: Dp, maxHeight: Dp): Dp =
    minOf(maxWidth * 0.46f, maxHeight * 0.44f / CharacterAspect).coerceIn(120.dp, 250.dp)

/** Full static pose; text starts below its bounds. */
@Composable
internal fun DonateCharacter(width: Dp, modifier: Modifier = Modifier) {
    FridaMascot(R.drawable.frida_playful, modifier.size(width, width * CharacterAspect))
}

/** the round grey buttons under both sheets, quiet ones are the way out */
@Composable
internal fun DonatePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .pressBounce(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(MenuRowSurface)
            .clickable(interactionSource = interaction, indication = RemoteFocus, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            color = if (quiet) Color.White.copy(alpha = 0.38f) else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
