// StreamPcmDecoder.kt

package com.mochyy.mochymusic.playback.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.coroutines.coroutineContext

/** decodes whole songs for the analysers through the player's own data source, which turns a youtube id into its stream or its cached bytes */
@UnstableApi
internal object StreamPcmDecoder {
    private const val TimeoutUs = 10_000L

    /** How a decode ended: whether the stream ran out, how long it said it was, and how far it got. */
    class Outcome(val reachedEnd: Boolean, val durationUs: Long, val lastPresentationUs: Long)

    /** what the file is and what the decoder hands over, told before the first block of samples */
    class PcmFormat(
        val mime: String,
        val sampleRate: Int,
        val channels: Int,
        /** one of android's pcm encodings */
        val encoding: Int,
        val durationUs: Long,
        /** -1 when the source never said */
        val sizeBytes: Long,
        /** what a lossless file says it was mastered at, when it says */
        val sourceBits: Int?,
        /** the codec string a container gives ("mp4a.40.5" for he-aac), when it gives one */
        val codecs: String? = null,
        /** bits per second, as the stream says; null when only the file's size can tell */
        val bitrate: Int? = null,
    )

    /**
     * Decodes [uri], cached under [key], up to [limitUs]. Each block of PCM goes to [onPcm] with its
     * channel count, sample rate and the time it starts at in the song, µs. That time is the
     * decoder's own: for a stream whose first samples are encoder padding it starts below zero,
     * which is what the player skips too.
     */
    suspend fun decode(
        factory: DataSource.Factory,
        uri: Uri,
        key: String,
        limitUs: Long,
        onDuration: ((Long) -> Unit)? = null,
        onPcm: (pcm: ShortBuffer, channels: Int, sampleRate: Int, presentationUs: Long) -> Unit,
    ): Outcome {
        var sampleRate = 0
        var channels = 0
        return pump(
            factory, uri, key, limitUs, wantFloat = false,
            onFormat = { format ->
                if (format.encoding != AudioFormat.ENCODING_PCM_16BIT) error("decoder gives PCM encoding ${format.encoding}")
                sampleRate = format.sampleRate
                channels = format.channels
                onDuration?.invoke(format.durationUs)
            },
        ) { buffer, presentationUs ->
            if (sampleRate > 0 && channels > 0) onPcm(buffer.asShortBuffer(), channels, sampleRate, presentationUs)
        }
    }

    /** the song as interleaved float samples at the decoder's full resolution (float or 24-bit where it can, else 16-bit); [onFormat] says which */
    suspend fun decodeFloat(
        factory: DataSource.Factory,
        uri: Uri,
        key: String,
        limitUs: Long,
        onFormat: (PcmFormat) -> Unit,
        onPcm: (samples: FloatArray, frames: Int, presentationUs: Long) -> Unit,
    ): Outcome {
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        var channels = 0
        var scratch = FloatArray(0)
        return pump(
            factory, uri, key, limitUs, wantFloat = true,
            onFormat = { format ->
                encoding = format.encoding
                channels = format.channels
                onFormat(format)
            },
        ) { buffer, presentationUs ->
            if (channels <= 0) return@pump
            val bytes = bytesPerSample(encoding) ?: error("decoder gives PCM encoding $encoding")
            val count = buffer.remaining() / bytes
            if (scratch.size < count) scratch = FloatArray(count)
            toFloats(buffer, encoding, count, scratch)
            onPcm(scratch, count / channels, presentationUs)
        }
    }

    private suspend fun pump(
        factory: DataSource.Factory,
        uri: Uri,
        key: String,
        limitUs: Long,
        wantFloat: Boolean,
        onFormat: (PcmFormat) -> Unit,
        onOutput: (buffer: ByteBuffer, presentationUs: Long) -> Unit,
    ): Outcome {
        val source = Media3MediaDataSource(factory, uri, key)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(source)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("no audio track in the stream")
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: error("no audio format")
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val sourceBits = format.intOr("bits-per-sample", 0).takeIf { it > 0 }
            extractor.selectTrack(track)
            codec = openDecoder(format, mime, wantFloat)
            var sampleRate = format.intOr(MediaFormat.KEY_SAMPLE_RATE, 0)
            var channels = format.intOr(MediaFormat.KEY_CHANNEL_COUNT, 0)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var reachedEnd = false
            var lastPresentationUs = 0L
            var told = false
            fun tell(encoding: Int) {
                told = true
                onFormat(PcmFormat(mime, sampleRate, channels, encoding, durationUs, source.getSize(), sourceBits))
            }
            while (true) {
                coroutineContext.ensureActive()
                // every free input slot gets a packet: the codec runs in its own process, and one packet per round trip left it idle in between
                while (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(0L)
                    if (inputIndex < 0) break
                    val input = codec.getInputBuffer(inputIndex)
                    val size = if (input != null) extractor.readSampleData(input, 0) else -1
                    if (size < 0 || extractor.sampleTime > limitUs) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                        if (size < 0) reachedEnd = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(info, TimeoutUs)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        sampleRate = out.intOr(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                        channels = out.intOr(MediaFormat.KEY_CHANNEL_COUNT, channels)
                        tell(out.intOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT))
                    }
                    outputIndex >= 0 -> {
                        // some decoders never announce their format and start straight away in 16-bit
                        if (!told) tell(AudioFormat.ENCODING_PCM_16BIT)
                        val buffer = codec.getOutputBuffer(outputIndex)
                        if (buffer != null && info.size > 0 && sampleRate > 0 && channels > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            onOutput(buffer.order(ByteOrder.nativeOrder()), info.presentationTimeUs)
                            lastPresentationUs = info.presentationTimeUs
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }
            return Outcome(reachedEnd = reachedEnd, durationUs = durationUs, lastPresentationUs = lastPresentationUs)
        } finally {
            codec?.runCatching { stop() }
            codec?.runCatching { release() }
            runCatching { extractor.release() }
            runCatching { source.close() }
        }
    }

    // float keeps a 24-bit file's low bits; a decoder that refuses it is set up again in plain 16-bit
    private fun openDecoder(format: MediaFormat, mime: String, wantFloat: Boolean): MediaCodec {
        val codec = MediaCodec.createDecoderByType(mime)
        if (wantFloat) {
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
            val configured = runCatching { codec.configure(format, null, null, 0) }.isSuccess
            if (configured) return codec.apply { start() }
            codec.reset()
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        }
        codec.configure(format, null, null, 0)
        codec.start()
        return codec
    }

    private fun bytesPerSample(encoding: Int): Int? = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_16BIT -> 2
        PcmEncoding24Packed -> 3
        AudioFormat.ENCODING_PCM_FLOAT, PcmEncoding32 -> 4
        else -> null
    }

