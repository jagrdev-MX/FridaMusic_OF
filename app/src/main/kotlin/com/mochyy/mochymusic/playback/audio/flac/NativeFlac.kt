// NativeFlac.kt

package com.mochyy.mochymusic.playback.audio.flac

import java.nio.ByteBuffer

/** the jni half of mochy's own flac decoder (app/src/main/cpp/flac), a handle per decoder and only direct buffers */
internal object NativeFlac {

    /** loads libmochyflac the first time a flac song asks, so nobody else pays for it */
    val loaded: Boolean by lazy { runCatching { System.loadLibrary("mochyflac") }.isSuccess }

    /** reads "fLaC" and the metadata blocks and fills [info] with rate, channels, bits, max block and max frame; 0 when it can't play the stream */
    external fun open(header: ByteArray, info: IntArray): Long

    /** decodes the one frame in input into output: the bytes written, 0 when no frame came out, below 0 when the frame broke */
    external fun decode(handle: Long, input: ByteBuffer, offset: Int, length: Int, output: ByteBuffer, capacity: Int): Int

    external fun flush(handle: Long)

    external fun close(handle: Long)
}
