// the row style shared by every item menu, song, album, artist, playlist and their youtube variants, the material 3 names stay so the menus that call this don't all need editing but nothing here is material 3 any more, rows render like the player's own action sheet, and description and card colors are accepted but inert so existing call sites keep compiling

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CardColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

@Composable
fun Material3MenuGroup(
    items: List<Material3MenuItemData>
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            MenuItemRow(
                icon = item.icon,
                enabled = item.onClick != null,
                onClick = { item.onClick?.invoke() },
                trailing = item.trailingContent,
                title = item.title,
            )
        }
    }
}

// one row of a menu, a flat dark pill with the icon, the title and anything trailing, also used by the action grid for the actions that don't make it onto its two cards
@Composable
internal fun MenuItemRow(
    icon: (@Composable () -> Unit)?,
    enabled: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
) {
    val contentAlpha = if (enabled) 1f else 0.35f
    val rowShape = RoundedCornerShape(16.dp)
    val ink = com.mochyy.mochymusic.ui.theme.LookTheme.ink ?: Color.White
    val rowBorder = com.mochyy.mochymusic.ui.theme.LookTheme.border

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(rowShape)
            .background(MenuRowSurface)
            .then(if (rowBorder != null) Modifier.border(rowBorder, rowShape) else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = RemoteFocus,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        if (icon != null) {
            // menus pass a bare icon with no tint which picks up the content colour so white here makes every menu's icons white without each one asking, and a menu that sets its own tint like the red heart still wins
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(SheetIconSize),
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides ink.copy(alpha = contentAlpha),
                ) {
                    icon()
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
        }

        Box(modifier = Modifier.weight(1f)) {
            ProvideTextStyle(
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink.copy(alpha = contentAlpha),
                )
            ) {
                title()
            }
        }

        trailing?.let {
            Spacer(modifier = Modifier.width(8.dp))
            it()
        }
    }
}

data class Material3MenuItemData(
    val icon: (@Composable () -> Unit)? = null,
    val title: @Composable () -> Unit,
    /** Accepted for source compatibility, never rendered. See the file header. */
    val description: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    /** Accepted for source compatibility, never applied. See the file header. */
    val cardColors: CardColors? = null,
    val trailingContent: (@Composable () -> Unit)? = null
)
