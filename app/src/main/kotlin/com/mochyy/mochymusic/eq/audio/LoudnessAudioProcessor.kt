package com.mochyy.mochymusic.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.eq.AudioFxService
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tanh

/** loudness: boostDb of gain, compression 0..1 of lifting the quiet parts */
data class LoudnessParams(
    val enabled: Boolean = false,
    val boostDb: Float = 4f,
    val compression: Float = 0.3f,
)

/** louder without breaking up: a stereo-linked compressor lifts quiet parts, then the boost, then a peak limiter under -0.5 dbfs with a soft knee; last in audio fx so it also catches the reverb's peaks */
@UnstableApi
@Suppress("DEPRECATION")
class LoudnessAudioProcessor(
    private val service: AudioFxService,
    // this player's own song level, so a mix's incoming song isn't lifted by the outgoing one's boost
    private val level: TrackLevel = TrackLevel(),
) : AudioProcessor {

    private var pendingFormat = AudioProcessor.AudioFormat.NOT_SET
    private var sampleRate = 0
    private var channels = 0

    private var buffer: ByteBuffer = EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    private var pcm = ShortArray(0)
    private var inputEnded = false

    private var amount = 0f
    private var envelope = 0f
    private var gain = 1f
    private var normGain = 1f
    private var limiterGain = 1f
    private var attack = 0f
    private var release = 0f
    private var limiterRelease = 0f

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount !in 1..2) {
            pendingFormat = AudioProcessor.AudioFormat.NOT_SET
            return AudioProcessor.AudioFormat.NOT_SET
        }
        pendingFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean = pendingFormat != AudioProcessor.AudioFormat.NOT_SET

    // skips copying through loudness when both boost and track normalization are flat
    fun canBypass(): Boolean {
        if (channels == 0) return false
        if (service.loudness.enabled || amount != 0f) return false
        val normBoostDb = if (service.normalize) level.boostDb else 0f
        if (normBoostDb > 0.01f || abs(normGain - 1f) > 0.001f) return false
        if (service.loudnessReductionDb != 0f) service.loudnessReductionDb = 0f
        normGain = 1f
        return true
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (channels == 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val params = service.loudness
        val target = if (params.enabled) 1f else 0f
        val normBoostDb = if (service.normalize) level.boostDb.coerceIn(0f, 3f) else 0f
        val targetNormGain = if (normBoostDb > 0.01f) 10f.pow(normBoostDb / 20f) else 1f
        val normActive = targetNormGain > 1.001f || abs(normGain - 1f) > 0.001f
        val out = replaceOutputBuffer(bytes)
        if (target == 0f && amount == 0f && !normActive) {
            service.loudnessReductionDb = 0f
            normGain = 1f
            out.put(inputBuffer)
            out.flip()
            return
        }

        val frames = bytes / (2 * channels)
        val count = frames * channels
        if (pcm.size < count) pcm = ShortArray(count)
        inputBuffer.order(ByteOrder.nativeOrder())
        inputBuffer.asShortBuffer().get(pcm, 0, count)
        inputBuffer.position(inputBuffer.position() + count * 2)
        val scale = 1f / 32768f

        // pure in-app track normalization boost (when Loudness FX itself is off): smooth linear gain + soft peak limiter
        if (target == 0f && amount == 0f) {
            service.loudnessReductionDb = 0f
            val normStep = (targetNormGain - normGain) / frames.coerceAtLeast(1)
            var idx = 0
            if (channels == 2) {
                for (f in 0 until frames) {
                    normGain += normStep
                    var l = pcm[idx] * scale * normGain
                    var r = pcm[idx + 1] * scale * normGain
                    val peakOut = max(abs(l), abs(r)) * limiterGain
                    limiterGain = if (peakOut > Ceiling) limiterGain * Ceiling / peakOut
                    else limiterGain + (1f - limiterGain) * limiterRelease
                    l *= limiterGain
                    r *= limiterGain
                    pcm[idx] = toPcm(l)
                    pcm[idx + 1] = toPcm(r)
                    idx += 2
                }
            } else {
                for (f in 0 until frames) {
                    normGain += normStep
                    var l = pcm[idx] * scale * normGain
                    val peakOut = abs(l) * limiterGain
                    limiterGain = if (peakOut > Ceiling) limiterGain * Ceiling / peakOut
                    else limiterGain + (1f - limiterGain) * limiterRelease
                    l *= limiterGain
                    pcm[idx] = toPcm(l)
                    idx++
                }
            }
            normGain = targetNormGain
            out.asShortBuffer().put(pcm, 0, count)
            out.position(count * 2)
            out.flip()
            return
        }

        val compression = params.compression.coerceIn(0f, 1f)
        val threshold = -10f - 24f * compression
        val slope = 1f - 1f / (1f + 3f * compression)
        // makeup brings back half of what a full-scale signal would lose, so it sounds louder, not flatter
        val makeup = -threshold * slope * 0.5f * (if (compression > 0f) 1f else 0f)
        val boost = params.boostDb.coerceIn(0f, 12f)
        val toggleStep = 1f / (sampleRate * ToggleSeconds)

        var deepest = 1f
        var mostReduction = 0f
        var f = 0
        var idx = 0
        while (f < frames) {
            val block = minOf(Block, frames - f)
            // the compressor's gain for this block, from the envelope so far
            val levelDb = 20f * log10(max(envelope, 1e-6f))
            val reduction = if (compression > 0f && levelDb > threshold) (threshold - levelDb) * slope else 0f
            if (reduction < mostReduction) mostReduction = reduction
            val targetGain = 10f.pow((boost + makeup + reduction) / 20f)
            val gainStep = (targetGain - gain) / block
            val normStep = (targetNormGain - normGain) / block
            for (b in 0 until block) {
                normGain += normStep
                val rawL = pcm[idx] * scale
                val rawR = if (channels == 2) pcm[idx + 1] * scale else rawL
                val inL = rawL * normGain
                val inR = rawR * normGain
                val peakIn = max(abs(inL), abs(inR))
                envelope = if (peakIn > envelope) envelope + (peakIn - envelope) * attack
                else envelope + (peakIn - envelope) * release
                gain += gainStep
                amount = if (target > amount) minOf(target, amount + toggleStep) else maxOf(target, amount - toggleStep)

                var l = inL * gain
                var r = inR * gain
                val peakOut = max(abs(l), abs(r)) * limiterGain
                limiterGain = if (peakOut > Ceiling) limiterGain * Ceiling / peakOut
                else limiterGain + (1f - limiterGain) * limiterRelease
                if (limiterGain < deepest) deepest = limiterGain
                l *= limiterGain
                r *= limiterGain

                pcm[idx] = toPcm(inL + (l - inL) * amount)
                if (channels == 2) {
                    pcm[idx + 1] = toPcm(inR + (r - inR) * amount)
                    idx += 2
                } else {
                    idx++
                }
            }
            f += block
        }
        // compressor and limiter together, for the meter
        service.loudnessReductionDb = (mostReduction + 20f * log10(max(deepest, 1e-6f))) * amount
        out.asShortBuffer().put(pcm, 0, count)
        out.position(count * 2)
        out.flip()
    }

    private fun replaceOutputBuffer(size: Int): ByteBuffer {
        if (buffer.capacity() < size) {
            buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        } else {
            buffer.clear()
        }
        outputBuffer = buffer
        return buffer
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === EMPTY_BUFFER

    @Deprecated("Deprecated in Java")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        val format = pendingFormat
        if (format != AudioProcessor.AudioFormat.NOT_SET) {
            sampleRate = format.sampleRate
            channels = format.channelCount
            attack = 1f - exp(-1f / (0.008f * sampleRate))
            release = 1f - exp(-1f / (0.18f * sampleRate))
            limiterRelease = 1f - exp(-1f / (0.08f * sampleRate))
        }
        val params = service.loudness
        amount = if (params.enabled) 1f else 0f
        envelope = 0f
        limiterGain = 1f
        gain = 10f.pow(params.boostDb.coerceIn(0f, 12f) / 20f)
        val normBoostDb = if (service.normalize) level.boostDb.coerceIn(0f, 3f) else 0f
        normGain = if (normBoostDb > 0.01f) 10f.pow(normBoostDb / 20f) else 1f
    }

    override fun reset() {
        flush()
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        sampleRate = 0
        channels = 0
    }

    companion object {
        private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private const val Block = 32
        private const val ToggleSeconds = 0.15f
        private const val Ceiling = 0.944f
        private const val Knee = 0.95f

        private fun toPcm(sample: Float): Short {
            val a = abs(sample)
            val shaped = if (a <= Knee) sample else {
                (Knee + (1f - Knee) * tanh((a - Knee) / (1f - Knee))) * if (sample < 0) -1f else 1f
            }
            return (shaped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
