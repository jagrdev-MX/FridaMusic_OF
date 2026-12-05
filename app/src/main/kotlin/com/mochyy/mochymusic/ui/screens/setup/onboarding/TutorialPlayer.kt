// the tutorial's player: the flagship put together from its real parts with two songs bundled in the app, laid out with the live player's own sums, and only the gestures the tutorial teaches

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.DefaultPlayerCoverStyle
import com.mochyy.mochymusic.constants.FlagshipBackgroundStyleKey
import com.mochyy.mochymusic.constants.FlagshipTransportLayout
import com.mochyy.mochymusic.constants.FlagshipTransportLayoutKey
import com.mochyy.mochymusic.constants.PlayerBackgroundStyle
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.constants.PlayerCoverStyleKey
import com.mochyy.mochymusic.constants.PlayerHorizontalPadding
import com.mochyy.mochymusic.ui.component.SheetActionCard
import com.mochyy.mochymusic.ui.component.SheetActionCardRow
import com.mochyy.mochymusic.ui.component.SheetHandleRow
import com.mochyy.mochymusic.ui.component.SheetHeaderGap
import com.mochyy.mochymusic.ui.player.ControlsDrawShift
import com.mochyy.mochymusic.ui.player.FlagshipCardLook
import com.mochyy.mochymusic.ui.player.LyricsHeaderArtSize
import com.mochyy.mochymusic.ui.player.LyricsHeaderArtTopFromStatusBar
import com.mochyy.mochymusic.ui.player.LyricsHeaderArtX
import com.mochyy.mochymusic.ui.player.PeekInset
import com.mochyy.mochymusic.ui.player.PeekOffset
import com.mochyy.mochymusic.ui.player.PlayerCardHeight
import com.mochyy.mochymusic.ui.player.PlayerDeckHeight
import com.mochyy.mochymusic.ui.player.PressScaleActionButton
import com.mochyy.mochymusic.ui.player.SeekBarLift
import com.mochyy.mochymusic.ui.player.SeekBarStill
import com.mochyy.mochymusic.ui.player.SongInfoStill
import com.mochyy.mochymusic.ui.player.TransportGapAboveRow
import com.mochyy.mochymusic.ui.player.chevronMenuLabelStyle
import com.mochyy.mochymusic.ui.player.customize.CoverArtBox
import com.mochyy.mochymusic.ui.player.customize.PlayerBackgroundPreview
import com.mochyy.mochymusic.ui.player.customize.coverArtBox
import com.mochyy.mochymusic.ui.player.flagship.AmbientBackdrop
import com.mochyy.mochymusic.ui.player.flagship.FollowPicture
import com.mochyy.mochymusic.ui.player.flagship.TransportStill
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientColors
import com.mochyy.mochymusic.ui.player.menu.MenuAnimMillis
import com.mochyy.mochymusic.ui.player.menu.MenuEasing
import com.mochyy.mochymusic.ui.player.menu.MenuRow
import com.mochyy.mochymusic.ui.player.menu.resolvedSheetSurface
import com.mochyy.mochymusic.ui.player.models.TrackInfo
import com.mochyy.mochymusic.ui.player.studio.CoverArt
import com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction
import com.mochyy.mochymusic.ui.player.styles.ChevronMenuDim
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.utils.rememberEnumPreference
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** a song in the tutorial, its cover bundled with the app so it shows with no connection, and the line its lyrics card sings */
internal data class TutorialSong(val title: String, val artist: String, val cover: String, val lyric: String)

/** what the tutorial is pointing at right now, drawn as a moving dot over that part */
internal enum class GestureHint { Hold, SwipeSideways, SwipeUp, SwipeDown, Tap }

// the same card look and sizes the player's deck uses, from its own file where they're shared
private const val BackCardScale = 0.94f
private val CardBleed = 100.dp
private val DeckArtSize = 28.dp

@Composable
internal fun rememberTutorialSongs(): List<TutorialSong> {
    val context = LocalContext.current
    val rick = TutorialSong(
        title = stringResource(R.string.tutorial_song_rick),
        artist = stringResource(R.string.tutorial_artist_rick),
        cover = resourceUri(context, R.drawable.tutorial_cover_rick),
        lyric = stringResource(R.string.tutorial_lyric_rick),
    )
    val verity = TutorialSong(
        title = stringResource(R.string.tutorial_song_verity),
        artist = stringResource(R.string.tutorial_artist_verity),
        cover = resourceUri(context, R.drawable.tutorial_cover_verity),
        lyric = stringResource(R.string.tutorial_lyric_verity),
    )
    return remember(rick, verity) { listOf(rick, verity) }
}

