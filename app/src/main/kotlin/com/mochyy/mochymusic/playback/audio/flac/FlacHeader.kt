// FlacHeader.kt

package com.mochyy.mochymusic.playback.audio.flac

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util

/** a flac stream's header the way libflac reads it ("fLaC" and the metadata blocks), and what its streaminfo says */
@UnstableApi
internal class FlacHeader private constructor(
    val bytes: ByteArray,
    val sampleRate: Int,
    val channels: Int,
    val bits: Int,
) {
    /** the pcm mochy's decoder hands over: the file's own depth, lined up at the top of a 16, 24 or 32-bit container */
    val pcmFormat: Format get() = Util.getPcmFormat(encodingFor(bits), channels, sampleRate)

    companion object {
        private const val StreamInfoSize = 34
        private val Magic = byteArrayOf(0x66, 0x4c, 0x61, 0x43)

        /** the encoding a depth goes out in, the same rule the native side packs by */
        fun encodingFor(bits: Int): Int = when {
            bits <= 16 -> C.ENCODING_PCM_16BIT
            bits <= 24 -> C.ENCODING_PCM_24BIT
            else -> C.ENCODING_PCM_32BIT
        }

        fun bytesFor(bits: Int): Int = when {
            bits <= 16 -> 2
            bits <= 24 -> 3
            else -> 4
        }

        /** from a song's initialization data: the whole header, one streaminfo block without "fLaC", or the bare 34 bytes, the ways containers hand it over */
        fun of(initializationData: List<ByteArray>): FlacHeader? {
            val data = initializationData.firstOrNull() ?: return null
            val header = when {
                data.size >= 8 + StreamInfoSize && data.startsWith(Magic) -> data
                data.size >= 4 + StreamInfoSize && (data[0].toInt() and 0x7f) == 0 && length(data, 1) == StreamInfoSize ->
                    // a lone block is the last one; without that flag libflac would wait for more metadata
                    Magic + data.copyOf().also { if (data.size == 4 + StreamInfoSize) it[0] = (it[0].toInt() or 0x80).toByte() }
                data.size == StreamInfoSize -> Magic + byteArrayOf(0x80.toByte(), 0, 0, StreamInfoSize.toByte()) + data
                else -> return null
            }
            // streaminfo's body starts after "fLaC" and its 4-byte block header
            if ((header[4].toInt() and 0x7f) != 0 || length(header, 5) < StreamInfoSize) return null
            val at = 8
            fun u(i: Int) = header[at + i].toInt() and 0xff
            val sampleRate = (u(10) shl 12) or (u(11) shl 4) or (u(12) shr 4)
            val channels = ((u(12) shr 1) and 0x7) + 1
            val bits = (((u(12) and 1) shl 4) or (u(13) shr 4)) + 1
            if (sampleRate <= 0 || bits !in 4..32) return null
            return FlacHeader(header, sampleRate, channels, bits)
        }

        private fun length(data: ByteArray, at: Int): Int =
            ((data[at].toInt() and 0xff) shl 16) or ((data[at + 1].toInt() and 0xff) shl 8) or (data[at + 2].toInt() and 0xff)

        private fun ByteArray.startsWith(prefix: ByteArray): Boolean = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
    }
}
