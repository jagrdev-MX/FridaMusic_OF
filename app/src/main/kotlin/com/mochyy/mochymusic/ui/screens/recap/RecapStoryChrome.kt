// RecapStoryChrome.kt

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.InterFontFamily

// one thin bar per chapter along the top, the current one filling as it plays
@Composable
internal fun RecapProgressBar(
    segmentCount: Int,
    activeIndex: () -> Int,
    activeProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = modifier) {
        for (i in 0 until segmentCount.coerceAtLeast(1)) {
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = r)
                        val active = activeIndex()
                        val fill = when {
                            i < active -> 1f
                            i > active -> 0f
                            else -> activeProgress().coerceIn(0f, 1f)
                        }
                        if (fill > 0.002f) drawRoundRect(Color.White, size = Size(size.width * fill, size.height), cornerRadius = r)
                    },
            )
        }
    }
}

// a small "Paused" pill while a double tap holds the story
@Composable
internal fun RecapPausedPill(alpha: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .graphicsLayer {
                val a = alpha()
                this.alpha = a
                val sc = 0.9f + 0.1f * a
                scaleX = sc
                scaleY = sc
            }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = stringResource(R.string.rc_new_paused),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.92f),
        )
    }
}

// the first time: the story dims and shows its three gestures until you tap
@Composable
internal fun RecapHintOverlay(alpha: () -> Float, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.68f)),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(54.dp),
            modifier = Modifier.graphicsLayer {
                val a = alpha().coerceIn(0f, 1f)
                val sc = 0.94f + 0.06f * a
                scaleX = sc
                scaleY = sc
                translationY = (1f - a) * 18.dp.toPx()
            },
        ) {
            HintRow(stringResource(R.string.rc_new_hint_double_tap))
            HintRow(stringResource(R.string.rc_new_hint_tap_next))
            HintRow(stringResource(R.string.rc_new_hint_hold_share))
        }
    }
}

@Composable
private fun HintRow(label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(
            painter = painterResource(R.drawable.touch_hold),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.90f),
        )
    }
}
