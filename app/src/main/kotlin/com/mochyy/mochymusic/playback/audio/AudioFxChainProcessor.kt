package com.mochyy.mochymusic.playback.audio

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.eq.audio.CustomEqualizerAudioProcessor
import com.mochyy.mochymusic.eq.audio.EightDAudioProcessor
import com.mochyy.mochymusic.eq.audio.LoudnessAudioProcessor
import com.mochyy.mochymusic.eq.audio.ReverbAudioProcessor
import com.mochyy.mochymusic.eq.audio.SpatialAudioProcessor
import com.mochyy.mochymusic.eq.audio.StageAudioProcessor
import com.mochyy.mochymusic.eq.mixer.MixerAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

// single media3 stage that skips idle fx and inspectors in place instead of copying every buffer ten times
@UnstableApi
@Suppress("DEPRECATION")
class AudioFxChainProcessor(
    private val eq: CustomEqualizerAudioProcessor,
    private val mixer: MixerAudioProcessor,
    private val stage: StageAudioProcessor,
    private val spatial: SpatialAudioProcessor,
    private val reverb: ReverbAudioProcessor,
    private val loudness: LoudnessAudioProcessor,
    private val eightD: EightDAudioProcessor,
    private val silence: SilenceDetectorAudioProcessor,
    private val haptic: HapticAudioProcessor,
    private val crossmix: CrossmixTransitionAudioProcessor,
) : AudioProcessor {

    private var activeMask = 0
    private var pendingMask = 0
    private var configuredOutput = AudioProcessor.AudioFormat.NOT_SET
    private var passthroughBuffer: ByteBuffer = EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    private var inputEnded = false

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        var fmt = inputAudioFormat
        var mask = 0

        fun tryConfigure(bit: Int, processor: AudioProcessor) {
            val out = try {
                processor.configure(fmt)
            } catch (_: AudioProcessor.UnhandledAudioFormatException) {
                AudioProcessor.AudioFormat.NOT_SET
            }
            if (out != AudioProcessor.AudioFormat.NOT_SET && processor.isActive()) {
                mask = mask or bit
                fmt = out
            }
        }

        tryConfigure(BitEq, eq)
        tryConfigure(BitMixer, mixer)
        tryConfigure(BitStage, stage)
        tryConfigure(BitSpatial, spatial)
        tryConfigure(BitReverb, reverb)
        tryConfigure(BitLoudness, loudness)
        tryConfigure(BitEightD, eightD)
        tryConfigure(BitSilence, silence)
        tryConfigure(BitHaptic, haptic)
        tryConfigure(BitCrossmix, crossmix)

        pendingMask = mask
        configuredOutput = if (mask != 0) fmt else AudioProcessor.AudioFormat.NOT_SET
        return configuredOutput
    }

    override fun isActive(): Boolean = pendingMask != 0

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) {
            if (inputEnded && (activeMask and BitEq) != 0 && !eq.isEnded()) {
                eq.queueInput(inputBuffer)
                val tail = eq.getOutput()
                if (tail.hasRemaining()) {
                    outputBuffer = runDownstream(tail, ownedStart = true)
                }
            }
            return
        }

        var cur = inputBuffer
        var owned = false

        if ((activeMask and BitEq) != 0) {
            eq.queueInput(cur)
            cur = eq.getOutput()
            owned = true
            if (!cur.hasRemaining()) {
                outputBuffer = EMPTY_BUFFER
                return
            }
        }

        outputBuffer = runDownstream(cur, owned)
    }

    private fun runDownstream(start: ByteBuffer, ownedStart: Boolean): ByteBuffer {
        var cur = start
        var owned = ownedStart

        if ((activeMask and BitMixer) != 0 && !mixer.canBypass()) {
            mixer.queueInput(cur)
            cur = mixer.getOutput()
            owned = true
        }
        if ((activeMask and BitStage) != 0 && !stage.canBypass()) {
            stage.queueInput(cur)
            cur = stage.getOutput()
            owned = true
        }
        if ((activeMask and BitSpatial) != 0 && !spatial.canBypass()) {
            spatial.queueInput(cur)
            cur = spatial.getOutput()
            owned = true
        }
        if ((activeMask and BitReverb) != 0 && !reverb.canBypass()) {
            reverb.queueInput(cur)
            cur = reverb.getOutput()
            owned = true
        }
        if ((activeMask and BitLoudness) != 0 && !loudness.canBypass()) {
            loudness.queueInput(cur)
            cur = loudness.getOutput()
            owned = true
        }
        if ((activeMask and BitEightD) != 0 && !eightD.canBypass()) {
            eightD.queueInput(cur)
            cur = eightD.getOutput()
            owned = true
        }
        if ((activeMask and BitSilence) != 0 && !silence.canBypass()) {
            silence.inspect(cur)
        }
        if ((activeMask and BitHaptic) != 0 && !haptic.canBypass()) {
            haptic.inspect(cur)
        }
        if ((activeMask and BitCrossmix) != 0) {
            if (crossmix.canBypass()) {
                crossmix.advanceIdleClock(cur.remaining())
            } else {
                crossmix.queueInput(cur)
                cur = crossmix.getOutput()
                owned = true
            }
        }

        // never hand back the codec's own input buffer unowned since media3 releases it once consumed
        if (!owned) {
            val size = cur.remaining()
            if (passthroughBuffer.capacity() < size) {
                passthroughBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
            } else {
                passthroughBuffer.clear()
            }
            passthroughBuffer.put(cur)
            passthroughBuffer.flip()
            return passthroughBuffer
        }
        return cur
    }

    override fun queueEndOfStream() {
        if (inputEnded) return
        inputEnded = true
        if ((activeMask and BitEq) != 0) eq.queueEndOfStream()
        if ((activeMask and BitMixer) != 0) mixer.queueEndOfStream()
        if ((activeMask and BitStage) != 0) stage.queueEndOfStream()
        if ((activeMask and BitSpatial) != 0) spatial.queueEndOfStream()
        if ((activeMask and BitReverb) != 0) reverb.queueEndOfStream()
        if ((activeMask and BitLoudness) != 0) loudness.queueEndOfStream()
        if ((activeMask and BitEightD) != 0) eightD.queueEndOfStream()
        if ((activeMask and BitSilence) != 0) silence.queueEndOfStream()
        if ((activeMask and BitHaptic) != 0) haptic.queueEndOfStream()
        if ((activeMask and BitCrossmix) != 0) crossmix.queueEndOfStream()
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean =
        inputEnded && ((activeMask and BitEq) == 0 || eq.isEnded()) && outputBuffer === EMPTY_BUFFER

    @Deprecated("Deprecated in Java")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        activeMask = pendingMask
        if ((activeMask and BitEq) != 0) eq.flush()
        if ((activeMask and BitMixer) != 0) mixer.flush()
        if ((activeMask and BitStage) != 0) stage.flush()
        if ((activeMask and BitSpatial) != 0) spatial.flush()
        if ((activeMask and BitReverb) != 0) reverb.flush()
        if ((activeMask and BitLoudness) != 0) loudness.flush()
        if ((activeMask and BitEightD) != 0) eightD.flush()
        if ((activeMask and BitSilence) != 0) silence.flush()
        if ((activeMask and BitHaptic) != 0) haptic.flush()
        if ((activeMask and BitCrossmix) != 0) crossmix.flush()
    }

    override fun reset() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        activeMask = 0
        pendingMask = 0
        configuredOutput = AudioProcessor.AudioFormat.NOT_SET
        eq.reset()
        mixer.reset()
        stage.reset()
        spatial.reset()
        reverb.reset()
        loudness.reset()
        eightD.reset()
        silence.reset()
        haptic.reset()
        crossmix.reset()
    }

    private companion object {
        private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private const val BitEq = 1 shl 0
        private const val BitMixer = 1 shl 1
        private const val BitStage = 1 shl 2
        private const val BitSpatial = 1 shl 3
        private const val BitReverb = 1 shl 4
        private const val BitLoudness = 1 shl 5
        private const val BitEightD = 1 shl 6
        private const val BitSilence = 1 shl 7
        private const val BitHaptic = 1 shl 8
        private const val BitCrossmix = 1 shl 9
    }
}
