// DeviceOutputSheet.kt

package com.mochyy.mochymusic.ui.player.menu

import android.media.AudioManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.SettingsBluetooth
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.UsbPassthroughKey
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.flow.MutableStateFlow
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink

/** "change playback": the volumes, then every output and paired device; picking one moves the song there, cast receivers and steered devices play it themselves */
@Composable
fun DeviceOutputSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val service = playerConnection?.service
    val audioManager =
        remember {
            context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        }
    val maxVolume =
        remember {
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        }

    val deviceVolume =
        remember {
            mutableFloatStateOf(
                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume,
            )
        }
    // the service's saved volume, not the player's: every song change set the player back to it
    val musicVolume by remember(service) { service?.playerVolume ?: MutableStateFlow(1f) }.collectAsState()

    val devices by remember { service?.audioOutputs?.devices ?: MutableStateFlow(emptyList()) }.collectAsState()
    val cast = service?.castConnectionHandler
    val castTargets by remember { cast?.targets ?: MutableStateFlow(emptyList()) }.collectAsState()
    val castingTo by remember { cast?.castDeviceName ?: MutableStateFlow(null) }.collectAsState()
    val isCasting by remember { cast?.isCasting ?: MutableStateFlow(false) }.collectAsState()
    val isConnecting by remember { cast?.isConnecting ?: MutableStateFlow(false) }.collectAsState()
    val castVolume by remember { cast?.castVolume ?: MutableStateFlow(1f) }.collectAsState()
    // the receiver tapped last, so its row can say it's connecting (a tv launching its player takes a few seconds)
    var tappedTarget by remember { mutableStateOf<String?>(null) }
    val (passthrough) = rememberPreference(UsbPassthroughKey, false)
    val anyChosen = devices.any { it.isChosen }
    // larping, whatever is really playing turns into the level's dac, fed straight from mochy
    val larp =
        com.mochyy.mochymusic.ui.player
            .rememberLarpMode()
    val larping = larp != null
    val larpName =
        larp
            ?.let {
                androidx.compose.ui.res
                    .stringResource(it.dac)
            }.orEmpty()
    val larpDetail =
        larp
            ?.let {
                com.mochyy.mochymusic.ui.player
                    .larpDacDetail(it)
            }.orEmpty()

    // a device this phone steers plays the song now, so its volume is the one that matters and picking an output here takes the song back
    val link = rememberDevicesLink()
    val steering by link.remote.target.collectAsState()
    val steeredNow by link.remote.now.collectAsState()
    val linkOutputs = rememberLinkOutputs(link)
    val steeringId = steering?.id
    val playingHere = steeringId == null && !isCasting

    // receivers are only looked for while this is open: discovery keeps the wifi radio busy
    DisposableEffect(cast) {
        cast?.startDiscovery()
        onDispose { cast?.stopDiscovery() }
    }

    MenuSheetSurface(onDismiss = onDismiss, halfDetent = 0.66f, fullDetent = 0.92f) { _ ->
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(top = sheetHandleRoom())
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 28.dp),
        ) {
            SectionLabel(stringResource(R.string.ps_device_change_playback))

            val steeredName = steering?.name
            val steeredVolume = steeredNow?.volume
            if (steeredName != null && steeredVolume != null) {
                VolumeCard(
                    icon = R.drawable.volume_up,
                    title = steeredName,
                    value = steeredVolume,
                    onValueChange = { next -> link.remote.setVolume(next) },
                )
            } else if (isCasting) {
                VolumeCard(
                    icon = R.drawable.volume_up,
                    title = castingTo ?: stringResource(R.string.ps_device_cast_device),
                    value = castVolume,
                    onValueChange = { next -> cast?.setVolume(next) },
                )
            } else {
                VolumeCard(
                    icon = R.drawable.volume_up,
                    title = android.os.Build.MODEL ?: stringResource(R.string.ps_device_this_device),
                    value = deviceVolume.floatValue,
                    onValueChange = { next ->
                        deviceVolume.floatValue = next
                        audioManager.setStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            (next * maxVolume).toInt(),
                            0,
                        )
                    },
                )

                Spacer(modifier = Modifier.height(10.dp))

                VolumeCard(
                    icon = R.drawable.music_note,
                    title = stringResource(R.string.ps_device_music_volume),
                    value = musicVolume,
                    onValueChange = { next -> service?.playerVolume?.value = next },
                )
            }

            Spacer(modifier = Modifier.height(22.dp))
            SectionLabel(stringResource(R.string.ps_device_play_on))

            Column(modifier = Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeviceRow(
                    label = stringResource(R.string.ps_device_automatic),
                    detail = stringResource(R.string.ps_device_automatic_desc),
                    icon = Icons.Rounded.AutoMode,
                    selected = !anyChosen && playingHere,
                    onClick = {
                        if (isCasting) cast?.disconnect()
                        if (steeringId != null) link.remote.stop()
                        service?.setPreferredAudioDevice(null)
                    },
                )
                devices.forEach { device ->
                    val larpRow = larping && device.isActive && !isCasting
                    DeviceRow(
                        label = if (larpRow) larpName else deviceLabel(device),
                        detail = if (larpRow) larpDetail else deviceDetail(device, passthrough),
                        icon = if (larpRow) AudioOutputs.Kind.USB.icon() else device.kind.icon(),
                        selected = device.isChosen && playingHere,
                        playing = device.isActive && playingHere,
                        onClick = {
                            if (isCasting) cast?.disconnect()
                            if (steeringId != null) link.remote.stop()
                            service?.setPreferredAudioDevice(device.id)
                        },
                    )
                }
            }

            if (castTargets.isNotEmpty() || isCasting || linkOutputs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(22.dp))
                SectionLabel(stringResource(R.string.ps_device_other_devices))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    linkOutputs.forEach { device -> LinkOutputRow(link, device, steered = device.id == steeringId) }
                    if (isCasting) {
                        DeviceRow(
                            label = castingTo ?: stringResource(R.string.ps_device_cast_device),
                            detail = stringResource(R.string.ps_device_casting_here),
                            icon = Icons.Rounded.CastConnected,
                            selected = true,
                            onClick = { cast?.disconnect() },
                        )
                    }
                    castTargets.filter { it.name != castingTo }.forEach { target ->
                        val connecting = isConnecting && tappedTarget == target.id
                        DeviceRow(
                            label = target.name,
                            detail =
                                if (connecting) {
                                    stringResource(R.string.cast_connecting)
                                } else {
                                    target.detail
                                        ?: stringResource(R.string.ps_device_cast)
                                },
                            icon = Icons.Rounded.Cast,
                            onClick = {
                                tappedTarget = target.id
                                cast?.connectTo(target.id)
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            DeviceRow(
                label = stringResource(R.string.ps_device_pair_new),
                detail = stringResource(R.string.ps_device_opens_bluetooth),
                icon = Icons.Rounded.SettingsBluetooth,
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content
                                .Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun deviceLabel(device: AudioOutputs.Device): String =
    device.name.ifBlank {
        when (device.kind) {
            AudioOutputs.Kind.PHONE -> stringResource(R.string.ps_device_this_phone)
            AudioOutputs.Kind.WIRED -> stringResource(R.string.ps_device_wired_headphones)
            AudioOutputs.Kind.USB -> stringResource(R.string.ps_device_usb_audio)
            AudioOutputs.Kind.BLUETOOTH -> stringResource(R.string.ps_device_bluetooth_device)
            AudioOutputs.Kind.HDMI -> stringResource(R.string.hdmi)
        }
    }

// a dac says what it takes, so that's shown; the rest just say what they are
@Composable
private fun deviceDetail(
    device: AudioOutputs.Device,
    passthrough: Boolean,
): String {
    val kind =
        when (device.kind) {
            AudioOutputs.Kind.PHONE -> stringResource(R.string.ps_device_speaker)
            AudioOutputs.Kind.WIRED -> stringResource(R.string.ps_device_headphone_jack)
            AudioOutputs.Kind.USB -> stringResource(R.string.ps_device_usb_dac)
            AudioOutputs.Kind.BLUETOOTH -> stringResource(R.string.pc_stat_bluetooth)
            AudioOutputs.Kind.HDMI -> stringResource(R.string.hdmi)
        }
    val takes =
        listOfNotNull(
            device.maxSampleRate?.let { stringResource(R.string.ps_device_up_to_khz, it / 1000) },
            device.bitDepths.maxOrNull()?.let { "$it-bit" },
        ).takeIf { device.kind == AudioOutputs.Kind.USB }.orEmpty()
    val bypass =
        stringResource(R.string.ps_device_passthrough_on).takeIf {
            passthrough && device.kind == AudioOutputs.Kind.USB &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        }
    return (
        listOf(kind) + takes + listOfNotNull(bypass) +
            listOfNotNull(stringResource(R.string.ps_device_playing).takeIf { device.isActive })
    ).joinToString(" · ")
}

private fun AudioOutputs.Kind.icon(): ImageVector =
    when (this) {
        AudioOutputs.Kind.PHONE -> Icons.Rounded.Smartphone
        AudioOutputs.Kind.WIRED -> Icons.Rounded.Headphones
        AudioOutputs.Kind.USB -> Icons.Rounded.Usb
        AudioOutputs.Kind.BLUETOOTH -> Icons.Rounded.Bluetooth
        AudioOutputs.Kind.HDMI -> Icons.Rounded.Tv
    }

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = Color(0xFF8A8A8A),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
internal fun VolumeCard(
    icon: Int,
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MenuRowSurface)
                .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SheetIcon(icon, tint = Color.White)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.volume_down),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp),
            )
            LineSlider(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.volume_up),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun DeviceRow(
    label: String,
    detail: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    selected: Boolean = false,
    playing: Boolean = false,
) {
    val checkAlpha by animateFloatAsState(if (selected) 1f else 0f, label = "deviceCheck")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected || playing) Color.White.copy(alpha = 0.10f) else MenuRowSurface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = RemoteFocus,
                    onClick = onClick,
                ).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                // a dac's line (kind, rates, bit depth, passthrough) runs long: it wraps instead of losing its end
                Text(
                    text = detail,
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(22.dp)
                    .graphicsLayer { alpha = checkAlpha }
                    .clip(CircleShape)
                    .background(Color.White),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
        }
    }
}
