package com.mochyy.mochymusic.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AnimateQualityBadgeKey
import com.mochyy.mochymusic.constants.ShowAnimatedQualityBadgeKey
import com.mochyy.mochymusic.constants.ShowQualityBadgeDetailsKey
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.StreamDetails
import com.mochyy.mochymusic.playback.StreamFacts
import com.mochyy.mochymusic.LocalArtworkColor
import com.mochyy.mochymusic.ui.component.GlassPillBackground
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.theme.ArtworkPalette
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.AppMotion
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/** The selected track on the active player, never a prepared standby or a cached provider claim. */
@Composable
@OptIn(UnstableApi::class)
private fun activeAudioFormat(player: ExoPlayer?, mediaId: String): Format? {
    val selected = remember(player, mediaId) { mutableStateOf<Format?>(null) }
    DisposableEffect(player, mediaId) {
        if (player == null) return@DisposableEffect onDispose { }
        fun refresh() {
            selected.value = if (player.currentMediaItem?.mediaId == mediaId) {
                StreamFacts.selectedAudio(player.currentTracks)
            } else null
        }
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refresh()
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) = refresh()
        }
        player.addListener(listener)
        refresh()
        onDispose { player.removeListener(listener) }
    }
    return selected.value
}

private enum class QualityTier(val label: Int) {
    AUDIO(R.string.player_quality_audio),
    LOW(R.string.player_quality_low),
    NORMAL(R.string.player_quality_normal),
    HIGH(R.string.player_quality_high),
    VERY_HIGH(R.string.player_quality_very_high),
    LOSSLESS(R.string.player_quality_lossless),
    HI_RES(R.string.player_quality_hires),
    ATMOS(R.string.player_quality_atmos),
}

@OptIn(UnstableApi::class)
private fun verifiedBitrate(format: Format, details: StreamDetails): Int? =
    format.averageBitrate.takeIf { it > 0 } ?: format.bitrate.takeIf { it > 0 }
        ?: details.bitrate?.takeIf {
            it > 0 && details.mediaId != null &&
                details.sampleMime == format.sampleMimeType && details.codecs == format.codecs
        }

@OptIn(UnstableApi::class)
private fun qualityTier(format: Format?, details: StreamDetails): QualityTier {
    if (format == null) return QualityTier.AUDIO
    val codec = StreamFacts.codecOf(format.sampleMimeType, format.codecs)
    // JOC identifies the selected encoded Atmos stream; an advertised module mode is insufficient.
    if (format.sampleMimeType == MimeTypes.AUDIO_E_AC3_JOC || format.codecs?.lowercase() == "ec+3") return QualityTier.ATMOS
    if (codec == "FLAC" || codec == "ALAC") {
        // Conservative Hi-Res rule: source >=24-bit AND source rate >48 kHz.
        // PCM output depth, an FLAC extension, and provider names are not source proof.
        val matchingInput = details.mediaId != null &&
            details.sampleMime == format.sampleMimeType && details.codecs == format.codecs
        val depth = details.sourceBitDepth?.takeIf { matchingInput }
        val rate = format.sampleRate.takeIf { it > 0 } ?: details.sampleRate?.takeIf { matchingInput }
        return if (depth != null && depth >= 24 && rate != null && rate > 48_000) QualityTier.HI_RES else QualityTier.LOSSLESS
    }
    if (codec !in setOf("AAC", "HE-AAC", "OPUS", "VORBIS", "MP3", "E-AC-3", "AC-3", "AC-4")) return QualityTier.AUDIO
    val bitrate = verifiedBitrate(format, details) ?: return QualityTier.AUDIO
    return when {
        codec == "AAC" && bitrate >= 300_000 -> QualityTier.VERY_HIGH
        bitrate >= 128_000 -> QualityTier.HIGH
        bitrate >= 80_000 -> QualityTier.NORMAL
        bitrate > 0 -> QualityTier.LOW
        else -> QualityTier.AUDIO
    }
}

