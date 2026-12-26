package com.jagr.fridamusic.features.recognition

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.recognition.MusicRecognitionService
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.component.BlurDirection
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.ProgressiveGlassBackground
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.ui.screens.search.rememberScrollCollapseProgress
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.music.shazamkit.models.RecognitionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

@Composable
fun RecognitionScreen(onBack: () -> Unit, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val historyFlow = remember(database) { database.recognitionHistory() }
    val history by historyFlow.collectAsState(initial = emptyList())
    var showHistory by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<RecognitionStatus>(RecognitionStatus.Ready) }
    var job by remember { mutableStateOf<Job?>(null) }
    var permissionNeeded by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val glassState = remember { GlassState() }
    val collapse = rememberScrollCollapseProgress(scrollState)
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val background = MaterialTheme.colorScheme.background

    fun cancel() {
        job?.cancel()
        job = null
        MusicRecognitionService.reset()
        status = RecognitionStatus.Ready
    }

    fun start() {
        if (job?.isActive == true) return
        permissionNeeded = false
        MusicRecognitionService.reset()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        status = RecognitionStatus.Listening
        job = scope.launch {
            val observer = launch {
                MusicRecognitionService.recognitionStatus.collect {
                    if (it == RecognitionStatus.Listening || it == RecognitionStatus.Processing) {
                        if (it == RecognitionStatus.Listening) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        status = it
                    }
                }
            }
            try {
                status = withTimeout(35_000L) { MusicRecognitionService.recognize(context.applicationContext) }
                haptic.performHapticFeedback(
                    if (status is RecognitionStatus.Success) HapticFeedbackType.Confirm else HapticFeedbackType.LongPress
                )
            } catch (_: TimeoutCancellationException) {
                status = RecognitionStatus.Error(context.getString(R.string.recognition_timeout))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = RecognitionStatus.Error(context.getString(R.string.recognition_error))
            } finally {
                observer.cancel()
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else {
            permissionNeeded = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    fun requestStart() {
        if (job?.isActive == true) return
        if (MusicRecognitionService.hasRecordPermission(context)) start()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    DisposableEffect(lifecycle) {
        val listener = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) cancel()
        }
        lifecycle.lifecycle.addObserver(listener)
        onDispose {
            lifecycle.lifecycle.removeObserver(listener)
            cancel()
        }
    }

    BackHandler(enabled = showHistory) { showHistory = false }

    LaunchedEffect(status) {
        val result = (status as? RecognitionStatus.Success)?.result ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            database.query {
                insert(RecognitionHistory(
                    trackId = result.trackId,
                    title = result.title,
                    artist = result.artist,
                    album = result.album,
                    coverArtUrl = result.coverArtUrl,
                    coverArtHqUrl = result.coverArtHqUrl,
                    genre = result.genre,
                    releaseDate = result.releaseDate,
                    label = result.label,
                    shazamUrl = result.shazamUrl,
                    appleMusicUrl = result.appleMusicUrl,
                    spotifyUrl = result.spotifyUrl,
                    isrc = result.isrc,
                    youtubeVideoId = result.youtubeVideoId,
                ))
            }
        }
    }

    Box(Modifier.fillMaxSize().background(background)) {
    Column(
        modifier = Modifier.fillMaxSize()
            .glassRoot(glassState, isActive = { collapse.value > 0.01f })
            .verticalScroll(scrollState).padding(horizontal = 24.dp)
            .padding(top = statusTop + 164.dp, bottom = 116.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showHistory) {
            Text(stringResource(R.string.recognition_history), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            history.take(30).forEach { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onSearch("${entry.title} ${entry.artist}") }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val cover = entry.coverArtHqUrl ?: entry.coverArtUrl
                    if (cover != null) AsyncImage(cover, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    else Icon(painterResource(R.drawable.music_note), null, Modifier.size(56.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (history.isEmpty()) Text(stringResource(R.string.recognition_history_empty))
        } else {
        AnimatedContent(
            targetState = status,
            transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(140))) },
            label = "recognition",
        ) { current ->
            if (current is RecognitionStatus.Success) {
                val result = current.result
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        val cover = result.coverArtHqUrl ?: result.coverArtUrl
                        if (cover != null) AsyncImage(cover, null, Modifier.size(216.dp), contentScale = ContentScale.Crop)
                        else Box(Modifier.size(216.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.music_note), null, Modifier.size(64.dp))
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.recognition_success), style = MaterialTheme.typography.labelLarge)
                    Text(result.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(result.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(24.dp))
                    val query = "${result.title} ${result.artist}".trim()
                    Button(onClick = { onSearch(query) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.recognition_search))
                    }
                    FilledTonalButton(onClick = {
                        if (!resolving) scope.launch {
                            resolving = true
                            try {
                                val song = withTimeout(8_000L) {
                                    CatalogBackend.search(query, SearchFilter.FILTER_SONG).getOrNull()?.items
                                        ?.filterIsInstance<SongItem>()?.firstOrNull { candidate ->
                                            candidate.title.equals(result.title, ignoreCase = true) &&
                                                candidate.artists.any { result.artist.contains(it.name, ignoreCase = true) }
                                        }
                                }
                                if (song != null && playerConnection != null) {
                                    playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                                    onBack()
                                } else onSearch(query)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onSearch(query)
                            } finally {
                                resolving = false
                            }
                        }
                    }, enabled = !resolving, modifier = Modifier.fillMaxWidth()) {
                        if (resolving) CircularProgressIndicator(Modifier.size(20.dp))
                        else Text(stringResource(R.string.recognition_listen))
                    }
                    FilledTonalButton(onClick = ::requestStart) { Text(stringResource(R.string.recognition_retry)) }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    val busy = current == RecognitionStatus.Listening || current == RecognitionStatus.Processing
                    val pulse by animateFloatAsState(if (busy) 1.06f else 1f, label = "recognition_pulse")
                    Box(
                        modifier = Modifier.size(210.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
                            .clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable(enabled = !busy, onClick = ::requestStart),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (current == RecognitionStatus.Listening && remember(context) {
                                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
                            }) ListeningHalo()
                        Icon(painterResource(R.drawable.music_note), stringResource(R.string.recognize_music), Modifier.size(64.dp))
                    }
                    Spacer(Modifier.height(32.dp))
                    Text(
                        when (current) {
                            RecognitionStatus.Listening -> stringResource(R.string.recognition_listening)
                            RecognitionStatus.Processing -> stringResource(R.string.recognition_processing)
                            is RecognitionStatus.NoMatch -> stringResource(R.string.recognition_no_match)
                            is RecognitionStatus.Error -> stringResource(R.string.recognition_error)
                            else -> stringResource(R.string.recognition_ready)
                        }, style = MaterialTheme.typography.titleMedium,
                    )
                    if (busy) {
                        Spacer(Modifier.height(24.dp))
                        CircularProgressIndicator()
                        FilledTonalButton(onClick = ::cancel, modifier = Modifier.padding(top = 16.dp)) {
                            Text(stringResource(R.string.cancel))
                        }
                    } else {
                        Spacer(Modifier.height(20.dp))
                        if (permissionNeeded) Text(stringResource(R.string.recognition_permission), color = MaterialTheme.colorScheme.error)
                        FilledTonalButton(onClick = ::requestStart) {
                            Text(stringResource(if (current == RecognitionStatus.Ready) R.string.recognize_music else R.string.recognition_retry))
                        }
                        if (permissionNeeded) FilledTonalButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)))
                        }) { Text(stringResource(R.string.recognition_settings)) }
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(32.dp))
        Text(stringResource(R.string.recognition_brand), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
    }
    RecognitionHeader(
        glassState = glassState,
        collapse = collapse,
        statusTop = statusTop,
        background = background,
        onBack = { if (showHistory) showHistory = false else { cancel(); onBack() } },
        onHistory = {
            if (!showHistory) cancel()
            showHistory = !showHistory
            scope.launch { scrollState.animateScrollTo(0) }
        },
        showClearHistory = showHistory && history.isNotEmpty(),
        onClearHistory = { showClearConfirm = true },
    )
    if (showClearConfirm) AlertDialog(
        onDismissRequest = { showClearConfirm = false },
        title = { Text(stringResource(R.string.clear_recognition_history)) },
        text = { Text(stringResource(R.string.clear_recognition_history_confirm)) },
        confirmButton = { TextButton(onClick = {
            database.query { clearRecognitionHistory() }
            showClearConfirm = false
        }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
    }
}

@Composable
private fun RecognitionHeader(
    glassState: GlassState,
    collapse: State<Float>,
    statusTop: Dp,
    background: Color,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    showClearHistory: Boolean,
    onClearHistory: () -> Unit,
) {
    val progress by collapse
    Box(Modifier.fillMaxWidth()) {
    if (progress > 0.01f) {
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(statusTop + 104.dp)
                .graphicsLayer { alpha = progress },
        ) {
            ProgressiveGlassBackground(
                state = glassState,
                maxBlurRadius = { 40f * collapse.value },
                foundationColor = background,
                direction = BlurDirection.BottomToTop,
                steps = 2,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to background.copy(alpha = 0.95f),
                0.45f to background.copy(alpha = 0.72f),
                0.78f to background.copy(alpha = 0.34f),
                1f to Color.Transparent,
            )))
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(top = statusTop + 28.dp - 20.dp * progress, start = 24.dp, end = 24.dp,
                bottom = 28.dp - 20.dp * progress),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.back_content_desc))
        }
        Text(stringResource(R.string.recognize_music), modifier = Modifier.weight(1f).graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0.5f)
            scaleX = 1f - 0.12f * progress
            scaleY = 1f - 0.12f * progress
        },
            style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onHistory) {
            Icon(painterResource(R.drawable.music_history), stringResource(R.string.recognition_history))
        }
        AnimatedVisibility(visible = showClearHistory,
            enter = expandHorizontally(spring(dampingRatio = 0.78f, stiffness = 520f)) + fadeIn(tween(180, delayMillis = 60)),
            exit = shrinkHorizontally(spring(dampingRatio = 1f, stiffness = 650f)) + fadeOut(tween(110))) {
            IconButton(onClick = onClearHistory, modifier = Modifier.padding(start = 4.dp)
                .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Icon(painterResource(R.drawable.delete), stringResource(R.string.clear_recognition_history))
            }
        }
    }
    }
}

@Composable
private fun ListeningHalo() {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    val transition = rememberInfiniteTransition(label = "listeningHalo")
    val radius by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.48f,
        animationSpec = infiniteRepeatable(tween(1600)),
        label = "haloRadius",
    )
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(color.copy(alpha = (0.48f - radius) * 2f), radius = size.minDimension * radius, style = Stroke(3.dp.toPx()))
    }
}
