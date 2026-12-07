package com.mochyy.mochymusic.lyrics

import com.mochyy.mochymusic.ui.player.parseLyricsCredit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnisonLyricsProviderTest {

    @Test
    fun `credit tags from a lyrics pack round-trip song and submitter links and stay invisible to parsers`() {
        val stored = "[unison:Ugr4KKK_SqY|abc123|boidu]\n[00:01.00]こんにちは世界\n[00:04.00]また明日"

        val credit = parseLyricsCredit(stored)!!
        assertEquals("https://unison.betterlyrics.org/song/Ugr4KKK_SqY", credit.songUrl)
        assertEquals("boidu", credit.submitterName)
        assertEquals("https://unison.betterlyrics.org/curator/abc123", credit.submitterUrl)

        val parsed = LyricsUtils.parseLyrics(stored)
        assertEquals(listOf("こんにちは世界", "また明日"), parsed.map { it.text })
        assertEquals(LyricsUtils.SyncKind.LINE, LyricsUtils.syncKind(stored))
        // the ascii credit tag must never pull a japanese song toward latin script
        assertEquals(LyricsUtils.Script.KANA, LyricsUtils.lyricsScript(stored))
    }

    @Test
    fun `plain pack lyrics keep credit tags out of displayed lines`() {
        val stored = "[unison:Ugr4KKK_SqY|k1|boidu]\nFirst line\nSecond line"

        assertEquals(listOf("First line", "Second line"), LyricsUtils.parsePlainLyrics(stored).map { it.text })
        assertEquals(LyricsUtils.SyncKind.PLAIN, LyricsUtils.syncKind(stored))
        assertEquals("boidu", parseLyricsCredit(stored)?.submitterName)
        assertNull(parseLyricsCredit("[00:01.00]No credit here"))
    }
}