/** A compact glass tag centered between the time values; details open only when enabled. */
@Composable
@OptIn(UnstableApi::class)
internal fun AnimatedAudioQualityBadge(service: MusicService, glassState: GlassState, mediaId: String, modifier: Modifier = Modifier) {
    val (visible) = rememberPreference(ShowAnimatedQualityBadgeKey, true)
    if (!visible) return
    val (animate) = rememberPreference(AnimateQualityBadgeKey, true)
    val (showDetails) = rememberPreference(ShowQualityBadgeDetailsKey, false)
    val player by service.playerFlow.collectAsState()
    val format = activeAudioFormat(player, mediaId)
    val details by remember(player) {
        player?.let(service::inspectorOf)?.details ?: MutableStateFlow(StreamDetails())
    }.collectAsState()
    val confirmed = details.takeIf { it.mediaId == mediaId } ?: StreamDetails()
    val tier = qualityTier(format, confirmed)
    val matchingInput = format != null && confirmed.sampleMime == format.sampleMimeType && confirmed.codecs == format.codecs
    val bitrate = format?.let { verifiedBitrate(it, confirmed) }
    val technical = if (showDetails && format != null) listOfNotNull(
        bitrate?.let { "${it / 1000} kbps" },
        format.sampleRate.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f kHz", it / 1000f) },
        confirmed.sourceBitDepth?.takeIf { matchingInput && tier in setOf(QualityTier.LOSSLESS, QualityTier.HI_RES) }?.let { "$it-bit" },
    ).joinToString(" / ") else ""
    val motion = animate && AppMotion.durationScale.scaleFactor > 0f
    var detailsOpen by remember { mutableStateOf(false) }
    val artworkColor = LocalArtworkColor.current
    val artworkAccent = remember(artworkColor) { ArtworkPalette.from(artworkColor).accent }
    val accent by animateColorAsState(
        targetValue = artworkAccent,
        animationSpec = tween(if (motion) 220 else 0),
        label = "quality accent",
    )
    val entrance = remember(mediaId) { Animatable(0f) }
    LaunchedEffect(mediaId, tier, player, motion) {
        if (motion) {
            entrance.snapTo(0f)
            entrance.animateTo(1f, tween(320))
        } else entrance.snapTo(1f)
    }
    val shape = RoundedCornerShape(50.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = entrance.value
                translationY = -(1f - entrance.value) * 4.dp.toPx()
            }
            .then(if (motion) Modifier.animateContentSize(tween(220)) else Modifier)
            .heightIn(min = 17.dp)
            .clip(shape)
            .then(if (showDetails && technical.isNotEmpty()) Modifier.clickable { detailsOpen = true } else Modifier),
    ) {
        GlassPillBackground(
            state = glassState,
            blurRadius = { 10f },
            tint = Color.Black.copy(alpha = 0.22f),
            accentWash = { accent.copy(alpha = 0.10f) },
            shape = shape,
            modifier = Modifier.matchParentSize(),
        )
        Box(Modifier.matchParentSize().border(0.75.dp, accent.copy(alpha = 0.38f), shape))
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.graphic_eq),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(9.dp),
            )
            Spacer(Modifier.width(3.dp))
            key(mediaId) {
                // A promoted player refreshes the label even if its source has the same tier.
                AnimatedContent(
                    targetState = tier to player,
                    transitionSpec = {
                        fadeIn(tween(if (motion) 320 else 0)) togetherWith
                            fadeOut(tween(if (motion) 460 else 0))
                    },
                    label = "audio quality",
                ) { (shown, _) ->
                    Text(
                        text = stringResource(shown.label),
                        color = accent,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            lineHeight = 10.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (showDetails && technical.isNotEmpty()) {
            DropdownMenu(expanded = detailsOpen, onDismissRequest = { detailsOpen = false }) {
                Text(text = technical, modifier = Modifier.padding(12.dp))
            }
        }
    }
}
