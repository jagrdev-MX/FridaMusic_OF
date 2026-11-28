// SwipeActions.kt

package com.mochyy.mochymusic.ui.component

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalDownloadUtil
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.ExoDownloadService
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.ShowMediaInfo
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** one side of a swipeable row: what it shows while you drag, and what it does once you let go past the line */
@Immutable
class SwipeAction(
    @DrawableRes val icon: Int,
    val color: Color,
    val label: String,
    val mediaItem: (() -> MediaItem)? = null,
    val onTrigger: () -> Unit,
)

/** queueing a song is green, saving it or taking it out of your playlist is purple (whichever side it's on) */
val SwipeQueueColor = Color(0xFF34C759)
val SwipeSaveColor = Color(0xFF9B72F2)
// each extra gesture option gets its own colour so you can tell what you armed before letting go
val SwipeDownloadColor = Color(0xFF0A84FF)
val SwipePlayNextColor = Color(0xFFFF9F0A)
val SwipePlaylistColor = Color(0xFFFF375F)
val SwipeDetailsColor = Color(0xFF5AC8FA)

/** for a swipe that takes music out of the library for good, like removing an import */
val SwipeRemoveColor = Color(0xFFFF453A)

private val SwipePillIdle = Color.White.copy(alpha = 0.12f)

// a hold has to be this long before it counts as a long press inside a swipeable row, so pressing
// down and then sliding never opens selection or the menu by accident
private const val SwipeHoldMillis = 650L

// past the line the row only follows a third of the finger, so it feels like it's straining
private const val SwipeResistance = 0.35f

// library and playlist writes outlive the row: the pill that started them is gone a moment later
private val SwipeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

// the pill lives in the gap the swipe opens: this far in from the screen edge, this far from the row
internal val PillEdgeInset = 10.dp
internal val PillGap = 8.dp
internal val SlabInset = 10.dp
private val PillPadding = 13.dp
private val PillIconSize = 18.dp
private val PillLabelSpacing = 6.dp

private val SwipeLabelStyleCache = com.mochyy.mochymusic.ui.theme.globalTextStyle(
    TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, letterSpacing = (-0.02).em),
)
private val SwipeLabelStyle: TextStyle get() = SwipeLabelStyleCache.current()

// how the fired colour pours across the row, then how long it lingers before it fades
private val WashSpread = spring<Float>(dampingRatio = 0.9f, stiffness = 300f)
private const val WashHoldMillis = 180
private const val WashFadeMillis = 420

/** the colour a fired swipe pours into the row it came from: it spreads across the slab from that side, then fades */
@Stable
private class SwipeWash {
    var color by mutableStateOf(Color.Transparent)
    var fromStart by mutableStateOf(true)
    var spread by mutableFloatStateOf(0f)
    var alpha by mutableFloatStateOf(0f)
    private var job: Job? = null

    fun play(scope: CoroutineScope, color: Color, fromStart: Boolean) {
        job?.cancel()
        this.color = color
        this.fromStart = fromStart
        spread = 0f
        alpha = 1f
        job = scope.launch {
            launch { animate(0f, 1f, animationSpec = WashSpread) { value, _ -> spread = value } }
            animate(1f, 0f, animationSpec = tween(WashFadeMillis, delayMillis = WashHoldMillis)) { value, _ -> alpha = value }
        }
    }

    // a new drag starts clean, the old colour shouldn't still be fading under the finger
    fun stop() {
        job?.cancel()
        alpha = 0f
    }
}

/** draws a fired action's colour over the row's slab, grown [spread] of the way across from its side and faded to [alpha] */
internal fun DrawScope.drawSwipeWash(color: Color, fromStart: Boolean, spread: Float, alpha: Float) {
    if (alpha <= 0f) return
    val inset = SlabInset.toPx()
    val full = size.width - inset * 2f
    val width = full * spread.coerceIn(0f, 1f)
    if (width <= 0f) return
    drawRoundRect(
        color = color.copy(alpha = color.alpha * alpha),
        topLeft = Offset(if (fromStart) inset else inset + full - width, 0f),
        size = Size(width, size.height),
        cornerRadius = CornerRadius(size.height / 2f),
    )
}

