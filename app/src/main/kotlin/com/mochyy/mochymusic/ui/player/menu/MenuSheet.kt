// MenuSheet.kt

package com.mochyy.mochymusic.ui.player.menu

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.LocalSheetHandleRoom
import com.mochyy.mochymusic.ui.component.SheetHandleRoom
import com.mochyy.mochymusic.ui.component.SheetHandleRow
import com.mochyy.mochymusic.ui.component.onChrome
import com.mochyy.mochymusic.ui.component.rememberSheetGrabberBend
import com.mochyy.mochymusic.ui.component.underSheetHandle
import com.mochyy.mochymusic.modules.skin.ActiveSkin

val MenuSurface: Color get() = com.mochyy.mochymusic.ui.theme.LookTheme.cardFill(Color(0xFF0B0B0C))
val MenuRowSurface: Color get() = com.mochyy.mochymusic.ui.theme.LookTheme.cardFill(Color(0xFF161619))

/** resolved sheet surface/row/dim/corner colours from an active look module, clamped so sheets always stay readable */
@Composable
internal fun resolvedSheetSurface(): Color {
    val active = ActiveSkin.sheet ?: return MenuSurface
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val raw = active.sheet.surface?.onChrome(accent, active.values) ?: return MenuSurface
    return raw.copy(alpha = raw.alpha.coerceIn(0.86f, 1f))
}

@Composable
internal fun resolvedSheetRowSurface(): Color {
    val active = ActiveSkin.sheet ?: return MenuRowSurface
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val raw = active.sheet.rowSurface?.onChrome(accent, active.values) ?: return MenuRowSurface
    return raw.copy(alpha = raw.alpha.coerceIn(0.75f, 1f))
}

@Composable
internal fun resolvedSheetRowCorner(): androidx.compose.ui.unit.Dp =
    ActiveSkin.sheet?.sheet?.rowCorner ?: 16.dp

internal val MenuEasing = CubicBezierEasing(0.57f, 0.53f, 0f, 1f)

internal const val MenuAnimMillis = 440

private const val LockedDragResistance = 0.18f

private const val LockedDragMaxPx = 90f

private const val FlingThreshold = 700f

/** A covered sheet shrinks to this scale (about its top edge)... */
private const val RecedeScale = 0.9f

// rises until this much of its top edge shows above the sheet in front, larger than the popup sheet's 24dp becuase this sheet's handle bar sits lower, leaving the same 8dp of strip above the front sheet's edge
private val PeekHeight = 32.dp

/** Space kept between the status bar and the highest a sheet (or its peek strip) can reach. */
private val StatusBarGap = 6.dp

// the handle's row at the sheet's top, and how far a pull goes before its bar turns into an arrow
private val HandleRowHeight = 38.dp
private val ArrowAfterPull = 8.dp

// set where a sheet floats as a card in the middle instead of rising from the bottom edge (the full video mode, turned sideways)
val LocalMenuSheetFloating = staticCompositionLocalOf { false }

// a floating sheet's gap to the edges, its widest, and its corners
private val FloatingMargin = 18.dp
private val FloatingMaxWidth = 360.dp
private val FloatingCorner = 28.dp

// the player's sheets opened from one another, with the same stacking as the popup sheet, a covered sheet scales down and rises so only a peek strip of its handle shows above the sheet in front, sheets further back fade out and everything follows the front sheet's live offset, provide one around every surface that can open another
@Stable
class MenuSheetStack internal constructor(internal val scope: CoroutineScope) {
    internal val entries = mutableStateListOf<MenuSheetEntry>()
}

@Composable
fun rememberMenuSheetStack(): MenuSheetStack {
    val scope = rememberCoroutineScope()
    return remember { MenuSheetStack(scope) }
}

val LocalMenuSheetStack = staticCompositionLocalOf<MenuSheetStack?> { null }

// closes the menu sheet this is read inside with its normal exit animation then calls ondismiss, buttons that finish a sheet's job should call this because ondismiss removes the sheet on the spot and skips the slide out
val LocalMenuSheetClose = staticCompositionLocalOf<() -> Unit> {
    error("LocalMenuSheetClose read outside a MenuSheetSurface")
}

/** One [MenuSheetSurface]'s geometry, published for the sheets behind/in front of it. */
internal class MenuSheetEntry {
    var parentHeightPx by mutableFloatStateOf(0f)
    var sheetHeightPx by mutableFloatStateOf(0f)

