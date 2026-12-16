// RecapShare.kt

package com.mochyy.mochymusic.ui.screens.recap

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import coil3.imageLoader
import coil3.request.ImageRequest
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.BlurQuality
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.ui.component.LocalBlurQuality
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetRowSurface
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.player.share.ShareMuted
import com.mochyy.mochymusic.ui.player.share.ShareTitle
import com.mochyy.mochymusic.ui.player.share.song.clippedItem
import com.mochyy.mochymusic.ui.player.share.song.export.ExportFrames
import com.mochyy.mochymusic.ui.player.share.song.export.ForegroundEffect
import com.mochyy.mochymusic.ui.player.share.song.export.OffscreenFrames
import com.mochyy.mochymusic.ui.player.share.song.export.ShareAudioFade
import com.mochyy.mochymusic.ui.player.share.song.export.ShareEncoders
import com.mochyy.mochymusic.ui.player.share.song.export.ShareExportJob
import com.mochyy.mochymusic.ui.player.share.song.export.ShareMediaSources
import com.mochyy.mochymusic.ui.player.share.song.export.ShareQuality
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val ExportTag = "RecapExport"
private const val ExportDir = "recap_share"

internal enum class RecapExportMode { Photo, Video, Receipt }

@Stable
internal class RecapExportState {
    var activeMode by mutableStateOf<RecapExportMode?>(null)
    var progress by mutableFloatStateOf(0f)
    var statusRes by mutableStateOf<Int?>(null)
    var work: ShareExportJob? = null
    var job: Job? = null

    val isBusy: Boolean get() = activeMode != null

    fun cancel() {
        work?.cancelled = true
        work = null
        job?.cancel()
        job = null
        activeMode = null
        progress = 0f
    }
}

// the sheet

// the app's own sheet, with photo, video, and (on the receipt page) a full-receipt export
internal fun PopupSheetState.showRecapShare(
    state: RecapExportState,
    onPhoto: () -> Unit,
    onVideo: () -> Unit,
    onReceipt: (() -> Unit)? = null,
    // the wide tile's words; the yearly story uses it for its year card
    @StringRes receiptTitle: Int = R.string.rc_new_share_receipt,
    @StringRes receiptSubtitle: Int = R.string.rc_new_share_receipt_sub,
    onClosed: () -> Unit,
): PopupSheetHandle = showWithHandle(onClosed = onClosed) {
    val haptics = LocalHapticFeedback.current
    ShareTitle(stringResource(R.string.rc_new_share_title))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(PopupSheetRowSurface),
    ) {
        ShareFormatTile(
            iconRes = R.drawable.insert_photo,
            title = stringResource(R.string.rc_new_share_photo),
            subtitle = stringResource(R.string.rc_new_share_photo_sub),
            enabled = !state.isBusy,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onPhoto()
            },
            modifier = Modifier.weight(1f),
        )
        Spacer(
            modifier = Modifier
                .width(1.dp)
                .height(78.dp)
                .background(Color.White.copy(alpha = 0.09f)),
        )
        ShareFormatTile(
            iconRes = R.drawable.slow_motion_video,
            title = stringResource(R.string.rc_new_share_video),
            subtitle = stringResource(R.string.rc_new_share_video_sub),
            enabled = !state.isBusy,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onVideo()
            },
            modifier = Modifier.weight(1f),
        )
    }
    if (onReceipt != null) {
        Spacer(Modifier.height(10.dp))
        ShareWideTile(
            iconRes = R.drawable.download,
            title = stringResource(receiptTitle),
            subtitle = stringResource(receiptSubtitle),
            enabled = !state.isBusy,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onReceipt()
            },
        )
    }
    ExportStatus(state)
    Spacer(Modifier.navigationBarsPadding().height(18.dp))
}