/**
 * a row you can drag sideways, like Frame 117: the row slides on a dark rounded slab, and the
 * action for that side grows out of the edge into the gap it leaves, a dot first, then a circle,
 * then a pill that keeps pace with your finger. past the line it fills with the action's colour
 * (with a tick you can feel) and says what it will do; letting go there does it while the row
 * springs back.
 *
 * [start] is revealed on the left by sliding right, [end] on the right by sliding left. both are
 * only composed while their side is showing, so an action can look things up without every row
 * in a list paying for it. rows that are already a pill of their own turn the [slab] off.
 */
@Composable
fun SwipeActionsBox(
    modifier: Modifier = Modifier,
    start: (@Composable () -> SwipeAction)? = null,
    end: (@Composable () -> SwipeAction)? = null,
    enabled: Boolean = true,
    slab: Boolean = true,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    // what's drawn, and where the finger really is (they part ways past the line)
    var offset by remember { mutableFloatStateOf(0f) }
    var travel by remember { mutableFloatStateOf(0f) }
    // 1 = the start side is armed, -1 = the end side, 0 = neither
    var armed by remember { mutableIntStateOf(0) }
    var fired by remember { mutableIntStateOf(0) }
    val settle = remember { arrayOfNulls<Job>(1) }
    val wash = remember { SwipeWash() }
    val startAction = remember { mutableStateOf<SwipeAction?>(null) }
    val endAction = remember { mutableStateOf<SwipeAction?>(null) }

    // how wide each side's pill is with its label showing; that side's line moves out to fit it
    var startNeed by remember { mutableFloatStateOf(0f) }
    var endNeed by remember { mutableFloatStateOf(0f) }

    val minThreshold = with(density) { 100.dp.toPx() }
    val maxThreshold = with(density) { 150.dp.toPx() }
    // the pill's width is the travel less this: its gap to the row and to the screen edge
    val pillRoom = with(density) { (PillEdgeInset + PillGap - SlabInset).toPx() }
    val deadSideLimit = with(density) { 22.dp.toPx() }
    val hysteresis = with(density) { 4.dp.toPx() }

    // worked out while dragging, never in composition: the row's size lands after its first layout and recomposed every new row a second time
    fun thresholdFor(direction: Float): Float =
        maxOf((rowSize.width * 0.3f).coerceIn(minThreshold, maxThreshold), (if (direction > 0f) startNeed else endNeed) + pillRoom)

    fun resisted(raw: Float): Float {
        val allowed = if (raw > 0f) start != null else end != null
        val distance = abs(raw)
        val line = thresholdFor(raw)
        val shown = when {
            // a side with nothing on it only gives a little, so the row doesn't feel stuck
            !allowed -> minOf(distance * 0.2f, deadSideLimit)
            distance <= line -> distance
            else -> line + (distance - line) * SwipeResistance
        }
        return sign(raw) * shown
    }

    fun unresisted(shown: Float): Float {
        val distance = abs(shown)
        val line = thresholdFor(shown)
        return if (distance <= line) shown else sign(shown) * (line + (distance - line) / SwipeResistance)
    }

    // only while switched off, so the rows of a list don't each start an effect that does nothing
    if (!enabled) {
        LaunchedEffect(Unit) {
            offset = 0f
            travel = 0f
            armed = 0
        }
    }

    val dragState = rememberDraggableState { delta ->
        travel += delta
        offset = resisted(travel)
        val side = when {
            offset > 0f && start != null && offset >= thresholdFor(1f) -> 1
            offset < 0f && end != null && -offset >= thresholdFor(-1f) -> -1
            // a few dp of hysteresis, so hovering right on the line doesn't buzz (small enough
            // that the pill never gets narrower than its label while the label is out)
            armed != 0 && sign(offset) == armed.toFloat() && abs(offset) >= thresholdFor(offset) - hysteresis -> armed
            else -> 0
        }
        if (side != armed) {
            armed = side
            haptic.performHapticFeedback(
                if (side != 0) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick
            )
        }
    }

    val baseConfiguration = LocalViewConfiguration.current
    val longHold = remember(baseConfiguration) {
        object : ViewConfiguration by baseConfiguration {
            override val longPressTimeoutMillis: Long
                get() = maxOf(baseConfiguration.longPressTimeoutMillis, SwipeHoldMillis)
        }
    }

    val showStart by remember { derivedStateOf { offset > 0.5f } }
    val showEnd by remember { derivedStateOf { offset < -0.5f } }

    // provided around the whole row, so a click handler passed in through [modifier] waits
    // the longer hold too, not just the ones inside [content]
    CompositionLocalProvider(LocalViewConfiguration provides longHold) {
        Box(
            modifier = modifier
                .onSizeChanged { rowSize = it }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = enabled,
                    onDragStarted = {
                        settle[0]?.cancel()
                        wash.stop()
                        fired = 0
                        travel = unresisted(offset)
                    },
                    onDragStopped = { velocity ->
                        val side = armed
                        val action = when (side) {
                            1 -> startAction.value
                            -1 -> endAction.value
                            else -> null
                        }
                        if (action != null) {
                            fired = side
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            // a row that's its own card would hide the colour under itself, so only slab rows get it
                            if (slab) wash.play(scope, action.color, fromStart = side == 1)
                            action.onTrigger()
                        }
                        armed = 0
                        settle[0] = scope.launch {
                            animate(
                                initialValue = offset,
                                targetValue = 0f,
                                initialVelocity = velocity.coerceIn(-3000f, 3000f) * 0.35f,
                                animationSpec = spring(dampingRatio = 0.62f, stiffness = 380f),
                            ) { value, _ ->
                                offset = value
                                travel = value
                            }
                            fired = 0
                        }
                    },
                ),
        ) {
            if (showStart && start != null) {
                val action = start()
                SideEffect { startAction.value = action }
                SwipePill(
                    action = action,
                    atStart = true,
                    room = { (offset - pillRoom).coerceAtLeast(0f) },
                    rowHeight = rowSize.height,
                    armed = armed == 1,
                    fired = fired == 1,
                    onNeed = { startNeed = it },
                )
            }
            if (showEnd && end != null) {
                val action = end()
                SideEffect { endAction.value = action }
                SwipePill(
                    action = action,
                    atStart = false,
                    room = { (-offset - pillRoom).coerceAtLeast(0f) },
                    rowHeight = rowSize.height,
                    armed = armed == -1,
                    fired = fired == -1,
                    onNeed = { endNeed = it },
                )
            }

            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = offset }
                    .drawBehind {
                        // the row rides on its own rounded slab while it's moving, side to side
                        val strength = if (slab) (abs(offset) / 20.dp.toPx()).coerceIn(0f, 1f) else 0f
                        if (strength > 0f) {
                            val inset = SlabInset.toPx()
                            drawRoundRect(
                                color = HighlightColor.copy(alpha = HighlightColor.alpha * strength),
                                topLeft = Offset(inset, 0f),
                                size = Size(size.width - inset * 2f, size.height),
                                cornerRadius = CornerRadius(size.height / 2f),
                            )
                        }
                        drawSwipeWash(wash.color, wash.fromStart, wash.spread, wash.alpha)
                    },
            ) {
                content()
            }
        }
    }
}