private fun resourceUri(context: Context, id: Int) = "android.resource://${context.packageName}/$id"

/** the player at the real screen's size for the stage to shrink; a gesture's callback is null when it isn't being taught, so that part stays still under the finger */
@Composable
internal fun TutorialPlayer(
    songs: List<TutorialSong>,
    hintScale: Float,
    modifier: Modifier = Modifier,
    coverHint: GestureHint? = null,
    cardHint: GestureHint? = null,
    // over the controls, where a swipe up opens the lyrics
    controlsHint: GestureHint? = null,
    // over the small cover at the top of the lyrics, which closes them
    lyricsCoverHint: GestureHint? = null,
    // over the chevron in the song row, which opens the quick-actions menu
    chevronHint: GestureHint? = null,
    // over the "Other menu" button inside the chevron menu, which opens the full settings sheet
    otherMenuHint: GestureHint? = null,
    onHold: (() -> Unit)? = null,
    onCoverSwiped: (() -> Unit)? = null,
    onCardFlipped: (() -> Unit)? = null,
    // another style's cover for the editor's neighbouring card; null keeps the one the person has picked
    coverStyleOverride: PlayerCoverStyle? = null,
    // a swipe up opens whichever card is on top, so the lyrics card comes back to the front behind the next note
    lyricsInFront: Boolean = false,
    onLyricsOpened: (() -> Unit)? = null,
    onLyricsClosed: (() -> Unit)? = null,
    onChevronOpened: (() -> Unit)? = null,
    onOtherMenuOpened: (() -> Unit)? = null,
) {
    var index by remember { mutableIntStateOf(0) }
    val song = songs[index % songs.size]
    val next = songs[(index + 1) % songs.size]
    val picked by rememberEnumPreference(PlayerCoverStyleKey, DefaultPlayerCoverStyle)
    val coverStyle = coverStyleOverride ?: picked
    val scope = rememberCoroutineScope()
    // 0 shut, 1 the lyrics page all the way up; read while drawing, composition only hears when it first opens
    var lyrics by remember { mutableFloatStateOf(0f) }
    val lyricsShown by remember { derivedStateOf { lyrics > 0f } }
    val opened by rememberUpdatedState(onLyricsOpened)
    val closed by rememberUpdatedState(onLyricsClosed)
    var expandMenuOpen by remember { mutableStateOf(false) }
    var actionSheetOpen by remember { mutableStateOf(false) }
    val sheetProgress = remember { Animatable(0f) }
    val sheetShown by remember { derivedStateOf { sheetProgress.value > 0.001f } }
    LaunchedEffect(actionSheetOpen) {
        sheetProgress.animateTo(
            targetValue = if (actionSheetOpen) 1f else 0f,
            animationSpec = tween(MenuAnimMillis, easing = MenuEasing),
        )
    }
    var playerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var chevronCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val chevronRect by remember {
        derivedStateOf {
            val root = playerCoords
            val btn = chevronCoords
            if (root != null && btn != null && root.isAttached && btn.isAttached) {
                root.localBoundingBoxOf(btn, clipBounds = false)
            } else {
                null
            }
        }
    }
    val backgroundStyle by rememberEnumPreference(FlagshipBackgroundStyleKey, PlayerBackgroundStyle.AMBIENT)
    val transportLayout by rememberEnumPreference(FlagshipTransportLayoutKey, FlagshipTransportLayout.THREE)
    val ambient = rememberAmbientColors()
    FollowPicture(ambient, song.cover)
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val edgeToEdge = coverStyle == PlayerCoverStyle.EDGE_TO_EDGE

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { playerCoords = it },
    ) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        // where the controls sit, by the live player's sums with the deck under them
        val drawShift = if (edgeToEdge) ControlsDrawShift else 0.dp
        val transportGap = (maxHeight * 0.19f - 37.dp - PlayerDeckHeight + TransportGapAboveRow + drawShift) / 2f
        val transportSpacer = (transportGap - SeekBarLift - drawShift).coerceAtLeast(0.dp)
        val buttonsLift = (transportSpacer + SeekBarLift + drawShift - transportGap.coerceAtLeast(0.dp)) / 2f

        // the whole player gently shrinks back with rounded corners while the more menu sheet rises, like the real player
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val r = sheetProgress.value
                    if (r > 0.001f) {
                        val s = 1f - 0.08f * r
                        scaleX = s
                        scaleY = s
                        shape = PlayerSheetBackdropShape
                        clip = true
                    }
                },
        ) {
            // the background blurs and darkens as the lyrics come up, the way the real lyrics page sits on it
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { renderEffect = lyricsBlur(lyrics) }
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black.copy(alpha = 0.32f * lyrics))
                    },
            ) {
                if (backgroundStyle == PlayerBackgroundStyle.AMBIENT) {
                    // held still, as the player's own selector cards hold it
                    AmbientBackdrop(colors = ambient, time = { 0f }, modifier = Modifier.fillMaxSize())
                } else {
                    PlayerBackgroundPreview(
                        style = backgroundStyle,
                        thumbnailUrl = song.cover,
                        width = screenWidth,
                        height = screenHeight,
                        animate = false,
                        warp = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            val box = coverArtBox(coverStyle, screenWidth, screenHeight, statusTop)
            Box(
                modifier = Modifier
                    .offset(box.x, box.y)
                    .size(box.width, box.height)
                    // the big cover hands over to the small one at the top as the lyrics open
                    .graphicsLayer { alpha = (1f - lyrics * 2.5f).coerceIn(0f, 1f) },
            ) {
                CoverCarousel(
                    songs = songs,
                    index = index,
                    style = coverStyle,
                    fadeBottom = edgeToEdge,
                    onHold = onHold,
                    swipes = onCoverSwiped != null,
                    onSwiped = { step ->
                        index = (index + step).mod(songs.size)
                        onCoverSwiped?.invoke()
                    },
                )
                if (coverHint != null) HintDot(coverHint, hintScale, Modifier.align(Alignment.Center))
            }
            if (edgeToEdge) {
                // the dark shade the flagship lays under its controls
                Spacer(
                    modifier = Modifier
                        .offset(y = screenHeight * 0.538f)
                        .fillMaxWidth()
                        .height(screenHeight * 0.462f)
                        .drawWithCache {
                            val shade = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.46f to Color.Black.copy(alpha = 0.24f),
                                1f to Color.Black.copy(alpha = 0.24f),
                            )
                            onDrawBehind { drawRect(shade) }
                        },
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = PlayerDeckHeight + transportGap.coerceAtLeast(0.dp)),
            ) {
                Column(modifier = Modifier.offset(y = -drawShift)) {
                    Spacer(Modifier.height(20.dp))
                    // the song's name moves up beside the small cover on the lyrics page
                    Box(modifier = Modifier.graphicsLayer { alpha = (1f - lyrics * 2f).coerceIn(0f, 1f) }) {
                        AnimatedContent(
                            targetState = song,
                            transitionSpec = {
                                (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(260))) togetherWith
                                    (slideOutHorizontally(tween(320)) { -it / 4 } + fadeOut(tween(180)))
                            },
                            label = "tutorialSongRow",
                        ) { shown ->
                            SongInfoStill(
                                title = shown.title,
                                artist = shown.artist,
                                chevronHidden = expandMenuOpen,
                                onChevronClick = onChevronOpened?.let { chevronDone ->
                                    {
                                        expandMenuOpen = true
                                        chevronDone()
                                    }
                                },
                                onChevronPlaced = { chevronCoords = it },
                                chevronOverlay = if (chevronHint != null && !expandMenuOpen) {
                                    { HintDot(chevronHint, hintScale) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    SeekBarStill(fraction = 0.36f, elapsed = "1:12", remaining = "-2:04", modifier = Modifier.offset(y = -SeekBarLift))
                }
                Spacer(Modifier.height(transportSpacer))
                TransportStill(transportLayout, modifier = Modifier.offset(y = -buttonsLift))
            }

            // the controls' area, from the cover down to the card: swipe up opens lyrics, and swipe down while lyrics are open closes them
            val controlsTop = if (edgeToEdge) screenHeight * 0.56f else box.y + box.height
            val controlsBottomReserve = if (onLyricsClosed != null) 0.dp else PlayerDeckHeight
            Box(
                modifier = Modifier
                    .offset(y = controlsTop)
                    .fillMaxWidth()
                    .height((screenHeight - controlsTop - controlsBottomReserve).coerceAtLeast(0.dp))
                    .pointerInput(onLyricsOpened != null, onLyricsClosed != null) {
                        if (opened == null && closed == null) return@pointerInput
                        val full = 260.dp.toPx()
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                lyrics = (lyrics - amount / full).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                scope.launch {
                                    if (opened != null) {
                                        if (lyrics < 0.3f) {
                                            animate(lyrics, 0f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) { value, _ -> lyrics = value }
                                            return@launch
                                        }
                                        animate(lyrics, 1f, animationSpec = tween(320, easing = FastOutSlowInEasing)) { value, _ -> lyrics = value }
                                        opened?.invoke()
                                    } else if (closed != null) {
                                        if (lyrics > 0.7f) {
                                            animate(lyrics, 1f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)) { value, _ -> lyrics = value }
                                            return@launch
                                        }
                                        animate(lyrics, 0f, animationSpec = tween(320, easing = FastOutSlowInEasing)) { value, _ -> lyrics = value }
                                        closed?.invoke()
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    val rest = if (closed != null) 1f else 0f
                                    animate(lyrics, rest) { value, _ -> lyrics = value }
                                }
                            },
                        )
                    },
            ) {
                if (controlsHint != null) HintDot(controlsHint, hintScale, Modifier.align(Alignment.Center))
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 26.dp)
                    .graphicsLayer { alpha = (1f - lyrics * 2f).coerceIn(0f, 1f) },
            ) {
                TutorialDeck(
                    lyric = song.lyric,
                    next = next,
                    onFlipped = onCardFlipped,
                    lyricsInFront = lyricsInFront,
                )
                if (cardHint != null) HintDot(cardHint, hintScale, Modifier.align(Alignment.Center))
            }
            if (lyricsShown) {
                TutorialLyrics(
                    song = song,
                    cover = box,
                    statusTop = statusTop,
                    open = { lyrics },
                    hint = lyricsCoverHint,
                    hintScale = hintScale,
                    onCoverTap = onLyricsClosed?.let { doneClosing ->
                        {
                            scope.launch {
                                animate(lyrics, 0f, animationSpec = tween(380, easing = FastOutSlowInEasing)) { value, _ -> lyrics = value }
                                doneClosing()
                            }
                        }
                    },
                )
            }
            TutorialExpandMenu(
                visible = expandMenuOpen,
                chevronRect = chevronRect,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                drawShift = drawShift,
                hintScale = hintScale,
                otherMenuHint = otherMenuHint,
                onOtherMenu = onOtherMenuOpened?.let { menuOpened ->
                    {
                        expandMenuOpen = false
                        actionSheetOpen = true
                        menuOpened()
                    }
                },
            )
        }
        if (sheetShown) {
            TutorialActionMenuSheet(
                song = song,
                screenHeight = screenHeight,
                progress = { sheetProgress.value },
            )
        }
    }
}

