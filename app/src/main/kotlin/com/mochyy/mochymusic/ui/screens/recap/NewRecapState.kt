// NewRecapState.kt
//
// Apple-curved animation math, chapter definitions, and the continuous timeline state for the
// redesigned monthly recap. Every animation is a pure function of chapter progress (0..1) and a
// continuous clock, so:
//   - double-tap pause freezes cleanly on any sub-millisecond mid-morph frame
//   - tap-to-next smoothly accelerates/glides to the next beat without popping
//   - offscreen video export can drive the exact same scenes deterministically at 30/60fps.

package com.mochyy.mochymusic.ui.screens.recap

import android.util.SparseArray
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import kotlin.math.roundToInt

private val RecapCornerShapeCache = SparseArray<RoundedCornerShape>()

/** Quantized corner shape cache so 120fps radius morphs allocate zero objects per frame. */
internal fun cachedRecapCornerShape(radiusPx: Float): RoundedCornerShape {
    val key = (radiusPx.coerceAtLeast(0f) * 2f).roundToInt()
    return RecapCornerShapeCache.get(key)
        ?: RoundedCornerShape(key / 2f).also { RecapCornerShapeCache.put(key, it) }
}

// ---------------------------------------------------------------------------------------------
// Apple-inspired motion curves & smooth helpers

/** Signature iOS deceleration: brisk launch with an ultra-silky tail settle. */
internal val AppleSmooth: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/** Editorial fluid morph curve for shared-element transitions. */
internal val AppleEaseInOut: Easing = CubicBezierEasing(0.42f, 0.0f, 0.18f, 1.0f)

/** Graceful departure acceleration without abrupt clipping. */
internal val AppleExit: Easing = CubicBezierEasing(0.32f, 0.0f, 0.67f, 0.0f)

/** Tactile zero-wobble fluid spring (matching Player Editor zoom-out feel). */
internal val AppleFluidSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 215f)

/** Soft spring for cards & sheets rising into place. */
internal val AppleSheetSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 260f)

/** Normalized 0..1 sub-window within [start, end]. */
internal fun seg(t: Float, start: Float, end: Float): Float {
    if (end <= start) return if (t >= end) 1f else 0f
    return ((t - start) / (end - start)).coerceIn(0f, 1f)
}

/** Apple-decelerated 0..1 sub-window. */
internal fun smoothSeg(t: Float, start: Float, end: Float): Float = AppleSmooth.transform(seg(t, start, end))

/** Apple-morphed ease-in-out 0..1 sub-window. */
internal fun morphSeg(t: Float, start: Float, end: Float): Float = AppleEaseInOut.transform(seg(t, start, end))

/** Apple exit 0..1 sub-window. */
internal fun exitSeg(t: Float, start: Float, end: Float): Float = AppleExit.transform(seg(t, start, end))

/** C2-continuous quintic smoothstep (zero acceleration discontinuities). */
internal fun smootherStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * x * (x * (x * 6f - 15f) + 10f)
}

// ---------------------------------------------------------------------------------------------
// Chapters & enriched data bundle

internal enum class NewRecapChapter(
    val durationSec: Float,
    /**
     * Beat landmarks inside a multi-beat chapter. Single-tap fast-forwards smoothly to the next
     * landmark before advancing to the following chapter, so tapping feels responsive without
     * skipping key reveals.
     */
    val beatLandmarks: FloatArray,
) {
    MONTH_MINUTES(7.8f, floatArrayOf(0.44f, 0.82f)),
    TOP_ARTIST(12.2f, floatArrayOf(0.30f, 0.56f, 0.80f)),
    TOP_ARTISTS_LIST(6.0f, FloatArray(0)),
    TOP_SONG(7.6f, floatArrayOf(0.52f)),
    TOP_GENRE(8.0f, floatArrayOf(0.40f, 0.68f)),
    TOP_GENRES_LIST(6.0f, FloatArray(0)),
    RECEIPT(14.0f, FloatArray(0)),
}