    private fun toFloats(buffer: ByteBuffer, encoding: Int, count: Int, out: FloatArray) {
        val base = buffer.position()
        when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> buffer.asFloatBuffer().get(out, 0, count)
            AudioFormat.ENCODING_PCM_16BIT -> {
                val shorts = buffer.asShortBuffer()
                for (i in 0 until count) out[i] = shorts.get(i) / 32_768f
            }
            PcmEncoding32 -> {
                val ints = buffer.asIntBuffer()
                for (i in 0 until count) out[i] = (ints.get(i) / 2_147_483_648.0).toFloat()
            }
            PcmEncoding24Packed -> for (i in 0 until count) {
                val at = base + i * 3
                val value = (buffer.get(at).toInt() and 0xFF) or ((buffer.get(at + 1).toInt() and 0xFF) shl 8) or (buffer.get(at + 2).toInt() shl 16)
                out[i] = value / 8_388_608f
            }
            else -> for (i in 0 until count) out[i] = ((buffer.get(base + i).toInt() and 0xFF) - 128) / 128f
        }
    }

    private fun MediaFormat.intOr(key: String, default: Int): Int = if (containsKey(key)) getInteger(key) else default

    // android 12's names for these, spelled out so older phones never load the new constants
    private const val PcmEncoding24Packed = 21
    private const val PcmEncoding32 = 22
}

/**
 * MediaExtractor reading through a Media3 data source: the player's resolving, caching source,
 * so a YouTube id becomes its stream and cached bytes are never fetched twice.
 *
 * The resolver hands a stream it has only just looked up back as one 512 KB chunk (the player
 * reads in chunks too), so the end of one open is not the end of the file: reading carries on
 * from where it stopped until the stream itself has no more. The true size comes from the
 * response's Content-Range, or from the cache when it served the whole remainder.
 */
@UnstableApi
private class Media3MediaDataSource(
    private val factory: DataSource.Factory,
    private val uri: Uri,
    private val key: String,
) : MediaDataSource() {
    private var source: DataSource? = null
    private var position = 0L
    private var length = C.LENGTH_UNSET.toLong()
    private var ended = false

    override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, size: Int): Int {
        if (size == 0) return 0
        if (length != C.LENGTH_UNSET.toLong() && offset >= length) return -1
        if (source == null || offset != position) {
            if (!reopen(offset)) return -1
        }
        var total = 0
        var reopened = false
        while (total < size) {
            val current = source ?: break
            val read = current.read(buffer, bufferOffset + total, size - total)
            if (read == C.RESULT_END_OF_INPUT) {
                // the end of this open: the end of the file, or only of the chunk it was given
                if (length != C.LENGTH_UNSET.toLong() && position >= length) break
                if (reopened || ended || !reopen(position)) break
                reopened = true
                continue
            }
            reopened = false
            total += read
            position += read
        }
        return if (total == 0) -1 else total
    }

    override fun getSize(): Long {
        if (length == C.LENGTH_UNSET.toLong() && source == null) runCatching { reopen(0L) }
        return if (length == C.LENGTH_UNSET.toLong()) -1L else length
    }

    override fun close() {
        runCatching { source?.close() }
        source = null
    }

    /** false once there's nothing left to open: asked past the end of the stream */
    private fun reopen(offset: Long): Boolean {
        close()
        val next = factory.createDataSource()
        val spec = DataSpec.Builder().setUri(uri).setKey(key).setPosition(offset).build()
        val opened = try {
            next.open(spec)
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            runCatching { next.close() }
            if (error.responseCode == 416 && offset > 0) {
                ended = true
                if (length == C.LENGTH_UNSET.toLong()) length = offset
                return false
            }
            throw error
        }
        val headers = next.responseHeaders
        totalFromContentRange(headers)?.let { length = it }
        // nothing came from the network: the cache served it, and knows how much there is
        if (length == C.LENGTH_UNSET.toLong() && headers.isEmpty() && opened != C.LENGTH_UNSET.toLong()) {
            length = offset + opened
        }
        source = next
        position = offset
        return true
    }

    private fun totalFromContentRange(headers: Map<String, List<String>>): Long? {
        val value = headers.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value?.firstOrNull() ?: return null
        return value.substringAfterLast('/', "").trim().toLongOrNull()
    }
}
