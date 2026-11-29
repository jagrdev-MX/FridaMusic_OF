package com.mochyy.mochymusic.playback.analysis

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/** itu-r bs.1770-4 loudness with ebu r128 gating, plus ebu tech 3342 loudness range, fed every sample */
internal class LoudnessMeter(private val sampleRate: Int, private val channels: Int) {

    // the k-weighting's two stages for this rate, from their analog prototypes the way libebur128 derives them
    private val shelfB = DoubleArray(3)
    private val shelfA = DoubleArray(3)
    private val highB = doubleArrayOf(1.0, -2.0, 1.0)
    private val highA = DoubleArray(3)

    // each channel's filter memory: two per stage
    private val state = DoubleArray(channels * 4)
    private val weights = DoubleArray(channels) { weightOf(it, channels) }

    // sub-blocks of 100 ms end on whole samples counted from the start, so a rate like 22050 never drifts
    private var framesSeen = 0L
    private var subFill = 0
    private var subEnergy = 0.0
    private var subIndex = 0
    private var nextBoundary = boundaryOf(1)

    // the last 30 sub-blocks of 100 ms, enough for a 3 s short-term window
    private val recent = DoubleArray(30)
    private val momentary = GrowingDoubles()
    private val shortTerm = GrowingDoubles()
    private var maxMomentary = 0.0
    private var maxMomentaryAt = 0
    private var maxShortTerm = 0.0
    private var maxShortTermAt = 0

    init {
        var k = tan(PI * 1681.974450955533 / sampleRate)
        val vh = 10.0.pow(3.999843853973347 / 20.0)
        val vb = vh.pow(0.4996667741545416)
        var q = 0.7071752369554196
        var a0 = 1.0 + k / q + k * k
        shelfB[0] = (vh + vb * k / q + k * k) / a0
        shelfB[1] = 2.0 * (k * k - vh) / a0
        shelfB[2] = (vh - vb * k / q + k * k) / a0
        shelfA[1] = 2.0 * (k * k - 1.0) / a0
        shelfA[2] = (1.0 - k / q + k * k) / a0

        k = tan(PI * 38.13547087602444 / sampleRate)
        q = 0.5003270373238773
        a0 = 1.0 + k / q + k * k
        highA[1] = 2.0 * (k * k - 1.0) / a0
        highA[2] = (1.0 - k / q + k * k) / a0
    }

    /** interleaved samples, [frames] of them */
    fun add(samples: FloatArray, frames: Int) {
        for (f in 0 until frames) {
            val base = f * channels
            var energy = 0.0
            for (c in 0 until channels) {
                val weight = weights[c]
                if (weight == 0.0) continue
                val s = c * 4
                // two direct form ii transposed biquads, the shelf then the high-pass
                val x = samples[base + c].toDouble()
                val y1 = shelfB[0] * x + state[s]
                state[s] = shelfB[1] * x - shelfA[1] * y1 + state[s + 1]
                state[s + 1] = shelfB[2] * x - shelfA[2] * y1
                val y2 = highB[0] * y1 + state[s + 2]
                state[s + 2] = highB[1] * y1 - highA[1] * y2 + state[s + 3]
                state[s + 3] = highB[2] * y1 - highA[2] * y2
                energy += weight * y2 * y2
            }
            subEnergy += energy
            subFill++
            framesSeen++
            if (framesSeen >= nextBoundary) closeSubBlock()
        }
    }

    // 100 ms are in: one more momentary block (400 ms) and short-term window (3 s), each 75% or more overlapped
    private fun closeSubBlock() {
        recent[subIndex % recent.size] = subEnergy / subFill
        subIndex++
        nextBoundary = boundaryOf(subIndex + 1)
        subEnergy = 0.0
        subFill = 0
        if (subIndex >= 4) {
            val block = meanOfLast(4)
            momentary.add(block)
            if (block > maxMomentary) { maxMomentary = block; maxMomentaryAt = subIndex - 4 }
        }
        if (subIndex >= 30) {
            val window = meanOfLast(30)
            shortTerm.add(window)
            if (window > maxShortTerm) { maxShortTerm = window; maxShortTermAt = subIndex - 30 }
        }
    }