/** the action's pill, only ever in the gap the swipe opened: a dot, a circle, then the whole gap, and past the line it takes the action's colour and springs up to the row's full height */
@Composable
internal fun BoxScope.SwipePill(
    action: SwipeAction,
    atStart: Boolean,
    room: () -> Float,
    rowHeight: Int,
    armed: Boolean,
    fired: Boolean,
    onNeed: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val pillHeight = with(density) { (rowHeight.toDp() * 0.6f).coerceIn(32.dp, 38.dp).toPx() }
    val labelStyle = SwipeLabelStyle
    val labelWidth = remember(action.label, measurer, labelStyle) {
        measurer.measure(action.label, labelStyle).size.width.toFloat()
    }
    val need = with(density) { (PillPadding * 2 + PillIconSize + PillLabelSpacing).toPx() } + labelWidth
    SideEffect { onNeed(need) }

    // chases the open gap from a coroutine, read in layout and draw, so a drag never recomposes the pill
    val currentRoom by rememberUpdatedState(room)
    val width = remember { Animatable(0f) }
    LaunchedEffect(width) {
        snapshotFlow { currentRoom() }.collect { target ->
            // a fresh animateTo per frame keeps the running one's speed, the same way animateFloatAsState does
            launch { width.animateTo(target, spring(dampingRatio = 0.72f, stiffness = 1100f)) }
        }
    }
    // 0 a pill, 1 as tall as the row: it pops up past the line and stays up while the row springs home
    val expand by animateFloatAsState(
        targetValue = if (armed || fired) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "swipePillExpand",
    )
    val fill by animateColorAsState(
        targetValue = if (armed || fired) action.color else SwipePillIdle,
        animationSpec = spring(stiffness = 700f),
        label = "swipePillFill",
    )
    val bump = remember { Animatable(1f) }
    LaunchedEffect(armed, fired) {
        if (armed || fired) {
            bump.animateTo(if (fired) 1.3f else 1.2f, tween(85))
            bump.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 560f))
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            // sized by the row, never the other way round, so a pill as tall as the row can't hold the row open
            .matchParentSize()
            .padding(horizontal = PillEdgeInset)
            .layout { measurable, constraints ->
                // the spring may lag or overshoot, but the pill is never wider than the gap
                // that's actually open right now, so it can't overlap the row
                val w = minOf(width.value, room()).coerceAtLeast(0f)
                // never taller than it is wide, so a closing gap shrinks it back to a circle and a dot
                val small = minOf(w, pillHeight)
                val h = minOf(small + (constraints.maxHeight - small) * expand.coerceIn(0f, 1f), w)
                val placeable = measurable.measure(Constraints.fixed(w.roundToInt(), h.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = if (atStart) 0 else constraints.maxWidth - placeable.width
                    placeable.place(x, (constraints.maxHeight - placeable.height) / 2)
                }
            }
            .graphicsLayer {
                // the whole shape swells a touch with the icon's bump, so arming and firing land with a thud
                val pop = 1f + (bump.value - 1f) * 0.12f
                scaleX = pop
                scaleY = pop
            }
            .clip(RoundedCornerShape(50))
            .background(fill),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.wrapContentWidth(unbounded = true),
        ) {
            Icon(
                painter = painterResource(action.icon),
                contentDescription = action.label,
                tint = Color.White,
                modifier = Modifier
                    .size(PillIconSize)
                    .graphicsLayer {
                        // grows with the pill: tiny in the dot, full size once it's a circle
                        val grown = (minOf(width.value, room()) / pillHeight).coerceIn(0f, 1f)
                        val scale = (0.35f + 0.65f * grown) * bump.value
                        scaleX = scale
                        scaleY = scale
                        alpha = grown
                    },
            )
            AnimatedVisibility(
                visible = armed,
                enter = expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 700f), expandFrom = Alignment.Start) +
                    fadeIn(tween(160)),
                exit = shrinkHorizontally(tween(140), shrinkTowards = Alignment.Start) + fadeOut(tween(100)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(PillLabelSpacing))
                    Text(
                        text = action.label,
                        style = SwipeLabelStyle,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** the queue swipe on a song: straight onto the end of the queue */
@Composable
fun queueSwipeAction(mediaItem: () -> MediaItem): SwipeAction {
    val playerConnection = LocalPlayerConnection.current
    return SwipeAction(
        icon = SongSwipeAction.Queue.icon,
        color = SongSwipeAction.Queue.color,
        label = stringResource(SongSwipeAction.Queue.pillLabel),
        mediaItem = mediaItem,
    ) {
        // PlayerConnection says "Added to Queue" itself
        playerConnection?.addToQueue(mediaItem())
    }
}

// download or remove download when swiping a song row
@Composable
fun downloadSwipeAction(mediaItem: (() -> MediaItem)?): SwipeAction {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val item = remember(mediaItem) { mediaItem?.invoke() }
    val download by remember(downloadUtil, item?.mediaId) {
        if (item != null) downloadUtil.getDownload(item.mediaId) else kotlinx.coroutines.flow.flowOf(null)
    }.collectAsState(initial = null)
    val isDownloaded = download?.state == Download.STATE_COMPLETED || download?.state == Download.STATE_DOWNLOADING
    return SwipeAction(
        icon = if (isDownloaded) R.drawable.offline else SongSwipeAction.Download.icon,
        color = SongSwipeAction.Download.color,
        label = stringResource(if (isDownloaded) R.string.remove_download else SongSwipeAction.Download.pillLabel),
        mediaItem = mediaItem,
    ) {
        val target = mediaItem?.invoke() ?: return@SwipeAction
        val title = target.mediaMetadata.title?.toString().orEmpty()
        val thumb = target.mediaMetadata.artworkUri?.toString()
        if (isDownloaded) {
            DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, target.mediaId, false)
            TopToaster.show(text = context.getString(R.string.remove_download), thumbnail = thumb, iconRes = R.drawable.offline)
        } else if (target.mediaId.startsWith("LOCAL_")) {
            // an imported file is already here, and downloading it only looked it up online by name
            TopToaster.show(text = context.getString(R.string.local_already_on_phone), thumbnail = thumb, iconRes = R.drawable.offline)
        } else {
            target.metadata?.let { meta -> database.query { insert(meta) } }
            val request = DownloadRequest.Builder(target.mediaId, target.mediaId.toUri())
                .setCustomCacheKey(target.mediaId)
                .setData(title.toByteArray())
                .build()
            DownloadService.sendAddDownload(context, ExoDownloadService::class.java, request, false)
            TopToaster.show(text = "${context.getString(R.string.downloading)} ${title.ifBlank { context.getString(R.string.pc_song_fallback) }}", thumbnail = thumb, iconRes = R.drawable.download)
        }
    }
}

// line the song up right after whatever is playing now
@Composable
fun playNextSwipeAction(mediaItem: (() -> MediaItem)?): SwipeAction {
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    return SwipeAction(
        icon = SongSwipeAction.PlayNext.icon,
        color = SongSwipeAction.PlayNext.color,
        label = stringResource(SongSwipeAction.PlayNext.pillLabel),
        mediaItem = mediaItem,
    ) {
        val target = mediaItem?.invoke() ?: return@SwipeAction
        playerConnection?.playNext(target)
        TopToaster.show(
            text = context.getString(R.string.pc_playing_next, target.mediaMetadata.title ?: context.getString(R.string.pc_song_fallback)),
            thumbnail = target.mediaMetadata.artworkUri?.toString(),
            iconRes = R.drawable.playlist_play,
        )
    }
}

// open the playlist picker sheet for the swiped song
@Composable
fun addToPlaylistSwipeAction(
    mediaItem: (() -> MediaItem)?,
    onOpenDialog: (MediaItem) -> Unit,
): SwipeAction = SwipeAction(
    icon = SongSwipeAction.AddToPlaylist.icon,
    color = SongSwipeAction.AddToPlaylist.color,
    label = stringResource(SongSwipeAction.AddToPlaylist.pillLabel),
    mediaItem = mediaItem,
) {
    val target = mediaItem?.invoke() ?: return@SwipeAction
    onOpenDialog(target)
}

// open the media details sheet for the swiped song
@Composable
fun detailsSwipeAction(mediaItem: (() -> MediaItem)?): SwipeAction {
    val database = LocalDatabase.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    return SwipeAction(
        icon = SongSwipeAction.Details.icon,
        color = SongSwipeAction.Details.color,
        label = stringResource(SongSwipeAction.Details.pillLabel),
        mediaItem = mediaItem,
    ) {
        val target = mediaItem?.invoke() ?: return@SwipeAction
        target.metadata?.let { meta -> database.query { insert(meta) } }
        bottomSheetPageState.show {
            ShowMediaInfo(target.mediaId)
        }
    }
}

/** the library swipe on a song that's already in the database: into the library, or back out of it */
@Composable
fun librarySwipeAction(song: SongEntity): SwipeAction {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val inLibrary = song.inLibrary != null
    return SwipeAction(
        icon = if (inLibrary) R.drawable.library_add_check else R.drawable.library_add,
        color = SwipeSaveColor,
        label = stringResource(if (inLibrary) R.string.remove_from_library else R.string.add_to_library),
    ) {
        // the same as the song menu's library item: the feedback token, then the local flag
        // (which also tells YouTube)
        val token = if (inLibrary) song.libraryRemoveToken else song.libraryAddToken
        token?.let { SwipeScope.launch { CatalogBackend.feedback(listOf(it)) } }
        database.query { update(song.toggleLibrary()) }
        TopToaster.show(
            text = context.getString(if (inLibrary) R.string.removed_from_library else R.string.added_to_library),
            thumbnail = song.thumbnailUrl,
            iconRes = R.drawable.library_add_check,
        )
    }
}

/**
 * Sliding right in "Imported from Spotify": the song stops being one of [source]'s imports and leaves
 * the library, in one go. Red, since it doesn't come back with another swipe the way adding does.
 */
@Composable
fun removeImportSwipeAction(song: SongEntity, source: ImportSource): SwipeAction {
    val context = LocalContext.current
    val database = LocalDatabase.current
    return SwipeAction(
        icon = R.drawable.delete,
        color = SwipeRemoveColor,
        label = stringResource(R.string.remove_from_import_and_library),
    ) {
        // the library part is the same as the library swipe's: the feedback token, then the local flag
        if (song.inLibrary != null) song.libraryRemoveToken?.let { SwipeScope.launch { CatalogBackend.feedback(listOf(it)) } }
        database.transaction {
            deleteImportedSong(song.id, source.key)
            deleteImportSessionSong(song.id, source.key)
            if (song.inLibrary != null) update(song.toggleLibrary())
        }
        TopToaster.show(
            text = context.getString(R.string.removed_from_import_and_library, source.label),
            thumbnail = song.thumbnailUrl,
            iconRes = R.drawable.delete,
        )
    }
}

/** the same for a song straight from YouTube, which may not be in the database yet */
@Composable
fun librarySwipeAction(song: SongItem): SwipeAction {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val inLibrary by remember(song.id) {
        database.song(song.id).map { it?.song?.inLibrary != null }.distinctUntilChanged()
    }.collectAsState(initial = false)
    return SwipeAction(
        icon = if (inLibrary) R.drawable.library_add_check else R.drawable.library_add,
        color = SwipeSaveColor,
        label = stringResource(if (inLibrary) R.string.remove_from_library else R.string.add_to_library),
    ) {
        // mirrors the YouTube song menu
        val adding = !inLibrary
        SwipeScope.launch { CatalogBackend.toggleSongLibrary(song.id, adding) }
        if (adding) {
            database.transaction {
                insert(song.toMediaMetadata())
                inLibrary(song.id, LocalDateTime.now())
                addLibraryTokens(song.id, song.libraryAddToken, song.libraryRemoveToken)
            }
        } else {
            database.query { inLibrary(song.id, null) }
        }
        TopToaster.show(
            text = context.getString(if (adding) R.string.added_to_library else R.string.removed_from_library),
            thumbnail = song.thumbnail,
            iconRes = R.drawable.library_add_check,
        )
    }
}

/** the library swipe inside a playlist you made: take the song out of it */
@Composable
fun removeFromPlaylistSwipeAction(onRemove: () -> Unit): SwipeAction =
    SwipeAction(
        icon = R.drawable.remove,
        color = SwipeSaveColor,
        label = stringResource(R.string.remove_from_playlist),
        onTrigger = onRemove,
    )
