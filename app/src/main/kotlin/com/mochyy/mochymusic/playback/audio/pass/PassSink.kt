// PassSink.kt

package com.mochyy.mochymusic.playback.audio.pass

import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import com.mochyy.mochymusic.playback.audio.SincResampler
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** plays one player's songs to audio pass's exclusive output; the router only hands it songs that can go there untouched */
@UnstableApi
class PassSink(private val pass: AudioPass) : AudioSink {

    private var listener: AudioSink.Listener? = null
    private var attributes = AudioAttributes.DEFAULT
    private var skipSilence = false
    private var playing = false
    private var muted = false

    // the song as the decoder hands it over, the file it came from, and the output it plays on
    private var input: Format? = null
    private var source: Format? = null
    private var sourceBits = 16
    private var transport: PassTransport? = null
    private var transportPlaying = false

    // media time of the first frame since the last flush, and frames handed over since then
    private var startUs = C.TIME_UNSET
    private var writtenFrames = 0L
    private var queuedFrames = 0L
    private var pending: ByteBuffer? = null
    private var pendingSource: ByteBuffer? = null
    private var draining = false
    private var exact = true

    // a lossless song the decoder handed over at another rate or channel count was changed before it got here
    private var reshaped = false

    // the loudest sample and clipped spots of the song going out, told to the page a few times a second
    private val meter = SampleMeter()
    private var measuredAt = 0L

    // native mode only: mochy's own filter, when the dac runs at another rate than the song
    private var resampler: SincResampler? = null
    private var planes = Array(2) { FloatArray(0) }
    private var resampled = Array(2) { FloatArray(0) }
    private val dither = PassPcm.Tpdf()

    // the song's own frames in the buffer being written, which keep the song's clock even when the dac runs at another rate
    private var pendingFrames = 0

    /** whether this song can go out untouched right now */
    fun canTake(format: Format, source: Format?): Boolean = pass.canTake(format, source, this)

    /** the router hands over the file's own format with each song, so lossless and bit depth are known */
    fun configure(format: Format, source: Format?) {
        val bits = PassPcm.sourceBits(format.pcmEncoding, source)
        val open = transport
        // the next song that runs the dac the same way keeps the output open, so an album plays gapless
        if (open != null && (open.sampleRate != pass.outputRate(format, source) || open.channels != format.channelCount || open.bits < bits)) {
            closeTransport()
        }
        input = format
        this.source = source
        sourceBits = bits
        reshaped = AudioPass.isLossless(source) && source != null &&
            ((source.sampleRate > 0 && source.sampleRate != format.sampleRate) || (source.channelCount > 0 && source.channelCount != format.channelCount))
        pending = null
        pendingSource = null
        draining = false
        newSong()
        // when the transport stays open for the next song, refresh the badge for the new song's depth and lossless state
        transport?.let { active ->
            try {
                prepareResampler(format, active)
            } catch (failure: PassFailure) {
                // the next buffer opens the output afresh, where a failure falls back the usual way
                closeTransport()
                return
            }
            exact = !reshaped
            pass.playing(active, bits, source, exact, format.sampleRate)
        }
    }

    // a filter only when the dac runs at another rate; one that can't be made means this way can't play the song
    private fun prepareResampler(format: Format, output: PassTransport) {
        if (output.sampleRate == format.sampleRate) {
            resampler = null
            return
        }
        val current = resampler
        if (current != null && current.inRate == format.sampleRate && current.outRate == output.sampleRate && current.channels == format.channelCount) return
        resampler = SincResampler.create(format.sampleRate, output.sampleRate, format.channelCount)?.also { it.reset() }
            ?: throw PassFailure("no filter from ${format.sampleRate} to ${output.sampleRate} Hz")
    }

