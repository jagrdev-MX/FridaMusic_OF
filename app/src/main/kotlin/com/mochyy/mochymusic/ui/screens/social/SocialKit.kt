// the pieces every social page is built from: the dotted black page, the grey pills, the big action tiles, stat cards, shelves and avatars

package com.mochyy.mochymusic.ui.screens.social

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.recap.recapDots
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

internal object SocialColors {
    val Page = Color.Black
    val Sheet = Color(0xFF1E1E1E)
    val Card = Color(0xFF1C1C1E)
    val Pill = Color(0xFF3A3A3C)
    val Field = Color(0xFF4A4A4C)
    val Blank = Color(0xFF3F3F42)
    val Dots = Color.White.copy(alpha = 0.075f)
    val Soft = Color(0xFFB4B4BA)
    val Faint = Color(0xFF7C7C84)
    val Line = Color(0xFF4A4A4F)
}

// the dotted black page the profile and socials sit on; transparent lets the id card morph backdrop shine through
@Composable
internal fun SocialPage(
    modifier: Modifier = Modifier,
    dots: Boolean = true,
    transparent: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxSize()
            .then(if (transparent) Modifier else Modifier.background(SocialColors.Page))
            .then(if (dots && !transparent) Modifier.recapDots(color = { SocialColors.Dots }, spacing = 22.dp, radius = 1.4.dp) else Modifier),
    ) { content() }
}

@Composable
internal fun SocialText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.SemiBold,
    maxLines: Int = 1,
    tracking: Float = -0.02f,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    Text(
        text = text,
        color = color,
        fontFamily = InterFontFamily,
        fontSize = size,
        fontWeight = weight,
        letterSpacing = tracking.em,
        lineHeight = size * 1.12f,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = onTextLayout,
        modifier = modifier,
    )
}

/** The small grey pill with an optional icon in front: "+ Edit profile", "+ follow roo on mochy". */
@Composable
internal fun SocialPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = R.drawable.add,
    enabled: Boolean = true,
    color: Color = SocialColors.Pill,
    ink: Color = Color.White,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(CircleShape)
            .background(color)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        SocialText(text, 12.sp, color = ink)
    }
}

/** The big rounded tile with an icon and two lines of label, like "Listen together". */
@Composable
internal fun SocialTile(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 72.dp,
    color: Color = SocialColors.Card,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(color)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 18.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
        SocialText(label, 14.sp, maxLines = 2)
    }
}

// one of the listening time cards like "all time / 1h 21m"
@Composable
internal fun StatCard(label: String, value: String, modifier: Modifier = Modifier, width: Dp = 156.dp) {
    Column(
        modifier
            .width(width)
            .clip(RoundedCornerShape(14.dp))
            .background(SocialColors.Card)
            .padding(start = 15.dp, end = 15.dp, top = 22.dp, bottom = 12.dp),
    ) {
        SocialText(label, 13.sp, color = Color(0xFFCFCFD4), weight = FontWeight.Medium)
        SocialText(value, 28.sp, weight = FontWeight.SemiBold, tracking = -0.045f)
    }
}

// a round picture with no outline, or a soft grey circle while there isn't one
@Composable
internal fun SocialAvatar(url: Any?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(SocialColors.Blank),
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