@Immutable
internal data class NewRecapBundle(
    val story: RecapStoryData,
    val heroArtistFirstPlay: LocalDate?,
    val genres: List<GenreShare>,
    /** Songs belonging to artists of the top genre (or fallback to top songs for visual fullness). */
    val topGenreCovers: List<String?>,
    val monthlyPalette: MonthlyFluidPalette,
    val artistPalette: MonthlyFluidPalette,
    val songPalette: MonthlyFluidPalette,
    val genrePalette: MonthlyFluidPalette,
    val receiptPalette: MonthlyFluidPalette,
) {
    val chapters: List<NewRecapChapter> = buildList {
        add(NewRecapChapter.MONTH_MINUTES)
        if (story.heroArtist != null) {
            add(NewRecapChapter.TOP_ARTIST)
            if (story.artists.size > 1) add(NewRecapChapter.TOP_ARTISTS_LIST)
        }
        if (story.heroSong != null) {
            add(NewRecapChapter.TOP_SONG)
        }
        if (genres.isNotEmpty()) {
            add(NewRecapChapter.TOP_GENRE)
            if (genres.size > 1) add(NewRecapChapter.TOP_GENRES_LIST)
        }
        add(NewRecapChapter.RECEIPT)
    }

    fun paletteFor(chapter: NewRecapChapter): MonthlyFluidPalette = when (chapter) {
        NewRecapChapter.MONTH_MINUTES -> monthlyPalette
        NewRecapChapter.TOP_ARTIST, NewRecapChapter.TOP_ARTISTS_LIST -> artistPalette
        NewRecapChapter.TOP_SONG -> songPalette
        NewRecapChapter.TOP_GENRE, NewRecapChapter.TOP_GENRES_LIST -> genrePalette
        NewRecapChapter.RECEIPT -> receiptPalette
    }

    /** Subtle palette shift inside multi-beat chapters (e.g. Month -> Artist hint at end of Chapter 0). */
    fun livePaletteAt(chapter: NewRecapChapter, progress: Float): MonthlyFluidPalette = when (chapter) {
        NewRecapChapter.MONTH_MINUTES -> {
            val blend = morphSeg(progress, 0.72f, 1.0f)
            lerp(monthlyPalette, artistPalette, blend * 0.65f)
        }
        NewRecapChapter.TOP_ARTIST -> {
            val introBlend = 1f - morphSeg(progress, 0.0f, 0.16f)
            lerp(artistPalette, monthlyPalette, introBlend * 0.35f)
        }
        else -> paletteFor(chapter)
    }
}

// ---------------------------------------------------------------------------------------------
// Live timeline controller

@Stable
internal class NewRecapTimeline(initialChapters: List<NewRecapChapter>) {
    var chapters by mutableStateOf(initialChapters)

    var currentIndex by mutableIntStateOf(0)
        private set

    /** Continuous 0..1 progress inside the active chapter. */
    var progress by mutableFloatStateOf(0f)

    /** Smoothly animates [progress] toward a beat landmark when the user taps mid-chapter. */
    var fastForwardTarget by mutableFloatStateOf(-1f)
        private set

    /** Outgoing chapter kept mounted during a smooth Apple slide/morph transition (never instant pop!). */
    var outgoingChapter by mutableStateOf<NewRecapChapter?>(null)
        private set
    var outgoingProgress by mutableFloatStateOf(1f)
        private set
    var transitionDirection by mutableIntStateOf(1) // +1 forward, -1 backward
        private set
    var transitionT by mutableFloatStateOf(1f) // 0 = start of transition, 1 = settled
        private set

    var isPaused by mutableStateOf(false)
    var isShareOpen by mutableStateOf(false)
    var isHintOpen by mutableStateOf(false)
    var isReceiptInteracting by mutableStateOf(false)
    var finished by mutableStateOf(false)

