// the one popup and bottom sheet engine for the whole app, the long story is in docs/notes/popup-sheet.md

package com.mochyy.mochymusic.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mochyy.mochymusic.modules.skin.ActiveSkin
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.player.menu.MenuSurface
import com.mochyy.mochymusic.ui.player.menu.resolvedSheetRowSurface
import com.mochyy.mochymusic.ui.player.menu.resolvedSheetSurface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars

// backing state for a popup sheet stack, three composition local copies exist so menus, info pages and overlays like donate don't fight over one showing slot
@Stable
class PopupSheetState {
    internal val frames: SnapshotStateList<Frame> = mutableStateListOf()

    val isVisible: Boolean get() = frames.isNotEmpty()

    // how far the app behind has receded from 0 to 1, the most open frame wins so pushing or dragging a sheet in front of anohter never un-zooms the app
    internal val presence: Float
        get() {
            var max = 0f
            for (i in frames.indices) max = maxOf(max, frames[i].presence)
            return max
        }

    internal class Frame(
        locked: Boolean,
        val buttonBar: (@Composable () -> Unit)?,
        val fullBleed: Boolean,
        /** Height of the sheet this one covered when it was pushed - it opens at least this tall. */
        val minHeightPx: Float,
        /** Called once the sheet has left - however it was closed. */
        val onClosed: (() -> Unit)?,
        /** The sheet's own colour, for a [fullBleed] sheet that paints a different one; null = [MenuSurface]. */
        val surface: Color?,
        // false for a sheet whose art runs up to its top edge on purpose, the fade would only muddy it
        val topFade: Boolean,
        val content: @Composable ColumnScope.() -> Unit,
    ) {
        /** Shown unlocked = keeps its handle row even while [locked], so locking can't shift the content. */
        val hasHandle = !locked

        var locked by mutableStateOf(locked)

        /** The frame's one live position: 0 = fully open, 1 = fully off-screen below. Starts off-screen. */
        var offset by mutableFloatStateOf(1f)

        /** 1 = fully open, 0 = gone. */
        val presence: Float get() = (1f - offset).coerceIn(0f, 1f)

        /** Laid-out sheet height in px; 0 until first measured. */
        var heightPx by mutableFloatStateOf(0f)

        /** Laid-out sheet width in px; 0 until first measured. */
        var widthPx by mutableFloatStateOf(0f)

        /** Resting position of this frame inside the host (before its own slide/recede transform), for shared-element morphs. */
        var layoutLeftPx by mutableFloatStateOf(0f)
        var layoutTopPx by mutableFloatStateOf(0f)
        var hostOrigin by mutableStateOf(Offset.Zero)
        var bodyCoords: LayoutCoordinates? = null

        /** Set once the frame starts leaving. It's removed from the stack when its exit finishes. */
        var closing by mutableStateOf(false)
    }

    // shows the content, if a sheet is already visible this pushes a new frame on top that the current one recedes behind, onclosed runs once the sheet has played its exit and been removed
    fun show(
        locked: Boolean = false,
        buttonBar: (@Composable () -> Unit)? = null,
        fullBleed: Boolean = false,
        onClosed: (() -> Unit)? = null,
        surface: Color? = null,
        topFade: Boolean = true,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        showWithHandle(locked, buttonBar, fullBleed, onClosed, surface, topFade, content)
    }

    // show, handing back a handle for this very sheet, for a sheet that closes itself since dismiss closes whichever sheet is in front
    fun showWithHandle(
        locked: Boolean = false,
        buttonBar: (@Composable () -> Unit)? = null,
        fullBleed: Boolean = false,
        onClosed: (() -> Unit)? = null,
        surface: Color? = null,
        topFade: Boolean = true,
        content: @Composable ColumnScope.() -> Unit,
    ): PopupSheetHandle {
        // a frame already on its way out stays on top until it's gone, so the new one slides in underneath it
        var index = frames.size
        while (index > 0 && frames[index - 1].closing) index--
        val covered = frames.getOrNull(index - 1)
        val frame = Frame(locked, buttonBar, fullBleed, covered?.heightPx ?: 0f, onClosed, surface, topFade, content)
        frames.add(index, frame)
        return PopupSheetHandle(this, frame)
    }

