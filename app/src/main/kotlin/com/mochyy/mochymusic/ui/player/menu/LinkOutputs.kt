// LinkOutputs.kt

package com.mochyy.mochymusic.ui.player.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.phone.PairedDevice
import com.mochyy.mochymusic.ui.screens.devices.DevicesLink
import com.mochyy.mochymusic.ui.screens.devices.icon

// the paired devices around right now that this phone may steer, the ones the change playback sheet can move the song to
@Composable
internal fun rememberLinkOutputs(link: DevicesLink): List<PairedDevice> {
    val live by link.host.live.collectAsState()
    val devices by link.host.devices.collectAsState()
    return remember(live, devices) {
        link.host.liveDevices().mapNotNull { around -> devices.firstOrNull { it.id == around.id && it.remoteControl } }
    }
}

// one paired device as a place to play: picking it moves what plays here over there and this phone steers it, the one already steered shows as picked
@Composable
internal fun LinkOutputRow(link: DevicesLink, device: PairedDevice, steered: Boolean) {
    DeviceRow(
        label = device.name,
        detail = stringResource(if (steered) R.string.ps_device_link_playing_there else R.string.ps_device_link_play_there),
        icon = device.kind.icon,
        selected = steered,
        onClick = {
            if (!steered) {
                link.remote.start(device, handOver = false)
                link.remote.handOver()
            }
        },
    )
}
