// SeamBlur.kt

package com.mochyy.mochymusic.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.mochyy.mochymusic.ui.component.GlassPillBackground
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.BlurDirection
import com.mochyy.mochymusic.ui.component.ProgressiveGlassBackground
import com.mochyy.mochymusic.ui.component.rememberProgressiveBlur
import com.mochyy.mochymusic.ui.component.rememberGlassBlurAvailable
import com.mochyy.mochymusic.ui.player.models.TrackInfo
import com.mochyy.mochymusic.ui.theme.PlayerColorExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SeamBlur(
    glassState: GlassState,
    progressProvider: () -> Float,
    trackInfo: TrackInfo,
    maxHeight: Dp,

    fadeProvider: () -> Float = { 1f },
    /** how far the controls (and with them the bottom of the cover) were moved, px down; read while placing only */
    offsetProvider: () -> Float = { 0f },
    // the selector's cards draw the no-blur look: they can't blur the live player under them
    noBlur: Boolean = false,
) {
    if (trackInfo.thumbnailUrl == null) return
    if (com.mochyy.mochymusic.ui.theme.LookTheme.noBlur || com.mochyy.mochymusic.ui.theme.LookTheme.noCoverTint) return

    val shouldExist by remember { derivedStateOf { progressProvider() > 0f } }
    if (!shouldExist) return

    val context = LocalContext.current
    // live glass blur works on android 10+ (native on 12+, gpu dual-kawase on 10-11)
    val blurAvailable = rememberGlassBlurAvailable() && !noBlur

    val lowQuality = com.mochyy.mochymusic.ui.component.LocalBlurQuality.current == com.mochyy.mochymusic.constants.BlurQuality.LOW

    val bandTop = maxHeight * 0.52f
    val bandBottom = maxHeight * 0.74f

    var scrimColor by remember(trackInfo.mediaId, trackInfo.thumbnailUrl) {
        mutableStateOf(trackInfo.thumbnailUrl?.let { SeamScrimCache.get(it) } ?: Color.Black)
    }
    LaunchedEffect(trackInfo.mediaId, trackInfo.thumbnailUrl) {
        val url = trackInfo.thumbnailUrl ?: return@LaunchedEffect
        SeamScrimCache.get(url)?.let {
            scrimColor = it
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(100, 100)
                    .allowHardware(false)
                    .memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
                    .build()
                val bitmap = context.imageLoader.execute(request).image?.toBitmap()
                if (bitmap != null) {
                    val palette = withContext(Dispatchers.Default) {
                        Palette.from(bitmap)
                            .maximumColorCount(8)
                            .resizeBitmapArea(100 * 100)
                            .generate()
                    }
                    val colors = PlayerColorExtractor.extractGradientColors(
                        palette = palette,
                        fallbackColor = android.graphics.Color.BLACK,
                    )
                    val picked = colors.getOrNull(1) ?: Color.Black
                    SeamScrimCache.put(url, picked)
                    scrimColor = picked
                }
            } catch (_: Exception) {
            }
        }
    }

    // the band is invisible for the first half of every open and close and whenever a page is up, but its three layers were still drawn then blur passes and all, so only draw it while it can show, the colour above stays composed so it isn't extracted again each time the band comes back
    val drawn by remember { derivedStateOf { progressProvider() > 0.5f && fadeProvider() > 0f } }
    if (!drawn) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(bandBottom - bandTop)
            .offset { IntOffset(0, (bandTop.toPx() + offsetProvider()).roundToInt()) }
            .graphicsLayer {

                val p = progressProvider()
                alpha = ((p - 0.5f) / 0.45f).coerceIn(0f, 1f) * fadeProvider().coerceIn(0f, 1f)
            }
    ) {
        if (blurAvailable && rememberProgressiveBlur()) ProgressiveGlassBackground(
            state = glassState,
            // keep low quality lighter than high instead of stacking 8 heavy passes on android 12
            maxBlurRadius = { 60f },
            direction = BlurDirection.TopToBottom,
            steps = if (lowQuality) 3 else 5,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        ) else if (blurAvailable) GlassPillBackground(
            state = glassState,
            blurRadius = { 130f },
            tileMode = android.graphics.Shader.TileMode.CLAMP,
            // faded top and bottom by the blur effect itself rather than by dst in a gradient over the glass in an offscreen layer of its own
            mask = SeamMask,
            fallbackMaskMode = 1,
            fallbackMaskParam = 0.25f,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bandBottom - bandTop)
                .background(
                    Brush.verticalGradient(
                        colorStops = Array(17) { i ->
                            val t = i / 16f
                            val tri = 1f - kotlin.math.abs(t * 2f - 1f)
                            val eased = tri * tri * tri * (tri * (tri * 6f - 15f) + 10f)
                            t to scrimColor.copy(alpha = 0.38f * eased)
                        }
                    )
                )
        )
    }
}

private val SeamScrimCache = android.util.LruCache<String, Color>(32)

private val SeamMask = Brush.verticalGradient(
    0f to Color.Transparent,
    0.25f to Color.Black,
    0.8f to Color.Black,
    1f to Color.Transparent,
)
