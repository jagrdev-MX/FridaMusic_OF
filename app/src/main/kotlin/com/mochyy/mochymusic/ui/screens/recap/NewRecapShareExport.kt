// NewRecapShareExport.kt
//
// Hold-to-share bottom sheet (matching the player-editor zoom-out feel) plus real Photo (PNG) and
// animated 9:16 Video (H.264 MP4 via OffscreenFrames + ForegroundEffect + Media3 Transformer)
// exporters that save to Pictures/Mochy or Movies/Mochy and launch the Android share sheet.

package com.mochyy.mochymusic.ui.screens.recap

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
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
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.BlurQuality
import com.mochyy.mochymusic.ui.component.LocalBlurQuality
import com.mochyy.mochymusic.ui.player.share.song.export.ForegroundEffect
import com.mochyy.mochymusic.ui.player.share.song.export.FrameImage
import com.mochyy.mochymusic.ui.player.share.song.export.OffscreenFrames
import com.mochyy.mochymusic.ui.player.share.song.export.ShareEncoders
import com.mochyy.mochymusic.ui.player.share.song.export.ShareQuality
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.min

private const val RecapExportTag = "NewRecapExport"
private const val RecapExportDir = "recap_share"

internal enum class RecapExportMode { Photo, Video }

@Stable
internal class RecapExportState {
    var activeMode by mutableStateOf<RecapExportMode?>(null)
    var progress by mutableFloatStateOf(0f)
    var statusRes by mutableStateOf<Int?>(null)
    @Volatile var cancelled: Boolean = false
    var job: Job? = null

    val isBusy: Boolean get() = activeMode != null

    fun cancel() {
        cancelled = true
        job?.cancel()
        job = null
        activeMode = null
        progress = 0f
    }
}

// ---------------------------------------------------------------------------------------------
// Share Bottom Sheet UI (matches Figma Image 1 Left)

