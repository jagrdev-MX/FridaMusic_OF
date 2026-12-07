// RateChoice.kt

package com.mochyy.mochymusic.playback.audio.pass

/** the rate a dac runs at when it can't take a song's own: mochy's filter converts to it, so the song still skips android's mixer */
internal object RateChoice {

    /** what a dac whose rates aren't listed is tried at, highest first */
    val Standard = listOf(768_000, 705_600, 384_000, 352_800, 192_000, 176_400, 96_000, 88_200, 48_000, 44_100)

    /** 44.1 khz and its multiples are one family, 48 khz and its multiples the other; within a family the conversion is a simple ratio */
    fun family(rate: Int): Int = if (rate % 11_025 == 0) 44_100 else 48_000

    /** every other rate on offer, best first: the same family before the other, a step up of at most double, then the nearest below, then the rest above */
    fun candidates(rate: Int, offered: Collection<Int>): List<Int> {
        val pool = offered.filter { it > 0 && it != rate }.distinct()
        fun ordered(list: List<Int>): List<Int> {
            val up = list.filter { it > rate }.sorted()
            val close = up.filter { it <= rate * 2 }
            return close + list.filter { it < rate }.sortedDescending() + (up - close.toSet())
        }
        return ordered(pool.filter { family(it) == family(rate) }) + ordered(pool.filter { family(it) != family(rate) })
    }

    /** the first rate on offer mochy can convert this song to, or null */
    fun nearest(rate: Int, offered: Collection<Int>, convertible: (Int) -> Boolean): Int? =
        candidates(rate, offered).firstOrNull(convertible)
}
