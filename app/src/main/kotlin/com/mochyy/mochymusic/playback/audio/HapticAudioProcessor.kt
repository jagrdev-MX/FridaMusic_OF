package com.mochyy.mochymusic.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.constants.HapticFocus
import com.mochyy.mochymusic.constants.HapticSensitivity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

@UnstableApi
@Suppress("DEPRECATION")
class HapticAudioProcessor(
    private val onHapticUpdate: (Int, Boolean) -> Unit
) : AudioProcessor {

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    // what configure asked for, taken up at the next flush: until then the audio still arriving is in the last song's format
    private var pendingFormat = AudioProcessor.AudioFormat.NOT_SET

    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    // kept and reused: getOutput hands outputBuffer back as empty, so sizing against it made a new direct buffer for every block of audio
    private var buffer: ByteBuffer = EMPTY_BUFFER
    private var pcm = ShortArray(0)
    private var inputEnded = false

    @Volatile
    var enabled: Boolean = false

    @Volatile
    var sensitivity: HapticSensitivity = HapticSensitivity.MEDIUM

    @Volatile
    var focus: HapticFocus = HapticFocus.VIBE

    private var smoothedAmplitude: Float = 0f

    private var lastVibrateTimeMs: Long = 0
    private val hapticUpdateIntervalMs: Long = 30

    private var longTermRms: Double = 0.0
    private var shortTermRms: Double = 0.0
    private var lastKickTimeMs: Long = 0

    private var filterState1: Double = 0.0
    private var filterState2: Double = 0.0

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        pendingFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean = true

    fun canBypass(): Boolean = !enabled || sampleRate <= 0 || channelCount <= 0

    // inspects audio in place without allocating or copying the direct buffer
    fun inspect(inputBuffer: ByteBuffer) {
        if (enabled && sampleRate > 0 && channelCount > 0 && inputBuffer.hasRemaining()) {
            processHaptics(inputBuffer)
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) {
            outputBuffer = EMPTY_BUFFER
            return
        }

        if (enabled && sampleRate > 0 && channelCount > 0) {
            processHaptics(inputBuffer)
        }

        val out = replaceOutputBuffer(inputBuffer.remaining())
        out.put(inputBuffer)
        out.flip()
    }

    private var filterState3: Double = 0.0
    private var filterState4: Double = 0.0

    private fun processHaptics(inputBuffer: ByteBuffer) {
        val sampleCount = inputBuffer.remaining() / 2
        val totalSamples = (sampleCount / channelCount) * channelCount
        if (totalSamples <= 0) return
        if (pcm.size < totalSamples) pcm = ShortArray(totalSamples)
        inputBuffer.order(ByteOrder.nativeOrder())
        inputBuffer.asShortBuffer().get(pcm, 0, totalSamples)

        var sumSquares = 0.0
        val currentFocus = focus
        for (i in 0 until totalSamples) {
            val sampleValue = pcm[i].toDouble()
            val filteredValue = when (currentFocus) {
                HapticFocus.BALANCE -> sampleValue
                HapticFocus.BASS -> {
                    filterState1 += 0.034 * (sampleValue - filterState1)
                    filterState1
                }
                HapticFocus.VOCAL -> {
                    val hp = 0.959 * (filterState1 + sampleValue - filterState2)
                    filterState2 = sampleValue
                    filterState1 = hp
                    val lp = filterState3 + 0.298 * (hp - filterState3)
                    filterState3 = lp
                    lp
                }
                HapticFocus.VIBE -> {
                    filterState1 += 0.12 * (sampleValue - filterState1)
                    filterState1
                }
            }
            sumSquares += filteredValue * filteredValue
        }

        val rms = sqrt(sumSquares / totalSamples)

        val maxRms = when (sensitivity) {
            HapticSensitivity.HIGH -> 6000.0
            HapticSensitivity.MEDIUM -> 12000.0
            HapticSensitivity.LOW -> 22000.0
        }

        var intensity = (rms / maxRms).toFloat().coerceIn(0f, 1f)
        intensity = Math.pow(intensity.toDouble(), 1.5).toFloat()

        if (intensity < 0.03f) {
            intensity = 0f
        }

        val targetAmplitude = intensity * 255f

        val attackSmoothing = 0.4f
        val decaySmoothing = 0.6f

        if (targetAmplitude > smoothedAmplitude) {
            smoothedAmplitude = (smoothedAmplitude * attackSmoothing) + (targetAmplitude * (1f - attackSmoothing))
        } else {
            smoothedAmplitude = (smoothedAmplitude * decaySmoothing) + (targetAmplitude * (1f - decaySmoothing))
        }

        val finalAmplitude = smoothedAmplitude.toInt().coerceIn(0, 255)

        shortTermRms = (shortTermRms * 0.6) + (rms * 0.4)
        longTermRms = (longTermRms * 0.98) + (rms * 0.02)
        val currentTime = System.currentTimeMillis()

        var isHighlight = false

        if (shortTermRms > (longTermRms * 1.6) && shortTermRms > 1500.0) {
            if (currentTime - lastKickTimeMs > 150) {
                isHighlight = true
                lastKickTimeMs = currentTime
            }
        }

        if (currentTime - lastVibrateTimeMs >= hapticUpdateIntervalMs) {
            lastVibrateTimeMs = currentTime

            if (isHighlight) {

                onHapticUpdate(finalAmplitude.coerceAtLeast(150), true)
            } else if (finalAmplitude > 40) {

                onHapticUpdate(finalAmplitude / 4, false)
            }
        }
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val output = outputBuffer
        outputBuffer = EMPTY_BUFFER
        return output
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === EMPTY_BUFFER

    @Deprecated("Deprecated in AudioProcessor")
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        smoothedAmplitude = 0f
        if (pendingFormat != AudioProcessor.AudioFormat.NOT_SET) {
            sampleRate = pendingFormat.sampleRate
            channelCount = pendingFormat.channelCount
            encoding = pendingFormat.encoding
        }
    }

    @Deprecated("Deprecated in AudioProcessor")
    override fun reset() {
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        flush()
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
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

    companion object {
        private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}