@Composable
internal fun NewRecapShareSheet(
    zoomProgress: () -> Float,
    exportState: RecapExportState,
    onExportPhoto: () -> Unit,
    onExportVideo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val z = zoomProgress().coerceIn(0f, 1f)
                translationY = (1f - z) * (size.height + 80.dp.toPx()) + dragOffset.coerceAtLeast(0f)
                alpha = ((z - 0.08f) / 0.92f).coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .background(Color(0xFF141414))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            )
            .pointerInput(exportState.isBusy) {
                if (exportState.isBusy) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffset > with(density) { 72.dp.toPx() }) {
                            onDismiss()
                        }
                        dragOffset = 0f
                    },
                    onDragCancel = { dragOffset = 0f },
                ) { change, amount ->
                    change.consume()
                    dragOffset = (dragOffset + amount).coerceAtLeast(0f)
                }
            }
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            // Crisp top grab pill handle matching Figma mockup
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.72f)),
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.rc_new_share_title),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                letterSpacing = (-0.5).sp,
                color = Color.White,
            )

            Spacer(Modifier.height(16.dp))

            // Dual Photo / Video export container matching Figma Image 1 Left
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF202020))
                    .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp)),
            ) {
                ShareFormatTile(
                    iconRes = R.drawable.insert_photo,
                    title = stringResource(R.string.rc_new_share_photo),
                    subtitle = stringResource(R.string.rc_new_share_photo_sub),
                    enabled = !exportState.isBusy,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onExportPhoto()
                    },
                    modifier = Modifier.weight(1f),
                )

                // Hairline center divider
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
                    enabled = !exportState.isBusy,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onExportVideo()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            // Live export progress or status note
            AnimatedVisibility(
                visible = exportState.isBusy || exportState.statusRes != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp, bottom = 2.dp),
                ) {
                    val mode = exportState.activeMode
                    if (mode != null) {
                        val label = if (mode == RecapExportMode.Video) {
                            stringResource(R.string.rc_new_exporting_video, (exportState.progress * 100).toInt().coerceIn(0, 100))
                        } else {
                            stringResource(R.string.rc_new_exporting_photo)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        ) {
                            Text(
                                text = label,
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
                                    .clickable { exportState.cancel() }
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
                                    val frac = if (mode == RecapExportMode.Photo) 0.65f else exportState.progress.coerceIn(0.03f, 1f)
                                    drawRoundRect(Color.White, size = Size(size.width * frac, size.height), cornerRadius = r)
                                },
                        )
                    } else {
                        exportState.statusRes?.let { res ->
                            Text(
                                text = stringResource(res),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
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
            Icon(
                painter = painterResource(iconRes),
                contentDescription = title,
                tint = Color(0xFF141414),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = Color.White,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.56f),
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Photo Exporter (PNG from clean GraphicsLayer -> MediaStore Pictures/Mochy + Share Sheet)

internal suspend fun exportRecapPhoto(
    context: Context,
    captureLayer: GraphicsLayer,
    monthLabel: String,
): Boolean {
    val imageBitmap = captureLayer.toImageBitmap()
    val softwareBitmap = withContext(Dispatchers.Default) {
        val raw = imageBitmap.asAndroidBitmap()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            raw
        }
    }
    val file = withContext(Dispatchers.IO) {
        newRecapExportFile(context, "png", monthLabel).also { out ->
            out.outputStream().use { stream ->
                softwareBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        }
    }
    val saved = saveRecapMediaToGallery(context, file, "image/png")
    launchShareChooser(context, file, "image/png")
    return saved
}

// ---------------------------------------------------------------------------------------------
// Video Exporter (Animated 9:16 H.264 MP4 via OffscreenFrames + ForegroundEffect + Transformer)

internal suspend fun exportRecapVideo(
    context: Context,
    host: ViewGroup,
    bundle: NewRecapBundle,
    chapter: NewRecapChapter,
    colorScheme: ColorScheme,
    typography: Typography,
    state: RecapExportState,
): Boolean {
    // 1080x1920 when hardware encoder supports it, graceful 720x1280 fallback for older devices
    val (width, height) = if (ShareEncoders.canEncode(ShareQuality.FullHd, 30)) {
        1080 to 1920
    } else {
        720 to 1280
    }
    val fps = 30
    val clipDurationSec = chapter.durationSec.coerceIn(4.6f, 7.6f)
    val clipDurationMs = (clipDurationSec * 1000f).toLong()
    val totalFrames = (clipDurationMs * fps / 1000L).coerceAtLeast(1L)

    val frameProgress = mutableFloatStateOf(0f)
    val frameFluidSec = mutableFloatStateOf(0f)
    val frames = OffscreenFrames(host, width, height) {
        MaterialTheme(colorScheme = colorScheme, typography = typography) {
            CompositionLocalProvider(
                LocalDensity provides Density(width / 390f, fontScale = 1f),
                LocalContentColor provides Color.White,
                LocalBlurQuality provides BlurQuality.HIGH,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    FluidLiquidBackdrop(
                        palette = { bundle.livePaletteAt(chapter, frameProgress.floatValue) },
                        seconds = { frameFluidSec.floatValue },
                        driftX = { frameProgress.floatValue * 0.8f },
                        modifier = Modifier.fillMaxSize(),
                    )
                    NewRecapChapterContent(
                        chapter = chapter,
                        bundle = bundle,
                        progress = { frameProgress.floatValue },
                        fluidSeconds = { frameFluidSec.floatValue },
                        topSafeDp = 36.dp,
                        bottomSafeDp = 28.dp,
                        interactive = false,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_mochy_mark),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 24.dp, bottom = 26.dp)
                            .size(width = 20.dp, height = 22.dp),
                    )
                }
            }
        }
    }

    val feeder = RecapVideoFrameFeeder(
        frames = frames,
        progressState = frameProgress,
        fluidSecState = frameFluidSec,
        clipDurationUs = clipDurationMs * 1000L,
        totalFrames = totalFrames,
        state = state,
    )

    try {
        frames.warmUp(3)
        val carrierFile = recapCarrierImage(context)
        val carrier = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(carrierFile))
                .setImageDurationMs(clipDurationMs)
                .build(),
        )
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

        val composition = Composition.Builder(
            listOf(EditedMediaItemSequence.Builder(carrier).build()),
        ).build()

        val outFile = newRecapExportFile(context, "mp4", bundle.story.monthName)
        runRecapTransformer(context, composition, outFile, width, fps, state)
        val saved = saveRecapMediaToGallery(context, outFile, "video/mp4")
        launchShareChooser(context, outFile, "video/mp4")
        return saved
    } catch (e: CancellationException) {
        throw e
    } finally {
        Log.i(RecapExportTag, "Recap video ${width}x$height @${fps}fps: ${frames.summary()}")
        frames.release()
    }
}