private val PlayerSheetBackdropShape by squarable { RoundedCornerShape(28.dp) }
private val ExpandMenuEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

// the chevron's floating quick-actions menu, built with the same staggered spring and layout as the live player's ExpandMenuOverlay
@Composable
private fun TutorialExpandMenu(
    visible: Boolean,
    chevronRect: Rect?,
    screenWidth: Dp,
    screenHeight: Dp,
    drawShift: Dp,
    hintScale: Float,
    otherMenuHint: GestureHint?,
    onOtherMenu: (() -> Unit)?,
) {
    val slots = PlayerMenuAction.DefaultSlots
    val itemProgress = remember(slots.size) { List(slots.size) { Animatable(0f) } }
    val bgAlpha = remember { Animatable(0f) }
    var rendered by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            rendered = true
            launch { bgAlpha.animateTo(ChevronMenuDim, tween(350, easing = ExpandMenuEasing)) }
            itemProgress.forEachIndexed { index, anim ->
                launch {
                    delay((slots.size - 1 - index) * 40L)
                    anim.animateTo(1f, spring(dampingRatio = 0.54f, stiffness = 320f))
                }
            }
        } else if (rendered) {
            val bgJob = launch { bgAlpha.animateTo(0f, tween(260, easing = ExpandMenuEasing)) }
            val itemsJob = launch {
                val exitJobs = itemProgress.mapIndexed { index, anim ->
                    launch {
                        delay(index * 25L)
                        anim.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                    }
                }
                exitJobs.forEach { it.join() }
            }
            bgJob.join()
            itemsJob.join()
            rendered = false
        }
    }

    if (!rendered) return

    val density = LocalDensity.current
    val chevronBottomDp = if (chevronRect != null) {
        val screenHeightPx = with(density) { screenHeight.toPx() }
        with(density) { (screenHeightPx - chevronRect.bottom).coerceAtLeast(0f).toDp() }
    } else {
        (screenHeight * 0.19f) + 93.dp - drawShift
    }
    val menuBottomDp = if (chevronRect != null) {
        val screenHeightPx = with(density) { screenHeight.toPx() }
        with(density) { ((screenHeightPx - chevronRect.top).coerceAtLeast(0f) + 14.dp.toPx()).toDp() }
    } else {
        chevronBottomDp + 48.dp
    }
    val chevronEndDp = if (chevronRect != null) {
        val screenWidthPx = with(density) { screenWidth.toPx() }
        with(density) { (screenWidthPx - chevronRect.right).coerceAtLeast(0f).toDp() }
    } else {
        PlayerHorizontalPadding
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = bgAlpha.value) },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = chevronEndDp, bottom = menuBottomDp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.End,
        ) {
            slots.forEachIndexed { index, action ->
                val anim = itemProgress[index]
                val isOther = action == PlayerMenuAction.OTHER_MENU
                val tapOther = if (isOther) onOtherMenu else null
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .graphicsLayer {
                            val p = anim.value.coerceIn(0f, 1.25f)
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 55f
                            val s = (0.7f + 0.3f * p).coerceAtLeast(0.01f)
                            scaleX = s
                            scaleY = s
                        }
                        .then(
                            if (tapOther != null) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = tapOther,
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Text(
                        text = stringResource(action.labelRes),
                        style = chevronMenuLabelStyle(Color.White, 14.sp),
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    Box(contentAlignment = Alignment.Center) {
                        PressScaleActionButton(
                            icon = action.icon,
                            tint = Color.White.copy(alpha = 0.85f),
                            containerColor = Color.White.copy(alpha = 0.16f),
                            hasShadow = false,
                            onClick = { tapOther?.invoke() },
                        )
                        if (isOther && otherMenuHint != null) {
                            HintDot(otherMenuHint, hintScale)
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = chevronEndDp, bottom = chevronBottomDp),
        ) {
            PressScaleActionButton(
                icon = R.drawable.expand_less,
                tint = Color.White,
                containerColor = Color.White.copy(alpha = 0.32f),
                hasShadow = false,
                onClick = {},
                modifier = Modifier.graphicsLayer {
                    val p = (bgAlpha.value / ChevronMenuDim).coerceIn(0f, 1f)
                    rotationZ = 180f * p
                    val s = 1f - 0.14f * p
                    scaleX = s
                    scaleY = s
                },
            )
        }
    }
}

// the "Other menu" settings sheet rising from the bottom, built from the real player sheet's cards and rows, for looking at only
@Composable
private fun TutorialActionMenuSheet(
    song: TutorialSong,
    screenHeight: Dp,
    progress: () -> Float,
) {
    val surface = resolvedSheetSurface()
    val sheetHeight = screenHeight * 0.70f
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = 0.35f * progress()) },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(sheetHeight)
                .graphicsLayer {
                    translationY = (1f - progress()) * size.height
                }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(top = 42.dp, bottom = 24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AsyncImage(
                        model = song.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.08f)),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.ps_menu_by_artist, song.artist),
                            color = Color(0xFFB3B3B3),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(SheetHeaderGap))
                SheetActionCardRow {
                    SheetActionCard(icon = R.drawable.radio, title = stringResource(R.string.start_radio), onClick = {}, modifier = Modifier.weight(1f))
                    SheetActionCard(icon = R.drawable.playlist_add, title = stringResource(R.string.add_to_playlist), onClick = {}, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                SheetActionCardRow {
                    SheetActionCard(icon = R.drawable.download, title = stringResource(R.string.ps_action_download), onClick = {}, modifier = Modifier.weight(1f))
                    SheetActionCard(icon = R.drawable.share, title = stringResource(R.string.share), onClick = {}, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
                MenuRow(icon = R.drawable.cast, title = stringResource(R.string.menu_change_output), onClick = {})
                Spacer(Modifier.height(8.dp))
                MenuRow(icon = R.drawable.sleep_timer, title = stringResource(R.string.ps_action_sleep_timer), onClick = {})
                Spacer(Modifier.height(8.dp))
                MenuRow(icon = R.drawable.speed, title = stringResource(R.string.video_mode_speed), onClick = {})
                Spacer(Modifier.height(8.dp))
                MenuRow(icon = R.drawable.equalizer, title = stringResource(R.string.player_menu_equalizer), onClick = {})
                Spacer(Modifier.height(8.dp))
                MenuRow(icon = R.drawable.edit, title = stringResource(R.string.menu_edit_player), onClick = {})
            }
            SheetHandleRow(
                bend = { 0f },
                fade = { surface },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

// the lyrics page's blur behind the words, in steps, so a slow open doesn't build a new effect every frame
private val lyricsBlurSteps = HashMap<Int, RenderEffect>()

private fun lyricsBlur(progress: Float): RenderEffect? {
    // older androids have no blur for a layer; the darkening alone sets the page apart there
    if (Build.VERSION.SDK_INT < 31) return null
    val step = (progress * 12f).roundToInt()
    if (step <= 0) return null
    return lyricsBlurSteps.getOrPut(step) { BlurEffect(step * 4f, step * 4f, TileMode.Clamp) }
}

// the lyrics page over the blurred player: the cover shrinks into the corner at the top where the real one sits, the song beside it, the sung line big under them
@Composable
private fun TutorialLyrics(
    song: TutorialSong,
    cover: CoverArtBox,
    statusTop: Dp,
    open: () -> Float,
    hint: GestureHint?,
    hintScale: Float,
    onCoverTap: (() -> Unit)?,
) {
    val artTop = statusTop + LyricsHeaderArtTopFromStatusBar
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset(LyricsHeaderArtX, artTop)
                .size(LyricsHeaderArtSize)
                .graphicsLayer {
                    val p = open()
                    // starts as the big cover, right where it was, and lands as the header's small one
                    val from = cover.width / LyricsHeaderArtSize
                    val s = from + (1f - from) * p
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = s
                    scaleY = s
                    translationX = (cover.x - LyricsHeaderArtX).toPx() * (1f - p)
                    translationY = (cover.y - artTop).toPx() * (1f - p)
                    alpha = (p * 3f).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(10.dp)
                    clip = true
                }
                .then(
                    if (onCoverTap != null) {
                        Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCoverTap)
                    } else {
                        Modifier
                    },
                ),
        ) {
            AsyncImage(model = song.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (hint != null) {
            Box(Modifier.offset(LyricsHeaderArtX + LyricsHeaderArtSize / 2, artTop + LyricsHeaderArtSize / 2)) {
                HintDot(hint, hintScale)
            }
        }
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .offset(LyricsHeaderArtX + LyricsHeaderArtSize + 18.dp, artTop)
                .height(LyricsHeaderArtSize)
                .padding(end = 36.dp)
                .graphicsLayer { alpha = open() },
        ) {
            Column {
                Text(song.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LyricsHeaderArtX)
                .padding(top = artTop + LyricsHeaderArtSize + 46.dp)
                .graphicsLayer {
                    val p = open()
                    alpha = p
                    translationY = (1f - p) * 48.dp.toPx()
                },
        ) {
            Text(song.lyric, color = Color.White, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
            // the lines still to come, as soft bars rather than words
            for (width in listOf(0.82f, 0.64f, 0.74f)) {
                Spacer(Modifier.height(22.dp))
                Box(Modifier.fillMaxWidth(width).height(26.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.14f)))
            }
        }
    }
}

// the cover with the songs either side of it, riding the finger like the player's song row; a hold or a swipe only when the tutorial asks for one
@Composable
private fun CoverCarousel(
    songs: List<TutorialSong>,
    index: Int,
    style: PlayerCoverStyle,
    fadeBottom: Boolean,
    onHold: (() -> Unit)?,
    swipes: Boolean,
    onSwiped: (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // plain state rather than an animatable, so the song change and the snap back land in the same frame
    var drag by remember { mutableFloatStateOf(0f) }
    val gap = with(LocalDensity.current) { 24.dp.toPx() }
    val hold by rememberUpdatedState(onHold)
    val swiped by rememberUpdatedState(onSwiped)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(onHold != null) {
                if (hold == null) return@pointerInput
                detectTapGestures(onLongPress = { hold?.invoke() })
            }
            .pointerInput(swipes) {
                if (!swipes) return@pointerInput
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        drag += amount
                    },
                    onDragEnd = {
                        scope.launch {
                            val width = size.width + gap
                            if (abs(drag) < size.width * 0.22f) {
                                animate(drag, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f)) { value, _ -> drag = value }
                                return@launch
                            }
                            val direction = sign(drag)
                            animate(drag, direction * width, animationSpec = tween(240, easing = FastOutSlowInEasing)) { value, _ -> drag = value }
                            // a swipe to the left brings in the next song, to the right the one before
                            swiped(if (direction < 0f) 1 else -1)
                            drag = 0f
                        }
                    },
                    onDragCancel = { scope.launch { animate(drag, 0f) { value, _ -> drag = value } } },
                )
            },
    ) {
        for (offset in -1..1) {
            val shown = songs[(index + offset).mod(songs.size)]
            CoverArt(
                style = style,
                trackInfo = TrackInfo(mediaId = "tutorial_$offset", title = shown.title, artist = shown.artist, thumbnailUrl = shown.cover),
                isPlaying = true,
                queueIndex = index + offset,
                fadeBottom = fadeBottom,
                modifier = Modifier.graphicsLayer { translationX = drag + offset * (size.width + gap) },
            )
        }
    }
}

