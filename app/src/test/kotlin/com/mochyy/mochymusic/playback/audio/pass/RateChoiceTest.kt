package com.mochyy.mochymusic.playback.audio.pass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** when a dac can't take a song's rate, native mode picks the gentlest conversion it has */
class RateChoiceTest {

    @Test
    fun `a 352_8 khz song on a 192 khz dac halves to 176_4`() {
        assertEquals(176_400, RateChoice.nearest(352_800, listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)) { true })
    }

    @Test
    fun `the same family wins over a closer rate from the other one`() {
        assertEquals(88_200, RateChoice.nearest(44_100, listOf(48_000, 88_200)) { true })
    }

    @Test
    fun `a step up of at most double comes before going down`() {
        assertEquals(192_000, RateChoice.nearest(96_000, listOf(48_000, 192_000)) { true })
        assertEquals(48_000, RateChoice.nearest(96_000, listOf(48_000, 384_000)) { true })
    }

    @Test
    fun `the other family is the last resort`() {
        assertEquals(48_000, RateChoice.nearest(44_100, listOf(48_000, 96_000)) { true })
    }

    @Test
    fun `rates the filter can't reach are skipped, and nothing left means no route`() {
        assertEquals(88_200, RateChoice.nearest(176_400, listOf(96_000, 88_200)) { it != 96_000 })
        assertNull(RateChoice.nearest(44_100, listOf(48_000)) { false })
    }

    @Test
    fun `the song's own rate is never a candidate`() {
        assertEquals(listOf(88_200), RateChoice.candidates(44_100, listOf(44_100, 88_200)))
    }
}