@Composable
private fun ExportStatus(state: RecapExportState) {
    // the video's frames are counted off the main thread's draws; this just shows them
    LaunchedEffect(state.activeMode) {
        while (state.activeMode == RecapExportMode.Video) {
            state.work?.let { state.progress = it.progress }
            delay(100L)
        }
    }
    AnimatedVisibility(visible = state.isBusy || state.statusRes != null, enter = fadeIn(), exit = fadeOut()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
        ) {
            val mode = state.activeMode
            if (mode == null) {
                state.statusRes?.let { res ->
                    Text(
                        text = stringResource(res),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = ShareMuted,
                        textAlign = TextAlign.Center,
                    )
                }
                return@Column
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            ) {
                Text(
                    text = when (mode) {
                        RecapExportMode.Video -> stringResource(R.string.rc_new_exporting_video, (state.progress * 100).toInt().coerceIn(0, 100))
                        RecapExportMode.Receipt -> stringResource(R.string.rc_new_exporting_receipt)
                        RecapExportMode.Photo -> stringResource(R.string.rc_new_exporting_photo)
                    },
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.82f),
                )
                Text(
                    text = stringResource(R.string.rc_new_export_cancel),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { state.cancel() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = r)
                        val frac = if (mode != RecapExportMode.Video) 0.65f else state.progress.coerceIn(0.03f, 1f)
                        drawRoundRect(Color.White, size = Size(size.width * frac, size.height), cornerRadius = r)
                    },
            )
        }
    }
}

@Composable
private fun ShareFormatTile(
    iconRes: Int,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(vertical = 18.dp, horizontal = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f)),
        ) {
            Icon(painter = painterResource(iconRes), contentDescription = title, tint = Color(0xFF141414), modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = ShareMuted, maxLines = 1)
    }
}

@Composable
private fun ShareWideTile(
    iconRes: Int,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(PopupSheetRowSurface)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f)),
        ) {
            Icon(painter = painterResource(iconRes), contentDescription = title, tint = Color(0xFF141414), modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = ShareMuted, maxLines = 1)
        }
    }
}

// photo and full receipt