    /** translationY of the sheet; Float.MAX_VALUE until its entrance starts. */
    var offsetPx by mutableFloatStateOf(Float.MAX_VALUE)

    /** The offset of its lowest open detent - anything further down is on its way in or out. */
    var restingOffsetPx by mutableFloatStateOf(0f)

    /** 0 = closed, 1 = open at (or above) its resting detent. */
    var presence by mutableFloatStateOf(0f)

    /** Set when the composable left without animating out - see [MenuSheetSurface]'s dispose. */
    var ghost = false

    /** Top edge if nothing were in front of it. */
    fun layoutTop(): Float = parentHeightPx - sheetHeightPx + offsetPx.coerceAtMost(parentHeightPx)

    // top edge as an anchor for the sheet behind, never lower than the resting detent so the sheet behind moves toward a fixed point instead of chasing this one down to the bottom of the screen
    fun anchorTop(): Float = parentHeightPx - sheetHeightPx + minOf(offsetPx, restingOffsetPx)
}

private fun List<MenuSheetEntry>.depthAbove(index: Int): Float {
    var depth = 0f
    for (i in index + 1 until size) depth += this[i].presence
    return depth
}

/** How far `this[index]` moves (on top of its own offset) to tuck behind the sheets in front. */
private fun List<MenuSheetEntry>.recedeShift(index: Int, peekPx: Float): Float {
    if (index >= lastIndex) return 0f
    val inFront = this[index + 1]
    val inFrontDepth = depthAbove(index + 1).coerceAtMost(1f)
    // Flush behind the sheet in front once that one has receded too: only one sheet ever peeks.
    val target = inFront.anchorTop() + recedeShift(index + 1, peekPx) - peekPx * (1f - inFrontDepth)
    return (target - this[index].anchorTop()) * inFront.presence
}