    /** Continuous running fluid-shader seconds (slows smoothly when paused, never jumps). */
    var fluidSeconds by mutableFloatStateOf(0f)

    val currentChapter: NewRecapChapter
        get() = chapters.getOrElse(currentIndex) { chapters.first() }

    val isTransitioning: Boolean
        get() = outgoingChapter != null && transitionT < 1f

    val effectivelyPaused: Boolean
        get() = isPaused || isShareOpen || isHintOpen

    /** Updates chapters if genres finish loading shortly after launch without disrupting active index. */
    fun syncChapters(updated: List<NewRecapChapter>) {
        if (updated == chapters) return
        val active = currentChapter
        chapters = updated
        val mapped = updated.indexOf(active)
        if (mapped >= 0) currentIndex = mapped
    }

    /** Steps timeline by [dtSec] on every animation frame. */
    fun step(dtSec: Float) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        // Liquid backdrop always stays gently alive even while paused/sharing (at calm 32% speed)
        val fluidRate = if (effectivelyPaused) 0.32f else 1.0f
        fluidSeconds += dt * fluidRate

        // Chapter-to-chapter Apple morph transition runs smoothly to completion
        if (outgoingChapter != null && transitionT < 1f) {
            transitionT = (transitionT + dt / TransitionDurationSec).coerceAtMost(1f)
            if (transitionT >= 1f) {
                outgoingChapter = null
            }
        }

        if (effectivelyPaused || finished) return

        val chapter = currentChapter
        val ff = fastForwardTarget
        if (ff > 0f) {
            // Silky rapid glide toward the requested beat landmark
            val remaining = ff - progress
            val step = maxOf(remaining * (1f - kotlin.math.exp(-11f * dt)), dt * 0.55f)
            progress = (progress + step).coerceAtMost(ff)
            if (progress >= ff - 0.002f) {
                progress = ff
                fastForwardTarget = -1f
            }
            return
        }

        // On the receipt, give the user full control once they start scrolling it
        if (chapter == NewRecapChapter.RECEIPT && isReceiptInteracting) return

        progress += dt / chapter.durationSec
        if (progress >= 1f) {
            if (currentIndex < chapters.lastIndex) {
                goToChapter(currentIndex + 1, direction = 1)
            } else {
                progress = 1f
                // Hold peacefully on the receipt until the user taps / swipes down to exit
                if (chapter != NewRecapChapter.RECEIPT) finished = true
            }
        }
    }

    /**
     * "Tap to force next":
     * Smoothly glides to the next beat landmark if one lies ahead in the current chapter,
     * otherwise transitions gracefully to the next chapter (or finishes on the last one).
     */
    fun tapNext(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        val chapter = currentChapter
        val nextBeat = chapter.beatLandmarks.firstOrNull { it > progress + 0.06f }
        if (nextBeat != null) {
            fastForwardTarget = nextBeat
            return true
        }
        fastForwardTarget = -1f
        if (currentIndex < chapters.lastIndex) {
            goToChapter(currentIndex + 1, direction = 1)
            return true
        }
        finished = true
        return true
    }

    /** Far-left tap steps smoothly back to the previous chapter or restarts current chapter. */
    fun tapPrevious(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        fastForwardTarget = -1f
        if (progress > 0.16f) {
            goToChapter(currentIndex, direction = -1)
            return true
        }
        if (currentIndex > 0) {
            goToChapter(currentIndex - 1, direction = -1)
            return true
        }
        progress = 0f
        return true
    }

    fun togglePause(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = !isPaused
        return isPaused
    }

    private fun goToChapter(targetIndex: Int, direction: Int) {
        outgoingChapter = currentChapter
        outgoingProgress = progress.coerceIn(0f, 1f)
        transitionDirection = direction
        transitionT = 0f
        currentIndex = targetIndex.coerceIn(0, chapters.lastIndex)
        progress = 0f
        isReceiptInteracting = false
    }

    companion object {
        private const val TransitionDurationSec = 0.68f
    }
}
