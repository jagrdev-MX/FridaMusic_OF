// RecapTimeline.kt

package com.mochyy.mochymusic.ui.screens.recap

import android.util.SparseArray
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.roundToInt

private val RecapCornerShapeCache = SparseArray<RoundedCornerShape>()

/** corner shapes in half-pixel steps, so a radius that morphs every frame allocates nothing */
internal fun cachedRecapCornerShape(radiusPx: Float): RoundedCornerShape {
    val key = (radiusPx.coerceAtLeast(0f) * 2f).roundToInt()
    return RecapCornerShapeCache.get(key)
        ?: RoundedCornerShape(key / 2f).also { RecapCornerShapeCache.put(key, it) }
}

// ---------------------------------------------------------------------------------------------
// curves

/** quick off the mark, a long silky settle */
internal val AppleSmooth: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/** for things that travel from one place to another */
internal val AppleEaseInOut: Easing = CubicBezierEasing(0.42f, 0.0f, 0.18f, 1.0f)

/** leaving: starts slow, then goes */
internal val AppleExit: Easing = CubicBezierEasing(0.32f, 0.0f, 0.67f, 0.0f)

/** [t]'s place inside [start]..[end], as 0..1 */
internal fun seg(t: Float, start: Float, end: Float): Float {
    if (end <= start) return if (t >= end) 1f else 0f
    return ((t - start) / (end - start)).coerceIn(0f, 1f)
}

internal fun smoothSeg(t: Float, start: Float, end: Float): Float = AppleSmooth.transform(seg(t, start, end))

internal fun morphSeg(t: Float, start: Float, end: Float): Float = AppleEaseInOut.transform(seg(t, start, end))

internal fun exitSeg(t: Float, start: Float, end: Float): Float = AppleExit.transform(seg(t, start, end))

/** [this] curve over [length] seconds from [start], for the grey pages that are timed in seconds */
internal fun Easing.over(seconds: Float, start: Float, length: Float): Float = transform(seg(seconds, start, start + length))

/** smoothstep without a kink at either end */
internal fun smootherStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * x * (x * (x * 6f - 15f) + 10f)
}

// ---------------------------------------------------------------------------------------------
// chapters

internal enum class RecapChapter(
    val durationSec: Float,
    // where a tap glides to before it moves on to the next chapter, so no reveal gets skipped
    val beats: FloatArray,
    // the grey opening: the dark page with the giant words, before the colour comes in
    val grey: Boolean = false,
) {
    HELLO(3.4f, FloatArray(0), grey = true),
    JOURNEY(7.2f, FloatArray(0), grey = true),
    MONTH(5.6f, FloatArray(0), grey = true),
    WEEKDAY(7.2f, FloatArray(0), grey = true),
    MONTH_MINUTES(10.2f, floatArrayOf(0.28f, 0.66f)),
    TOP_ARTIST(12.6f, floatArrayOf(0.30f, 0.54f, 0.72f)),
    TOP_ARTISTS_LIST(6.5f, FloatArray(0)),
    TOP_SONG(10.0f, floatArrayOf(0.40f, 0.75f)),
    TOP_GENRE(9.6f, floatArrayOf(0.44f, 0.84f)),
    TOP_GENRES_LIST(6.5f, FloatArray(0)),
    RECEIPT(14.0f, FloatArray(0)),
    END(4.8f, FloatArray(0)),
    ;

    /** true when this chapter's last frame is [next]'s first, so moving on needs no transition at all */
    fun flowsInto(next: RecapChapter): Boolean = when {
        grey -> next.grey || next == MONTH_MINUTES
        this == MONTH_MINUTES -> next == TOP_ARTIST
        this == TOP_SONG -> next == TOP_GENRE
        else -> false
    }
}

@Immutable
internal data class RecapBundle(
    val story: RecapStoryData,
    val heroArtistFirstPlay: LocalDate?,
    val genres: List<GenreShare>,
    /** covers from the top genre's artists, topped up with the top songs so the collage is always full */
    val topGenreCovers: List<String?>,
    val monthlyPalette: MonthlyFluidPalette,
    val artistPalette: MonthlyFluidPalette,
    val songPalette: MonthlyFluidPalette,
    val genrePalette: MonthlyFluidPalette,
    val receiptPalette: MonthlyFluidPalette,
) {
    val chapters: List<RecapChapter> = buildList {
        add(RecapChapter.HELLO)
        add(RecapChapter.JOURNEY)
        add(RecapChapter.MONTH)
        add(RecapChapter.WEEKDAY)
        add(RecapChapter.MONTH_MINUTES)
        if (story.heroArtist != null) {
            add(RecapChapter.TOP_ARTIST)
            if (story.artists.size > 1) add(RecapChapter.TOP_ARTISTS_LIST)
        }
        if (story.heroSong != null) add(RecapChapter.TOP_SONG)
        if (genres.isNotEmpty()) {
            add(RecapChapter.TOP_GENRE)
            if (genres.size > 1) add(RecapChapter.TOP_GENRES_LIST)
        }
        add(RecapChapter.RECEIPT)
        add(RecapChapter.END)
    }

    fun paletteFor(chapter: RecapChapter): MonthlyFluidPalette = when (chapter) {
        RecapChapter.TOP_ARTIST, RecapChapter.TOP_ARTISTS_LIST -> artistPalette
        RecapChapter.TOP_SONG -> songPalette
        RecapChapter.TOP_GENRE, RecapChapter.TOP_GENRES_LIST -> genrePalette
        RecapChapter.RECEIPT -> receiptPalette
        else -> monthlyPalette
    }

    /** chapters that flow into the next lean into its palette across the hand-off */
    fun livePaletteAt(chapter: RecapChapter, progress: Float): MonthlyFluidPalette = when (chapter) {
        RecapChapter.MONTH_MINUTES -> {
            if (story.heroArtist == null) monthlyPalette
            else lerp(monthlyPalette, artistPalette, morphSeg(progress, 0.72f, 1.0f) * 0.65f)
        }
        RecapChapter.TOP_ARTIST -> {
            val introBlend = 1f - morphSeg(progress, 0.0f, 0.16f)
            lerp(artistPalette, monthlyPalette, introBlend * 0.35f)
        }
        RecapChapter.TOP_SONG -> {
            if (genres.isEmpty()) songPalette
            else lerp(songPalette, genrePalette, morphSeg(progress, 0.78f, 1.0f) * 0.65f)
        }
        RecapChapter.TOP_GENRE -> {
            val introBlend = 1f - morphSeg(progress, 0.0f, 0.16f)
            lerp(genrePalette, songPalette, introBlend * 0.35f)
        }
        else -> paletteFor(chapter)
    }
}

