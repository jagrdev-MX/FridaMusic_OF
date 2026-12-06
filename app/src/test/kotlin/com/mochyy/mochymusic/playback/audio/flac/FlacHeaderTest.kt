package com.mochyy.mochymusic.playback.audio.flac

import androidx.media3.common.C
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** the three shapes containers hand a flac header over in all come out as the "fLaC" header libflac reads */
class FlacHeaderTest {

    // streaminfo for 24-bit stereo at 96 khz, blocks of 4096
    private val streamInfo = ByteArray(34).also { b ->
        b[0] = 0x10; b[1] = 0x00; b[2] = 0x10; b[3] = 0x00
        val rate = 96_000
        val channels = 2
        val bits = 24
        b[10] = (rate shr 12).toByte()
        b[11] = (rate shr 4).toByte()
        b[12] = (((rate and 0xf) shl 4) or ((channels - 1) shl 1) or ((bits - 1) shr 4)).toByte()
        b[13] = (((bits - 1) and 0xf) shl 4).toByte()
    }
    private val magic = byteArrayOf(0x66, 0x4c, 0x61, 0x43)
    private val lastBlockHeader = byteArrayOf(0x80.toByte(), 0, 0, 34)

    @Test
    fun `a full header is read as it is`() {
        val full = magic + lastBlockHeader + streamInfo
        val header = assertParsed(full)
        assertArrayEquals(full, header.bytes)
    }

    @Test
    fun `a lone streaminfo block gets fLaC in front and is marked as the last block`() {
        val header = assertParsed(byteArrayOf(0, 0, 0, 34) + streamInfo)
        assertArrayEquals(magic + lastBlockHeader + streamInfo, header.bytes)
    }

    @Test
    fun `the bare 34 bytes get a whole header built around them`() {
        val header = assertParsed(streamInfo)
        assertArrayEquals(magic + lastBlockHeader + streamInfo, header.bytes)
    }

    @Test
    fun `odd depths go out in the next container up`() {
        assertEquals(C.ENCODING_PCM_16BIT, FlacHeader.encodingFor(12))
        assertEquals(C.ENCODING_PCM_24BIT, FlacHeader.encodingFor(20))
        assertEquals(C.ENCODING_PCM_32BIT, FlacHeader.encodingFor(32))
    }

    @Test
    fun `nothing usable means no header`() {
        assertNull(FlacHeader.of(emptyList()))
        assertNull(FlacHeader.of(listOf(ByteArray(10))))
    }

    private fun assertParsed(data: ByteArray): FlacHeader {
        val header = FlacHeader.of(listOf(data))
        assertNotNull(header)
        header!!
        assertEquals(96_000, header.sampleRate)
        assertEquals(2, header.channels)
        assertEquals(24, header.bits)
        return header
    }
}