    /** Closes the front sheet: it plays its exit, then is popped, and the one behind comes forward. */
    fun dismiss() {
        frames.lastOrNull { !it.closing }?.closing = true
    }

    // closes every sheet in the stack at once when an action navigates to another screen
    fun dismissAll() {
        for (i in frames.indices) frames[i].closing = true
    }

    // locks or unlocks the front sheet in place without re-showing it, which would push a duplicate frame with fresh state
    fun setLocked(locked: Boolean) {
        frames.lastOrNull { !it.closing }?.locked = locked
    }

    /** Backdrop/peek taps: ignored while the front sheet is locked or already leaving. */
    internal fun dismissFromOutside() {
        val top = frames.lastOrNull() ?: return
        if (!top.closing && !top.locked) top.closing = true
    }

    internal fun remove(frame: Frame) {
        if (frames.remove(frame)) frame.onClosed?.invoke()
    }
}

/** One shown sheet, from [PopupSheetState.showWithHandle]. */
class PopupSheetHandle internal constructor(
    private val state: PopupSheetState,
    private val frame: PopupSheetState.Frame,
) {
    /** True from the moment this sheet starts leaving, however it was closed. Observable. */
    val isClosing: Boolean get() = frame.closing

    /** 0 = off-screen closed, 1 = fully open. Observable, read in draw/layout for synced morphs. */
    val presence: Float get() = frame.presence

    /** How many sheets sit in front of this one, 0 when frontmost. Observable. */
    val depthAbove: Float
        get() {
            val frames = state.frames
            val idx = frames.indexOf(frame)
            return if (idx < 0) 0f else frames.depthAbove(idx)
        }

    /** Resting top-left of this sheet in root window coordinates (immune to its own slide/scale transform). */
    val restingOriginInRoot: Offset
        get() = Offset(frame.hostOrigin.x + frame.layoutLeftPx, frame.hostOrigin.y + frame.layoutTopPx)

    /** Untransformed layout coordinates of this sheet's inner body, for locating children relative to the sheet. */
    val bodyCoords: LayoutCoordinates? get() = frame.bodyCoords

    /** Closes this sheet with its exit animation. Nothing if it is already leaving or gone. */
    fun dismiss() {
        if (!frame.closing) frame.closing = true
    }

    /** Locks this sheet in place (or unlocks it) - see [PopupSheetState.setLocked]. */
    fun setLocked(locked: Boolean) {
        frame.locked = locked
    }
}

// old names from before the popups were unified, the song and playlist menus, info pages and overlays like donate still use them
typealias MenuState = PopupSheetState
typealias BottomSheetPageState = PopupSheetState
typealias ZoomOutOverlayState = PopupSheetState

// kept as separate composition locals so a menu and a page or overlay popup can never clobber each other's content mid transition
val LocalMenuState = compositionLocalOf { PopupSheetState() }
val LocalBottomSheetPageState = compositionLocalOf { PopupSheetState() }
val LocalZoomOutOverlayState = compositionLocalOf { PopupSheetState() }

private val TabletBreakpoint = 600.dp

/** Leaves this much of the screen visible above the sheet - status bar, zoomed-out app behind. */
private const val MaxSheetHeightFraction = 0.86f

// one spring for every transition in this file, smooth with no overshoot, and its visibility threshold is tiny because the default snapped the last 1% and hitched as the sheet settled
private val PopupSpring = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessLow,
    visibilityThreshold = 0.0005f,
)

/** How much the app behind every sheet zooms out. */
private const val BackdropRecede = 0.08f

/** A covered sheet shrinks to this scale (about its top edge)... */
private const val RecedeScale = 0.9f

/** ...and rises until this much of its top edge - its handle - shows above the sheet in front. */
private val PeekHeight = 24.dp

private const val FlingCloseThreshold = 1200f
private const val DragCloseThreshold = 0.35f

// how far down a pull goes before the bar turns into an arrow, so a finger's wobble doesn't flicker it
private const val ArrowAfterPull = 0.015f

