package com.mochyy.mochymusic.ui.player.info.analysis

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.analysis.AudioAnalysisRepository
import com.mochyy.mochymusic.playback.analysis.AudioReport
import com.mochyy.mochymusic.playback.analysis.SpectrumMeter
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.info.InfoCard
import com.mochyy.mochymusic.ui.player.info.InfoColumn
import com.mochyy.mochymusic.ui.player.info.InfoMuted
import com.mochyy.mochymusic.ui.player.info.InfoPill
import com.mochyy.mochymusic.ui.player.info.InfoSheetTitle
import com.mochyy.mochymusic.ui.player.menu.MenuAnimMillis
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.player.menu.MenuSheetSurface
import com.mochyy.mochymusic.ui.player.menu.SongHeader
import kotlinx.coroutines.delay
import java.util.Locale

private val CardGap = 12.dp

/** "audio analysis": the whole song read once, sample by sample, for the nerds; it only runs while this is open */
@Composable
fun AudioAnalysisSheet(item: MediaItem, song: MediaMetadata, providerId: String?, onDismiss: () -> Unit) {
    val repository = LocalPlayerConnection.current?.service?.audioAnalysis ?: return
    val key = remember(item.mediaId, providerId) { repository.keyOf(item, providerId) }
    val fallbackMs = song.duration * 1_000L
    DisposableEffect(key) {
        repository.start(item, key, fallbackMs)
        onDispose { repository.stop(key) }
    }

    MenuSheetSurface(onDismiss = onDismiss, halfDetent = 0.9f, fullDetent = 0.94f) { _ ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = sheetHandleRoom())
                .navigationBarsPadding(),
        ) {
            InfoColumn(modifier = Modifier.widthIn(max = 600.dp)) {
                InfoSheetTitle(stringResource(R.string.aa_title))
                Spacer(Modifier.height(16.dp))
                SongHeader(song)
                Spacer(Modifier.height(18.dp))
                AnalysisBody(repository, key, onAgain = { repository.start(item, key, fallbackMs, again = true) })
            }
        }
    }
}

// the progress ticks four times a second, so only this part of the sheet hears about them
@Composable
private fun AnalysisBody(repository: AudioAnalysisRepository, key: String, onAgain: () -> Unit) {
    val state by repository.state.collectAsState()
    // the report's cards are a lot to lay out, so they wait for the sheet's own slide to finish
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(MenuAnimMillis.toLong())
        settled = true
    }
    val mine = state?.takeIf { it.key == key }
    when {
        mine is AudioAnalysisRepository.State.Done && settled -> ReportCards(mine.report, onAgain)
        mine is AudioAnalysisRepository.State.Failed -> FailedCard(onAgain)
        else -> ReadingCard(mine as? AudioAnalysisRepository.State.Reading, key)
    }
}

@Composable
private fun ReportCards(report: AudioReport, onAgain: () -> Unit) {
    val cutoff = report.fidelity.cutoffHz
    Column(verticalArrangement = Arrangement.spacedBy(CardGap)) {
        VerdictCard(report)
        SpectrogramCard(report.spectrogram, report.file.durationMs, cutoff)
        SpectrumCard(report.spectrum, cutoff)
        LoudnessCard(report.loudness, report.levels)
        DynamicsCard(report.levels)
        report.stereo?.let { StereoCard(it) }
        ToneCard(report.tone)
        MasteringCard(report.mastering)
        FileCard(report)
        HowItsMeasured()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.aa_read_in, decimal(report.tookMs / 1_000f)),
                color = InfoMuted,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            InfoPill(text = stringResource(R.string.aa_read_again), filled = false, onClick = onAgain)
        }
    }
}

@Composable
private fun HowItsMeasured() {
    Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
        StatLabel(stringResource(R.string.aa_how_title))
        Spacer(Modifier.height(6.dp))
        Text(text = stringResource(R.string.aa_how_body), color = InfoMuted, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun ReadingCard(reading: AudioAnalysisRepository.State.Reading?, key: String) {
    val startedAt = remember(key) { SystemClock.elapsedRealtime() }
    val progress = reading?.progress ?: 0f
    val shown by animateFloatAsState(progress, tween(260), label = "analysis progress")
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    val preview = reading?.preview
    LaunchedEffect(preview) {
        if (preview != null) image = spectrogramImage(preview, SpectrumMeter.Columns, SpectrumMeter.Rows)
    }
    InfoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.aa_reading),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.aa_percent, (progress * 100).toInt().toString()),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(12.dp))
        // the spectrogram drawing itself in as the song is read, left to right
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AnalysisColors.Plot),
        ) {
            image?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low) }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .drawBehind {
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.08f), cornerRadius = radius)
                    drawRoundRect(AnalysisColors.Accent, size = Size(size.width * shown, size.height), cornerRadius = radius)
                },
        )
        Spacer(Modifier.height(8.dp))
        if (reading != null && reading.decodedMs > 0) {
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
            Row {
                Text(
                    text = stringResource(R.string.aa_reading_progress, clock(reading.decodedMs), clock(reading.totalMs)),
                    color = InfoMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.aa_reading_speed, String.format(Locale.US, "%.1f", reading.decodedMs.toFloat() / elapsed)),
                    color = InfoMuted,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(text = stringResource(R.string.aa_reading_hint), color = InfoMuted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun FailedCard(onRetry: () -> Unit) {
    InfoCard {
        Text(text = stringResource(R.string.aa_failed), color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        InfoPill(text = stringResource(R.string.aa_try_again), filled = true, onClick = onRetry)
    }
}

/** the way into the sheet, right under the stats for nerds rule */
@Composable
fun AudioAnalysisBanner(onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MenuRowSurface)
            .background(Brush.horizontalGradient(listOf(Color(0x66420A68), Color(0x29BC3754), Color.Transparent)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = RemoteFocus, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        BannerGlyph()
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(R.string.aa_banner_title), color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(text = stringResource(R.string.aa_banner_desc), color = InfoMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            painter = painterResource(R.drawable.navigate_next),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(22.dp),
        )
    }
}

// a little still spectrogram as the banner's picture: loud low down, fading out toward the top
@Composable
private fun BannerGlyph() {
    Box(
        Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AnalysisColors.Plot),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val columns = GlyphLevels.size
            val rows = 7
            val cellWidth = size.width / columns
            val cellHeight = size.height / rows
            for (c in 0 until columns) {
                for (r in 0 until rows) {
                    val heat = (GlyphLevels[c] - r * 0.13f).coerceIn(0f, 1f)
                    if (heat <= 0.02f) continue
                    drawRect(
                        color = Color(Inferno.argb(heat)),
                        topLeft = Offset(c * cellWidth, size.height - (r + 1) * cellHeight),
                        size = Size(cellWidth + 0.5f, cellHeight + 0.5f),
                    )
                }
            }
        }
    }
}

private val GlyphLevels = floatArrayOf(0.95f, 0.8f, 0.9f, 0.7f, 0.98f, 0.75f, 0.85f, 0.6f, 0.9f)