/** the story as it stands on screen, without the progress bar or the guide, as a png */
internal suspend fun exportRecapPhoto(
    context: Context, captureLayer: GraphicsLayer, monthLabel: String,
    saveImage: Boolean = true, shareImage: Boolean = true,
): Boolean {
    val imageBitmap = captureLayer.toImageBitmap()
    val file = withContext(Dispatchers.Default) {
        val raw = imageBitmap.asAndroidBitmap()
        // a gpu bitmap can't be written out, so it's copied into memory first
        val bitmap = if (Build.VERSION.SDK_INT >= 26 && raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) else raw
        withContext(Dispatchers.IO) {
            newExportFile(context, "png", monthLabel).also { out -> out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }
    val saved = saveImage && saveToGallery(context, file, "image/png")
    if (shareImage) shareFile(context, file, "image/png")
    return saved || shareImage
}

internal class RecapReceiptExportRequest(
    val bundle: RecapBundle,
    val colors: ColorScheme,
    val typography: Typography,
    val screenWidthDp: Float,
    val fluidSeconds: Float,
    val driftX: Float,
)

/** the entire receipt slip on its liquid backdrop, without the "Your receipt" header or scroll clip */
internal suspend fun exportRecapReceipt(
    context: Context,
    host: ViewGroup,
    request: RecapReceiptExportRequest,
): Boolean {
    val width = 1080
    val maxHeight = 4096
    warmPictures(context, request.bundle.picturesFor(RecapChapter.RECEIPT))
    val frames = OffscreenFrames(host, width, maxHeight, wrapHeight = true) {
        MaterialTheme(colorScheme = request.colors, typography = request.typography) {
            CompositionLocalProvider(
                LocalDensity provides Density(width / request.screenWidthDp, fontScale = 1f),
                LocalContentColor provides Color.White,
                LocalBlurQuality provides BlurQuality.HIGH,
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    FluidLiquidBackdrop(
                        palette = { request.bundle.receiptPalette },
                        seconds = { request.fluidSeconds },
                        driftX = { request.driftX },
                        alpha = { 1f },
                        modifier = Modifier.matchParentSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, top = 44.dp, bottom = 58.dp),
                    ) {
                        RecapReceiptPaper(
                            bundle = request.bundle,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    RecapWatermark(
                        modifier = Modifier.align(Alignment.BottomStart),
                        bottom = 18.dp,
                    )
                }
            }
        }
    }
    try {
        frames.warmUp(6)
        val frame = frames.capture()
        val file = withContext(Dispatchers.IO) {
            newExportFile(context, "png", "${request.bundle.story.stats.range.exportLabel()}-Receipt").also { out ->
                out.outputStream().use { frame.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        val saved = saveToGallery(context, file, "image/png")
        shareFile(context, file, "image/png")
        return saved
    } finally {
        frames.release()
    }
}

// video

/** what a video export needs from the story on screen */
internal class RecapVideoRequest(
    val bundle: RecapBundle,
    val chapter: RecapChapter,
    val colors: ColorScheme,
    val typography: Typography,
    // the phone's width in dp, so words wrap in the video the way they do on screen
    val screenWidthDp: Float,
    // the closing page's card, as fractions of the width
    val cardLeftFraction: Float,
    val cardWidthFraction: Float,
    val songSource: DataSource.Factory?,
    val database: MusicDatabase,
)

/** the chapter on screen as a 9:16 video, its song under it when there is one */
internal suspend fun exportRecapVideo(context: Context, host: ViewGroup, request: RecapVideoRequest, state: RecapExportState): Boolean {
    val fullHd = ShareEncoders.canEncode(ShareQuality.FullHd, 30)
    val width = if (fullHd) 1080 else 720
    val height = width * 16 / 9
    val fps = if (fullHd && ShareEncoders.canEncode(ShareQuality.FullHd, 60)) 60 else 30
    val chapter = request.chapter
    // long chapters play a little quicker so the clip stays story length
    val clipMs = (chapter.durationSec.coerceIn(5f, 10f) * 1000f).toLong()
    val totalFrames = (clipMs * fps / 1000L).coerceAtLeast(1L)
    val work = ShareExportJob().also { state.work = it }

    warmPictures(context, request.bundle.picturesFor(chapter))

    val playhead = mutableLongStateOf(0L)
    val frames = OffscreenFrames(host, width, height) {
        MaterialTheme(colorScheme = request.colors, typography = request.typography) {
            CompositionLocalProvider(
                LocalDensity provides Density(width / request.screenWidthDp, fontScale = 1f),
                LocalContentColor provides Color.White,
                LocalBlurQuality provides BlurQuality.HIGH,
            ) {
                RecapExportPicture(request, progress = { playhead.longValue / clipMs.toFloat() }, seconds = { playhead.longValue / 1000f })
            }
        }
    }
    try {
        frames.warmUp(6)
        val song = request.bundle.snippetFor(chapter)?.let { id ->
            request.songSource?.let { source -> songAudio(request.database, id, source, clipMs) }
        }
        val range = request.bundle.story.stats.range
        val out = newExportFile(context, "mp4", range.exportLabel())
        try {
            renderVideo(context, frames, playhead, work, totalFrames, width, height, fps, clipMs, song, out)
        } catch (e: ExportException) {
            // the song couldn't be read (offline, say): the picture still goes out, silent
            if (song == null) throw e
            Log.w(ExportTag, "The recap video's song failed, exporting it without", e)
            renderVideo(context, frames, playhead, work, totalFrames, width, height, fps, clipMs, null, out)
        }
        val saved = saveToGallery(context, out, "video/mp4")
        shareFile(context, out, "video/mp4")
        return saved
    } finally {
        Log.i(ExportTag, "Recap video ${width}x$height at $fps fps: ${frames.summary()}")
        frames.release()
    }
}

internal class RewarpVideoRequest(
    val bundle: RewarpBundle,
    val chapter: RewarpChapter,
    val previous: RewarpChapter?,
    val photos: Map<String, RewarpPhoto>,
    val colors: ColorScheme,
    val typography: Typography,
    val screenWidthDp: Float,
    val songSource: DataSource.Factory?,
    val database: MusicDatabase,
    // where each song starts in the story, so a page's clip has the same part of it
    val songStarts: Map<String, Long>,
)

// the yearly page on screen as a 9:16 clip: the page on its own from its first frame to its last, squeezed into ten seconds when longer
internal suspend fun exportRewarpVideo(
    context: Context,
    host: ViewGroup,
    request: RewarpVideoRequest,
    state: RecapExportState,
): Boolean {
    val fullHd = ShareEncoders.canEncode(ShareQuality.FullHd, 30)
    val width = if (fullHd) 1080 else 720
    val height = width * 16 / 9
    val fps = if (fullHd && ShareEncoders.canEncode(ShareQuality.FullHd, 60)) 60 else 30
    val chapter = request.chapter
    val clipMs = (chapter.durationSec.coerceIn(5f, 10f) * 1000f).toLong()
    val totalFrames = (clipMs * fps / 1000L).coerceAtLeast(1L)
    val work = ShareExportJob().also { state.work = it }

    warmPictures(context, request.bundle.allPictureUrls().map { it to ArtTile })

    val playhead = mutableLongStateOf(0L)
    val alone = listOf(chapter)
    val startsAlone = floatArrayOf(0f)
    val mock = Mock(width.toFloat(), height.toFloat())
    val frames = OffscreenFrames(host, width, height) {
        MaterialTheme(colorScheme = request.colors, typography = request.typography) {
            CompositionLocalProvider(
                LocalDensity provides Density(width / request.screenWidthDp, fontScale = 1f),
                LocalContentColor provides Color.White,
                LocalBlurQuality provides BlurQuality.HIGH,
            ) {
                val local = { playhead.longValue / clipMs.toFloat() * chapter.durationSec }
                Box(modifier = Modifier.fillMaxSize()) {
                    RewarpBackdrop(
                        sky = { out -> request.bundle.skyAt(alone, startsAlone, local(), request.photos, out) },
                        photos = request.photos,
                        forExport = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    RewarpChapterContent(
                        chapter = chapter,
                        bundle = request.bundle,
                        m = mock,
                        seconds = local,
                        previous = request.previous,
                        next = null,
                    )
                }
            }
        }
    }
    try {
        frames.warmUp(6)
        val song = request.bundle.snippetFor(chapter)?.let { id ->
            request.songSource?.let { source -> songAudio(request.database, id, source, clipMs, request.songStarts[id] ?: 0L) }
        }
        val out = newExportFile(context, "mp4", "rewrap-${request.bundle.year}")
        try {
            renderVideo(context, frames, playhead, work, totalFrames, width, height, fps, clipMs, song, out)
        } catch (e: ExportException) {
            if (song == null) throw e
            Log.w(ExportTag, "The rewarp video's song failed, exporting it without", e)
            renderVideo(context, frames, playhead, work, totalFrames, width, height, fps, clipMs, null, out)
        }
        val saved = saveToGallery(context, out, "video/mp4")
        shareFile(context, out, "video/mp4")
        return saved
    } finally {
        Log.i(ExportTag, "Rewarp video ${width}x$height at $fps fps: ${frames.summary()}")
        frames.release()
    }
}

private class SongAudio(val id: String, val item: MediaItem, val sources: MediaSource.Factory)

private suspend fun songAudio(database: MusicDatabase, songId: String, source: DataSource.Factory, clipMs: Long, startMs: Long = 0L): SongAudio {
    val song = withContext(Dispatchers.IO) { runCatching { database.getSongById(songId) }.getOrNull() }
    val item = song?.toMediaItem() ?: MediaItem.Builder().setMediaId(songId).setUri(songId).setCustomCacheKey(songId).build()
    return SongAudio(songId, clippedItem(item.buildUpon(), startMs, clipMs), DefaultMediaSourceFactory(source))
}

// one pass of the encoder: compose draws every frame on a hand-moved clock, the song (if any) runs under it
private suspend fun renderVideo(
    context: Context,
    frames: OffscreenFrames,
    playhead: androidx.compose.runtime.MutableLongState,
    work: ShareExportJob,
    totalFrames: Long,
    width: Int,
    height: Int,
    fps: Int,
    clipMs: Long,
    song: SongAudio?,
    out: File,
) {
    playhead.longValue = 0L
    work.progress = 0f
    val feeder = ExportFrames(frames, playhead, 0L, work, totalFrames)
    val carrier = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(carrierImage(context))).setImageDurationMs(clipMs).build())
        .setFrameRate(fps)
        .setEffects(
            Effects(
                emptyList(),
                listOf(
                    Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_STRETCH_TO_FIT),
                    ForegroundEffect(feeder::frameAt),
                ),
            ),
        )
        .build()
    val sequences = buildList {
        add(EditedMediaItemSequence.Builder(carrier).build())
        if (song != null) {
            val audio = EditedMediaItem.Builder(song.item)
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(ShareAudioFade(clipMs)), emptyList()))
                .build()
            add(EditedMediaItemSequence.Builder(audio).build())
        }
    }
    val web = DefaultMediaSourceFactory(DefaultDataSource.Factory(context))
    val sources: MediaSource.Factory = if (song != null) ShareMediaSources(song.id, song.sources, web) else web
    runTransformer(context, Composition.Builder(sequences).build(), out, sources, width, fps, work, withAudio = song != null)
}

private suspend fun runTransformer(
    context: Context,
    composition: Composition,
    out: File,
    sources: MediaSource.Factory,
    width: Int,
    fps: Int,
    work: ShareExportJob,
    withAudio: Boolean,
) = suspendCancellableCoroutine { continuation ->
    val listener = object : Transformer.Listener {
        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
            if (continuation.isActive) continuation.resume(Unit)
        }

        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
            if (continuation.isActive) continuation.resumeWithException(exportException)
        }
    }
    val bitrate = if (width >= 1080) ShareEncoders.bitrateFor(ShareQuality.FullHd, fps) else 8_000_000
    val encoders = DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
        .setEnableFallback(true)
        .build()
    val loaders = DefaultAssetLoaderFactory(
        context,
        DefaultDecoderFactory.Builder(context).build(),
        Clock.DEFAULT,
        sources,
        DataSourceBitmapLoader(context),
    )
    val transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .apply { if (withAudio) setAudioMimeType(MimeTypes.AUDIO_AAC) }
        .setEncoderFactory(encoders)
        .setAssetLoaderFactory(loaders)
        .addListener(listener)
        .build()
    transformer.start(composition, out.path)
    continuation.invokeOnCancellation {
        // the gl thread lets go first, so the cancel never waits on a frame the main thread is about to be asked for
        work.cancelled = true
        Handler(Looper.getMainLooper()).post { transformer.cancel() }
        out.delete()
    }
}

