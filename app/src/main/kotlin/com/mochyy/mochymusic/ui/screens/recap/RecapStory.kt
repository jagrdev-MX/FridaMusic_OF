// RecapStory.kt

package com.mochyy.mochymusic.ui.screens.recap

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.ui.component.PopupSheetHost
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.rememberDeviceTilt
import com.mochyy.mochymusic.ui.screens.setup.onboarding.IdCardAspect
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProfileIdCard
import com.mochyy.mochymusic.utils.ArtistGenres
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.max

// ---------------------------------------------------------------------------------------------
// What the story is about, and where it grows from

@Immutable
internal class RecapStoryData(
    val stats: ListeningStats,
    val monthProgress: Int,
    val username: String,
    val photo: Any?,
    val cardNumber: String,
    val joinedText: String,
    val joinedDate: LocalDate,
    val allTimeMs: Long,
) {
    val name: String get() = username.trim().ifEmpty { "you" }

    /** "October" - or "2026" when a forced recap had to fall back to the whole year. */
    val monthName: String get() = stats.range.label
    val artists: List<RecapArtist> = stats.topArtists.take(10)
    val songs: List<RecapSong> = stats.topSongs
    val heroArtist: RecapArtist? = artists.firstOrNull()
    val heroSong: RecapSong? = songs.firstOrNull()

    /** Monday = 0. */
    val favouriteDay: Int = stats.weekdayMs.indices.maxByOrNull { stats.weekdayMs[it] } ?: 0
    val favouriteDayMs: Long = stats.weekdayMs.getOrElse(favouriteDay) { 0L }
    val runnerUpMs: Long = stats.weekdayMs.filterIndexed { i, _ -> i != favouriteDay }.maxOrNull() ?: 0L
}

/** Screen-space (px) positions of the page the story starts from and goes back into. */
@Immutable
internal class RecapAnchors(
    /** The card on the expanded page, where the story picks it up. */
    val expandedCard: Rect,
    /** The card in the collapsed header, where the story leaves it. */
    val headerCard: Rect,
    val headerHeight: Float,
    val topInset: Float,
)

internal val StoryDark = Color(0xFF0C0C0C)
internal val HeaderGrey = Color(0xFF1C1C1C)
internal val StoryTextDark = Color(0xFF111111)
internal val HeaderText = Color(0xFF272727)
internal val StoryDots = Color(0xFF171717)
internal val HeaderDots = Color(0xFF262626)

internal val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
internal val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

internal suspend fun Animatable<Float, AnimationVector1D>.go(target: Float, ms: Int, easing: Easing = Emphasized, delayMs: Int = 0) {
    animateTo(target, tween(ms, delayMs, easing))
}

internal val DateLong: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private const val RecapTag = "Recap"

// ---------------------------------------------------------------------------------------------
// The window

/**
 * Shows the recap over everything. [onCovered]: the story now hides the page completely, so the
 * page may reset itself underneath. [onReturned]: the story is drawing exactly the collapsed header,
 * so the page should show its own card again. [onClosed]: the window is going away.
 */
