package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mochyy.mochymusic.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DepthPullRefreshIndicator(
    isRefreshing: Boolean,
    state: PullToRefreshState,
    modifier: Modifier = Modifier,
    blurEnabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .zIndex(1f)
            // Move the whole padded layer, not a child outside its blur render target.
            .offset { IntOffset(0, (state.distanceFraction.coerceIn(0f, 2f) * 40.dp.toPx()).toInt()) }
            .graphicsLayer {
                val fraction = if (isRefreshing) 1f else state.distanceFraction.coerceIn(0f, 1f)
                val reveal = FastOutSlowInEasing.transform(fraction)
                alpha = reveal
                scaleX = 0.82f + 0.18f * reveal
                scaleY = 0.82f + 0.18f * reveal
                renderEffect = if (blurEnabled) {
                    BlurEffectCache.element((1f - reveal) * 16.dp.toPx())
                } else null
            }
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            color = PullToRefreshDefaults.indicatorContainerColor,
            contentColor = PullToRefreshDefaults.indicatorColor,
            shadowElevation = PullToRefreshDefaults.Elevation,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = PullToRefreshDefaults.indicatorColor,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.refresh),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp).graphicsLayer {
                            rotationZ = state.distanceFraction.coerceIn(0f, 2f) * 180f
                        },
                    )
                }
            }
        }
    }
}