// wraps the whole app, when any state has a visible frame the content zooms out and dims behind the sheet, so every popup gets it for free
@Composable
fun PopupSheetHost(
    states: List<PopupSheetState>,
    modifier: Modifier = Modifier,
    // where a tv remote goes back to once the last sheet has left; the sheets hold it until then
    focusReturn: FocusRequester? = null,
    // false when the content zooms itself out behind the sheet (the recap's share), so the host neither shrinks nor dims it
    recedeContent: Boolean = true,
    content: @Composable () -> Unit,
) {
    val active = states.firstOrNull { it.isVisible }
    val playerSheet = LocalPlayerBottomSheetState.current

    if (focusReturn != null) {
        var sheetWasUp by remember { mutableStateOf(false) }
        LaunchedEffect(active != null) {
            if (active == null && sheetWasUp) runCatching { focusReturn.requestFocus() }
            sheetWasUp = active != null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!recedeContent) return@graphicsLayer
                    // read inside the layer not in composition, it changes every frame of a drag so only this layer re-runs and not the app
                    val p = (active?.presence ?: 0f).coerceIn(0f, 1f)
                    val scale = 1f - BackdropRecede * p
                    scaleX = scale
                    scaleY = scale
                    shape = PopupBackdropShapes[(p * PopupBackdropMaxStep + 0.5f).toInt()]
                    clip = p > 0f
                    // while the sheet moves the app behind is drawn once into a layer and the zoom moves that, zoomed live it drew the whole app again every frame, and not over the open player whose backdrop animates anyway
                    val moving = p > 0f && p < 1f
                    val overPlayer = (playerSheet?.progress ?: 0f) > 0.001f
                    compositingStrategy = if (moving && !overPlayer) {
                        androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    } else {
                        androidx.compose.ui.graphics.CompositingStrategy.Auto
                    }
                }
        ) {
            content()
        }

        // only gated on active which changes once per open and close, not the live presence which would recompose everything below on every drag delta
        if (active != null) {
            val sheetDim = ActiveSkin.sheet?.sheet?.dim ?: 0.5f
            if (recedeContent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = sheetDim * active.presence }
                        .background(Color.Black)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .backdropClick(active::dismissFromOutside)
            )

            key(active) {
                PopupSheetStack(state = active)
            }
        }
    }
}

/** Phone/tablet geometry shared by every frame in a stack. */
// Pre-allocated rounded shapes (0dp..28dp in 0.5dp steps) so popup open/close never allocates shapes per frame.
private const val PopupBackdropMaxStep = 56
private val PopupBackdropShapes = Array(PopupBackdropMaxStep + 1) { step ->
    RoundedCornerShape((step * 0.5f).dp)
}

@Immutable
private data class StackMetrics(
    val isTablet: Boolean,
    // on its side: a card floating in the middle of the room below the status bar
    val floating: Boolean,
    val parentHeightPx: Float,
    val peekPx: Float,
    val floatingMarginPx: Float,
    // a floating card's gap at the top: its margin, or the status bar when that's taller
    val floatingTopPx: Float,
) {
    /** Where an open sheet of this height sits: bottom-anchored on phones, centered on tablets, floating centred below the status bar on its side. */
    fun layoutTop(sheetHeightPx: Float): Float = when {
        floating -> floatingTopPx + ((parentHeightPx - floatingTopPx - floatingMarginPx - sheetHeightPx) / 2f).coerceAtLeast(0f)
        isTablet -> (parentHeightPx - sheetHeightPx) / 2f
        else -> parentHeightPx - sheetHeightPx
    }

    /** How far that sheet slides to get from open to fully off the bottom of the screen. */
    fun travel(sheetHeightPx: Float): Float = parentHeightPx - layoutTop(sheetHeightPx)
}

@Composable
private fun PopupSheetStack(state: PopupSheetState) {
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onPlaced { hostOrigin = it.positionInRoot() }) {
        val metrics = StackMetrics(
            isTablet = maxWidth >= TabletBreakpoint,
            floating = com.mochyy.mochymusic.ui.utils.isLandscapeLayout(),
            parentHeightPx = constraints.maxHeight.toFloat(),
            peekPx = with(LocalDensity.current) { PeekHeight.toPx() },
            floatingMarginPx = with(LocalDensity.current) { FloatingMargin.toPx() },
            floatingTopPx = with(LocalDensity.current) {
                maxOf(WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding(), FloatingMargin).toPx()
            },
        )
        val parentWidthPx = constraints.maxWidth.toFloat()

        // one keyed slot per frame at this one call site, so pushing or popping never disturbs the others and the frame behind keeps its scroll position and work
        for (frame in state.frames.toList()) {
            key(frame) {
                PopupSheetFrame(
                    state = state,
                    frame = frame,
                    metrics = metrics,
                    parentWidthPx = parentWidthPx,
                    hostOrigin = hostOrigin,
                )
            }
        }
    }
}