/** one frame of the export: the backdrop, the chapter and the logo, at [progress] through the chapter */
@Composable
private fun RecapExportPicture(request: RecapVideoRequest, progress: () -> Float, seconds: () -> Float) {
    val bundle = request.bundle
    val chapter = request.chapter
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val frame = remember(w, h) {
            val geo = StoryGeometry(w, h, top = 36f * density.density, density = density.density)
            SceneFrame(
                geo = geo,
                topSafe = 52.dp,
                bottomSafe = 28.dp,
                cardLeft = request.cardLeftFraction * w,
                cardWidth = request.cardWidthFraction * w,
            )
        }
        val month = remember(bundle) { bundle.story.monthName.uppercase() }
        val day = remember(bundle) { java.time.DayOfWeek.of(bundle.story.favouriteDay + 1).displayName().uppercase() }
        val backdrop = remember(bundle, chapter) {
            ChapterBackdrop(bundle, chapter, progress, seconds, month, day, frame.geo.dp(46f))
        }
        RecapBackdropLayer(backdrop, giantSeconds = { seconds().toDouble() }, measurer = measurer)
        RecapChapterContent(
            chapter = chapter,
            bundle = bundle,
            progress = progress,
            fluidSeconds = seconds,
            frame = frame,
            interactive = false,
        )
        RecapWatermark(Modifier.align(Alignment.BottomStart), bottom = 28.dp)
    }
}