// the player's two cards: the sung line in front, what's up next peeking behind; sliding the card up or down swaps them, like the real deck
@Composable
private fun TutorialDeck(lyric: String, next: TutorialSong, onFlipped: (() -> Unit)?, lyricsInFront: Boolean) {
    val scope = rememberCoroutineScope()
    var front by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    // 0 while the card that was behind still sits back there, 1 once it has stepped forward
    var rise by remember { mutableFloatStateOf(1f) }
    val flipped by rememberUpdatedState(onFlipped)
    // once the next note covers the phone, reset back to the lyrics card behind it so swiping up opens lyrics
    LaunchedEffect(lyricsInFront) {
        if (!lyricsInFront || front == 0) return@LaunchedEffect
        delay(260)
        front = 0
        rise = 1f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(PlayerDeckHeight)
            .pointerInput(onFlipped != null) {
                if (flipped == null) return@pointerInput
                detectVerticalDragGestures(
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        drag += amount
                    },
                    onDragEnd = {
                        scope.launch {
                            if (abs(drag) < 24.dp.toPx()) {
                                animate(drag, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f)) { value, _ -> drag = value }
                                return@launch
                            }
                            animate(drag, sign(drag) * PlayerCardHeight.toPx() * 1.4f, animationSpec = tween(200, easing = FastOutSlowInEasing)) { value, _ -> drag = value }
                            front = 1 - front
                            rise = 0f
                            drag = 0f
                            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.75f, stiffness = 380f)) { value, _ -> rise = value }
                            flipped?.invoke()
                        }
                    },
                    onDragCancel = { scope.launch { animate(drag, 0f) { value, _ -> drag = value } } },
                )
            },
    ) {
        BackCardPeek()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .frontCardPlace()
                .graphicsLayer {
                    // the card behind steps forward into the front card's place
                    val s = BackCardScale + (1f - BackCardScale) * rise
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    translationY = drag - (1f - rise) * PeekOffset.toPx()
                    alpha = (1f - abs(drag) / (PlayerCardHeight.toPx() * 1.4f)).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .clip(RoundedCornerShape(FlagshipCardLook.corner))
                .background(Color.White.copy(alpha = FlagshipCardLook.frontFill))
                .border(FlagshipCardLook.borderWidth, Color.White.copy(alpha = FlagshipCardLook.frontBorder), RoundedCornerShape(FlagshipCardLook.corner)),
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(PlayerCardHeight)) {
                if (front == 0) LyricLine(lyric) else NextUp(next)
            }
        }
    }
}

