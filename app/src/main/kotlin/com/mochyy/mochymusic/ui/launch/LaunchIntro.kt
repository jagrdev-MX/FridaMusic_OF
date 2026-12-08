// FridaMusic visual adaptation of Mochy Music's launch coordinator.
package com.mochyy.mochymusic.ui.launch

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.AppIcon
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min

/** Process-wide: heavy startup work waits until the intro finishes. */
object LaunchGate {
    private val introDone = MutableStateFlow(false)
    private val splashGone = MutableStateFlow(false)
    @Volatile internal var holdHome = false
    internal var splashIconBounds by mutableStateOf<Rect?>(null)
        private set

    fun begin() {
        holdHome = true
        splashIconBounds = null
        splashGone.value = false
        introDone.value = false
    }
    fun skip() {
        holdHome = false
        introDone.value = true
    }
    fun onSplashIconBounds(bounds: Rect) {
        if (bounds.width > 0f && bounds.height > 0f) splashIconBounds = bounds
    }
    fun onSplashGone() { splashGone.value = true }
    internal fun finish() {
        holdHome = false
        introDone.value = true
    }
    internal suspend fun awaitSplashGone(timeoutMillis: Long) {
        withTimeoutOrNull(timeoutMillis) { splashGone.first { it } }
    }
    // A service-only process must not wait indefinitely for an activity.
    suspend fun awaitIntro(timeoutMillis: Long = 8_000L) {
        withTimeoutOrNull(timeoutMillis) { introDone.first { it } }
    }
}

private const val FlightMillis = 450
private const val FadeMillis = 220
private val MoveEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
private const val RiseMillis = 360
private const val RiseStaggerMillis = 30
private const val RiseTotalMillis = RiseMillis + 3 * RiseStaggerMillis
private val RiseDistance = 16.dp
private const val EssentialsTimeoutMillis = 2_500L
private const val SplashTimeoutMillis = 1_500L

// Exactly matches ic_splash_mark: 144-unit square artwork centered on 288 units.
private val SplashIconSize = 288.dp
private const val SplashViewport = 288f
private const val MarkViewportWidth = 144f
private const val MarkViewportHeight = 144f
private val MarkOffset = Offset(72f, 72f)
private val Pivot = Offset(144f, 144f)
private val LayerBounds = RectF(0f, 0f, SplashViewport, SplashViewport)
private const val IconLayerSize = 240f
private const val IconCircleRadius = 80f

@Stable
class LaunchIntroState internal constructor(
    val plays: Boolean,
    internal val icon: AppIcon? = null,
) {
    internal val flight = Animatable(if (plays) 0f else 1f)
    internal val rise = Animatable(if (plays) 0f else 1f)
    internal var markBounds by mutableStateOf<Rect?>(null)
    internal var targetOwner: Any? = null
    internal var homeComposed by mutableStateOf(false)
    internal var landed by mutableStateOf(!plays)
    internal var overlayOrigin by mutableStateOf(Offset.Zero)
    internal var destination by mutableStateOf<Rect?>(null)
    internal var destinationOwner: Any? = null
    var done by mutableStateOf(!plays)
        internal set

    internal fun riseAt(order: Int): Float {
        val millis = rise.value * RiseTotalMillis - order * RiseStaggerMillis
        return MoveEasing.transform((millis / RiseMillis).coerceIn(0f, 1f))
    }
    internal fun finish() {
        landed = true
        done = true
        LaunchGate.finish()
    }
}

val LocalLaunchIntro = staticCompositionLocalOf<LaunchIntroState?> { null }

@Composable
fun rememberLaunchIntroState(plays: Boolean): LaunchIntroState = remember { LaunchIntroState(plays) }

/** Register the visible Home logo; clear stale coordinates if it leaves composition. */
@Composable
fun Modifier.launchMarkTarget(visible: Boolean = true): Modifier {
    val state = LocalLaunchIntro.current ?: return this
    if (state.done) return this
    val owner = remember { Any() }
    DisposableEffect(state, visible) {
        onDispose {
            if (state.targetOwner === owner) {
                state.markBounds = null
                state.targetOwner = null
            }
        }
    }
    return this.onGloballyPositioned {
        if (visible) {
            state.targetOwner = owner
            state.markBounds = it.boundsInWindow().takeIf { bounds -> bounds.width > 0f && bounds.height > 0f }
        }
    }.graphicsLayer { alpha = if (state.landed) 1f else 0f }
}