@Composable
fun MenuSheetSurface(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    halfDetent: Float = 0.56f,
    fullDetent: Float = 0.94f,

    wrapHeight: Boolean = false,

    dismissEnabled: Boolean = true,
    revealProvider: ((Float) -> Unit)? = null,
    content: @Composable ColumnScope.(dragHandle: Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val stack = LocalMenuSheetStack.current
    val peekPx = with(density) { PeekHeight.toPx() }
    // a floating card is as tall as what's in it and scrolls inside itself; it never grows to a taller detent
    val forcedFloating = LocalMenuSheetFloating.current
    // on its side every sheet floats the way the video mode's do, a full-width sheet there is a wall of rows
    val floating = forcedFloating || com.mochyy.mochymusic.ui.utils.isLandscapeLayout()
    val wraps = wrapHeight || floating
    val floatingMarginPx = if (floating) with(density) { FloatingMargin.toPx() } else 0f

    var closing by remember { mutableStateOf(false) }

    val closeRef = remember { mutableStateOf({}) }
    val forceCloseRef = remember { mutableStateOf({}) }
    BackHandler(onBack = { closeRef.value() })

    val entry = remember { MenuSheetEntry() }
    val closeSheet: () -> Unit = remember { { forceCloseRef.value() } }

    // captured once wehn this sheet opens, how much of the covered sheet is visible, so this sheet opens at least that tall and the covered content stays hidden behind it with only its peeking strip showing
    val coveredVisiblePx = remember {
        val entries = stack?.entries?.filter { !it.ghost }.orEmpty()
        val covered = entries.lastOrNull()
        if (covered == null) {
            0f
        } else {
            val index = entries.lastIndex
            val top = covered.layoutTop() + entries.recedeShift(index, peekPx)
            (covered.parentHeightPx - top).coerceAtLeast(0f)
        }
    }
    val isCovering = coveredVisiblePx > 0f

    DisposableEffect(stack, entry) {
        stack?.entries?.add(entry)
        onDispose {
            if (stack == null) return@onDispose
            if (entry.presence <= 0.001f) {
                stack.entries.remove(entry)
            } else {
                // removed without its exit because the caller dropped it from composition, the sheet is already gone but the one behind comes forward smoothly rather than snapping
                entry.ghost = true
                stack.scope.launch {
                    animate(
                        initialValue = entry.presence,
                        targetValue = 0f,
                        animationSpec = androidx.compose.animation.core.tween(MenuAnimMillis, easing = MenuEasing),
                    ) { value, _ -> entry.presence = value }
                    stack.entries.remove(entry)
                }
            }
        }
    }

    val offsetPx = remember { mutableFloatStateOf(Float.MAX_VALUE) }

    val measuredHeightPx = remember { mutableFloatStateOf(0f) }

    val statusBarBottomPx = WindowInsets.stableStatusBars.getTop(density).toFloat() + with(density) { StatusBarGap.toPx() }
    var parentTopInWindowPx by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { parentTopInWindowPx = it.positionInWindow().y },
    ) {
        val parentHeightPx = constraints.maxHeight.toFloat()
        // no sheet edge goes above the status bar, a sheet covering another stops a peek strip lower still so the one behind can peek above it, and a floating card has no status bar and just its margin all round
        val belowStatusBarPx = (statusBarBottomPx - parentTopInWindowPx).coerceAtLeast(0f)
        val safeTopPx = when {
            forcedFloating -> floatingMarginPx
            floating -> maxOf(floatingMarginPx, belowStatusBarPx)
            else -> belowStatusBarPx
        }
        val capPx = (parentHeightPx - safeTopPx - floatingMarginPx - if (isCovering) peekPx else 0f).coerceAtLeast(0f)
        val detentSheetPx = if (floating) capPx else minOf(with(density) { (maxHeight * fullDetent).toPx() }, capPx)
        val maxSheetPx = minOf(maxOf(detentSheetPx, coveredVisiblePx), capPx)
        val fullHeightPx = if (wraps) {
            measuredHeightPx.floatValue.takeIf { it > 0f } ?: maxSheetPx
        } else {
            maxSheetPx
        }
        // a floating card rests in the middle of the room below the status bar instead of just off the bottom
        fun centerLiftPx(sheetPx: Float): Float =
            if (floating) ((parentHeightPx - safeTopPx - floatingMarginPx - sheetPx) / 2f).coerceAtLeast(0f) else 0f
        val liftPx = centerLiftPx(fullHeightPx)
        // how far down the sheet goes to be fully out of sight, its bottom gap and its lift included
        val closedOffsetPx = fullHeightPx + floatingMarginPx + liftPx

        val restingOffsetPx = if (wraps) {
            0f
        } else {
            val restVisiblePx = maxOf(with(density) { (maxHeight * halfDetent).toPx() }, coveredVisiblePx)
            (fullHeightPx - restVisiblePx).coerceIn(0f, fullHeightPx)
        }

        SideEffect {
            entry.parentHeightPx = parentHeightPx
            entry.restingOffsetPx = restingOffsetPx
        }

        fun revealFraction(): Float =
            (1f - (offsetPx.floatValue - restingOffsetPx) / (closedOffsetPx - restingOffsetPx).coerceAtLeast(1f))
                .coerceIn(0f, 1f)

        fun setOffset(value: Float) {
            offsetPx.floatValue = value
            entry.offsetPx = value
            val reveal = revealFraction()
            entry.presence = reveal
            revealProvider?.invoke(reveal)
        }

        LaunchedEffect(Unit) {
            if (offsetPx.floatValue != Float.MAX_VALUE) return@LaunchedEffect

            // don't start the entrance until the sheet has been measured and drawn once, that's why opening the menu felt slow, composing a dozen rows, inflating icons and loading artwork all landed on the animation's first frame, so the sheet parks off screen at first and the expensive layout and draw happen out of sight
            snapshotFlow { measuredHeightPx.floatValue }.first { it > 0f }
            withFrameNanos { }

            val startHeightPx = if (wraps) measuredHeightPx.floatValue else maxSheetPx
            val start = startHeightPx + floatingMarginPx + centerLiftPx(startHeightPx)
            val target = if (wraps) 0f else restingOffsetPx
            setOffset(start)
            animate(
                initialValue = start,
                targetValue = target,
                animationSpec = androidx.compose.animation.core.tween(MenuAnimMillis, easing = MenuEasing),
            ) { value, _ -> setOffset(value) }
        }

        // true while a finger pulls the sheet down from where the pull began, so its bar folds into an arrow
        var pulling by remember { mutableStateOf(false) }
        var pullStartPx by remember { mutableFloatStateOf(0f) }
        val arrowAfterPx = with(density) { ArrowAfterPull.toPx() }

        fun startPull() {
            if (pulling) return
            pulling = true
            pullStartPx = offsetPx.floatValue
        }

        // a sheet that can't be dismissed only rubber-bands, so its bar just stays a line
        val bend = rememberSheetGrabberBend {
            dismissEnabled && (closing || (pulling && offsetPx.floatValue > pullStartPx + arrowAfterPx))
        }

        val activeSheet = ActiveSkin.sheet
        val sheetBaseColor = resolvedSheetSurface()
        val sheetRecedeColor = resolvedSheetRowSurface()
        val sheetDim = activeSheet?.sheet?.dim ?: 0.6f
        val sheetStroke = activeSheet?.sheet?.stroke ?: com.mochyy.mochymusic.ui.theme.LookTheme.outline.takeIf { it > 0.dp }
        val sheetStrokeColor = activeSheet?.sheet?.strokeColor?.onChrome(
            androidx.compose.material3.MaterialTheme.colorScheme.primary,
            activeSheet.values,
        ) ?: com.mochyy.mochymusic.ui.theme.LookTheme.line ?: Color.White.copy(alpha = 0.16f)

        // the sheet's colour, stepping up to the row gray as it recedes; the fade behind its bar matches it
        val surfaceColor: () -> Color = remember(stack, entry, sheetBaseColor, sheetRecedeColor) {
            {
                var recede = 0f
                if (stack != null) {
                    val entries = stack.entries
                    val index = entries.indexOf(entry)
                    if (index >= 0) recede = entries.depthAbove(index).coerceAtMost(1f)
                }
                lerp(sheetBaseColor, sheetRecedeColor, recede)
            }
        }

        val animateTo: (Float, () -> Unit) -> Unit = { target, onEnd ->
            scope.launch {
                animate(
                    initialValue = offsetPx.floatValue,
                    targetValue = target,
                    animationSpec = androidx.compose.animation.core.tween(MenuAnimMillis, easing = MenuEasing),
                ) { value, _ -> setOffset(value) }
                onEnd()
            }
        }

        forceCloseRef.value = {
            if (!closing) {
                closing = true
                animateTo(closedOffsetPx) { onDismiss() }
            }
        }

        closeRef.value = {
            if (dismissEnabled) forceCloseRef.value()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // covering another sheet, the backdrop is already dimmed by the sheet at the bottom of the stack and dimming again would black out the strip meant to peek above this one
                    alpha = if (isCovering) 0f else revealFraction()
                }
                .background(Color.Black.copy(alpha = sheetDim))
                .then(
                    if (dismissEnabled) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = RemoteFocus,
                            onClick = { closeRef.value() },
                        )
                    } else Modifier
                )
        )

        fun settle(velocity: Float) {
            pulling = false
            val current = offsetPx.floatValue
            val target = when {
                !dismissEnabled -> restingOffsetPx
                velocity > FlingThreshold -> if (current > restingOffsetPx * 0.6f) closedOffsetPx else restingOffsetPx
                velocity < -FlingThreshold -> 0f
                else -> listOf(0f, restingOffsetPx, closedOffsetPx).minBy { kotlin.math.abs(it - current) }
            }
            if (target >= closedOffsetPx && dismissEnabled) {
                closing = true
                animateTo(closedOffsetPx) { onDismiss() }
            } else {
                animateTo(target) {}
            }
        }

        val sheetNestedScroll = remember(fullHeightPx, restingOffsetPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {

                    if (available.y < 0f && offsetPx.floatValue > 0f) {
                        val take = (-available.y).coerceAtMost(offsetPx.floatValue)
                        setOffset(offsetPx.floatValue - take)
                        return Offset(0f, -take)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {

                    if (available.y > 0f && !dismissEnabled) return Offset.Zero
                    if (available.y > 0f) {
                        startPull()
                        setOffset((offsetPx.floatValue + available.y).coerceAtMost(fullHeightPx))
                        return available
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (offsetPx.floatValue > 0f && available.y < 0f) {
                        settle(-available.y)
                        return available
                    }
                    return Velocity.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (offsetPx.floatValue > 0f) {
                        settle(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        val customCorner = activeSheet?.sheet?.corner
        val sheetShape = if (floating) RoundedCornerShape(customCorner ?: FloatingCorner) else RoundedCornerShape(topStart = customCorner ?: 30.dp, topEnd = customCorner ?: 30.dp)

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(
                    if (floating) {
                        Modifier
                            .padding(bottom = FloatingMargin)
                            .offset { androidx.compose.ui.unit.IntOffset(0, -liftPx.toInt()) }
                            .widthIn(max = FloatingMaxWidth)
                    } else Modifier
                )
                .fillMaxWidth()
                .then(
                    if (wraps) {
                        Modifier.heightIn(
                            min = with(density) { coveredVisiblePx.toDp() },
                            max = with(density) { maxSheetPx.toDp() },
                        )
                    } else {
                        Modifier.height(with(density) { fullHeightPx.toDp() })
                    }
                )
                // reported for both kinds of sheet, a wrap height sheet needs it to know how far to travel and a fixed height sheet needs it as the signal that layout has happened, which the entrance waits on
                .onSizeChanged {
                    measuredHeightPx.floatValue = it.height.toFloat()
                    entry.sheetHeightPx = it.height.toFloat()
                }
                // a floating card's list scrolls inside it; the card itself stays put
                .then(if (floating) Modifier else Modifier.nestedScroll(sheetNestedScroll))
                .graphicsLayer {
                    var shift = 0f
                    var depth = 0f
                    if (stack != null) {
                        val entries = stack.entries
                        val index = entries.indexOf(entry)
                        if (index >= 0) {
                            shift = entries.recedeShift(index, peekPx)
                            depth = entries.depthAbove(index)
                        }
                    }
                    val depthAlpha = if (depth > 0f) 1f - (depth - 1f).coerceIn(0f, 1f) else 1f
                    val scale = if (depth > 0f) 1f - (1f - RecedeScale) * depth.coerceAtMost(2f) else 1f
                    if (com.mochyy.mochymusic.ui.theme.LookTheme.flickerMotion && !pulling && offsetPx.floatValue > restingOffsetPx + 1f) {
                        val vis = revealFraction().coerceIn(0f, 1f)
                        val q = com.mochyy.mochymusic.ui.theme.stepProgress(vis, 300)
                        translationY = restingOffsetPx + shift
                        translationX = com.mochyy.mochymusic.ui.theme.glitchJitterDp(q).dp.toPx()
                        scaleX = scale
                        scaleY = scale * com.mochyy.mochymusic.ui.theme.glitchScaleY(q)
                        alpha = depthAlpha * com.mochyy.mochymusic.ui.theme.flickerOf(q)
                    } else {
                        translationY = offsetPx.floatValue + shift
                        if (depth > 0f) {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            alpha = depthAlpha
                        }
                    }
                    shape = sheetShape
                    clip = true
                }
                .drawBehind {
                    // steps up to the row gray as it recedes so the strip peeking above the sheet in front reads as its own layer instead of melting into it
                    drawRect(surfaceColor())
                }
                .then(if (sheetStroke != null) Modifier.border(sheetStroke, sheetStrokeColor, sheetShape) else Modifier)
        ) {
            val dragHandle = Modifier.draggable(
                state = rememberDraggableState { delta ->
                    if (dismissEnabled) {
                        setOffset((offsetPx.floatValue + delta).coerceIn(0f, closedOffsetPx))
                    } else {

                        val resisted = (offsetPx.floatValue + delta * LockedDragResistance)
                            .coerceIn(0f, LockedDragMaxPx)
                        setOffset(resisted)
                    }
                },
                orientation = Orientation.Vertical,
                onDragStarted = { startPull() },
                onDragStopped = { velocity -> settle(velocity) },
            )

            SheetHandleRow(
                bend = remember(bend) { { bend.value } },
                fade = surfaceColor,
                // the bar sits low in its row, so the strip a covered sheet peeks above the one in front still shows it
                barOffset = 6.dp,
                modifier = Modifier
                    // drawn after the content, so rows scrolled up under this row stay beneath the bar
                    .zIndex(1f)
                    .height(HandleRowHeight)
                    .then(dragHandle),
            )

            val room = remember { SheetHandleRoom(HandleRowHeight) }
            CompositionLocalProvider(
                LocalMenuSheetClose provides closeSheet,
                LocalSheetHandleRoom provides room,
            ) {
                Column(
                    Modifier
                        .underSheetHandle(room)
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    content(dragHandle)
                }
            }
        }
    }
}