// ---------------------------------------------------------------------------------------------
// the clock

@Stable
internal class RecapTimeline(initialChapters: List<RecapChapter>) {
    var chapters by mutableStateOf(initialChapters)

    var currentIndex by mutableIntStateOf(0)
        private set

    /** 0..1 through the chapter on screen */
    var progress by mutableFloatStateOf(0f)

    /** where a tap asked [progress] to glide to, or -1 */
    var fastForwardTarget by mutableFloatStateOf(-1f)
        private set

    /** the chapter on its way out, kept on screen while the next one comes in; null when nothing is moving */
    var outgoingChapter by mutableStateOf<RecapChapter?>(null)
        private set
    var outgoingProgress by mutableFloatStateOf(1f)
        private set

    /** +1 forward, -1 back */
    var transitionDirection by mutableIntStateOf(1)
        private set

    /** 0 = the transition just started, 1 = settled */
    var transitionT by mutableFloatStateOf(1f)
        private set

    var isPaused by mutableStateOf(false)
    var isShareOpen by mutableStateOf(false)
    var isHintOpen by mutableStateOf(false)
    var isReceiptInteracting by mutableStateOf(false)
    var finished by mutableStateOf(false)

    /** the liquid backdrop's own clock; it slows down while paused instead of stopping dead */
    var fluidSeconds by mutableFloatStateOf(0f)

    val currentChapter: RecapChapter
        get() = chapters.getOrElse(currentIndex) { chapters.first() }

    val isTransitioning: Boolean
        get() = outgoingChapter != null && transitionT < 1f

    val effectivelyPaused: Boolean
        get() = isPaused || isShareOpen || isHintOpen

    /** the genres usually arrive a moment after the story opens; the chapter on screen stays put */
    fun syncChapters(updated: List<RecapChapter>) {
        if (updated == chapters) return
        val active = currentChapter
        chapters = updated
        val mapped = updated.indexOf(active)
        if (mapped >= 0) currentIndex = mapped
    }

    fun step(dtSec: Float) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        fluidSeconds += dt * if (effectivelyPaused) 0.32f else 1.0f

        if (outgoingChapter != null && transitionT < 1f) {
            transitionT = (transitionT + dt / TransitionDurationSec).coerceAtMost(1f)
            if (transitionT >= 1f) outgoingChapter = null
        }

        if (effectivelyPaused || finished) return

        val chapter = currentChapter
        val ff = fastForwardTarget
        if (ff > 0f) {
            val remaining = ff - progress
            val stepBy = maxOf(remaining * (1f - exp(-11f * dt)), dt * 0.55f)
            progress = (progress + stepBy).coerceAtMost(ff)
            if (progress >= ff - 0.002f) {
                progress = ff
                fastForwardTarget = -1f
            }
            return
        }

        // once someone scrolls the receipt it's theirs to read; a tap moves on
        if (chapter == RecapChapter.RECEIPT && isReceiptInteracting) return

        progress += dt / chapter.durationSec
        if (progress >= 1f) {
            if (currentIndex < chapters.lastIndex) {
                goToChapter(currentIndex + 1, direction = 1)
            } else {
                // the last page waits for a tap to finish
                progress = 1f
            }
        }
    }

    /** a tap: glide to the next beat if there's one ahead, else on to the next chapter, else finish */
    fun tapNext(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        val chapter = currentChapter
        val next = chapters.getOrNull(currentIndex + 1)
        val beat = chapter.beats.firstOrNull { it > progress + 0.06f }
            // a chapter that flows into the next plays its last moments quickly instead of cutting them
            ?: if (next != null && chapter.flowsInto(next) && progress < 1f) 1f else null
        if (beat != null) {
            fastForwardTarget = beat
            return true
        }
        fastForwardTarget = -1f
        if (next != null) {
            goToChapter(currentIndex + 1, direction = 1)
            return true
        }
        finished = true
        return true
    }

    /** a tap on the left edge: back to this chapter's start, or the one before when already there */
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
        val from = currentChapter
        val fromProgress = progress.coerceIn(0f, 1f)
        val index = targetIndex.coerceIn(0, chapters.lastIndex)
        val to = chapters[index]
        if (direction > 0 && fromProgress >= 1f && from.flowsInto(to)) {
            // the next chapter starts on exactly this frame, so there's nothing to blend
            outgoingChapter = null
            transitionT = 1f
        } else {
            outgoingChapter = from
            outgoingProgress = fromProgress
            transitionDirection = direction
            transitionT = 0f
        }
        currentIndex = index
        progress = 0f
        isReceiptInteracting = false
    }

    companion object {
        private const val TransitionDurationSec = 0.68f
    }
}