private class RecapVideoFrameFeeder(
    private val frames: OffscreenFrames,
    private val progressState: androidx.compose.runtime.MutableFloatState,
    private val fluidSecState: androidx.compose.runtime.MutableFloatState,
    private val clipDurationUs: Long,
    private val totalFrames: Long,
    private val state: RecapExportState,
) {
    private val main = Handler(Looper.getMainLooper())
    private var lastPtsUs = -1L
    private var drawn = 0L

    fun frameAt(presentationTimeUs: Long): FrameImage? {
        if (state.cancelled) return null
        val done = CountDownLatch(1)
        var result: FrameImage? = null
        main.post {
            frames.scope.launch(start = CoroutineStart.UNDISPATCHED) {
                result = runCatching {
                    val stepMs = if (lastPtsUs < 0L) 0.0 else (presentationTimeUs - lastPtsUs) / 1000.0
                    lastPtsUs = presentationTimeUs
                    progressState.floatValue = (presentationTimeUs.toFloat() / clipDurationUs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    fluidSecState.floatValue = presentationTimeUs / 1_000_000f
                    frames.advance(stepMs)
                    val captured = frames.capture()
                    drawn++
                    state.progress = min(1f, drawn.toFloat() / totalFrames)
                    captured
                }.getOrElse { frames.lastFrame }
                done.countDown()
            }
        }
        while (!done.await(100, TimeUnit.MILLISECONDS)) {
            if (state.cancelled) return null
        }
        return result
    }
}

private suspend fun runRecapTransformer(
    context: Context,
    composition: Composition,
    outFile: File,
    width: Int,
    fps: Int,
    state: RecapExportState,
) = suspendCancellableCoroutine { continuation ->
    val listener = object : Transformer.Listener {
        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
            if (continuation.isActive) continuation.resume(Unit)
        }

        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
            if (continuation.isActive) continuation.resumeWithException(exportException)
        }
    }
    val bitrate = if (width >= 1080) 14_000_000 else 8_000_000
    val encoders = DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
        .setEnableFallback(true)
        .build()
    val loaders = DefaultAssetLoaderFactory(
        context,
        DefaultDecoderFactory.Builder(context).build(),
        Clock.DEFAULT,
        DefaultMediaSourceFactory(DefaultDataSource.Factory(context)),
        DataSourceBitmapLoader(context),
    )
    val transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setEncoderFactory(encoders)
        .setAssetLoaderFactory(loaders)
        .addListener(listener)
        .build()
    transformer.start(composition, outFile.path)
    continuation.invokeOnCancellation {
        state.cancelled = true
        Handler(Looper.getMainLooper()).post { transformer.cancel() }
        outFile.delete()
    }
}

// ---------------------------------------------------------------------------------------------
// File, MediaStore & Android Share Chooser helpers

private fun recapExportDir(context: Context): File = File(context.cacheDir, RecapExportDir).apply { mkdirs() }

private fun recapCarrierImage(context: Context): File {
    val file = File(recapExportDir(context), "carrier.png")
    if (!file.exists()) {
        val black = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
        file.outputStream().use { black.compress(Bitmap.CompressFormat.PNG, 100, it) }
        black.recycle()
    }
    return file
}

private fun newRecapExportFile(context: Context, ext: String, monthLabel: String): File {
    val dir = recapExportDir(context)
    dir.listFiles()?.filter { it.name != "carrier.png" && System.currentTimeMillis() - it.lastModified() > 60_000L }?.forEach { it.delete() }
    val slug = monthLabel.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "recap" }
    return File(dir, "mochy-$slug-${System.currentTimeMillis()}.$ext")
}

private suspend fun saveRecapMediaToGallery(context: Context, file: File, mimeType: String): Boolean = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
    runCatching {
        val isVideo = mimeType.startsWith("video")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Mochy",
            )
        }
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = context.contentResolver.insert(collection, values) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        } != null
    }.getOrDefault(false)
}

private fun launchShareChooser(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.rc_new_share_chooser))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}
