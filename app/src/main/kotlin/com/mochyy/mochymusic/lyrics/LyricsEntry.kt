// LyricsEntry.kt

package com.mochyy.mochymusic.lyrics

import kotlinx.coroutines.flow.MutableStateFlow

data class WordTimestamp(
    val text: String,
    val startTime: Double,
    val endTime: Double
)

// one reading positioned over the characters it belongs to, start inclusive and end exclusive as indices into the line's own text, which lets the renderer put the reading above its word instead of dumping the whole line's romanisation underneath as one run on string
data class RubyToken(
    val start: Int,
    val end: Int,
    val text: String,
)

data class LyricsEntry(
    val time: Long,
    val text: String,
    val words: List<WordTimestamp>? = null,
    val romanizedTextFlow: MutableStateFlow<String?> = MutableStateFlow(null),
    /** Per-word readings drawn above the line. Null when this script isn't romanised as ruby. */
    val rubyFlow: MutableStateFlow<List<RubyToken>?> = MutableStateFlow(null),
    val translatedTextFlow: MutableStateFlow<String?> = MutableStateFlow(null),
    /** The timed pieces of [romanizedTextFlow], when the line has word timing: the romanised line sung word by word like the original. */
    val romanizedWordsFlow: MutableStateFlow<List<WordTimestamp>?> = MutableStateFlow(null),
    val agent: String? = null,
    val isBackground: Boolean = false,
    // the timed pieces exactly as the source sent them when they were syllables the parser merged into whole words, null when the words already are those pieces, the main lyrics style sweeps along the line's own text and wants these
    val syllables: List<WordTimestamp>? = null,
) : Comparable<LyricsEntry> {
    override fun compareTo(other: LyricsEntry): Int = (time - other.time).toInt()

    companion object {
        val HEAD_LYRICS_ENTRY = LyricsEntry(0L, "")
    }
}