/** How many sheets are in front of `this[index]`, fractional mid-transition. 0 = it's in front. */
private fun List<PopupSheetState.Frame>.depthAbove(index: Int): Float {
    var depth = 0f
    for (i in index + 1 until size) depth += this[i].presence
    return depth
}

// where a frame's top edge rests aside from its own slide, tucked a peek above the sheet directly in front of it or flush behind once that has receded too, always a bit up and never down
private fun List<PopupSheetState.Frame>.restingTopOf(index: Int, metrics: StackMetrics): Float {
    val ownTop = metrics.layoutTop(this[index].heightPx)
    if (index >= lastIndex) return ownTop
    val inFront = this[index + 1]
    val inFrontDepth = depthAbove(index + 1).coerceAtMost(1f)
    val target = restingTopOf(index + 1, metrics) - metrics.peekPx * (1f - inFrontDepth)
    return ownTop + (target - ownTop) * inFront.presence
}

// drives one frame's offset, the only thing in this file that animates, one animation at a time and nothign interrupts the exit once it starts
private class FrameMotion(
    private val frame: PopupSheetState.Frame,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var exiting = false

    val isRunning: Boolean get() = job?.isActive == true

    /** A finger took over: hold the sheet wherever it is right now. */
    fun stop() {
        if (!exiting) job?.cancel()
    }

    /** [velocity] is in offset units (fractions of the sheet's travel) per second. */
    fun animateTo(target: Float, velocity: Float = 0f) {
        if (!exiting) run(target, velocity) {}
    }

    fun exit(velocity: Float = 0f, onGone: () -> Unit) {
        if (exiting) return
        exiting = true
        frame.closing = true
        run(1f, velocity, onGone)
    }

    private fun run(target: Float, velocity: Float, onEnd: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            animate(frame.offset, target, velocity, PopupSpring) { value, _ -> frame.offset = value }
            onEnd()
        }
    }
}

