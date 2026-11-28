package com.mochyy.mochymusic.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.eq.AudioFxService
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class EightDParams(
    val enabled: Boolean = false,
    val rotationSpeedHz: Float = 0.15f,
    val depth: Float = 0.85f,
    val reverbLevel: Float = 0.4f,
)

// pans the song slowly around the head, the 8d card in audio fx sets how fast and how far
@UnstableApi
class EightDAudioProcessor(private val audioFx: AudioFxService) : BaseAudioProcessor() {
    private var sampleRate = 0
    private var phase = 0.0
    private var smoothedEnabled = 0f
    private var smoothedDepth = 0f
    private var pcm = ShortArray(0)

    // skips the buffer copy while 8d panning is turned off and settled
    fun canBypass(): Boolean = sampleRate <= 0 || (!audioFx.eightD.enabled && smoothedEnabled == 0f)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            sampleRate = 0
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val byteCount = input.remaining()
        if (byteCount == 0) return
        if (sampleRate <= 0) {
            val output = replaceOutputBuffer(byteCount)
            output.put(input)
            output.flip()
            return
        }

        val settings = audioFx.eightD
        val targetEnabled = if (settings.enabled) 1f else 0f
        // off and faded out, so the song goes through untouched instead of a sin and cos per sample
        if (targetEnabled == 0f && smoothedEnabled == 0f) {
            val output = replaceOutputBuffer(byteCount)
            output.put(input)
            output.flip()
            return
        }

        val targetDepth = settings.depth.coerceIn(0f, 1f)
        val speed = settings.rotationSpeedHz.coerceIn(0.05f, 0.5f).toDouble()
        val smoothingStep = 1f / (sampleRate * SmoothingSeconds).coerceAtLeast(1f)
        val output = replaceOutputBuffer(byteCount).order(ByteOrder.nativeOrder())
        val frameCount = byteCount / StereoFrameBytes
        val sampleCount = frameCount * 2
        if (pcm.size < sampleCount) pcm = ShortArray(sampleCount)
        input.asShortBuffer().get(pcm, 0, sampleCount)
        input.position(input.position() + sampleCount * 2)
        val phaseStep = TwoPi * speed / sampleRate

        var idx = 0
        var frame = 0
        while (frame < frameCount) {
            val block = min(TrigBlockFrames, frameCount - frame)
            val pan = sin(phase) * smoothedDepth
            val theta = (pan + 1.0) * PI / 4.0
            val gainLeft = cos(theta)
            val gainRight = sin(theta)
            for (b in 0 until block) {
                smoothedEnabled = approach(smoothedEnabled, targetEnabled, smoothingStep)
                smoothedDepth = approach(smoothedDepth, targetDepth, smoothingStep)
                val left = pcm[idx].toInt()
                val right = pcm[idx + 1].toInt()
                val processedLeft = left + (left * gainLeft - left) * smoothedEnabled
                val processedRight = right + (right * gainRight - right) * smoothedEnabled
                pcm[idx] = processedLeft.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                pcm[idx + 1] = processedRight.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                idx += 2
            }
            phase = (phase + phaseStep * block) % TwoPi
            frame += block
        }
        output.asShortBuffer().put(pcm, 0, sampleCount)
        output.position(sampleCount * 2)
        output.put(input)
        output.flip()
    }

    override fun onFlush() {
        phase = 0.0
        smoothedEnabled = 0f
        smoothedDepth = audioFx.eightD.depth.coerceIn(0f, 1f)
    }

    override fun onReset() {
        sampleRate = 0
        phase = 0.0
        smoothedEnabled = 0f
        smoothedDepth = 0f
    }

    private fun approach(current: Float, target: Float, step: Float): Float = when {
        current < target -> min(target, current + step)
        current > target -> max(target, current - step)
        else -> current
    }

    private companion object {
        const val StereoFrameBytes = 4
        const val TrigBlockFrames = 16
        const val SmoothingSeconds = 0.01f
        const val TwoPi = 2.0 * PI
    }
}
