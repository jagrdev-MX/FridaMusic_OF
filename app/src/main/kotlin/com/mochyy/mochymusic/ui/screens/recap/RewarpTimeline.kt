// the yearly story's pages and its one clock: seconds that run straight through every page, so one leaving and the next arriving never cut

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

// the pages of the year in order; beats are local seconds a tap glides to, the first one is where the page has settled
internal enum class RewarpChapter(val durationSec: Float, val beats: FloatArray) {
    INTRO(13.2f, floatArrayOf(1.4f, 6.8f, 10.8f)),
    SMALL_PART(4.6f, floatArrayOf(1.5f)),
    MINUTES(10.2f, floatArrayOf(1.6f, 4.4f, 7.2f)),
    ARTIST(10.0f, floatArrayOf(1.4f, 6.6f)),
    ARTIST_LIST(6.4f, floatArrayOf(2.0f)),
    STREAK(6.0f, floatArrayOf(1.8f)),
    SONGS(7.6f, floatArrayOf(1.6f, 5.0f)),
    TOP_SONG(7.4f, floatArrayOf(1.9f)),
    ALBUM_INTRO(5.4f, floatArrayOf(2.2f)),
    TOP_ALBUM(7.2f, floatArrayOf(2.0f)),
    GENRE(9.0f, floatArrayOf(1.6f, 6.2f)),
    OUTRO(6.0f, floatArrayOf(1.9f)),
}

// a page is put together this long before it starts, so its first frame is ready when it's needed
internal const val RewarpLeadSec = 1.0f

// and keeps drawing this long after it ends, which is where its exit plays over the next page
internal const val RewarpTailSec = 1.8f

@Stable
internal class RewarpTimeline(initialChapters: List<RewarpChapter>) {
    var chapters by mutableStateOf(initialChapters)
        private set

    private var starts = startsOf(initialChapters)

    // where the story is, in seconds from the first page
    var storySeconds by mutableFloatStateOf(0f)
        private set

    var isPaused by mutableStateOf(false)
    var isShareOpen by mutableStateOf(false)
    var isHintOpen by mutableStateOf(false)
    var finished by mutableStateOf(false)

    private var glideFrom = 0f
    private var glideTo = 0f
    private var glideElapsed = 0f
    private var glideLength = 0f

    val effectivelyPaused: Boolean
        get() = isPaused || isShareOpen || isHintOpen

    val totalSeconds: Float
        get() = starts[starts.lastIndex] + chapters.last().durationSec

    fun startOf(index: Int): Float = starts.getOrElse(index) { 0f }

    // every page's start, shared rather than copied so the backdrop can read it each frame; never written to from outside
    val chapterStarts: FloatArray
        get() = starts

    fun indexAt(seconds: Float): Int {
        var found = 0
        for (i in starts.indices) if (seconds >= starts[i]) found = i
        return found
    }

    val currentIndex: Int
        get() = indexAt(storySeconds)

    val currentChapter: RewarpChapter
        get() = chapters[currentIndex]

    // how far the page on screen is, for its bar along the top
    fun progressOf(index: Int): Float {
        val chapter = chapters.getOrNull(index) ?: return 0f
        return ((storySeconds - startOf(index)) / chapter.durationSec).coerceIn(0f, 1f)
    }

    // the pages being drawn right now, packed as first * 32 + last so a derived read doesn't allocate a list
    fun mountedRange(): Int {
        val t = storySeconds
        var first = -1
        var last = -1
        for (i in chapters.indices) {
            val start = starts[i]
            if (t >= start - RewarpLeadSec && t <= start + chapters[i].durationSec + RewarpTailSec) {
                if (first < 0) first = i
                last = i
            }
        }
        if (first < 0) {
            first = currentIndex
            last = first
        }
        return first * 32 + last
    }

    // a late page (genres that arrived after the story opened) slots in without moving the page on screen
    fun syncChapters(updated: List<RewarpChapter>) {
        if (updated == chapters || updated.isEmpty()) return
        val index = currentIndex
        val active = chapters[index]
        val local = storySeconds - starts[index]
        chapters = updated
        starts = startsOf(updated)
        val mapped = updated.indexOf(active)
        storySeconds = if (mapped >= 0) starts[mapped] + local else storySeconds.coerceAtMost(totalSeconds)
        glideLength = 0f
    }

    fun step(dtSec: Float) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        if (glideLength > 0f) {
            glideElapsed += dt
            val f = (glideElapsed / glideLength).coerceAtMost(1f)
            storySeconds = lerpF(glideFrom, glideTo, AppleEaseInOut.transform(f))
            if (f >= 1f) glideLength = 0f
            return
        }
        if (effectivelyPaused || finished) return
        storySeconds = (storySeconds + dt).coerceAtMost(totalSeconds)
    }

    // plays on quickly to the next beat, through the exit and the next entrance; past the last one the story ends
    fun tapNext(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        val from = if (glideLength > 0f) glideTo else storySeconds
        val next = nextAnchor(from)
        if (next == null) {
            finished = true
            return true
        }
        glide(next)
        return true
    }

    // rewinds to where this page settled, or to the page before when it only just settled
    fun tapPrevious(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = false
        val from = if (glideLength > 0f) glideTo else storySeconds
        val index = indexAt(from)
        val settled = starts[index] + chapters[index].beats.first()
        val target = when {
            from > settled + 0.7f -> settled
            index > 0 -> starts[index - 1] + chapters[index - 1].beats.first()
            else -> 0f
        }
        glide(target)
        return true
    }

    fun togglePause(): Boolean {
        if (isShareOpen || isHintOpen) return false
        isPaused = !isPaused
        return isPaused
    }

    private fun nextAnchor(after: Float): Float? {
        for (i in chapters.indices) {
            for (beat in chapters[i].beats) {
                val at = starts[i] + beat
                if (at > after + 0.05f) return at
            }
        }
        return null
    }

    // a short eased run of the clock itself, so whatever happens on the way plays instead of being skipped
    private fun glide(target: Float) {
        glideFrom = storySeconds
        glideTo = target
        glideElapsed = 0f
        glideLength = (0.45f + 0.06f * abs(target - storySeconds)).coerceIn(0.5f, 1.1f)
    }

    private companion object {
        fun startsOf(chapters: List<RewarpChapter>): FloatArray {
            val out = FloatArray(chapters.size.coerceAtLeast(1))
            var at = 0f
            for (i in chapters.indices) {
                out[i] = at
                at += chapters[i].durationSec
            }
            return out
        }
    }
}