// one frame of the stack for its whole life, its position is its own offset plus the recede from the frames in front, all in one graphics layer so nothing recomposes while it moves
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BoxWithConstraintsScope.PopupSheetFrame(
    state: PopupSheetState,
    frame: PopupSheetState.Frame,
    metrics: StackMetrics,
    parentWidthPx: Float,
    hostOrigin: Offset,
) {
    val scope = rememberCoroutineScope()
    val motion = remember(frame) { FrameMotion(frame, scope) }

    // the front frame is the topmost one that isn't leaving, everything else is inert with no drag, back or taps through
    val isFront = state.frames.lastOrNull { !it.closing } === frame
    val interactive = isFront && !frame.locked
    val currentInteractive by rememberUpdatedState(interactive)
    val currentMetrics by rememberUpdatedState(metrics)

    // a tv remote: the sheet in front holds it, or its presses land on the page behind and the sheet seems to pop in and out
    val remote = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val currentRemote by rememberUpdatedState(remote)
    val currentIsFront by rememberUpdatedState(isFront)
    val sheetFocus = remember(frame) { FocusRequester() }
    var holdsFocus by remember(frame) { mutableStateOf(false) }

    fun travelPx(): Float = currentMetrics.travel(frame.heightPx).coerceAtLeast(1f)

    fun close(velocity: Float = 0f) = motion.exit(velocity) { state.remove(frame) }

    // true while a finger pulls the sheet down, so its bar folds into an arrow; letting go settles it flat again
    var pulling by remember(frame) { mutableStateOf(false) }

    // a locked sheet can't be pulled away, so its bar just stays a line
    val bend = rememberSheetGrabberBend {
        !frame.locked && (frame.closing || (pulling && frame.offset > ArrowAfterPull))
    }

    val activeSheet = ActiveSkin.sheet
    val defaultSurface = resolvedSheetSurface()
    val defaultRow = resolvedSheetRowSurface()
    val sheetStroke = activeSheet?.sheet?.stroke ?: com.mochyy.mochymusic.ui.theme.LookTheme.outline.takeIf { it > 0.dp }
    val sheetStrokeColor = activeSheet?.sheet?.strokeColor?.onChrome(
        androidx.compose.material3.MaterialTheme.colorScheme.primary,
        activeSheet.values,
    ) ?: com.mochyy.mochymusic.ui.theme.LookTheme.line ?: Color.White.copy(alpha = 0.16f)

    // the sheet's colour, stepping up to the row gray as it recedes; the fade behind its bar matches it
    val surfaceColor: () -> Color = remember(state, frame, defaultSurface, defaultRow) {
        {
            val frames = state.frames
            val index = frames.indexOf(frame)
            val recede = if (index < 0) 0f else frames.depthAbove(index).coerceAtMost(1f)
            lerp(frame.surface ?: defaultSurface, defaultRow, recede)
        }
    }

    fun settle(velocityPx: Float) {
        pulling = false
        if (!currentInteractive) {
            if (frame.offset > 0f) motion.animateTo(0f)
            return
        }
        val shouldClose = when {
            velocityPx > FlingCloseThreshold -> true
            velocityPx < -FlingCloseThreshold -> false
            else -> frame.offset > DragCloseThreshold
        }
        val velocity = velocityPx / travelPx()
        if (shouldClose) close(velocity) else motion.animateTo(0f, velocity)
    }

    LaunchedEffect(frame) {
        // hold the entrance until the sheet has been measured and drawn once, parked off screen so composing the content isn't the animation's first frame
        snapshotFlow { frame.heightPx }.first { it > 0f }
        withFrameNanos { }
        // the remote goes to the sheet's first button, unless the content already picked one
        if (currentRemote && !frame.closing && !holdsFocus) runCatching { sheetFocus.requestFocus() }
        if (!frame.closing) motion.animateTo(0f)
    }

    // dismiss() (a Done button, the backdrop, a peek tap) only flags the frame; this plays the exit.
    LaunchedEffect(frame) {
        snapshotFlow { frame.closing }.first { it }
        close()
    }

    // Covered mid-drag: settle back open behind the new sheet instead of staying half-dragged.
    LaunchedEffect(isFront) {
        if (!isFront && !frame.closing && frame.offset > 0f && !motion.isRunning) motion.animateTo(0f)
        // back in front after the sheet over it left: the remote returns to the button that opened that sheet
        if (isFront && remote && !holdsFocus && frame.heightPx > 0f) {
            runCatching { if (!sheetFocus.restoreFocusedChild()) sheetFocus.requestFocus() }
        }
    }

    // A locked front sheet still swallows back, so back can't navigate the app away underneath it.
    BackHandler(enabled = isFront) {
        if (!frame.locked) close()
    }

    val dragHandle = Modifier.draggable(
        state = rememberDraggableState { delta ->
            frame.offset = (frame.offset + delta / travelPx()).coerceIn(0f, 1f)
            if (delta > 0f) pulling = true
        },
        orientation = Orientation.Vertical,
        enabled = interactive,
        onDragStarted = { motion.stop() },
        onDragStopped = { velocity -> settle(velocity) },
    )

    // overscrolling the content past its own top also drags the sheet toward dismissed, so swipe down to close works from anywhere in the content
    val nestedScrollConnection = remember(frame) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Content scrolling back up while the sheet is pulled down: close that gap first.
                if (!currentInteractive || available.y >= 0f || frame.offset <= 0f) return Offset.Zero
                motion.stop()
                val travel = travelPx()
                val take = (-available.y).coerceAtMost(frame.offset * travel)
                frame.offset = (frame.offset - take / travel).coerceAtLeast(0f)
                return Offset(0f, -take)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // only a finger pulls the sheet down, fling momentum hitting the top of the content would yank the sheet down and spring it back
                if (!currentInteractive || available.y <= 0f || source != NestedScrollSource.UserInput) {
                    return Offset.Zero
                }
                motion.stop()
                frame.offset = (frame.offset + available.y / travelPx()).coerceAtMost(1f)
                pulling = true
                return available
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!currentInteractive || frame.offset <= 0f) return Velocity.Zero
                settle(available.y)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                // isRunning: onPreFling may already have settled this release.
                if (!currentInteractive || frame.offset <= 0f || motion.isRunning) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }

    val centred = metrics.isTablet && !metrics.floating
    val customCorner = activeSheet?.sheet?.corner
    val shape = remember(centred, metrics.floating, customCorner) { sheetSurfaceShape(centred, metrics.floating, customCorner) }
    val minHeight = if (centred) 0.dp else with(LocalDensity.current) { frame.minHeightPx.toDp() }
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current).toFloat()

    SideEffect {
        frame.hostOrigin = hostOrigin
        if (frame.heightPx > 0f) {
            frame.layoutLeftPx = (parentWidthPx - frame.widthPx) / 2f
            frame.layoutTopPx = metrics.layoutTop(frame.heightPx) - if (!centred && !metrics.floating) imeBottomPx else 0f
        }
    }

    Box(
        modifier = Modifier
            .align(if (centred || metrics.floating) Alignment.Center else Alignment.BottomCenter)
            // lifts the sheet clear of the keyboard before the size cap on phones so sheets with text fields get the full safe space
            .imePadding()
            .then(sheetSizeModifier(centred, metrics.floating))
            .onSizeChanged {
                frame.widthPx = it.width.toFloat()
                frame.heightPx = it.height.toFloat()
                frame.layoutLeftPx = (parentWidthPx - frame.widthPx) / 2f
                frame.layoutTopPx = (metrics.layoutTop(frame.heightPx) - if (!centred && !metrics.floating) imeBottomPx else 0f)
                frame.hostOrigin = hostOrigin
            }
            .graphicsLayer {
                val frames = state.frames
                val index = frames.indexOf(frame)
                if (index < 0) return@graphicsLayer
                val depth = frames.depthAbove(index)
                val baseY = frames.restingTopOf(index, metrics) - metrics.layoutTop(frame.heightPx)
                val scale = 1f - (1f - RecedeScale) * depth.coerceAtMost(2f)
                val depthAlpha = 1f - (depth - 1f).coerceIn(0f, 1f)
                if (com.mochyy.mochymusic.ui.theme.LookTheme.flickerMotion && !pulling && frame.offset > 0.001f) {
                    val vis = (1f - frame.offset).coerceIn(0f, 1f)
                    val q = com.mochyy.mochymusic.ui.theme.stepProgress(vis, 300)
                    translationY = baseY
                    translationX = com.mochyy.mochymusic.ui.theme.glitchJitterDp(q).dp.toPx()
                    scaleX = scale
                    scaleY = scale * com.mochyy.mochymusic.ui.theme.glitchScaleY(q)
                    alpha = depthAlpha * com.mochyy.mochymusic.ui.theme.flickerOf(q)
                } else {
                    translationY = baseY + frame.offset * metrics.travel(size.height)
                    scaleX = scale
                    scaleY = scale
                    alpha = depthAlpha
                }
                transformOrigin = TransformOrigin(0.5f, 0f)
                this.shape = shape
                clip = true
            }
            .drawBehind {
                // steps up to the row gray as it recedes, so the strip peeking above the front sheet reads as its own layer
                drawRect(surfaceColor())
            }
            .then(if (sheetStroke != null) Modifier.border(sheetStroke, sheetStrokeColor, shape) else Modifier)
            // the whole sheet is a touch target, or a tap on an empty patch fell through to the backdrop or the sheet behind and closed something
            .pointerInput(Unit) {}
            .then(if (isFront) Modifier else Modifier.clearAndSetSemantics {})
            .onFocusChanged { holdsFocus = it.hasFocus }
            .focusRequester(sheetFocus)
            .focusProperties {
                onExit = {
                    // in front, the remote stays inside; covered, it remembers which button it left from
                    if (currentIsFront && currentRemote) cancelFocusChange() else sheetFocus.saveFocusedChild()
                }
            }
            .focusGroup()
    ) {
        SheetBody(
            frame = frame,
            fillHeight = centred,
            minHeight = minHeight,
            dragHandle = dragHandle,
            bend = remember(bend) { { bend.value } },
            surfaceColor = surfaceColor,
            contentModifier = Modifier.nestedScroll(nestedScrollConnection),
            bodyModifier = Modifier.onPlaced { frame.bodyCoords = it },
        )

        if (!isFront) {
            // covered or leaving means the content is inert, and tapping the strip that peeks above the front sheet brings this one back
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .backdropClick { if (!frame.closing) state.dismissFromOutside() }
            )
        }
    }
}