/** every picture a chapter shows, at the size it decodes, so the export can load them all before its first frame */
internal fun RecapBundle.picturesFor(chapter: RecapChapter): List<Pair<String?, Int>> {
    val artists = story.artists
    val songs = story.songs
    return when (chapter) {
        RecapChapter.MONTH_MINUTES, RecapChapter.TOP_ARTIST -> buildList {
            artists.forEach {
                add(it.thumbnailUrl to ArtTile)
                add(it.thumbnailUrl to ArtStream)
            }
            songs.take(4).forEach { add(it.thumbnailUrl to ArtStream) }
            story.heroArtist?.let { hero ->
                add(hero.thumbnailUrl to ArtFull)
                add((hero.topSong?.thumbnailUrl ?: hero.thumbnailUrl) to ArtFull)
            }
        }
        RecapChapter.TOP_ARTISTS_LIST -> artists.take(8).map { it.thumbnailUrl to ArtSmall } +
            (artists.mapNotNull { it.topSong?.thumbnailUrl ?: it.thumbnailUrl } + songs.mapNotNull { it.thumbnailUrl }).distinct().take(3).map { it to ArtTile }
        RecapChapter.TOP_SONG -> songs.map { it.thumbnailUrl to ArtTile } + listOf(story.heroSong?.thumbnailUrl to ArtFull)
        RecapChapter.TOP_GENRE -> (topGenreCovers + songs.map { it.thumbnailUrl }).filterNotNull().distinct().take(8).map { it to ArtTile }
        RecapChapter.TOP_GENRES_LIST -> artists.take(3).map { it.thumbnailUrl to ArtTile }
        RecapChapter.RECEIPT -> artists.take(6).map { it.thumbnailUrl to ArtSmall } + songs.take(6).map { it.thumbnailUrl to ArtSmall }
        else -> emptyList()
    }.filter { it.first != null }.distinct()
}

