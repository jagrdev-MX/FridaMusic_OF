package com.mochyy.mochymusic.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

/** Static, untinted art. Only a change of pose starts a transition. */
@Composable
fun FridaMascot(
    @DrawableRes pose: Int,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    Crossfade(targetState = pose, modifier = modifier, animationSpec = tween(300), label = "fridaPose") { picture ->
        val request = remember(context, picture) {
            // Disable the app-wide load fade: only pose changes should crossfade.
            ImageRequest.Builder(context).data(picture).crossfade(false).build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
