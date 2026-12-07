package com.mochyy.mochymusic.playback.analysis

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** one channel's peak, rms, dc, clipping and its dr meter blocks, fed straight from the interleaved samples */
internal class ChannelMeter(private val sampleRate: Int) {
    var peak = 0f
        private set
    var peakAt = 0L
        private set
    var sumSquares = 0.0
        private set
    private var sum = 0.0
    private var count = 0L

    // the dr meter reads the song in 3 second blocks: each block's peak and its rms
    private val blockLength = sampleRate * 3
    private var blockFill = 0
    private var blockPeak = 0f
    private var blockSquares = 0.0
    private var blockPeaks = FloatArray(128)
    private var blockRms = FloatArray(128)
    private var blocks = 0

    private var clipRun = 0
    private var clippedRuns = 0
    private var overs = 0L

    /** this channel's samples out of [samples], every [stride]th from [offset], the first being song sample [startIndex] */
    fun add(samples: FloatArray, offset: Int, stride: Int, frames: Int, startIndex: Long) {
        var i = offset
        for (f in 0 until frames) {
            val x = samples[i]
            i += stride
            val level = abs(x)
            if (level > peak) {
                peak = level
                peakAt = startIndex + f
            }
            val square = x.toDouble() * x
            sumSquares += square
            sum += x
            if (level > 1f) overs++
            // three samples in a row pinned at full scale is a clip, the same rule most meters use
            if (level >= ClipLevel) {
                clipRun++
                if (clipRun == 3) clippedRuns++
            } else {
                clipRun = 0
            }
            if (level > blockPeak) blockPeak = level
            blockSquares += square
            if (++blockFill == blockLength) closeBlock()
        }
        count += frames
    }

    private fun closeBlock() {
        if (blocks == blockPeaks.size) {
            blockPeaks = blockPeaks.copyOf(blocks * 2)
            blockRms = blockRms.copyOf(blocks * 2)
        }
        // the dr meter's rms carries a factor of two, so a full-scale sine reads 0 db like its peak
        blockPeaks[blocks] = blockPeak
        blockRms[blocks] = sqrt(2.0 * blockSquares / blockFill).toFloat()
        blocks++
        blockFill = 0
        blockPeak = 0f
        blockSquares = 0.0
    }

    fun finish(): ChannelLevels {
        // the last part block counts once it's a second long, a shorter tail would only skew the top fifth
        if (blockFill >= sampleRate || blocks == 0 && blockFill > 0) closeBlock()
        val rms = if (count > 0) sqrt(sumSquares / count) else 0.0
        return ChannelLevels(
            peakDb = db(peak.toDouble()),
            peakAtMs = peakAt * 1_000L / sampleRate,
            rmsDb = db(rms),
            dr = dynamicRange(),
            dcPercent = if (count > 0) (sum / count * 100.0).toFloat() else 0f,
            clippedRuns = clippedRuns,
            overs = overs,
        )
    }

    // the pleasurize music foundation's dr: second-highest block peak over the rms of the loudest fifth of blocks
    private fun dynamicRange(): Float {
        if (blocks == 0) return 0f
        val peaks = blockPeaks.copyOf(blocks).sortedArray()
        val secondPeak = if (blocks >= 2) peaks[blocks - 2] else peaks[blocks - 1]
        val rms = blockRms.copyOf(blocks).sortedArray()
        val loudest = max(1, (blocks * 0.2).toInt())
        var squares = 0.0
        for (i in blocks - loudest until blocks) squares += rms[i].toDouble() * rms[i]
        val top = sqrt(squares / loudest)
        if (top <= 0.0 || secondPeak <= 0f) return 0f
        return (20.0 * log10(secondPeak / top)).toFloat().coerceAtLeast(0f)
    }

    companion object {
        // one step under the 16-bit top (32766 of 32768), so a limiter's ceiling at -0.1 db never counts
        const val ClipLevel = 32_766f / 32_768f

        fun db(level: Double): Float = if (level <= 0.0) Float.NEGATIVE_INFINITY else (20.0 * log10(level)).toFloat()
    }
}