// the front card sits the peek below the deck's top and runs on past the bottom, so the screen's edge cuts it rather than a line
private fun Modifier.frontCardPlace(): Modifier = layout { measurable, constraints ->
    val tall = (PlayerCardHeight + CardBleed).roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = tall, maxHeight = tall))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, PeekOffset.roundToPx()) }
}

// the back card's sliver over the front one, drawn like the player's resting deck
@Composable
private fun BoxScope.BackCardPeek() {
    Canvas(modifier = Modifier.matchParentSize()) {
        val cardHeight = PlayerCardHeight.toPx()
        val frontTop = size.height - cardHeight
        val corner = CornerRadius(FlagshipCardLook.corner.toPx() * BackCardScale)
        val border = FlagshipCardLook.borderWidth.toPx() * BackCardScale
        val inset = PeekInset.toPx()
        val left = inset * BackCardScale + (size.width - size.width * BackCardScale) / 2f
        val width = (size.width - inset * 2f) * BackCardScale
        val top = size.height - cardHeight * BackCardScale - PeekOffset.toPx()
        val tall = Size(width, cardHeight + CardBleed.toPx())
        clipRect(bottom = frontTop) {
            drawRoundRect(Color.White.copy(alpha = FlagshipCardLook.backFill), Offset(left, top), tall, corner)
            drawRoundRect(Color.White.copy(alpha = FlagshipCardLook.backBorder), Offset(left, top), tall, corner, style = Stroke(border))
        }
    }
}