private fun sheetSurfaceShape(isTablet: Boolean, floating: Boolean, customCorner: Dp? = null): Shape =
    if (floating) {
        RoundedCornerShape(customCorner ?: FloatingCorner)
    } else {
        val top = customCorner ?: if (isTablet) 28.dp else 24.dp
        val bottom = if (isTablet) (customCorner ?: 28.dp) else 0.dp
        RoundedCornerShape(
            topStart = top,
            topEnd = top,
            bottomStart = bottom,
            bottomEnd = bottom,
        )
    }

@Composable
private fun BoxWithConstraintsScope.sheetSizeModifier(isTablet: Boolean, floating: Boolean): Modifier {
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    return if (floating) {
        // as tall as what's in it, up to the status bar less a margin and a peek strip, never the full width
        val statusBar = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
        val room = maxHeight - maxOf(statusBar, FloatingMargin) - FloatingMargin * 2 - PeekHeight - imeBottom
        // centred between the status bar and the bottom margin, matching layoutTop
        Modifier
            .padding(top = maxOf(statusBar, FloatingMargin), bottom = FloatingMargin)
            .widthIn(max = FloatingMaxWidth)
            .fillMaxWidth()
            .heightIn(max = room.coerceAtLeast(0.dp))
    } else if (isTablet) {
        Modifier
            .widthIn(max = 460.dp)
            .fillMaxHeight(0.84f)
    } else {
        // on short screens 86% reaches the status bar once a covered sheet peeks above this one, so keep the whole stack below it and clear of the keyboard
        val statusBar = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
        val belowStatusBar = maxHeight - statusBar - StatusBarGap - PeekHeight - imeBottom
        Modifier
            .fillMaxWidth()
            .heightIn(max = minOf(maxHeight * MaxSheetHeightFraction, belowStatusBar).coerceAtLeast(0.dp))
    }
}

