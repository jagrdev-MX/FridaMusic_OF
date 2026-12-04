// ControllingPill.kt

package com.mochyy.mochymusic.ui.screens.devices

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.remote.RemoteTarget
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.pressBounce

private val PillSurface = Color(0xFF1C1C1F)
private val AwayRed = Color(0xFFFF5C5C)

// a small pill over the mini player while this phone steers another device: its icon and a green or red light, tapping it opens that device
@Composable
fun ControllingPill(modifier: Modifier = Modifier) {
    val link = rememberDevicesLink()
    val target by link.remote.target.collectAsState()
    val reachable by link.remote.reachable.collectAsState()
    val sheets = LocalZoomOutOverlayState.current
    // the icon stays put while the pill shrinks away
    var shown by remember { mutableStateOf<RemoteTarget?>(null) }
    LaunchedEffect(target) { target?.let { shown = it } }

    AnimatedVisibility(
        visible = target != null,
        enter = fadeIn(tween(220)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = 500f), initialScale = 0.6f),
        exit = fadeOut(tween(180)) + scaleOut(tween(200), targetScale = 0.6f),
        modifier = modifier,
    ) {
        val device = target ?: shown ?: return@AnimatedVisibility
        val interaction = remember { MutableInteractionSource() }
        val label = stringResource(R.string.remote_controlling, device.name)
        Row(
            Modifier
                .semantics { contentDescription = label }
                .pressBounce(interaction, pressedScale = 0.92f)
                .clip(CircleShape)
                .background(PillSurface)
                .clickable(interactionSource = interaction, indication = RemoteFocus) { sheets.showDeviceSheet(link, device.id) }
                .padding(start = 10.dp, end = 9.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(device.kind.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (reachable) LiveGreen else AwayRed))
        }
    }
}