/** loads pictures into memory at the size they're drawn, so a scene's first frame already has them */
internal suspend fun warmPictures(context: Context, pictures: List<Pair<String?, Int>>) = coroutineScope {
    pictures.map { (url, px) ->
        async {
            runCatching { context.imageLoader.execute(ImageRequest.Builder(context).data(recapArt(url)).size(px).build()) }
        }
    }.awaitAll()
}

/** the song a chapter plays: your top artist's favourite for the artist pages, your top song after it */
internal fun RecapBundle.snippetFor(chapter: RecapChapter): String? = when (chapter) {
    RecapChapter.TOP_ARTIST, RecapChapter.TOP_ARTISTS_LIST -> story.heroArtist?.topSong?.id ?: story.heroSong?.id
    RecapChapter.TOP_SONG, RecapChapter.TOP_GENRE, RecapChapter.TOP_GENRES_LIST -> story.heroSong?.id
    else -> null
}

// files

internal fun StatsRange.exportLabel(): String =
    if (kind == StatsRange.Kind.Month) "$year-${month.toString().padStart(2, '0')}" else "$year"

private fun exportDir(context: Context): File = File(context.cacheDir, ExportDir).apply { mkdirs() }

private fun carrierImage(context: Context): File {
    val file = File(exportDir(context), "carrier.png")
    if (!file.exists()) {
        val black = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
        file.outputStream().use { black.compress(Bitmap.CompressFormat.PNG, 100, it) }
        black.recycle()
    }
    return file
}

// a fresh file for this export; older ones are cleared so the cache never fills up
private fun newExportFile(context: Context, ext: String, monthLabel: String): File {
    val dir = exportDir(context)
    dir.listFiles()?.filter { it.name != "carrier.png" && System.currentTimeMillis() - it.lastModified() > 60_000L }?.forEach { it.delete() }
    val annual = monthLabel.startsWith("rewrap-", ignoreCase = true)
    val label = if (annual) monthLabel.substringAfter('-') else monthLabel
    return com.mochyy.mochymusic.ui.player.share.FridaExportIdentity.file(dir, if (annual) "Chirp" else "Recap", label, ext)
}

// the shared folders only take files without a permission from android 10 on
private suspend fun saveToGallery(context: Context, file: File, mimeType: String): Boolean = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
    runCatching {
        val isVideo = mimeType.startsWith("video")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.TITLE, file.nameWithoutExtension)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, com.mochyy.mochymusic.ui.player.share.FridaExportIdentity.galleryPath(isVideo))
        }
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = context.contentResolver.insert(collection, values) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
    }.getOrDefault(false)
}

// the folder is listed in provider_paths.xml; without it this threw and every export ended as a failure
private fun shareFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "FridaMusic")
        putExtra(Intent.EXTRA_TITLE, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.rc_new_share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
