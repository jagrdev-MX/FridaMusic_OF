// StatsInputs.kt

package com.mochyy.mochymusic.ui.player.info

import android.content.Context
import android.media.AudioManager
import android.media.MediaCodecList
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AudioNormalizationKey
import com.mochyy.mochymusic.constants.CrossmixMode
import com.mochyy.mochymusic.constants.CrossmixModeKey
import com.mochyy.mochymusic.constants.DefaultTransitionMode
import com.mochyy.mochymusic.constants.HiResOutputKey
import com.mochyy.mochymusic.constants.MusicHapticsEnabledKey
import com.mochyy.mochymusic.constants.SkipSilenceKey
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.StreamDetails
import com.mochyy.mochymusic.playback.audio.pass.AudioPass
import com.mochyy.mochymusic.playback.audio.pass.usesAAudio
import com.mochyy.mochymusic.ui.player.rememberMusicVolume
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** everything stats for nerds and the signal path read for one song, gathered from the service, audio lab and the settings */
@Composable
internal fun rememberStatsInput(service: MusicService, mediaId: String, durationMs: Long): StatsInput? {
    val playerConnection = LocalPlayerConnection.current ?: return null
    val context = LocalContext.current
    val player by service.playerFlow.collectAsState()
    val details by remember(player) {
        player?.let(service::inspectorOf)?.details ?: MutableStateFlow(StreamDetails())
    }.collectAsState()
    val facts by remember(mediaId) { playerConnection.streamFacts(mediaId) }.collectAsState(initial = null)
    val format by playerConnection.currentFormat.collectAsState(initial = null)
    val from by remember(mediaId) { service.playingFrom.map { it[mediaId] } }.collectAsState(initial = null)
    val devices by service.audioOutputs.devices.collectAsState()
    val mixer by service.audioOutputs.mixer.collectAsState()
    val volume by service.playerVolume.collectAsState()
    val castName by remember { service.castConnectionHandler?.castDeviceName ?: MutableStateFlow(null) }.collectAsState()
    val casting by remember { service.castConnectionHandler?.isCasting ?: MutableStateFlow(false) }.collectAsState()
    val eq by service.audioLab.eq.collectAsState()
    val reverb by service.audioLab.reverb.collectAsState()
    val loudness by service.audioLab.loudness.collectAsState()
    val spatial by service.audioLab.spatial.collectAsState()
    val curve by service.audioLab.volume.collectAsState()
    val playback by service.audioLab.playback.collectAsState()
    val (normalize) = rememberPreference(AudioNormalizationKey, true)
    val (skipSilence) = rememberPreference(SkipSilenceKey, false)
    val (haptics) = rememberPreference(MusicHapticsEnabledKey, false)
    val (hiRes) = rememberPreference(HiResOutputKey, false)
    val (crossmixMode) = rememberPreference(CrossmixModeKey, DefaultTransitionMode.name)
    val systemMixerRate = remember {
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
    }
    val hardware by produceState<Boolean?>(initialValue = null, details.decoderName) {
        value = details.decoderName?.let { name -> withContext(Dispatchers.Default) { isHardwareDecoder(name) } }
    }

    val transitions = when (runCatching { CrossmixMode.valueOf(crossmixMode) }.getOrNull()) {
        CrossmixMode.CROSSMIX -> stringResource(R.string.pc_stat_crossmix)
        CrossmixMode.AUTO_CROSSFADE, CrossmixMode.MANUAL_CROSSFADE -> stringResource(R.string.pc_stat_crossfade)
        else -> null
    }
    val activeDevice = devices.firstOrNull { it.isActive }
    val passthrough = rememberPassthroughStat(service, activeDevice)
    return StatsInput(
        mediaId = mediaId,
        details = details.takeIf { it.mediaId == null || it.mediaId == mediaId } ?: StreamDetails(mediaId = mediaId),
        facts = facts,
        // youtube's record only describes youtube's stream
        youtubeFormat = format?.takeIf { from?.providerId == SourceModules.YouTubeId && service.streamFacts.value[mediaId] == null },
        from = from,
        durationMs = durationMs,
        playerVolume = volume,
        decoderHardware = hardware,
        device = activeDevice,
        mixer = mixer,
        systemMixerRate = systemMixerRate,
        castingTo = castName.takeIf { casting },
        effects = EffectsSnapshot(
            equalizerBands = eq.nodes.size.takeIf { eq.enabled },
            spatial = spatial.enabled,
            mono = spatial.mono,
            reverb = reverb.enabled,
            loudness = loudness.enabled,
            volumeCurve = curve.enabled,
            normalize = normalize,
            skipSilence = skipSilence,
            haptics = haptics,
            transitions = transitions,
            speed = playback.speed,
            pitch = playback.pitch,
            hiResWanted = hiRes,
            floatAllowed = service.audioOutputs.floatAllowed,
        ),
        passthrough = passthrough,
    )
}

/** what audio pass is doing right now, for the signal path */
@Composable
internal fun rememberPassFacts(service: MusicService): PassFacts {
    val status by service.audioPass.status.collectAsState()
    val dacVolume by service.audioPass.dacVolume.collectAsState()
    // only aaudio's exclusive streams get scaled by the phone's volume, so only they listen for it
    val aaudio = (status as? AudioPass.Status.Playing)?.mode?.usesAAudio == true
    val androidVolume = if (aaudio) rememberMusicVolume(listening = true).shown else null
    return PassFacts(status, androidVolume, dacVolume?.currentDb)
}

private val hardwareDecoders = ConcurrentHashMap<String, Boolean>()

// android 10+ says outright; before that a google or c2.android software decoder gives itself away by name
private fun isHardwareDecoder(name: String): Boolean = hardwareDecoders.getOrPut(name) {
    val info = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.firstOrNull { it.name == name } }.getOrNull()
    // a decoder the phone doesn't list is mochy's own (libflac, ffmpeg), which always runs in software
    if (info == null) return@getOrPut false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        info.isHardwareAccelerated
    } else {
        val lower = name.lowercase()
        !(lower.startsWith("omx.google.") || lower.startsWith("c2.android.") || lower.contains(".sw."))
    }
}