@Composable
internal fun RecapStoryHost(
    data: RecapStoryData,
    anchors: RecapAnchors,
    payload: String,
    caption: String,
    onCovered: () -> Unit,
    onReturned: () -> Unit,
    onClosed: () -> Unit,
) {
    val exitRequests = remember { Channel<Unit>(Channel.CONFLATED) }
    Dialog(
        onDismissRequest = { exitRequests.trySend(Unit) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.run {
                setWindowAnimations(0)
                setDimAmount(0f)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                // without this flag the system paints both bars solid black behind a dialog, whatever
                // their colour is set to; with it (and the translucent flags off) they show the story
                @Suppress("DEPRECATION")
                clearFlags(
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                        WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
                )
                addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                @Suppress("DEPRECATION")
                statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= 28) {
                    attributes = attributes.also {
                        it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = false
                // a dialog's window is laid out between the status and navigation bars by default,
                // which left both bars black over the story; this takes it to the screen's edges
                if (Build.VERSION.SDK_INT >= 30) {
                    attributes = attributes.also { it.fitInsetsTypes = 0 }
                } else {
                    addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                }
                WindowCompat.setDecorFitsSystemWindows(this, false)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }

        // the real queue stops while the recap plays its own snippets, and picks up after
        val playerConnection = LocalPlayerConnection.current
        DisposableEffect(playerConnection) {
            val player = playerConnection?.player
            val wasPlaying = player?.isPlaying == true
            player?.pause()
            onDispose { if (wasPlaying) player.play() }
        }

        RecapStory(data, anchors, payload, caption, exitRequests, onCovered, onReturned, onClosed)
    }
}

// the song a moment of the story plays, and whether it may play right now
private data class SnippetCue(val songId: String?, val paused: Boolean, val live: Boolean)

@Composable
private fun RecapStory(
    data: RecapStoryData,
    anchors: RecapAnchors,
    payload: String,
    caption: String,
    exitRequests: Channel<Unit>,
    onCovered: () -> Unit,
    onReturned: () -> Unit,
    onClosed: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val currentOnCovered by rememberUpdatedState(onCovered)
    val currentOnReturned by rememberUpdatedState(onReturned)
    val currentOnClosed by rememberUpdatedState(onClosed)

    var origin by remember { mutableStateOf<Offset?>(null) }
    var windowSize by remember { mutableStateOf(IntSize.Zero) }
    var settled by remember { mutableStateOf(false) }
    // the window reaches the screen's edges a frame or two after it opens (see RecapStoryHost);
    // the story is laid out against where it ends up, once it has stopped moving
    LaunchedEffect(Unit) {
        var steady = 0
        var frames = 0
        var lastOrigin: Offset? = null
        var lastSize = IntSize.Zero
        while (steady < 2 && frames < 12) {
            withFrameNanos { }
            frames++
            if (origin != null && origin == lastOrigin && windowSize == lastSize) steady++ else steady = 0
            lastOrigin = origin
            lastSize = windowSize
        }
        settled = true
    }

    // an invisible view in this window that the video export draws its frames in
    var offscreenHost by remember { mutableStateOf<ViewGroup?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                if (!settled) {
                    origin = it.positionOnScreen()
                    windowSize = it.size
                }
            },
    ) {
        val o = origin?.takeIf { settled } ?: return@BoxWithConstraints
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val topInsetPx = (anchors.topInset - o.y).coerceAtLeast(0f)
        val topInsetDp = with(density) { topInsetPx.toDp() }
        val startCard = remember(o) { anchors.expandedCard.translate(-o.x, -o.y) }
        val headerCard = remember(o) { anchors.headerCard.translate(-o.x, -o.y) }
        val headerBottom = anchors.headerHeight - o.y
        val geo = remember(w, h, o) { StoryGeometry(w, h, top = anchors.topInset - o.y, density = density.density) }
        val frame = remember(geo, headerCard, startCard) {
            SceneFrame(geo, topSafe = topInsetDp + 16.dp, bottomSafe = 28.dp, cardLeft = headerCard.left, cardWidth = startCard.width)
        }

        // the month's own colours first; the artwork's colours, the first play and the genres arrive a moment later
        val monthlyBase = remember(data.stats.range) { MonthlyPaletteEngine.forRange(data.stats.range) }
        var bundle by remember(data, monthlyBase) {
            mutableStateOf(
                RecapBundle(
                    story = data,
                    heroArtistFirstPlay = null,
                    genres = emptyList(),
                    topGenreCovers = data.songs.map { it.thumbnailUrl }.take(6),
                    monthlyPalette = monthlyBase,
                    artistPalette = MonthlyPaletteEngine.shifted(monthlyBase, hueShiftDeg = -48f),
                    songPalette = MonthlyPaletteEngine.shifted(monthlyBase, hueShiftDeg = 38f),
                    genrePalette = MonthlyPaletteEngine.shifted(monthlyBase, hueShiftDeg = -72f),
                    receiptPalette = MonthlyPaletteEngine.shifted(monthlyBase, hueShiftDeg = 12f, darken = 0.28f),
                ),
            )
        }
        LaunchedEffect(data, monthlyBase) {
            // every picture loaded at the size its scene draws it, long before that scene comes up
            launch {
                val first = bundle
                warmPictures(
                    context,
                    listOf(RecapChapter.MONTH_MINUTES, RecapChapter.TOP_ARTISTS_LIST, RecapChapter.TOP_SONG, RecapChapter.RECEIPT)
                        .flatMap { first.picturesFor(it) }
                        .distinct(),
                )
            }
            launch {
                val heroName = data.heroArtist?.name ?: return@launch
                val firstDate = runCatching { RecapRepository.firstPlayDateForArtist(database, heroName) }.getOrNull()
                if (firstDate != null) bundle = bundle.copy(heroArtistFirstPlay = firstDate)
            }
            launch {
                val artist = RecapPalettes.extract(context, data.heroArtist?.thumbnailUrl ?: data.heroSong?.thumbnailUrl)
                val song = RecapPalettes.extract(context, data.heroSong?.thumbnailUrl)
                bundle = bundle.copy(
                    artistPalette = MonthlyPaletteEngine.fromArtwork(artist, monthlyBase),
                    songPalette = MonthlyPaletteEngine.fromArtwork(song, monthlyBase),
                )
            }
            launch {
                // the genres we already know first, then whatever a lookup adds
                val cached = runCatching { ArtistGenres.load(context) }.getOrDefault(emptyMap())
                val fast = genreShares(data.stats.topArtists, cached)
                if (fast.isNotEmpty()) bundle = bundle.copy(genres = fast, topGenreCovers = coversForTopGenre(data, fast.first().name, cached))
                val live = runCatching { RecapGenres.shares(context, data.stats.topArtists) }.getOrNull().orEmpty()
                if (live.isNotEmpty()) {
                    val fresh = runCatching { ArtistGenres.load(context) }.getOrDefault(cached)
                    bundle = bundle.copy(genres = live, topGenreCovers = coversForTopGenre(data, live.first().name, fresh))
                }
                warmPictures(context, bundle.picturesFor(RecapChapter.TOP_GENRE) + bundle.picturesFor(RecapChapter.TOP_GENRES_LIST))
            }
        }

        val timeline = remember { RecapTimeline(bundle.chapters) }
        LaunchedEffect(bundle.chapters) { timeline.syncChapters(bundle.chapters) }

        val songSource = remember(playerConnection) { playerConnection?.service?.shareDataSourceFactory() }
        val snippet = remember { RecapSnippetPlayer(context, scope, database, songSource) }
        DisposableEffect(snippet) { onDispose { snippet.release() } }

        val exportState = remember { RecapExportState() }
        val captureLayer = rememberGraphicsLayer()
        val receiptScroll = rememberScrollState()
        // the giant words' clock, the same one the mochy page runs, so its column carries on unbroken
        val giantClock = rememberRecapTime()
        val shareSheet = remember { PopupSheetState() }
        val backdrop = remember(timeline, geo) {
            LiveBackdrop(
                timeline = timeline,
                bundle = { bundle },
                month = data.monthName.uppercase(),
                day = DayOfWeek.of(data.favouriteDay + 1).displayName().uppercase(),
                liftPx = geo.dp(46f),
            )
        }

        val reveal = remember { Animatable(0f) }
        val backdropAlpha = remember { Animatable(1f) }
        // 1 = the whole screen; 0 = closed down to a horizontal band
        val band = remember { Animatable(1f) }
        val scan = remember { Animatable(0f) }
        val cardX = remember { Animatable(startCard.left) }
        val cardY = remember { Animatable(startCard.top) }
        val cardRot = remember { Animatable(0f) }
        val cardAlpha = remember { Animatable(1f) }
        var cardBack by remember { mutableStateOf(true) }
        var introDone by remember { mutableStateOf(false) }
        var exiting by remember { mutableStateOf(false) }
        // the progress bar and the other bits over the story that never get shared
        val chrome = remember { Animatable(0f) }
        // the story gives a little under a finger held down, before it opens the share sheet
        val holdSqueeze = remember { Animatable(0f) }
        val hintAlpha = remember { Animatable(0f) }
        val pausedAlpha = remember { Animatable(0f) }

        fun shareZoom(): Float = shareSheet.presence

        fun openShare() {
            if (!introDone || exiting || timeline.isShareOpen) return
            timeline.isShareOpen = true
            exportState.statusRes = null
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch { holdSqueeze.animateTo(0f, tween(180, easing = AppleSmooth)) }
            val onReceipt: (() -> Unit)? = if (timeline.currentChapter == RecapChapter.RECEIPT) {
                {
                    val host = offscreenHost
                    if (!exportState.isBusy && host != null) {
                        exportState.activeMode = RecapExportMode.Receipt
                        exportState.statusRes = null
                        shareSheet.setLocked(true)
                        val request = RecapReceiptExportRequest(
                            bundle = bundle,
                            colors = colorScheme,
                            typography = typography,
                            screenWidthDp = w / density.density,
                            fluidSeconds = timeline.fluidSeconds,
                            driftX = backdrop.driftX(),
                        )
                        exportState.job = scope.launch {
                            try {
                                val saved = exportRecapReceipt(context, host, request)
                                exportState.statusRes = if (saved) R.string.rc_new_export_saved else null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                Log.e(RecapTag, "Receipt export failed", e)
                                exportState.statusRes = R.string.rc_new_export_failed
                            } finally {
                                exportState.activeMode = null
                                shareSheet.setLocked(false)
                            }
                        }
                    }
                }
            } else {
                null
            }
            shareSheet.showRecapShare(
                state = exportState,
                onPhoto = {
                    if (!exportState.isBusy) {
                        exportState.activeMode = RecapExportMode.Photo
                        exportState.statusRes = null
                        shareSheet.setLocked(true)
                        exportState.job = scope.launch {
                            try {
                                val saved = exportRecapPhoto(context, captureLayer, data.monthName)
                                exportState.statusRes = if (saved) R.string.rc_new_export_saved else null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                Log.e(RecapTag, "Photo export failed", e)
                                exportState.statusRes = R.string.rc_new_export_failed
                            } finally {
                                exportState.activeMode = null
                                shareSheet.setLocked(false)
                            }
                        }
                    }
                },
                onVideo = {
                    val host = offscreenHost
                    if (!exportState.isBusy && host != null) {
                        exportState.activeMode = RecapExportMode.Video
                        exportState.progress = 0f
                        exportState.statusRes = null
                        shareSheet.setLocked(true)
                        val request = RecapVideoRequest(
                            bundle = bundle,
                            chapter = timeline.currentChapter,
                            colors = colorScheme,
                            typography = typography,
                            screenWidthDp = w / density.density,
                            cardLeftFraction = headerCard.left / w,
                            cardWidthFraction = startCard.width / w,
                            songSource = songSource,
                            database = database,
                        )
                        exportState.job = scope.launch {
                            try {
                                val saved = exportRecapVideo(context, host, request, exportState)
                                exportState.statusRes = if (saved) R.string.rc_new_export_saved else null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                Log.e(RecapTag, "Video export failed", e)
                                exportState.statusRes = R.string.rc_new_export_failed
                            } finally {
                                exportState.activeMode = null
                                shareSheet.setLocked(false)
                            }
                        }
                    }
                },
                onReceipt = onReceipt,
                onClosed = {
                    exportState.cancel()
                    exportState.statusRes = null
                    timeline.isShareOpen = false
                },
            )
        }

        fun dismissHint() {
            if (!timeline.isHintOpen) return
            scope.launch {
                hintAlpha.animateTo(0f, tween(340, easing = AppleSmooth))
                timeline.isHintOpen = false
            }
        }

        // the share sheet handles back itself while it's up
        BackHandler(enabled = true) {
            when {
                timeline.isHintOpen -> dismissHint()
                introDone && !exiting -> exitRequests.trySend(Unit)
            }
        }

        // the song follows the story: the artist's as their circles come in, then your top song, quiet again by the receipt
        LaunchedEffect(timeline) {
            snapshotFlow {
                val chapter = timeline.currentChapter
                val early = chapter == RecapChapter.MONTH_MINUTES && timeline.progress >= 0.7f && bundle.story.heroArtist != null
                val song = bundle.snippetFor(if (early) RecapChapter.TOP_ARTIST else chapter)
                SnippetCue(song, timeline.effectivelyPaused, introDone && !exiting)
            }.collect { cue ->
                if (!cue.live) {
                    snippet.stop(350L)
                    return@collect
                }
                snippet.setPaused(cue.paused)
                if (cue.songId != null) snippet.play(cue.songId, fadeInMs = 1400L) else snippet.stop(1100L)
            }
        }

        LaunchedEffect(timeline.isPaused) {
            pausedAlpha.animateTo(if (timeline.isPaused) 1f else 0f, tween(if (timeline.isPaused) 240 else 220, easing = AppleSmooth))
        }

        // the story's clock, one step a frame
        LaunchedEffect(introDone) {
            if (!introDone) return@LaunchedEffect
            var lastNanos = -1L
            while (!exiting) {
                withFrameNanos { nanos ->
                    if (lastNanos >= 0L) timeline.step((nanos - lastNanos) / 1_000_000_000f)
                    lastNanos = nanos
                }
            }
        }

        LaunchedEffect(timeline.finished) {
            if (timeline.finished && !exiting) exitRequests.trySend(Unit)
        }

        LaunchedEffect(Unit) {
            // the card is read, the screen folds into a band and opens on three columns
            reveal.go(1f, 180, LinearEasing)
            currentOnCovered()
            coroutineScope {
                launch {
                    delay(1500)
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
                scan.go(1f, 1950, LinearEasing)
            }
            delay(420)
            coroutineScope {
                launch { band.go(0f, 560, EmphasizedAccelerate) }
                launch { cardX.go(w * 1.15f, 1500, EmphasizedAccelerate, delayMs = 300) }
                launch { cardRot.go(16f, 1500, EmphasizedAccelerate, delayMs = 300) }
                launch {
                    delay(600)
                    // behind the band: the single column becomes three
                    backdrop.introSplit = true
                    band.go(1f, 760)
                }
            }
            cardAlpha.snapTo(0f)
            backdrop.phase = StoryPhase.Running
            introDone = true
            launch { chrome.go(1f, 500, FastOutSlowInEasing) }
            // always show the gesture guide when entering the recap reels
            timeline.isHintOpen = true
            launch { hintAlpha.animateTo(1f, tween(420, easing = AppleSmooth)) }

            exitRequests.receive()
            exiting = true
            exportState.cancel()
            shareSheet.dismissAll()
            snippet.stop(400L)

            // home: the colour drains, the words go back to the page's column, the card slots into the header
            val onEnd = timeline.currentChapter == RecapChapter.END && !timeline.isTransitioning
            backdrop.beginExit()
            cardBack = false
            cardX.snapTo(headerCard.left)
            if (onEnd) {
                // the closing page's card is already on screen; this one takes over in its exact spot
                val pose = FloatArray(2)
                endCardPose(timeline.progress * RecapChapter.END.durationSec, geo, pose)
                cardY.snapTo(pose[0])
                cardRot.snapTo(pose[1])
                cardAlpha.snapTo(1f)
            } else {
                cardY.snapTo(headerCard.top + geo.dp(60f))
                cardRot.snapTo(0f)
                cardAlpha.snapTo(0f)
            }
            coroutineScope {
                launch { backdrop.exit.animateTo(1f, tween(1150, easing = LinearEasing)) }
                launch { chrome.go(0f, 300, FastOutSlowInEasing) }
                launch { hintAlpha.animateTo(0f, tween(220, easing = AppleSmooth)) }
                launch { pausedAlpha.animateTo(0f, tween(220, easing = AppleSmooth)) }
                if (!onEnd) launch { cardAlpha.go(1f, 300, delayMs = 120) }
                launch { cardY.go(headerCard.top, 1000, delayMs = 120) }
                launch { cardRot.go(0f, 800) }
            }
            currentOnReturned()
            // the page draws its card on its next frame; ours stays over it until then
            withFrameNanos { }
            withFrameNanos { }
            backdropAlpha.go(0f, 260, LinearEasing)
            currentOnClosed()
        }

        // where the story sits while it's zoomed out to share: as big as fits between the status bar and the sheet
        val zoomTarget = remember { FloatArray(2) }
        fun shareTarget() {
            val sheetHeight = shareSheet.frames.lastOrNull()?.heightPx ?: 0f
            val sheetTop = if (sheetHeight > 0f) h - sheetHeight else h * 0.7f
            val gap = geo.dp(18f)
            val top = topInsetPx + gap
            val room = (sheetTop - gap - top).coerceAtLeast(h * 0.3f)
            zoomTarget[0] = (room / h).coerceIn(0.36f, 0.7f)
            zoomTarget[1] = top + room / 2f
        }

        val cardShowing by remember { derivedStateOf { cardAlpha.value > 0.005f } }
        val hintShowing by remember { derivedStateOf { timeline.isHintOpen || hintAlpha.value > 0.005f } }

        // the sheet comes up over the story; the story does its own zooming, so the host leaves it alone
        PopupSheetHost(states = listOf(shareSheet), recedeContent = false) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = reveal.value }
                    .drawWithContent {
                        drawRect(Color.Black, alpha = backdropAlpha.value)
                        drawContent()
                    },
            ) {
                AndroidView(
                    factory = { ctx -> FrameLayout(ctx).apply { visibility = View.INVISIBLE }.also { offscreenHost = it } },
                    modifier = Modifier.size(1.dp),
                )

                // the scene, clipped to the band on the way in and to the page header on the way out
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val path = Path()
                            val corner = 26.dp.toPx()
                            onDrawWithContent {
                                val hc = backdrop.headerClip()
                                val b = band.value
                                when {
                                    hc > 0f -> {
                                        val r = corner * hc
                                        path.reset()
                                        path.addRoundRect(
                                            RoundRect(
                                                rect = Rect(0f, 0f, size.width, lerpF(size.height, headerBottom, hc)),
                                                bottomLeft = CornerRadius(r),
                                                bottomRight = CornerRadius(r),
                                            ),
                                        )
                                        clipPath(path) { this@onDrawWithContent.drawContent() }
                                    }
                                    b < 1f -> {
                                        val cy = size.height * 0.6f
                                        val half = lerpF(geo.dp(54f), max(cy, size.height - cy), b)
                                        clipRect(0f, cy - half, size.width, cy + half) { this@onDrawWithContent.drawContent() }
                                    }
                                    else -> drawContent()
                                }
                            }
                        },
                ) {
                    // black around the story while it's zoomed out to share
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = shareZoom() }
                            .background(Color.Black),
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val z = shareZoom().coerceIn(0f, 1f)
                                val squeeze = holdSqueeze.value * (1f - z)
                                shareTarget()
                                val scale = lerpF(1f, zoomTarget[0], z) * (1f - 0.035f * squeeze)
                                scaleX = scale
                                scaleY = scale
                                translationY = lerpF(0f, zoomTarget[1] - h / 2f, z)
                                val cornerPx = lerpF(0f, 34.dp.toPx(), z) + squeeze * 18.dp.toPx()
                                if (cornerPx > 0.5f) {
                                    shape = cachedRecapCornerShape(cornerPx / scale.coerceAtLeast(0.1f))
                                    clip = true
                                }
                            }
                            .storyGestures(
                                enabled = introDone && !exiting,
                                timeline = timeline,
                                width = w,
                                holdSqueeze = holdSqueeze,
                                onHint = ::dismissHint,
                                onHold = ::openShare,
                                onDismiss = { exitRequests.trySend(Unit) },
                                onHaptic = { haptics.performHapticFeedback(it) },
                            ),
                    ) {
                        // everything a photo shares: the progress bar, the paused pill and the guide stay out of it
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    captureLayer.record { this@drawWithContent.drawContent() }
                                    drawLayer(captureLayer)
                                },
                        ) {
                            RecapBackdropLayer(backdrop, giantSeconds = { giantClock.seconds }, measurer = measurer)
                            Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = backdrop.sceneAlpha() }) {
                                // mounted behind the closed band, so the first page's first frame isn't also its heaviest
                                if (backdrop.introSplit) {
                                    StoryChapters(
                                        timeline = timeline,
                                        bundle = bundle,
                                        frame = frame,
                                        width = w,
                                        receiptScroll = receiptScroll,
                                    )
                                }
                            }
                            RecapWatermark(Modifier.align(Alignment.BottomStart), bottom = 28.dp)
                        }

                        RecapProgressBar(
                            segmentCount = timeline.chapters.size,
                            activeIndex = { timeline.currentIndex },
                            activeProgress = { timeline.progress },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(top = topInsetDp + 10.dp, start = 16.dp, end = 16.dp)
                                .graphicsLayer { alpha = chrome.value },
                        )
                        RecapPausedPill(
                            alpha = { pausedAlpha.value * (1f - shareZoom()) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = topInsetDp + 24.dp, end = 18.dp),
                        )
                        if (hintShowing) RecapHintOverlay(alpha = { hintAlpha.value }, modifier = Modifier.fillMaxSize())
                    }

                    // the card: read on the way in, then slotted back into the page header on the way out
                    if (cardShowing) {
                        val cardWidthDp = with(density) { startCard.width.toDp() }
                        val tilt = rememberDeviceTilt()
                        Box(
                            modifier = Modifier
                                .requiredSize(cardWidthDp, cardWidthDp / IdCardAspect)
                                .layoutAtOrigin()
                                .graphicsLayer {
                                    translationX = cardX.value
                                    translationY = cardY.value
                                    rotationZ = cardRot.value
                                    rotationX = tilt.rotationX * 0.6f
                                    rotationY = tilt.rotationY * 0.6f
                                    alpha = cardAlpha.value
                                    cameraDistance = 16f * this.density
                                },
                        ) {
                            if (cardBack) {
                                IdCardBack(
                                    username = data.username,
                                    payload = payload,
                                    caption = caption,
                                    scratch = null,
                                    time = giantClock,
                                    scan = { scan.value },
                                    verdict = { ScanVerdict.Valid },
                                )
                            } else {
                                ProfileIdCard(
                                    username = data.username,
                                    photo = data.photo,
                                    cardNumber = data.cardNumber,
                                    joinedText = data.joinedText,
                                    showIdCardOf = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// the chapter on screen and the one leaving; each keeps its composition from coming in to leaving, so nothing rebuilds mid-transition
@Composable
private fun StoryChapters(
    timeline: RecapTimeline,
    bundle: RecapBundle,
    frame: SceneFrame,
    width: Float,
    receiptScroll: ScrollState,
) {
    val current = timeline.currentChapter
    val interactive = !timeline.isShareOpen && !timeline.isHintOpen
    val outgoing = timeline.outgoingChapter
    if (outgoing != null) {
        // restarting a chapter shows it twice for a moment; the leaving copy gets a key of its own
        key(if (outgoing == current) "again" else outgoing.name) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val m = AppleEaseInOut.transform(timeline.transitionT)
                        if (slides(outgoing, current)) {
                            translationX = -timeline.transitionDirection * m * width * 0.44f
                            val sc = lerpF(1f, 0.92f, m)
                            scaleX = sc
                            scaleY = sc
                            alpha = 1f - smootherStep(m)
                            renderEffect = if (m * 16f > 0.5f) BlurEffectCache.element(m * 16f) else null
                        } else {
                            alpha = 1f - m
                        }
                    },
            ) {
                RecapChapterContent(
                    chapter = outgoing,
                    bundle = bundle,
                    progress = { timeline.outgoingProgress },
                    fluidSeconds = { timeline.fluidSeconds },
                    frame = frame,
                    receiptScrollState = receiptScroll,
                    interactive = false,
                )
            }
        }
    }
    key(current.name) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val out = timeline.outgoingChapter
                    if (out == null || !timeline.isTransitioning) return@graphicsLayer
                    val m = AppleEaseInOut.transform(timeline.transitionT)
                    if (slides(out, current)) {
                        translationX = timeline.transitionDirection * (1f - m) * width * 0.36f
                        val sc = lerpF(0.95f, 1f, m)
                        scaleX = sc
                        scaleY = sc
                        alpha = smootherStep(seg(m, 0.05f, 0.85f))
                        renderEffect = if ((1f - m) * 10f > 0.5f) BlurEffectCache.element((1f - m) * 10f) else null
                    } else {
                        alpha = m
                    }
                },
        ) {
            RecapChapterContent(
                chapter = current,
                bundle = bundle,
                progress = { timeline.progress },
                fluidSeconds = { timeline.fluidSeconds },
                frame = frame,
                receiptScrollState = receiptScroll,
                onReceiptInteracting = { timeline.isReceiptInteracting = it },
                interactive = interactive,
            )
        }
    }
}