@Composable
private fun BoxScope.LyricLine(lyric: String) {
    Text(
        text = lyric,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(horizontal = 18.dp),
    )
}

// the queue card's row as the player draws it: the next song's artwork, then its title and artist
@Composable
private fun BoxScope.NextUp(next: TutorialSong) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(horizontal = 14.dp),
    ) {
        AsyncImage(
            model = next.cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(DeckArtSize)
                .clip(RoundedCornerShape(DeckArtSize * 0.3f)),
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = stringResource(R.string.pc_next_song),
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 11.sp),
                color = Color.White.copy(alpha = 0.5f),
            )
            Text(
                text = "${next.title} - ${next.artist}",
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 15.sp),
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** a soft white dot that shows the gesture: pressing and holding, sliding sideways, up or down, or a quick tap; [scale] undoes the stage's shrink so it reads at its real size */
@Composable
internal fun HintDot(hint: GestureHint, scale: Float, modifier: Modifier = Modifier) {
    val loop = rememberInfiniteTransition(label = "tutorialHint")
    val t by loop.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = HintLoopMillis
                0f at 0 using LinearEasing
                1f at HintLoopMillis
            },
            repeatMode = RepeatMode.Restart,
        ),
        label = "tutorialHintTime",
    )
    // takes no room of its own, so it can sit over any part without moving it
    Canvas(
        modifier = modifier.layout { measurable, _ ->
            val side = (HintArea * scale).roundToPx()
            val placeable = measurable.measure(Constraints.fixed(side, side))
            layout(0, 0) { placeable.place(-side / 2, -side / 2) }
        },
    ) {
        val unit = scale * density
        val centre = Offset(size.width / 2f, size.height / 2f)
        val dot = 13f * unit
        when (hint) {
            GestureHint.Hold, GestureHint.Tap -> {
                // the finger lands, then a ring spreads out while it holds
                val press = (t / 0.25f).coerceIn(0f, 1f)
                val ring = ((t - 0.2f) / 0.6f).coerceIn(0f, 1f)
                drawCircle(Color.White.copy(alpha = 0.35f * (1f - ring)), radius = dot + 26f * unit * ring, center = centre, style = Stroke(2.5f * unit))
                drawCircle(Color.White.copy(alpha = 0.9f * press * (1f - smoothEnd(t))), radius = dot * (1.1f - 0.15f * press), center = centre)
            }
            GestureHint.SwipeSideways, GestureHint.SwipeUp, GestureHint.SwipeDown -> {
                // the dot slides along, leaving a fading streak behind it
                val travel = 46f * unit
                val move = easeInOut(((t - 0.12f) / 0.6f).coerceIn(0f, 1f))
                val along = when (hint) {
                    GestureHint.SwipeUp -> Offset(0f, -1f)
                    GestureHint.SwipeDown -> Offset(0f, 1f)
                    else -> Offset(-1f, 0f)
                }
                val start = centre - along * travel
                val now = start + along * (travel * 2f * move)
                val shown = (t / 0.12f).coerceIn(0f, 1f) * (1f - smoothEnd(t))
                drawLine(
                    brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.4f * shown)), start = start, end = now),
                    start = start,
                    end = now,
                    strokeWidth = dot * 1.4f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                drawCircle(Color.White.copy(alpha = 0.9f * shown), radius = dot, center = now)
            }
        }
    }
}

private const val HintLoopMillis = 1600
private val HintArea: Dp = 140.dp

private fun easeInOut(t: Float): Float = if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).let { it * it } / 2f

// fades the dot out over the loop's last stretch, so the restart never pops
private fun smoothEnd(t: Float): Float = ((t - 0.82f) / 0.18f).coerceIn(0f, 1f)
