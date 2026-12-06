// NativeFlacDecoder.kt

package com.mochyy.mochymusic.playback.audio.flac

import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NativeFlacException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

/** decodes a flac song one frame at a time with libflac, into integer pcm at the file's own depth: nothing rounded, nothing scaled */
@UnstableApi
internal class NativeFlacDecoder(
    buffers: Int,
    maxInputSize: Int,
    header: FlacHeader,
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, NativeFlacException>(arrayOfNulls(buffers), arrayOfNulls(buffers)) {

    private val info = IntArray(5)
    private var handle = NativeFlac.open(header.bytes, info).also {
        if (it == 0L) throw NativeFlacException("libFLAC couldn't read this song's header")
    }

    val sampleRate = info[0]
    val channels = info[1]
    val bits = info[2]
    val encoding = FlacHeader.encodingFor(bits)

    // the biggest frame the stream promises, or flac's own limit when it doesn't say
    private val maxOutputBytes = (info[3].takeIf { it > 0 } ?: MaxBlock) * channels * FlacHeader.bytesFor(bits)

    private var directCopy: ByteBuffer? = null
    private var droppedFrames = 0

    init {
        val promised = info[4].takeIf { it > 0 } ?: DefaultInputSize
        setInitialInputBufferSize(if (maxInputSize != Format.NO_VALUE) maxInputSize else promised)
    }

    override fun getName() = "libFLAC 1.5.0"

    // direct, so libflac reads the frame where it is
    override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer() = SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable) = NativeFlacException("libFLAC stopped unexpectedly", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): NativeFlacException? {
        if (reset) NativeFlac.flush(handle)
        val data = inputBuffer.data ?: return null
        val input = if (data.isDirect) data else copyToDirect(data)
        val output = outputBuffer.init(inputBuffer.timeUs, maxOutputBytes)
        val written = NativeFlac.decode(handle, input, input.position(), input.remaining(), output, maxOutputBytes)
        if (written < 0) return NativeFlacException("libFLAC couldn't decode a frame ($written)")
        if (written == 0) {
            // a damaged frame has nothing exact to give, so it's left out instead of stopping the song
            droppedFrames++
            Timber.tag("NativeFlac").w("dropped a damaged frame at ${inputBuffer.timeUs} us ($droppedFrames so far)")
            outputBuffer.shouldBeSkipped = true
            return null
        }
        output.position(0)
        output.limit(written)
        return null
    }

    override fun release() {
        super.release()
        if (handle != 0L) NativeFlac.close(handle)
        handle = 0L
    }

    private fun copyToDirect(data: ByteBuffer): ByteBuffer {
        val size = data.remaining()
        val copy = directCopy?.takeIf { it.capacity() >= size } ?: ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).also { directCopy = it }
        copy.clear()
        copy.put(data.duplicate())
        copy.flip()
        return copy
    }

    private companion object {
        const val MaxBlock = 65535
        const val DefaultInputSize = 64 * 1024
    }
}
