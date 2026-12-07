// themed dropdown menu & chevron across all pages: pure outline, zero grey, square corners and theme colours when a look theme is active

package com.mochyy.mochymusic.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.LookShapes
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

/**
 * DropdownMenu that automatically adapts to the active [LookTheme]:
 * - Pure theme background/surface (no hardcoded grey `#1E1F23`)
 * - Pure outline border in `theme.colors.line` when `outlinedDropdown` or `outline > 0`
 * - Square corners when `theme.corners == "square"`
 */
@Composable
fun LookDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    defaultShape: Shape = RoundedCornerShape(18.dp),
    defaultContainerColor: Color = Color(0xFF1E1F23),
    content: @Composable ColumnScope.() -> Unit,
) {
    val themed = LookTheme.outlinedDropdown || LookTheme.noGrey
    val container = if (themed) {
        LookTheme.surface ?: LookTheme.background ?: MaterialTheme.colorScheme.surface
    } else {
        defaultContainerColor
    }
    val shape = if (LookShapes.square) RoundedCornerShape(0.dp) else defaultShape
    val border = if (LookTheme.outlinedDropdown) {
        val strokeColor = LookTheme.line ?: LookTheme.ink ?: MaterialTheme.colorScheme.outline
        BorderStroke(LookTheme.outline.coerceAtLeast(1.dp), strokeColor)
    } else {
        null
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = shape,
        containerColor = container,
        tonalElevation = if (themed) 0.dp else 3.dp,
        shadowElevation = if (themed) 0.dp else 3.dp,
        border = border,
        content = content,
    )
}

/** Theme-aware chevron icon (or module-configured text glyph like "[v]" / "[^]") for dropdown triggers across all pages */
@Composable
fun LookChevronIcon(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LookTheme.ink ?: Color.White.copy(alpha = 0.72f),
    contentDescription: String? = null,
) {
    val cfg = LookTheme.dropdownConfig
    val glyph = if (expanded) (cfg.chevronOpen ?: cfg.chevron) else cfg.chevron
    if (glyph != null) {
        Text(
            text = glyph,
            color = tint,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
        )
        return
    }
    Icon(
        painter = painterResource(R.drawable.expand_more),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer {
            rotationZ = if (expanded) 180f else 0f
        },
    )
}

/** Convenience wrapper for themed DropdownMenuItem text/icon colours */
@Composable
fun LookDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = modifier,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
    )
}