/** Space kept between the status bar and the highest a sheet's peek strip can reach. */
private val StatusBarGap = 6.dp

// a floating sheet's gap to the edges, its widest and its corners, the same card the video mode's sheets are
private val FloatingMargin = 18.dp
private val FloatingMaxWidth = 380.dp
private val FloatingCorner = 28.dp

// how tall the handle row is, so a full-bleed sheet can paint its art up behind it and a scroller can slide under it
val PopupSheetHandleHeight = 32.dp

// handle and content at the top with the button bar pinned to the bottom, they only separate wehn the sheet is taller than its content
@Composable
private fun SheetBody(
    frame: PopupSheetState.Frame,
    fillHeight: Boolean,
    minHeight: Dp,
    dragHandle: Modifier,
    bend: () -> Float,
    surfaceColor: () -> Color,
    contentModifier: Modifier,
    bodyModifier: Modifier = Modifier,
) {
    Column(
        modifier = bodyModifier
            .fillMaxWidth()
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.heightIn(min = minHeight)),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // weight with fill false is measured after the button bar, so long content scrolls in what's left instead of pushing the bar off the bottom
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) {
            if (frame.hasHandle) {
                SheetHandleRow(
                    bend = bend,
                    fade = if (frame.topFade) surfaceColor else null,
                    modifier = Modifier
                        // drawn after the content, so art painted up into this row and rows scrolled under it stay beneath the bar
                        .zIndex(1f)
                        .height(PopupSheetHandleHeight)
                        .then(dragHandle),
                )
            } else {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                )
            }

            // a sheet shown locked has no handle row, so there's nothing for its scroller to slide under
            val room = remember(frame) { if (frame.hasHandle) SheetHandleRoom(PopupSheetHandleHeight) else null }
            CompositionLocalProvider(LocalSheetHandleRoom provides room) {
                Column(
                    modifier = Modifier
                        .then(if (room != null) Modifier.underSheetHandle(room) else Modifier)
                        .fillMaxWidth()
                        .then(contentModifier)
                        .then(if (frame.fullBleed) Modifier else Modifier.padding(horizontal = 20.dp)),
                    content = frame.content,
                )
            }
        }

        frame.buttonBar?.let { bar ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                bar()
            }
        }
    }
}

/** Elevated row/card/button sitting directly on a [MenuSurface] sheet - see docs/popup-sheet.skill.md. */
val PopupSheetRowSurface: Color get() = MenuRowSurface
