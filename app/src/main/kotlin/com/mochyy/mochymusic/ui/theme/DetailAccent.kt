// per-destination detail accent state so overlapping nav transitions, container transforms, and predictive back blend cleanly without clobbering each other

package com.mochyy.mochymusic.ui.theme

import androidx.compose.animation.Animatable
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable as FloatAnimatable
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.navigation.NavBackStackEntry
import com.mochyy.mochymusic.LocalDetailAccentColor
import com.mochyy.mochymusic.ui.utils.AppMotion
import com.mochyy.mochymusic.ui.utils.MochyMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

// matches FlickerExit duration when a look theme cuts in stepped flicker frames
private const val DetailAccentFlickerMs = 220

// eases cover colours that finish extracting after the page has already opened
private const val DetailAccentAsyncFadeMs = 350

@Stable
class DetailAccentState {
    private val entries = mutableStateListOf<DetailAccentEntry>()
    private var visibleSeq = 0L

    // measured bottom scrim height in pixels, updated in drawWithCache so container transforms know when a card reaches the bottom bar
    internal var scrimHeightPx: Float = 0f

    internal fun nextVisibleOrder(): Long = ++visibleSeq

    internal fun register(entry: DetailAccentEntry) {
        if (entry !in entries) entries.add(entry)
    }

    internal fun unregister(entry: DetailAccentEntry) {
        entries.remove(entry)
    }

    private fun findActiveMorph(): DetailAccentEntry? {
        for (i in entries.lastIndex downTo 0) {
            val entry = entries[i]
            if (!entry.activeMorphWeight().isNaN()) return entry
        }
        return null
    }

    private fun blendScrimExcluding(excluded: DetailAccentEntry, baseColor: Color): Color {
        var totalW = 0f
        var acc = baseColor
        var fallback: DetailAccentEntry? = null
        for (i in 0 until entries.size) {
            val entry = entries[i]
            if (entry === excluded) continue
            if (fallback == null || entry.visibleOrder > fallback.visibleOrder) {
                fallback = entry
            }
            val w = entry.weightState.value.coerceIn(0f, 1f)
            if (w <= 0f) continue
            val c = entry.resolvedScrim(baseColor)
            acc = if (totalW <= 0f) c else lerp(acc, c, (w / (totalW + w)).coerceIn(0f, 1f))
            totalW += w
        }
        if (totalW > 0f) return acc
        return fallback?.resolvedScrim(baseColor) ?: baseColor
    }

    // blended colour for the bottom nav scrim, read during draw so transitions never recompose the scaffold
    fun scrimColor(baseColor: Color): Color {
        if (LookTheme.noCoverTint) return baseColor
        val morphEntry = findActiveMorph()
        if (morphEntry != null) {
            val t = morphEntry.activeMorphWeight().coerceIn(0f, 1f)
            val to = morphEntry.resolvedScrim(baseColor)
            if (t >= 1f) return to
            val from = blendScrimExcluding(morphEntry, baseColor)
            return if (t <= 0f) from else lerp(from, to, t)
        }
        var totalW = 0f
        var acc = baseColor
        for (i in 0 until entries.size) {
            val entry = entries[i]
            val w = entry.weightState.value.coerceIn(0f, 1f)
            if (w <= 0f) continue
            val c = entry.resolvedScrim(baseColor)
            acc = if (totalW <= 0f) c else lerp(acc, c, (w / (totalW + w)).coerceIn(0f, 1f))
            totalW += w
        }
        return if (totalW <= 0f) baseColor else acc
    }

    // blended glass wash for the nav pill and mini player, keeps pure hue while fading out instead of greying through black
    fun chromeWashColor(maxAlpha: Float): Color {
        if (LookTheme.noCoverTint) return Color.Transparent
        val morphEntry = findActiveMorph()
        if (morphEntry != null) {
            val t = morphEntry.activeMorphWeight().coerceIn(0f, 1f)
            val toP = morphEntry.currentPresence().coerceIn(0f, 1f)
            val toHue = morphEntry.currentHue()
            if (t >= 1f) {
                return if (toP <= 0f) Color.Transparent else toHue.copy(alpha = (maxAlpha * toP).coerceIn(0f, maxAlpha))
            }
            var fromTotalW = 0f
            var fromColoredW = 0f
            var fromHue = Color.Black
            var fallback: DetailAccentEntry? = null
            for (i in 0 until entries.size) {
                val entry = entries[i]
                if (entry === morphEntry) continue
                if (fallback == null || entry.visibleOrder > fallback.visibleOrder) {
                    fallback = entry
                }
                val w = entry.weightState.value.coerceIn(0f, 1f)
                if (w <= 0f) continue
                fromTotalW += w
                val p = entry.currentPresence().coerceIn(0f, 1f)
                if (p <= 0f) continue
                val cw = w * p
                val h = entry.currentHue()
                fromHue = if (fromColoredW <= 0f) h else lerp(fromHue, h, (cw / (fromColoredW + cw)).coerceIn(0f, 1f))
                fromColoredW += cw
            }
            val fromP = when {
                fromTotalW > 0f -> (fromColoredW / fromTotalW).coerceIn(0f, 1f)
                fallback != null -> {
                    fromHue = fallback.currentHue()
                    fallback.currentPresence().coerceIn(0f, 1f)
                }
                else -> 0f
            }
            val fromCW = (1f - t) * fromP
            val toCW = t * toP
            val colored = fromCW + toCW
            if (colored <= 0f) return Color.Transparent
            val hue = when {
                fromCW <= 0f -> toHue
                toCW <= 0f -> fromHue
                else -> lerp(fromHue, toHue, (toCW / colored).coerceIn(0f, 1f))
            }
            return hue.copy(alpha = (maxAlpha * colored).coerceIn(0f, maxAlpha))
        }
        var totalW = 0f
        var coloredW = 0f
        var hue = Color.Black
        for (i in 0 until entries.size) {
            val entry = entries[i]
            val w = entry.weightState.value.coerceIn(0f, 1f)
            if (w <= 0f) continue
            totalW += w
            val p = entry.currentPresence().coerceIn(0f, 1f)
            if (p <= 0f) continue
            val cw = w * p
            val h = entry.currentHue()
            hue = if (coloredW <= 0f) h else lerp(hue, h, (cw / (coloredW + cw)).coerceIn(0f, 1f))
            coloredW += cw
        }
        if (totalW <= 0f || coloredW <= 0f) return Color.Transparent
        return hue.copy(alpha = (maxAlpha * (coloredW / totalW)).coerceIn(0f, maxAlpha))
    }
}