    // media3 says so right before a gapless next song's first buffer, which reuses the decoder and never configures
    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) = newSong()

    private fun newSong() {
        meter.reset()
        measuredAt = 0L
        // only the player holding the dac speaks for it; crossfade's other player resets quietly
        if (transport != null) pass.measured(0L, 0)
    }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) = configure(inputFormat, null)

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val format = input ?: return true
        draining = false
        val output = transport ?: openTransport(format)
        if (startUs == C.TIME_UNSET) {
            startUs = presentationTimeUs
        } else if (pending == null) {
            // a gap or a jump in the stream's time: the clock is lined up with it again instead of drifting
            val expected = startUs + framesToUs(queuedFrames, format.sampleRate)
            if (abs(presentationTimeUs - expected) > 200_000) {
                startUs += presentationTimeUs - expected
                listener?.onPositionDiscontinuity()
            }
        }
        if (pending == null || pendingSource !== buffer) {
            pending = convert(buffer, format, output)
            pendingSource = buffer
        }
        val out = pending!!
        val frameBytes = output.channels * output.bits / 8
        writtenFrames += output.write(out) / frameBytes
        if (playing && !transportPlaying) startPlaying(output)
        if (out.hasRemaining()) return false
        // only now is the decoder's buffer used up: if the output fails first, the router plays the whole buffer the normal way
        buffer.position(buffer.limit())
        queuedFrames += pendingFrames
        pending = null
        pendingSource = null
        return true
    }

    private fun openTransport(format: Format): PassTransport {
        val opened = pass.open(format, source, this)
        transport = opened
        transportPlaying = false
        try {
            prepareResampler(format, opened)
        } catch (failure: PassFailure) {
            closeTransport()
            throw failure
        }
        exact = !reshaped
        pass.playing(opened, sourceBits, source, exact, format.sampleRate)
        return opened
    }

    private fun startPlaying(output: PassTransport) {
        output.play()
        transportPlaying = true
    }

    private var scratch: ByteBuffer? = null

    private fun convert(buffer: ByteBuffer, format: Format, output: PassTransport): ByteBuffer {
        val input = buffer.duplicate()
        val frames = input.remaining() / (PassPcm.bytesPerSample(format.pcmEncoding) * format.channelCount)
        pendingFrames = frames
        val filter = resampler
        val outFrames = filter?.maxOutputFrames(frames) ?: frames
        val size = outFrames * output.channels * output.bits / 8
        // a direct buffer, so the native outputs can read it without a copy
        val out = scratch?.takeIf { it.capacity() >= size } ?: ByteBuffer.allocateDirect(maxOf(size, 16_384)).order(ByteOrder.LITTLE_ENDIAN).also { scratch = it }
        out.clear()
        if (filter != null) {
            val channels = format.channelCount
            if (planes.size != channels || planes[0].size < frames) planes = Array(channels) { FloatArray(frames + frames / 4) }
            if (resampled.size != channels || resampled[0].size < outFrames) resampled = Array(channels) { FloatArray(outFrames + outFrames / 4) }
            PassPcm.toPlanes(input, format.pcmEncoding, channels, sourceBits, frames, planes, meter)
            val count = filter.process(planes, frames, resampled)
            PassPcm.fromPlanes(resampled, count, channels, output.bits, out, muted, dither)
            out.flip()
        } else {
            val wasExact = PassPcm.convert(input, format.pcmEncoding, format.channelCount, sourceBits, output.bits, out, muted, meter)
            out.flip()
            if (!wasExact && exact) {
                exact = false
                pass.playing(output, sourceBits, source, false, format.sampleRate)
            }
        }
        val now = SystemClock.uptimeMillis()
        if (now - measuredAt >= MeasureEveryMs) {
            measuredAt = now
            pass.measured(meter.peak, meter.clips)
        }
        return out
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val output = transport ?: return AudioSink.CURRENT_POSITION_NOT_SET
        if (input == null || startUs == C.TIME_UNSET) return AudioSink.CURRENT_POSITION_NOT_SET
        val played = runCatching { output.playedFrames() }.getOrDefault(writtenFrames)
        // played frames are the dac's, at its own rate
        return startUs + framesToUs(minOf(played, writtenFrames), output.sampleRate)
    }

    override fun playToEndOfStream() {
        draining = true
        val output = transport ?: return
        pending?.let { out ->
            val frameBytes = output.channels * output.bits / 8
            writtenFrames += output.write(out) / frameBytes
            if (!out.hasRemaining()) {
                pendingSource?.let { it.position(it.limit()) }
                queuedFrames += pendingFrames
                pending = null
                pendingSource = null
            }
        }
        if (playing && !transportPlaying) startPlaying(output)
    }

    override fun isEnded(): Boolean {
        if (!draining || pending != null) return false
        val output = transport ?: return true
        return runCatching { output.playedFrames() >= writtenFrames }.getOrDefault(true)
    }

    override fun hasPendingData(): Boolean {
        val output = transport ?: return false
        return runCatching { output.playedFrames() < writtenFrames }.getOrDefault(false)
    }

    override fun play() {
        playing = true
        transport?.let { if (writtenFrames > 0 && !transportPlaying) startPlaying(it) }
    }

    override fun pause() {
        playing = false
        if (transportPlaying) runCatching { transport?.pause() }
        transportPlaying = false
    }

    override fun flush() {
        runCatching { transport?.flush() }
        resampler?.reset()
        transportPlaying = false
        startUs = C.TIME_UNSET
        writtenFrames = 0
        queuedFrames = 0
        pending = null
        pendingSource = null
        draining = false
    }

    override fun reset() {
        flush()
        closeTransport()
        input = null
        source = null
        reshaped = false
        meter.reset()
    }

    override fun release() = reset()

    private fun closeTransport() {
        val open = transport ?: return
        transport = null
        transportPlaying = false
        // the next transport counts played frames from zero, so old counters here would keep isEnded false forever
        startUs = C.TIME_UNSET
        writtenFrames = 0
        queuedFrames = 0
        pending = null
        pendingSource = null
        draining = false
        resampler = null
        runCatching { open.release() }
        pass.release(this)
    }

    // only muting reaches an exclusive output: any other volume is a blocker, and the song plays the normal way then
    override fun setVolume(volume: Float) {
        muted = volume <= 0.0001f
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY

    override fun getFormatSupport(format: Format): Int =
        if (format.pcmEncoding in PassPcm.Encodings) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun handleDiscontinuity() = Unit
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = Unit
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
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
    override fun getAudioTrackBufferSizeUs(): Long =
        transport?.let { t -> framesToUs(t.capacityFrames, t.sampleRate) } ?: C.TIME_UNSET
    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit

    private fun framesToUs(frames: Long, rate: Int): Long = frames * 1_000_000L / rate

    private companion object {
        // often enough for the page to feel live, rare enough that the playback thread barely notices
        const val MeasureEveryMs = 250L
    }
}
