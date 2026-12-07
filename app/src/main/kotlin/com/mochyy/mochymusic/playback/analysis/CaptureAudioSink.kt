package com.mochyy.mochymusic.playback.analysis

import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** an audio sink with no speaker behind it: every decoded buffer goes straight to [onPcm] as floats, as fast as the decoder hands them over */
@UnstableApi
internal class CaptureAudioSink(
    private val onFormat: (source: Format?, pcm: Format) -> Unit,
    private val onPcm: (samples: FloatArray, frames: Int, presentationUs: Long) -> Unit,
) : AudioSink {

    /** the file's own format (codec, bit depth, bitrate), set by the renderer before its decoder starts */
    @Volatile var source: Format? = null

    private var listener: AudioSink.Listener? = null
    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var sampleRate = 0
    private var startUs = C.TIME_UNSET
    private var writtenFrames = 0L
    private var trimFrames = 0
    private var configured = false
    private var ended = false
    private var scratch = FloatArray(0)
    private var parameters = PlaybackParameters.DEFAULT
    private var attributes = AudioAttributes.DEFAULT
    private var skipSilence = false

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    // taking float directly has the decoder hand over a 24-bit file's every bit
    override fun getFormatSupport(format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW && format.pcmEncoding in Encodings) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        else AudioSink.SINK_FORMAT_UNSUPPORTED

    // nothing waits to be heard, so the song is always exactly as far along as what's been handed over
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        if (startUs == C.TIME_UNSET || sampleRate <= 0) AudioSink.CURRENT_POSITION_NOT_SET else startUs + writtenFrames * 1_000_000L / sampleRate

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        encoding = inputFormat.pcmEncoding
        channels = inputFormat.channelCount
        sampleRate = inputFormat.sampleRate
        // the encoder's priming at the very start isn't part of the song, the same samples playback trims
        if (!configured) trimFrames = inputFormat.encoderDelay.coerceAtLeast(0)
        configured = true
        onFormat(source, inputFormat)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (startUs == C.TIME_UNSET) startUs = presentationTimeUs
        val bytes = bytesPerSample(encoding)
        if (bytes == 0 || channels <= 0) {
            buffer.position(buffer.limit())
            return true
        }
        val frames = buffer.remaining() / (bytes * channels)
        writtenFrames += frames
        val skip = minOf(trimFrames, frames)
        trimFrames -= skip
        val kept = frames - skip
        if (kept > 0) {
            val values = kept * channels
            if (scratch.size < values) scratch = FloatArray(values)
            toFloats(buffer.order(ByteOrder.nativeOrder()), buffer.position() + skip * channels * bytes, values, scratch)
            onPcm(scratch, kept, presentationTimeUs)
        }
        buffer.position(buffer.limit())
        return true
    }

    override fun play() = Unit
    override fun handleDiscontinuity() = Unit
    override fun playToEndOfStream() {
        ended = true
    }
    override fun isEnded(): Boolean = ended
    override fun hasPendingData(): Boolean = false
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        parameters = playbackParameters
    }
    override fun getPlaybackParameters(): PlaybackParameters = parameters
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        skipSilence = skipSilenceEnabled
    }
    override fun getSkipSilenceEnabled(): Boolean = skipSilence
    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        attributes = audioAttributes
    }
    override fun getAudioAttributes(): AudioAttributes = attributes
    override fun setAudioSessionId(audioSessionId: Int) = Unit
    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit
    override fun getAudioTrackBufferSizeUs(): Long = C.TIME_UNSET
    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit
    override fun setVolume(volume: Float) = Unit
    override fun pause() = Unit

    override fun flush() {
        startUs = C.TIME_UNSET
        writtenFrames = 0L
        ended = false
    }

    override fun reset() = flush()

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    private fun toFloats(buffer: ByteBuffer, from: Int, count: Int, out: FloatArray) {
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> for (i in 0 until count) out[i] = buffer.getFloat(from + i * 4)
            C.ENCODING_PCM_16BIT -> for (i in 0 until count) out[i] = buffer.getShort(from + i * 2) / 32_768f
            C.ENCODING_PCM_32BIT -> for (i in 0 until count) out[i] = (buffer.getInt(from + i * 4) / 2_147_483_648.0).toFloat()
            C.ENCODING_PCM_24BIT -> for (i in 0 until count) {
                val at = from + i * 3
                val value = (buffer.get(at).toInt() and 0xFF) or ((buffer.get(at + 1).toInt() and 0xFF) shl 8) or (buffer.get(at + 2).toInt() shl 16)
                out[i] = value / 8_388_608f
            }
            else -> for (i in 0 until count) out[i] = ((buffer.get(from + i).toInt() and 0xFF) - 128) / 128f
        }
    }

    private companion object {
        val Encodings = setOf(C.ENCODING_PCM_8BIT, C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)
    }
}