    private fun boundaryOf(blocks: Int): Long = Math.round(blocks * sampleRate / 10.0)

    private fun meanOfLast(count: Int): Double {
        var sum = 0.0
        for (i in 1..count) sum += recent[(subIndex - i) % recent.size]
        return sum / count
    }

    fun finish(curveStepMs: Int): Loudness {
        val blocks = momentary.toArray()
        val windows = shortTerm.toArray()
        val integrated = gatedLoudness(blocks, relativeGateLu = 10.0)
        return Loudness(
            integratedLufs = integrated,
            rangeLu = loudnessRange(windows),
            maxMomentaryLufs = lufs(maxMomentary),
            maxMomentaryAtMs = maxMomentaryAt * 100L,
            maxShortTermLufs = lufs(maxShortTerm),
            maxShortTermAtMs = maxShortTermAt * 100L,
            curve = curve(windows, blocks, curveStepMs),
            curveStepMs = curveStepMs,
        )
    }

    // blocks quieter than -70 lufs, then than the gated mean minus the relative gate, don't count
    private fun gatedLoudness(blocks: DoubleArray, relativeGateLu: Double): Float {
        val absolute = energyOf(AbsoluteGateLufs)
        var sum = 0.0
        var count = 0
        for (b in blocks) if (b > absolute) { sum += b; count++ }
        if (count == 0) return Float.NEGATIVE_INFINITY
        val relative = energyOf(lufs(sum / count) - relativeGateLu)
        sum = 0.0
        count = 0
        for (b in blocks) if (b > absolute && b > relative) { sum += b; count++ }
        return if (count == 0) Float.NEGATIVE_INFINITY else lufs(sum / count)
    }

    // tech 3342: short-term values past both gates (-70 lufs, and 20 lu under their mean), 95th minus 10th percentile
    private fun loudnessRange(windows: DoubleArray): Float {
        val absolute = energyOf(AbsoluteGateLufs)
        var sum = 0.0
        var count = 0
        for (w in windows) if (w > absolute) { sum += w; count++ }
        if (count == 0) return 0f
        val relative = energyOf(lufs(sum / count) - 20.0)
        val kept = windows.filter { it > absolute && it > relative }.map { lufs(it) }.sorted()
        if (kept.size < 2) return 0f
        return (percentile(kept, 0.95) - percentile(kept, 0.10)).coerceAtLeast(0f)
    }

    private fun percentile(sorted: List<Float>, at: Double): Float {
        val position = (sorted.size - 1) * at
        val low = position.toInt()
        val high = minOf(low + 1, sorted.lastIndex)
        val fraction = (position - low).toFloat()
        return sorted[low] + (sorted[high] - sorted[low]) * fraction
    }

    // a short song never fills a 3 s window, so its curve falls back to the momentary blocks
    private fun curve(windows: DoubleArray, blocks: DoubleArray, stepMs: Int): FloatArray {
        val source = if (windows.isNotEmpty()) windows else blocks
        val every = (stepMs / 100).coerceAtLeast(1)
        return FloatArray((source.size + every - 1) / every) { lufs(source[it * every]) }
    }

    private class GrowingDoubles {
        private var values = DoubleArray(1024)
        var size = 0
            private set

        fun add(value: Double) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun toArray(): DoubleArray = values.copyOf(size)
    }

    private companion object {
        const val AbsoluteGateLufs = -70.0

        fun lufs(energy: Double): Float = if (energy <= 0.0) Float.NEGATIVE_INFINITY else (-0.691 + 10.0 * log10(energy)).toFloat()

        fun energyOf(lufs: Double): Double = 10.0.pow((lufs + 0.691) / 10.0)

        // the standard's channel weights for 5.1 (l, r, c, lfe, ls, rs): the lfe doesn't count and the surrounds count 1.41
        fun weightOf(channel: Int, channels: Int): Double = when {
            channels < 6 -> 1.0
            channel == 3 -> 0.0
            channel >= 4 -> 1.41
            else -> 1.0
        }
    }
}
