package com.mochyy.mochymusic.ui.screens.setup.welcome

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.jagr.fridamusic.R

@Composable
internal fun FridaMascot(
    modifier: Modifier = Modifier,
    @DrawableRes pose: Int = R.drawable.frida_welcome,
) {
    Crossfade(
        targetState = pose,
        modifier = modifier,
        animationSpec = tween(durationMillis = 300),
        label = "fridaPose",
    ) { picture ->
        Image(
            painter = painterResource(picture),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