@Composable
fun Modifier.launchRise(order: Int, distance: Dp = RiseDistance): Modifier {
    val state = LocalLaunchIntro.current ?: return this
    if (state.done) return this
    return graphicsLayer {
        val e = state.riseAt(order)
        alpha = e
        translationY = (1f - e) * distance.toPx()
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

@Composable
fun ReportLaunchHomeComposed() {
    val state = LocalLaunchIntro.current ?: return
    if (state.done || state.homeComposed) return
    LaunchedEffect(state) { state.homeComposed = true }
}

@Composable
fun rememberLaunchHold(): Boolean {
    var held by remember { mutableStateOf(LaunchGate.holdHome) }
    if (held) {
        LaunchedEffect(Unit) {
            LaunchGate.awaitIntro(timeoutMillis = 15_000L)
            LaunchGate.holdHome = false
            held = false
        }
    }
    return held
}

private class MarkPlacement(val origin: Offset, val unit: Float)

@Composable
fun LaunchIntroOverlay(state: LaunchIntroState, essentialsReady: Boolean, hold: Boolean = false) {
    if (state.done) return
    val ready by rememberUpdatedState(essentialsReady)
    val currentHold by rememberUpdatedState(hold)
    val context = LocalContext.current
    val art = remember(context) { LaunchMarkArt(context) }
    val iconArt = remember(context, state) { state.icon?.let { LaunchIconArt(context, it) } }
    DisposableEffect(state) {
        onDispose { if (!state.done) state.finish() }
    }
    LaunchedEffect(state) {
        try {
            // Profile selection owns the screen and is never dismissed for branding.
            if (currentHold) snapshotFlow { !currentHold }.first { it }
            withTimeoutOrNull(EssentialsTimeoutMillis) {
                snapshotFlow { ready && state.homeComposed && state.markBounds != null }.first { it }
            }
            LaunchGate.awaitSplashGone(SplashTimeoutMillis)
            state.destination = state.markBounds
            state.destinationOwner = state.targetOwner
            val duration = if (state.destination != null) FlightMillis else FadeMillis
            // Uses the activity's system animation scale, including zero.
            coroutineScope {
                launch { state.rise.animateTo(1f, tween(duration, easing = LinearEasing)) }
                state.flight.animateTo(1f, tween(duration, easing = LinearEasing))
            }
        } finally {
            // Also release startup/service waiters on cancellation or disposal.
            state.finish()
        }
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { state.overlayOrigin = it.boundsInWindow().topLeft }) {
        Spacer(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
                .drawBehind {
                    val t = state.flight.value
                    val backdrop = 1f - smoothstep(0f, 0.8f, t)
                    if (backdrop > 0f) drawRect(Color.Black.copy(alpha = backdrop))
                    if (state.landed) return@drawBehind
                    val placement = placementAt(state, IntSize(size.width.toInt(), size.height.toInt()))
                    val hasTarget = state.destination != null && state.markBounds != null && state.targetOwner === state.destinationOwner
                    val fade = if (hasTarget) 1f else 1f - smoothstep(0f, 1f, t)
                    val morph = if (iconArt == null) 1f else smoothstep(0f, 0.4f, t)
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        native.save()
                        native.translate(placement.origin.x, placement.origin.y)
                        native.scale(placement.unit, placement.unit)
                        iconArt?.draw(native, (1f - morph) * fade)
                        art.draw(native, morph * fade)
                        native.restore()
                    }
                },
        )
    }
}

private fun Density.placementAt(state: LaunchIntroState, size: IntSize): MarkPlacement {
    val splash = LaunchGate.splashIconBounds
    val splashSize = if (splash != null) min(splash.width, splash.height) else SplashIconSize.toPx()
    val startUnit = splashSize / SplashViewport
    val startCenter = splash?.center?.minus(state.overlayOrigin) ?: Offset(size.width / 2f, size.height / 2f)
    val startOrigin = startCenter - Pivot * startUnit
    // With no destination, fade in place without changing navigation.
    val target = state.destination ?: return MarkPlacement(startOrigin, startUnit)
    val endUnit = min(target.width / MarkViewportWidth, target.height / MarkViewportHeight)
    val endCenter = target.center - state.overlayOrigin
    val progress = MoveEasing.transform(state.flight.value)
    val unit = startUnit + (endUnit - startUnit) * progress
    val center = lerp(startCenter, endCenter, progress)
    return MarkPlacement(center - Pivot * unit, unit)
}

/** Same official artwork as Home, without hand-drawn logo geometry. */
private class LaunchMarkArt(context: Context) {
    private val art = ContextCompat.getDrawable(context, R.drawable.frida_mark)?.mutate()?.apply {
        setBounds(MarkOffset.x.toInt(), MarkOffset.y.toInt(), (MarkOffset.x + MarkViewportWidth).toInt(), (MarkOffset.y + MarkViewportHeight).toInt())
        setFilterBitmap(true)
    }
    fun draw(canvas: android.graphics.Canvas, alpha: Float) {
        if (alpha <= 0f) return
        art?.let {
            it.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
            it.draw(canvas)
        }
    }
}

/** Selected mascot foreground/background through the system splash's circular mask. */
private class LaunchIconArt(context: Context, icon: AppIcon) {
    private val fill = icon.background?.let { color -> Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(color) } }
    private val art = ContextCompat.getDrawable(context, icon.foreground)?.mutate()?.apply { setBounds(0, 0, 1024, 1024) }
    private val circle = Path().apply { addCircle(Pivot.x, Pivot.y, IconCircleRadius, Path.Direction.CW) }

    fun draw(canvas: android.graphics.Canvas, alpha: Float) {
        if (alpha <= 0f) return
        canvas.saveLayerAlpha(LayerBounds, (alpha.coerceIn(0f, 1f) * 255).toInt())
        canvas.clipPath(circle)
        fill?.let { canvas.drawPath(circle, it) }
        art?.let {
            canvas.translate(Pivot.x - IconLayerSize / 2f, Pivot.y - IconLayerSize / 2f)
            canvas.scale(IconLayerSize / 1024f, IconLayerSize / 1024f)
            it.draw(canvas)
        }
        canvas.restore()
    }
}

private fun smoothstep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

