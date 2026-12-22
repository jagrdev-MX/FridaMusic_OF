// StreamInfoSheet.kt

package com.mochyy.mochymusic.ui.player.info

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.SignalPathKey
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.PlayingFrom
import com.mochyy.mochymusic.ui.player.info.analysis.AudioAnalysisBanner
import com.mochyy.mochymusic.ui.player.info.analysis.AudioAnalysisSheet
import com.mochyy.mochymusic.ui.player.menu.LocalMenuSheetStack
import com.mochyy.mochymusic.ui.player.menu.MenuSheetSurface
import com.mochyy.mochymusic.ui.player.menu.SongHeader
import com.mochyy.mochymusic.ui.player.menu.rememberMenuSheetStack
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import androidx.compose.foundation.layout.padding

/** "stream info": where the playing song comes from, and its whole road to the speaker */
@Composable
fun StreamInfoSheet(onDismiss: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val service = playerConnection.service
    val preload = if (BuildConfig.FRIDA_DISTRIBUTION == "local") {
        service.preloader.status.collectAsState().value
    } else null
    val metadata by playerConnection.mediaMetadata.collectAsState()
    val song = metadata ?: return
    var showForce by remember { mutableStateOf(false) }
    // pinned when the banner is tapped, so skipping ahead doesn't swap the song under a read halfway through
    var analysing by remember { mutableStateOf<Triple<MediaItem, MediaMetadata, String?>?>(null) }
    val stack = LocalMenuSheetStack.current ?: rememberMenuSheetStack()

    val from by remember(song.id) { service.playingFrom.map { it[song.id] }.distinctUntilChanged() }.collectAsState(initial = null)
    val stats = rememberStatsInput(service, song.id, song.duration * 1000L)
    val pass = rememberPassFacts(service)
    val levels by service.audioPass.levels.collectAsState()
    val (signalPathOn) = rememberPreference(SignalPathKey, defaultValue = true)
    // larping, the nerds get the level's gear story instead
    val larp = com.mochyy.mochymusic.ui.player.rememberLarpMode()
    val context = LocalContext.current
    val cards = if (larp != null) com.mochyy.mochymusic.ui.player.larpStatCards(larp) else remember(stats) { stats?.let { buildStatCards(context, it) }.orEmpty() }
    // with a usb dac, or anything audio pass took exclusively, the cards become the signal path
    val signalPath = stats?.takeIf { larp == null && signalPathOn && showsSignalPath(it, pass) }

    CompositionLocalProvider(LocalMenuSheetStack provides stack) {
        MenuSheetSurface(onDismiss = onDismiss, halfDetent = 0.72f, fullDetent = 0.94f) { _ ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = sheetHandleRoom())
                    .navigationBarsPadding(),
            ) {
                InfoColumn(modifier = Modifier.widthIn(max = 600.dp)) {
                    InfoSheetTitle(stringResource(R.string.ps_details_stream_info))
                    Spacer(Modifier.height(16.dp))
                    SongHeader(song)
                    InfoDivider()
                    InfoSectionTitle(stringResource(R.string.pc_info_provider))
                    Spacer(Modifier.height(12.dp))
                    ProviderRow(service, from, onForce = { showForce = true })
                    preload?.let { status ->
                        Spacer(Modifier.height(16.dp))
                        InfoSectionTitle(stringResource(R.string.frida_preload_title))
                        InfoCard { Text(preloadDescription(status), color = InfoMuted) }
                    }
                    NerdsDivider()
                    AudioAnalysisBanner(onClick = {
                        analysing = playerConnection.player.currentMediaItem?.takeIf { it.mediaId == song.id }?.let { Triple(it, song, from?.providerId) }
                    })
                    Spacer(Modifier.height(24.dp))
                    InfoSectionTitle(stringResource(if (signalPath != null) R.string.signal_path_title else R.string.pc_info_format_about))
                    Spacer(Modifier.height(14.dp))
                    if (signalPath != null) {
                        SignalPathSection(signalPath, pass, levels)
                    } else {
                        cards.forEachIndexed { index, card ->
                            if (index > 0) CardConnector()
                            StatCardView(card)
                        }
                    }
                }
            }
        }

        if (showForce) {
            ForceProviderSheet(currentProviderId = from?.providerId, onDismiss = { showForce = false })
        }

        analysing?.let { (item, pinned, providerId) ->
            AudioAnalysisSheet(item = item, song = pinned, providerId = providerId, onDismiss = { analysing = null })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderRow(service: MusicService, from: PlayingFrom?, onForce: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (from == null) {
            LoadingBar(width = 64.dp, height = 64.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                LoadingBar(width = 120.dp)
                Spacer(Modifier.height(10.dp))
                LoadingBar(width = 160.dp, height = 24.dp)
            }
            return@Row
        }
        ProviderLogo(from.providerId, from.name, 64.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = from.name,
                color = Color.White,
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.02).em,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // larping, the source swears it's handing over the master
            val larp = com.mochyy.mochymusic.ui.player.rememberLarpMode()
            val quality = if (larp != null) com.mochyy.mochymusic.ui.player.larpQualityText(larp) else from.quality
            quality?.let {
                Text(text = it, color = InfoMuted, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.height(8.dp))
            // side by side when they fit, the second one on its own line when they don't
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // only a module that publishes its code gets the star; others say nothing rather than a dead button
                val sourceUrl = service.sourceModules.module(from.providerId)?.info?.sourceUrl
                if (sourceUrl != null) {
                    InfoPill(text = stringResource(R.string.pc_star_github), filled = false, onClick = { runCatching { uriHandler.openUri(sourceUrl) } })
                }
                // a file on the phone has nowhere else to come from
                if (from.providerId != PlayingFrom.Device) {
                    InfoPill(text = stringResource(R.string.pc_info_force_change), filled = true, onClick = onForce)
                }
            }
        }
    }
}

@Composable
internal fun StatCardView(card: StatCard) {
    // lines arrive as the decoder and track open; the card grows into them instead of jumping
    InfoCard(modifier = Modifier.animateContentSize(spring(stiffness = 500f))) {
        Text(
            text = card.title,
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em,
        )
        Spacer(Modifier.height(8.dp))
        card.lines.forEach { (label, value) -> StatLine(label, value) }
    }
}
