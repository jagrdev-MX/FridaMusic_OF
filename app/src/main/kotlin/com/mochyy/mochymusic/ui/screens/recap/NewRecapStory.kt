// NewRecapStory.kt
//
// Redesigned Monthly Recap (Experimental):
// - Seamless zero-seam barcode-scan entry from ProfileScreen and header-clip exit back home
// - Random-per-month fluid liquid-silk AGSL shader crossfading into extracted artist/song palettes
// - Continuous shared-element morphing scenes (nothing snaps or pops out)
// - Gestures matching Figma: Tap to force next (left edge = previous), 2xTap to pause, Hold to
//   zoom out like Player Editor and export as Photo (PNG) or animated 9:16 Video (MP4)
// - First-time dimmed gesture guide overlay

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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.NewRecapHintSeenKey
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import com.mochyy.mochymusic.ui.component.rememberDeviceTilt
import com.mochyy.mochymusic.ui.screens.setup.onboarding.IdCardAspect
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProfileIdCard
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.utils.ArtistGenres
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

private const val NewRecapTag = "NewRecap"

@Composable
internal fun NewRecapStoryHost(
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

        val playerConnection = LocalPlayerConnection.current
        DisposableEffect(playerConnection) {
            val player = playerConnection?.player
            val wasPlaying = player?.isPlaying == true
            player?.pause()
            onDispose { if (wasPlaying) player.play() }
        }

        NewRecapStoryContent(
            data = data,
            anchors = anchors,
            payload = payload,
            caption = caption,
            exitRequests = exitRequests,
            onCovered = onCovered,
            onReturned = onReturned,
            onClosed = onClosed,
        )
    }
}