internal class DetailAccentEntry(
    val reported: MutableState<Color?>,
    val weightState: State<Float>,
    val transition: Transition<EnterExitState>,
) {
    // before the effect snaps on the first frame, read reported directly so cached covers show up immediately without a 1-frame flash
    var animating by mutableStateOf(false)
    // monotonic order stamped whenever this entry becomes the Visible target so interrupted pops still pick the real underlying screen
    var visibleOrder: Long = 0L
    val hue = Animatable(Color.Black)
    val presence = FloatAnimatable(0f)

    // live container-transform coverage bound by containerTransformTarget while a shared-bounds morph runs
    private var morphActive by mutableStateOf<(() -> Boolean)?>(null)
    private var morphCoverage by mutableStateOf<MutableFloatState?>(null)

    internal fun bindMorph(active: () -> Boolean, coverage: MutableFloatState) {
        morphActive = active
        morphCoverage = coverage
    }

    internal fun unbindMorph(coverage: MutableFloatState) {
        if (morphCoverage === coverage) {
            morphActive = null
            morphCoverage = null
        }
    }

    fun currentHue(): Color =
        if (!animating) reported.value ?: Color.Black else hue.value

    fun currentPresence(): Float =
        if (!animating) if (reported.value != null) 1f else 0f else presence.value

    // returns live morph coverage in 0..1 while this entry's shared-bounds morph is actively running, or NaN otherwise
    fun activeMorphWeight(): Float {
        if (!AppMotion.enabled || LookTheme.flickerMotion) return Float.NaN
        val active = morphActive ?: return Float.NaN
        if (!active()) return Float.NaN
        val raw = morphCoverage?.floatValue ?: Float.NaN
        if (!raw.isNaN()) return raw.coerceIn(0f, 1f)
        return if (transition.currentState == EnterExitState.PreEnter) 0f else 1f
    }

    fun resolvedScrim(baseColor: Color): Color {
        val p = currentPresence().coerceIn(0f, 1f)
        return when {
            p <= 0f -> baseColor
            p >= 1f -> currentHue()
            else -> lerp(baseColor, currentHue(), p)
        }
    }
}

val LocalDetailAccentState = staticCompositionLocalOf { DetailAccentState() }

internal val LocalDetailAccentEntry = staticCompositionLocalOf<DetailAccentEntry?> { null }

@Composable
internal fun DetailAccentHost(
    entry: NavBackStackEntry,
    scope: AnimatedContentScope,
    content: @Composable () -> Unit,
) {
    val state = LocalDetailAccentState.current
    val reported = remember(entry.id) { mutableStateOf<Color?>(null) }
    val weightState = scope.transition.animateFloat(
        transitionSpec = {
            when {
                !AppMotion.enabled -> snap()
                LookTheme.flickerMotion -> tween(DetailAccentFlickerMs, easing = FlickerEasing)
                else -> MochyMotion.NavFade
            }
        },
        label = "detailAccentWeight",
    ) { transitionState ->
        if (transitionState == EnterExitState.Visible) 1f else 0f
    }
    val entryAccent = remember(entry.id, weightState) {
        DetailAccentEntry(reported, weightState, scope.transition).apply {
            visibleOrder = state.nextVisibleOrder()
        }
    }
    LaunchedEffect(state, entryAccent) {
        snapshotFlow { entryAccent.transition.targetState }.collect { target ->
            if (target == EnterExitState.Visible) {
                entryAccent.visibleOrder = state.nextVisibleOrder()
            }
        }
    }

    DisposableEffect(state, entryAccent) {
        state.register(entryAccent)
        onDispose { state.unregister(entryAccent) }
    }

    LaunchedEffect(entryAccent) {
        var first = true
        snapshotFlow { reported.value }.collectLatest { target ->
            if (first) {
                first = false
                if (target != null) {
                    entryAccent.hue.snapTo(target)
                    entryAccent.presence.snapTo(1f)
                } else {
                    entryAccent.presence.snapTo(0f)
                }
                entryAccent.animating = true
                return@collectLatest
            }
            if (target != null) {
                if (entryAccent.presence.value <= 0.001f) {
                    entryAccent.hue.snapTo(target)
                    entryAccent.presence.animateTo(1f, tween(DetailAccentAsyncFadeMs))
                } else {
                    coroutineScope {
                        launch { entryAccent.hue.animateTo(target, tween(DetailAccentAsyncFadeMs)) }
                        launch { entryAccent.presence.animateTo(1f, tween(DetailAccentAsyncFadeMs)) }
                    }
                }
            } else {
                entryAccent.presence.animateTo(0f, tween(DetailAccentAsyncFadeMs))
            }
        }
    }

    CompositionLocalProvider(
        LocalDetailAccentColor provides reported,
        LocalDetailAccentEntry provides entryAccent,
        content = content,
    )
}