// colour pages slide past each other; on the grey page, which stays put behind them, they just crossfade
private fun slides(from: RecapChapter, to: RecapChapter): Boolean = !from.grey && !to.grey

// tap to move on (the left edge goes back), double tap to pause, hold to share, swipe down to leave; the receipt keeps vertical drags for scrolling
private fun Modifier.storyGestures(
    enabled: Boolean,
    timeline: RecapTimeline,
    width: Float,
    holdSqueeze: Animatable<Float, AnimationVector1D>,
    onHint: () -> Unit,
    onHold: () -> Unit,
    onDismiss: () -> Unit,
    onHaptic: (HapticFeedbackType) -> Unit,
): Modifier = this
    .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val slop = viewConfiguration.touchSlop
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (timeline.isShareOpen || timeline.isHintOpen) return@awaitEachGesture
                val holdJob = launch {
                    delay(140L)
                    holdSqueeze.animateTo(1f, tween(260, easing = AppleSmooth))
                    val extra = (viewConfiguration.longPressTimeoutMillis - 400L).coerceAtLeast(0L)
                    if (extra > 0L) delay(extra)
                    if (!timeline.isShareOpen && !timeline.isHintOpen) onHold()
                }
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || (change.position - down.position).getDistance() > slop) break
                }
                holdJob.cancel()
                if (holdSqueeze.value > 0.001f) launch { holdSqueeze.animateTo(0f, tween(200, easing = AppleSmooth)) }
            }
        }
    }
    .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        detectTapGestures(
            onTap = { offset ->
                when {
                    timeline.isHintOpen -> onHint()
                    timeline.isShareOpen -> Unit
                    offset.x < width * 0.22f -> if (timeline.tapPrevious()) onHaptic(HapticFeedbackType.TextHandleMove)
                    else -> if (timeline.tapNext()) onHaptic(HapticFeedbackType.TextHandleMove)
                }
            },
            onDoubleTap = {
                if (!timeline.isShareOpen && !timeline.isHintOpen) {
                    timeline.togglePause()
                    onHaptic(HapticFeedbackType.ContextClick)
                }
            },
        )
    }
    .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val threshold = 96.dp.toPx()
        var total = 0f
        detectVerticalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
                val free = !timeline.isShareOpen && !timeline.isHintOpen && timeline.currentChapter != RecapChapter.RECEIPT
                if (free && total > threshold) onDismiss()
                total = 0f
            },
            onDragCancel = { total = 0f },
        ) { _, dragAmount -> total += dragAmount }
    }