@Composable
private fun NewRecapStoryContent(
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
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val currentOnCovered by rememberUpdatedState(onCovered)
    val currentOnReturned by rememberUpdatedState(onReturned)
    val currentOnClosed by rememberUpdatedState(onClosed)

    val (hintSeen, setHintSeen) = rememberPreference(NewRecapHintSeenKey, defaultValue = false)

    // Seamless dialog-window settling (matching RecapStoryHost)
    var origin by remember { mutableStateOf<Offset?>(null) }
    var windowSize by remember { mutableStateOf(IntSize.Zero) }
    var settled by remember { mutableStateOf(false) }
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

    // Offscreen host for deterministic video export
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
        val topSafeDp = with(density) { topInsetPx.toDp() } + 16.dp
        val bottomSafeDp = 28.dp

        val startCard = remember(o) { anchors.expandedCard.translate(-o.x, -o.y) }
        val headerCard = remember(o) { anchors.headerCard.translate(-o.x, -o.y) }
        val headerBottom = anchors.headerHeight - o.y

        // Random-per-month initial fluid palette + dynamic artwork/genre enrichment
        val monthlyBase = remember(data.stats.range) { MonthlyPaletteEngine.forRange(data.stats.range) }
        var bundle by remember(data, monthlyBase) {
            mutableStateOf(
                NewRecapBundle(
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

        // Prefetch covers, extract artwork palettes, load artist first-play date, and resolve genres
        LaunchedEffect(data, monthlyBase) {
            // Prefetch images immediately so every morph is crisp on frame 1
            val urls = (data.artists.map { it.thumbnailUrl } +
                data.songs.map { it.thumbnailUrl } +
                data.heroArtist?.topSong?.thumbnailUrl).filterNotNull().distinct()
            urls.forEach { url ->
                context.imageLoader.enqueue(ImageRequest.Builder(context).data(url.resize(544, 544)).build())
            }

            // First play date of the top artist
            launch {
                val heroName = data.heroArtist?.name ?: return@launch
                val firstDate = runCatching { RecapRepository.firstPlayDateForArtist(database, heroName) }.getOrNull()
                if (firstDate != null) {
                    bundle = bundle.copy(heroArtistFirstPlay = firstDate)
                }
            }

            // Artwork palettes -> smooth upgraded 5-tone fluid palettes
            launch {
                val rawArtist = RecapPalettes.extract(context, data.heroArtist?.thumbnailUrl ?: data.heroSong?.thumbnailUrl)
                val rawSong = RecapPalettes.extract(context, data.heroSong?.thumbnailUrl)
                val upgradedArtist = MonthlyPaletteEngine.fromArtwork(rawArtist, monthlyBase)
                val upgradedSong = MonthlyPaletteEngine.fromArtwork(rawSong, monthlyBase)
                bundle = bundle.copy(
                    artistPalette = upgradedArtist,
                    songPalette = upgradedSong,
                )
            }

            // Genres: read local cache first for zero-latency inclusion, then refresh via RecapGenres
            launch {
                val cachedMap = runCatching { ArtistGenres.load(context) }.getOrDefault(emptyMap())
                val fastGenres = computeGenreShares(data.stats.topArtists, cachedMap)
                if (fastGenres.isNotEmpty()) {
                    bundle = bundle.copy(
                        genres = fastGenres,
                        topGenreCovers = coversForTopGenre(data, fastGenres.first().name, cachedMap),
                    )
                }
                val liveGenres = runCatching { RecapGenres.shares(context, data.stats.topArtists) }.getOrNull().orEmpty()
                if (liveGenres.isNotEmpty()) {
                    val freshMap = runCatching { ArtistGenres.load(context) }.getOrDefault(cachedMap)
                    bundle = bundle.copy(
                        genres = liveGenres,
                        topGenreCovers = coversForTopGenre(data, liveGenres.first().name, freshMap),
                    )
                }
            }
        }

        val timeline = remember { NewRecapTimeline(bundle.chapters) }
        LaunchedEffect(bundle.chapters) { timeline.syncChapters(bundle.chapters) }

        val snippet = remember { RecapSnippetPlayer(context, scope) }
        DisposableEffect(snippet) { onDispose { snippet.release() } }

        val exportState = remember { RecapExportState() }
        val captureLayer = rememberGraphicsLayer()
        val receiptScrollState = rememberScrollState()
        val introTime = rememberRecapTime()

        // Intro & exit transition Animatables (for seamless handoff with ProfileScreen's Mochy card)
        val reveal = remember { Animatable(0f) }
        val backdropAlpha = remember { Animatable(1f) }
        val storyAlpha = remember { Animatable(0f) }
        val headerClip = remember { Animatable(0f) }
        val toHeader = remember { Animatable(0f) }
        val scan = remember { Animatable(0f) }
        val cardX = remember { Animatable(startCard.left) }
        val cardY = remember { Animatable(startCard.top) }
        val cardScale = remember { Animatable(1f) }
        val cardRot = remember { Animatable(0f) }
        val cardAlpha = remember { Animatable(1f) }
        var cardBack by remember { mutableStateOf(true) }
        var introDone by remember { mutableStateOf(false) }
        var exiting by remember { mutableStateOf(false) }

        // Player-editor zoom-out state (0 = fullscreen story, 1 = floating phone card + Share Sheet)
        val shareZoom = remember { Animatable(0f) }
        // Subtle tactile pre-hold compression while finger presses down before long-press fires
        val holdSqueeze = remember { Animatable(0f) }
        // Gesture hint overlay visibility (smooth fade/scale)
        val hintAlpha = remember { Animatable(0f) }
        // Brief pause status indicator pill
        val pauseBadgeAlpha = remember { Animatable(0f) }

        val introGiant = remember {
            GiantTextState("MOCHY", half = 1, filledRows = 0..0).apply {
                color = { lerp(StoryTextDark, HeaderText, toHeader.value) }
            }
        }

        // Open / close Hold-to-Share zoom-out cleanly with AppleFluidSpring
        fun openShare() {
            if (!introDone || exiting || timeline.isShareOpen) return
            timeline.isShareOpen = true
            exportState.statusRes = null
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch { holdSqueeze.animateTo(0f, tween(180, easing = AppleSmooth)) }
            scope.launch { shareZoom.animateTo(1f, AppleFluidSpring) }
        }

        fun closeShare() {
            if (!timeline.isShareOpen) return
            if (exportState.isBusy) exportState.cancel()
            scope.launch {
                shareZoom.animateTo(0f, AppleFluidSpring)
                timeline.isShareOpen = false
                exportState.statusRes = null
            }
        }

        fun dismissHint() {
            if (!timeline.isHintOpen) return
            setHintSeen(true)
            scope.launch {
                hintAlpha.animateTo(0f, tween(340, easing = AppleSmooth))
                timeline.isHintOpen = false
            }
        }

        // Back press: closes Share Sheet first, else dismisses Hint, else exits cleanly to ProfileScreen
        BackHandler(enabled = true) {
            when {
                timeline.isShareOpen -> closeShare()
                timeline.isHintOpen -> dismissHint()
                introDone && !exiting -> exitRequests.trySend(Unit)
            }
        }

        // Keep audio snippets synced to the active chapter & pause state
        LaunchedEffect(timeline, bundle.story) {
            snapshotFlow { Triple(timeline.currentChapter, timeline.effectivelyPaused, introDone && !exiting) }.collect { (chapter, paused, live) ->
                if (!live) {
                    snippet.stop(350L)
                    return@collect
                }
                snippet.setPaused(paused)
                when (chapter) {
                    NewRecapChapter.TOP_ARTIST, NewRecapChapter.TOP_ARTISTS_LIST -> {
                        val id = bundle.story.heroArtist?.topSong?.id ?: bundle.story.heroSong?.id
                        if (id != null) snippet.play(id, fadeInMs = 1300L)
                    }
                    NewRecapChapter.TOP_SONG, NewRecapChapter.TOP_GENRE -> {
                        bundle.story.heroSong?.id?.let { snippet.play(it, fadeInMs = 1500L) }
                    }
                    NewRecapChapter.RECEIPT -> snippet.stop(1100L)
                    else -> Unit
                }
            }
        }

        // Pause pill feedback animation
        LaunchedEffect(timeline.isPaused) {
            if (timeline.isPaused) {
                pauseBadgeAlpha.animateTo(1f, tween(240, easing = AppleSmooth))
            } else {
                pauseBadgeAlpha.animateTo(0f, tween(220, easing = AppleSmooth))
            }
        }

        // 60/120fps continuous frame loop for timeline + fluid silk shader
        LaunchedEffect(introDone) {
            if (!introDone) return@LaunchedEffect
            var lastNanos = -1L
            while (!exiting) {
                withFrameNanos { nanos ->
                    if (lastNanos >= 0L) {
                        val dt = (nanos - lastNanos) / 1_000_000_000f
                        timeline.step(dt)
                    }
                    lastNanos = nanos
                }
            }
        }

        // Trigger smooth exit when the story naturally completes
        LaunchedEffect(timeline.finished) {
            if (timeline.finished && !exiting) exitRequests.trySend(Unit)
        }

        // Master lifecycle: seamless barcode-scan intro -> wait for exit -> fold cleanly back to header card
        LaunchedEffect(Unit) {
            // 1. Cover ProfileScreen seamlessly
            reveal.animateTo(1f, tween(160, easing = LinearEasing))
            currentOnCovered()

            // 2. Quick satisfying barcode verification scan on the scratched Mochy card
            coroutineScope {
                launch {
                    delay(1150)
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
                scan.animateTo(1f, tween(1450, easing = LinearEasing))
            }
            delay(180)

            // 3. Smooth morph out of the scanned card right into the fluid monthly liquid silk canvas!
            coroutineScope {
                launch { cardY.animateTo(startCard.top - h * 0.14f, tween(680, easing = AppleExit)) }
                launch { cardScale.animateTo(1.14f, tween(680, easing = AppleExit)) }
                launch { cardRot.animateTo(-6f, tween(680, easing = AppleExit)) }
                launch { cardAlpha.animateTo(0f, tween(520, easing = FastOutSlowInEasing)) }
                launch { storyAlpha.animateTo(1f, tween(720, delayMillis = 120, easing = AppleSmooth)) }
            }
            introDone = true

            // Show gesture guide overlay smoothly on first launch
            if (!hintSeen) {
                timeline.isHintOpen = true
                hintAlpha.animateTo(1f, tween(420, easing = AppleSmooth))
            }

            // Wait for user exit or story finish
            exitRequests.receive()
            exiting = true
            exportState.cancel()
            snippet.stop(400L)

            // 4. Smoothly fold back into ProfileScreen's collapsed header card
            cardBack = false
            cardScale.snapTo(1f)
            cardRot.snapTo(0f)
            cardX.snapTo(headerCard.left)
            cardY.snapTo(headerCard.top + with(density) { 48.dp.toPx() })
            coroutineScope {
                launch { shareZoom.animateTo(0f, tween(280, easing = AppleSmooth)) }
                launch { hintAlpha.animateTo(0f, tween(220, easing = AppleSmooth)) }
                launch { storyAlpha.animateTo(0f, tween(520, easing = FastOutSlowInEasing)) }
                launch { toHeader.animateTo(1f, tween(680, easing = FastOutSlowInEasing)) }
                launch { cardAlpha.animateTo(1f, tween(420, delayMillis = 120, easing = AppleSmooth)) }
                launch { cardY.animateTo(headerCard.top, tween(760, delayMillis = 80, easing = AppleSmooth)) }
                launch { headerClip.animateTo(1f, tween(760, delayMillis = 100, easing = AppleSmooth)) }
            }

            currentOnReturned()
            withFrameNanos { }
            withFrameNanos { }
            backdropAlpha.animateTo(0f, tween(240, easing = LinearEasing))
            currentOnClosed()
        }

        // Compute dynamic palette blending smoothly between outgoing & incoming chapters
        fun activeFluidPalette(): MonthlyFluidPalette {
            val cur = bundle.livePaletteAt(timeline.currentChapter, timeline.progress)
            val out = timeline.outgoingChapter ?: return cur
            val outPal = bundle.livePaletteAt(out, timeline.outgoingProgress)
            return lerp(outPal, cur, AppleEaseInOut.transform(timeline.transitionT))
        }

        // Compute subtle horizontal fluid current matching scene motion
        fun fluidDriftX(): Float {
            val base = timeline.currentIndex * 0.65f + timeline.progress * 0.55f
            return if (timeline.isTransitioning) {
                base + (1f - AppleEaseInOut.transform(timeline.transitionT)) * 0.35f * timeline.transitionDirection
            } else {
                base
            }
        }

        // Compute floating phone-card zoom target so it sits centered above the Share Bottom Sheet
        val shareCardScale = remember(w, h) {
            if (h > 0f) ((h * 0.58f) / h).coerceIn(0.54f, 0.64f) else 0.58f
        }
        val shareCardTargetCy = remember(h, topInsetPx) {
            val topBound = topInsetPx + with(density) { 18.dp.toPx() }
            val sheetReserved = with(density) { 268.dp.toPx() }
            val available = (h - topBound - sheetReserved).coerceAtLeast(h * 0.45f)
            topBound + available * 0.5f
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = reveal.value }
                .drawBehind { drawRect(Color.Black, alpha = backdropAlpha.value) },
        ) {
            // Invisible offscreen host attached to this dialog window for MP4 frame capture
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply { visibility = View.INVISIBLE }.also { offscreenHost = it }
                },
                modifier = Modifier.size(1.dp),
            )

            // Base Mochy dark header layer behind the story (ensures zero seam on intro & return)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val path = Path()
                        val corner = 26.dp.toPx()
                        onDrawWithContent {
                            val hc = headerClip.value
                            if (hc > 0.001f) {
                                val bottom = lerpF(size.height, headerBottom, hc)
                                val r = corner * hc
                                path.reset()
                                path.addRoundRect(
                                    RoundRect(
                                        rect = Rect(0f, 0f, size.width, bottom),
                                        bottomLeft = CornerRadius(r),
                                        bottomRight = CornerRadius(r),
                                    ),
                                )
                                clipPath(path) { this@onDrawWithContent.drawContent() }
                            } else {
                                drawContent()
                            }
                        }
                    },
            ) {
                // Dark header backdrop (visible during barcode scan & return-to-header fold)
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (1f - storyAlpha.value).coerceIn(0f, 1f) }
                        .drawBehind { drawRect(lerp(StoryDark, HeaderGrey, toHeader.value)) }
                        .giantText(introGiant, introTime, measurer)
                        .recapDots(color = { lerp(StoryDots, HeaderDots, toHeader.value) }),
                )

                // Pure black backdrop behind the zoomed-out floating preview card (Image 1 Left)
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = storyAlpha.value * shareZoom.value }
                        .background(Color.Black)
                        .pointerInput(timeline.isShareOpen) {
                            if (!timeline.isShareOpen) return@pointerInput
                            detectTapGestures(onTap = { closeShare() })
                        },
                )

                // THE ZOOMING RECAP VIEWPORT (zooms out cleanly like Player Selector on Hold-to-Share!)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val sAlpha = storyAlpha.value
                            val z = shareZoom.value.coerceIn(0f, 1f)
                            val sq = holdSqueeze.value.coerceIn(0f, 1f) * (1f - z)
                            val zoomScale = lerpF(1f, shareCardScale, z) * (1f - 0.035f * sq)
                            val ty = lerpF(0f, shareCardTargetCy - h * 0.5f, z)
                            val cornerPx = lerpF(0f, 34.dp.toPx(), z) + sq * 18.dp.toPx()

                            alpha = sAlpha
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationY = ty
                            if (cornerPx > 0.5f) {
                                shape = cachedRecapCornerShape(cornerPx / zoomScale.coerceAtLeast(0.1f))
                                clip = true
                            }
                        }
                        // Tactile subtle pre-hold squeeze feedback (non-consuming pass; cancels immediately if dragging/scrolling)
                        .pointerInput(introDone, timeline.isShareOpen, timeline.isHintOpen) {
                            if (!introDone || timeline.isShareOpen || timeline.isHintOpen) return@pointerInput
                            val slop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val downPos = down.position
                                val squeezeJob = scope.launch {
                                    delay(140L)
                                    holdSqueeze.animateTo(1f, tween(260, easing = AppleSmooth))
                                }
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!c.pressed) break
                                    if ((c.position - downPos).getDistance() > slop) {
                                        squeezeJob.cancel()
                                        if (holdSqueeze.value > 0.001f) {
                                            scope.launch { holdSqueeze.animateTo(0f, tween(160, easing = AppleSmooth)) }
                                        }
                                        break
                                    }
                                }
                                squeezeJob.cancel()
                                if (holdSqueeze.value > 0.001f) {
                                    scope.launch { holdSqueeze.animateTo(0f, tween(200, easing = AppleSmooth)) }
                                }
                            }
                        }
                        // Story gestures: Tap = next/prev, 2xTap = pause, LongPress = Hold-to-Share zoom-out!
                        .pointerInput(introDone, timeline.isShareOpen, timeline.isHintOpen) {
                            if (!introDone) return@pointerInput
                            detectTapGestures(
                                onTap = { offset ->
                                    when {
                                        timeline.isHintOpen -> dismissHint()
                                        timeline.isShareOpen -> closeShare()
                                        offset.x < w * 0.22f -> {
                                            if (timeline.tapPrevious()) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                        else -> {
                                            if (timeline.tapNext()) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    }
                                },
                                onDoubleTap = {
                                    if (!timeline.isShareOpen && !timeline.isHintOpen) {
                                        timeline.togglePause()
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    }
                                },
                                onLongPress = {
                                    if (!timeline.isShareOpen && !timeline.isHintOpen) {
                                        openShare()
                                    }
                                },
                            )
                        }
                        // Swipe down to dismiss cleanly (disabled while scrolling the receipt)
                        .pointerInput(introDone, timeline.isShareOpen, timeline.isHintOpen, timeline.currentChapter) {
                            if (!introDone || timeline.isShareOpen || timeline.isHintOpen || timeline.currentChapter == NewRecapChapter.RECEIPT) {
                                return@pointerInput
                            }
                            var totalDy = 0f
                            detectVerticalDragGestures(
                                onDragStart = { totalDy = 0f },
                                onDragEnd = {
                                    if (totalDy > with(density) { 96.dp.toPx() } && !exiting) {
                                        exitRequests.trySend(Unit)
                                    }
                                    totalDy = 0f
                                },
                                onDragCancel = { totalDy = 0f },
                            ) { _, dragAmount ->
                                totalDy += dragAmount
                            }
                        },
                ) {
                    // Clean exportable content layer (recorded into captureLayer for instant crisp Photo export —
                    // excludes progress pills, pause badge, and hint overlay!)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                captureLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(captureLayer)
                            },
                    ) {
                        // Fluid random-per-month / artwork-responsive liquid silk AGSL backdrop
                        FluidLiquidBackdrop(
                            palette = ::activeFluidPalette,
                            seconds = { timeline.fluidSeconds },
                            driftX = ::fluidDriftX,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Outgoing chapter stays mounted during the Apple morph transition so nothing snaps away!
                        val outChapter = timeline.outgoingChapter
                        if (outChapter != null && timeline.transitionT < 1f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val m = AppleEaseInOut.transform(timeline.transitionT)
                                        val dir = timeline.transitionDirection.toFloat()
                                        translationX = -dir * m * w * 0.44f
                                        val sc = lerpF(1f, 0.92f, m)
                                        scaleX = sc
                                        scaleY = sc
                                        alpha = 1f - smootherStep(m)
                                        val blur = m * 16f
                                        renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                                    },
                            ) {
                                NewRecapChapterContent(
                                    chapter = outChapter,
                                    bundle = bundle,
                                    progress = { timeline.outgoingProgress },
                                    fluidSeconds = { timeline.fluidSeconds },
                                    topSafeDp = topSafeDp,
                                    bottomSafeDp = bottomSafeDp,
                                    interactive = false,
                                )
                            }
                        }

                        // Active incoming chapter
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (timeline.isTransitioning) {
                                        val m = AppleEaseInOut.transform(timeline.transitionT)
                                        val dir = timeline.transitionDirection.toFloat()
                                        translationX = dir * (1f - m) * w * 0.36f
                                        val sc = lerpF(0.95f, 1f, m)
                                        scaleX = sc
                                        scaleY = sc
                                        alpha = smootherStep(seg(m, 0.05f, 0.85f))
                                        val blur = (1f - m) * 10f
                                        renderEffect = if (blur > 0.5f) BlurEffectCache.element(blur) else null
                                    }
                                },
                        ) {
                            NewRecapChapterContent(
                                chapter = timeline.currentChapter,
                                bundle = bundle,
                                progress = { timeline.progress },
                                fluidSeconds = { timeline.fluidSeconds },
                                topSafeDp = topSafeDp,
                                bottomSafeDp = bottomSafeDp,
                                receiptScrollState = receiptScrollState,
                                onReceiptInteracting = { timeline.isReceiptInteracting = it },
                                interactive = !timeline.isShareOpen && !timeline.isHintOpen,
                            )
                        }

                        // Subtle bottom-left Mochy watermark matching both Figma screenshots
                        Icon(
                            painter = painterResource(R.drawable.ic_mochy_mark),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.42f),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 24.dp, bottom = bottomSafeDp)
                                .size(width = 19.dp, height = 21.dp),
                        )
                    }

                    // Top segmented pill progress bar (outside captureLayer so exports stay ultra clean!)
                    NewRecapProgressBar(
                        segmentCount = timeline.chapters.size,
                        activeIndex = timeline.currentIndex,
                        activeProgress = { timeline.progress },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = with(density) { topInsetPx.toDp() } + 10.dp, start = 16.dp, end = 16.dp),
                    )

                    // Subtle frosted "Paused" indicator when 2xTapped
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = with(density) { topInsetPx.toDp() } + 24.dp, end = 18.dp)
                            .graphicsLayer {
                                val a = pauseBadgeAlpha.value * (1f - shareZoom.value)
                                alpha = a
                                val sc = 0.9f + 0.1f * a
                                scaleX = sc
                                scaleY = sc
                            }
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.rc_new_paused),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.92f),
                        )
                    }

                    // Crisp floating bezel outline matching exact unscaled corner radius in Hold-to-Share mode
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBehind {
                                val z = shareZoom.value.coerceIn(0f, 1f)
                                if (z <= 0.005f) return@drawBehind
                                val zoomScale = lerpF(1f, shareCardScale, z).coerceAtLeast(0.1f)
                                val unscaledCorner = (34.dp.toPx() * z) / zoomScale
                                val strokePx = 1.6.dp.toPx() / zoomScale
                                val half = strokePx / 2f
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.36f * z),
                                    topLeft = Offset(half, half),
                                    size = Size(size.width - strokePx, size.height - strokePx),
                                    cornerRadius = CornerRadius(unscaledCorner, unscaledCorner),
                                    style = Stroke(width = strokePx),
                                )
                            },
                    )

                    // First-time Gesture Guide Overlay matching Figma Image 1 Right
                    if (timeline.isHintOpen || hintAlpha.value > 0.005f) {
                        NewRecapHintOverlay(
                            alpha = { hintAlpha.value },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // Hold-to-Share Bottom Sheet sliding cleanly under the zoomed-out card
                if (timeline.isShareOpen || shareZoom.value > 0.005f) {
                    NewRecapShareSheet(
                        zoomProgress = { shareZoom.value },
                        exportState = exportState,
                        onExportPhoto = {
                            if (exportState.isBusy) return@NewRecapShareSheet
                            exportState.cancelled = false
                            exportState.activeMode = RecapExportMode.Photo
                            exportState.progress = 0f
                            exportState.statusRes = null
                            exportState.job = scope.launch {
                                try {
                                    val saved = exportRecapPhoto(context, captureLayer, bundle.story.monthName)
                                    exportState.statusRes = if (saved) R.string.rc_new_export_saved else null
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    Log.e(NewRecapTag, "Photo export failed", e)
                                    exportState.statusRes = R.string.rc_new_export_failed
                                } finally {
                                    exportState.activeMode = null
                                }
                            }
                        },
                        onExportVideo = {
                            val host = offscreenHost
                            if (exportState.isBusy || host == null) return@NewRecapShareSheet
                            exportState.cancelled = false
                            exportState.activeMode = RecapExportMode.Video
                            exportState.progress = 0f
                            exportState.statusRes = null
                            val activeChapter = timeline.currentChapter
                            exportState.job = scope.launch {
                                try {
                                    val saved = exportRecapVideo(
                                        context = context,
                                        host = host,
                                        bundle = bundle,
                                        chapter = activeChapter,
                                        colorScheme = colorScheme,
                                        typography = typography,
                                        state = exportState,
                                    )
                                    exportState.statusRes = if (saved) R.string.rc_new_export_saved else null
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    Log.e(NewRecapTag, "Video export failed", e)
                                    exportState.statusRes = R.string.rc_new_export_failed
                                } finally {
                                    exportState.activeMode = null
                                }
                            }
                        },
                        onDismiss = ::closeShare,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }

                // Persistent Mochy ID card for seamless intro scan & exit return to ProfileScreen
                if (cardAlpha.value > 0.005f) {
                    val cardWidthDp = with(density) { startCard.width.toDp() }
                    val tilt = rememberDeviceTilt()
                    Box(
                        modifier = Modifier
                            .requiredSize(cardWidthDp, cardWidthDp / IdCardAspect)
                            .layout { measurable, constraints ->
                                val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                                layout(p.width, p.height) { p.place(0, 0) }
                            }
                            .graphicsLayer {
                                translationX = cardX.value
                                translationY = cardY.value
                                scaleX = cardScale.value
                                scaleY = cardScale.value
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
                                time = introTime,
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

// ---------------------------------------------------------------------------------------------
// Top Segmented Pill Progress Bar (Figma Image 1)

@Composable
private fun NewRecapProgressBar(
    segmentCount: Int,
    activeIndex: Int,
    activeProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val count = segmentCount.coerceAtLeast(1)
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier,
    ) {
        for (i in 0 until count) {
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = r)
                        val fill = when {
                            i < activeIndex -> 1f
                            i > activeIndex -> 0f
                            else -> activeProgress().coerceIn(0f, 1f)
                        }
                        if (fill > 0.002f) {
                            drawRoundRect(
                                color = Color.White,
                                size = Size(size.width * fill, size.height),
                                cornerRadius = r,
                            )
                        }
                    },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Gesture Hint Overlay (matches Figma Image 1 Right)

@Composable
private fun NewRecapHintOverlay(
    alpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.68f)),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(54.dp),
            modifier = Modifier.graphicsLayer {
                val a = alpha().coerceIn(0f, 1f)
                val sc = 0.94f + 0.06f * a
                scaleX = sc
                scaleY = sc
                translationY = (1f - a) * 18.dp.toPx()
            },
        ) {
            HintRow(label = stringResource(R.string.rc_new_hint_double_tap))
            HintRow(label = stringResource(R.string.rc_new_hint_tap_next))
            HintRow(label = stringResource(R.string.rc_new_hint_hold_share))
        }
    }
}

@Composable
private fun HintRow(label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.touch_hold),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.90f),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Local Genre & Collage Helpers

private fun computeGenreShares(
    artists: List<RecapArtist>,
    known: Map<String, String>,
): List<GenreShare> {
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

private fun coversForTopGenre(
    story: RecapStoryData,
    topGenreName: String,
    known: Map<String, String>,
): List<String?> {
    val matchingArtistKeys = story.stats.topArtists
        .filter { known[ArtistGenres.keyOf(it.name)].equals(topGenreName, ignoreCase = true) }
        .mapTo(HashSet()) { ArtistGenres.keyOf(it.name) }

    val fromMatchingSongs = story.songs
        .filter { song ->
            matchingArtistKeys.any { key ->
                song.artistName.lowercase().contains(key)
            }
        }
        .mapNotNull { it.thumbnailUrl }

    val fromMatchingArtists = story.stats.topArtists
        .filter { ArtistGenres.keyOf(it.name) in matchingArtistKeys }
        .mapNotNull { it.topSong?.thumbnailUrl ?: it.thumbnailUrl }

    val fallback = story.songs.mapNotNull { it.thumbnailUrl }
    return (fromMatchingSongs + fromMatchingArtists + fallback).distinct().take(6)
}