// ---------------------------------------------------------------------------------------------
// genres

private fun genreShares(artists: List<RecapArtist>, known: Map<String, String>): List<GenreShare> {
    if (known.isEmpty()) return emptyList()
    val totals = LinkedHashMap<String, Long>()
    for (artist in artists) {
        val genre = known[ArtistGenres.keyOf(artist.name)] ?: continue
        totals[genre] = (totals[genre] ?: 0L) + artist.playTimeMs
    }
    val sum = totals.values.sum().takeIf { it > 0L } ?: return emptyList()
    return totals.entries
        .sortedByDescending { it.value }
        .take(10)
        .map { GenreShare(it.key, it.value.toFloat() / sum, it.value) }
}

// covers by the top genre's artists first, then the top songs so the collage is never short
private fun coversForTopGenre(story: RecapStoryData, topGenreName: String, known: Map<String, String>): List<String?> {
    val keys = story.stats.topArtists
        .filter { known[ArtistGenres.keyOf(it.name)].equals(topGenreName, ignoreCase = true) }
        .mapTo(HashSet()) { ArtistGenres.keyOf(it.name) }
    val fromSongs = story.songs.filter { song -> keys.any { song.artistName.lowercase().contains(it) } }.mapNotNull { it.thumbnailUrl }
    val fromArtists = story.stats.topArtists.filter { ArtistGenres.keyOf(it.name) in keys }.mapNotNull { it.topSong?.thumbnailUrl ?: it.thumbnailUrl }
    return (fromSongs + fromArtists + story.songs.mapNotNull { it.thumbnailUrl }).distinct().take(8)
}
