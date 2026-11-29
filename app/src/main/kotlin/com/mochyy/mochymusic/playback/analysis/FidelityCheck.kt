package com.mochyy.mochymusic.playback.analysis

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** reads the long-term spectrum for a codec's brick-wall low-pass, and scores the master */
internal object FidelityCheck {

    // a cd master's own anti-alias filter sits from about 20.5 khz up; a wall under it was put there by a lossy encoder
    private const val LossyCeilingHz = 20_500f
    // a hi-res file whose content stops here was made from a 44.1 or 48 khz master
    private const val UpsampledCeilingHz = 24_500f
    // drops steeper than this across one khz don't happen in recorded sound
    private const val WallDbPerKhz = 24f
    // 16-bit dither reads about -123 db a bin here; a lossy decoder's leftovers under -140 aren't sound
    private const val LowestFloorDb = -140f
    // a band top this loud is music, not dither
    private const val SoundAtTopDb = -110f

    /** [average] and [peak] are power per bin, [binHz] apart, from 0 hz to nyquist */
    fun judge(average: FloatArray, peak: FloatArray, binHz: Float, sampleRate: Int, lossless: Boolean): Fidelity {
        val smoothBins = max(1, (150f / binHz).roundToInt())
        val avgDb = smoothDb(average, smoothBins)
        val peakDb = smoothDb(peak, smoothBins)
        val nyquist = sampleRate / 2f
        val lastBin = min(avgDb.lastIndex, (nyquist * 0.995f / binHz).toInt())
        val firstBin = (1_000f / binHz).toInt().coerceAtMost(lastBin)

        // the floor is what's left at the very top of the band; if there's still sound up there, the song simply reaches the top
        val topFrom = (nyquist * 0.975f / binHz).toInt().coerceIn(firstBin, lastBin)
        val topLevel = avgDb.copyOfRange(topFrom, lastBin + 1).sorted().let { it[it.size / 2] }
        val floor = max(topLevel, LowestFloorDb)
        val reachBin = if (topLevel > SoundAtTopDb) lastBin else (lastBin downTo firstBin).firstOrNull { avgDb[it] > floor + 12f } ?: firstBin
        val reachHz = reachBin * binHz

        val wall = steepestDrop(peakDb, avgDb, binHz, firstBin, lastBin, floor)
        val cutoffHz = wall?.first
        val sharpness = wall?.second ?: 0f
        val wallConfidence = ((sharpness - 18f) / 22f).coerceIn(0f, 1f) * 0.39f + 0.6f

        if (!lossless) {
            return Fidelity(Fidelity.Verdict.LossyStream, 1f, cutoffHz, reachHz)
        }
        return when {
            cutoffHz != null && cutoffHz < LossyCeilingHz -> Fidelity(Fidelity.Verdict.LossyTranscode, wallConfidence, cutoffHz, reachHz)
            sampleRate >= 88_200 && cutoffHz != null && cutoffHz < UpsampledCeilingHz -> Fidelity(Fidelity.Verdict.Upsampled, wallConfidence, cutoffHz, reachHz)
            sampleRate >= 88_200 && reachHz < UpsampledCeilingHz -> Fidelity(Fidelity.Verdict.Upsampled, 0.6f, null, reachHz)
            // reaching close to the top with no wall on the way is what a real lossless master looks like
            reachHz >= min(18_000f, nyquist * 0.8f) -> Fidelity(Fidelity.Verdict.Lossless, if (reachHz >= 19_500f) 0.96f else 0.85f, cutoffHz, reachHz)
            // a soft song with little up top gives nothing to judge by either way
            else -> Fidelity(Fidelity.Verdict.Unclear, 0.5f, cutoffHz, reachHz)
        }
    }

    /** where the spectrum falls hardest within one khz and stays down, and how many db it falls there */
    private fun steepestDrop(peakDb: FloatArray, avgDb: FloatArray, binHz: Float, firstBin: Int, lastBin: Int, floor: Float): Pair<Float, Float>? {
        val span = max(2, (1_000f / binHz).roundToInt())
        val from = max(firstBin, (4_000f / binHz).toInt())
        var bestAt = -1
        var bestDrop = 0f
        for (i in from until lastBin - span) {
            // the peak-hold has every cymbal crash in it, so only a real filter makes it fall this hard
            val drop = min(peakDb[i] - peakDb[i + span], avgDb[i] - avgDb[i + span])
            if (drop > bestDrop) {
                bestDrop = drop
                bestAt = i
            }
        }
        if (bestAt < 0 || bestDrop < WallDbPerKhz) return null
        // past the wall it has to stay down near the floor, not climb back like a notch
        val after = bestAt + span
        val tail = avgDb.copyOfRange(after, max(after + 1, min(lastBin + 1, after + span * 3)))
        if (tail.isEmpty() || tail.average() > floor + 10f) return null
        // the wall's knee: the last bin before it starts to fall away from its level
        val level = avgDb[bestAt]
        var knee = bestAt
        while (knee < after && avgDb[knee + 1] > level - 6f) knee++
        return knee * binHz to bestDrop
    }

    private fun smoothDb(power: FloatArray, radius: Int): FloatArray {
        val prefix = DoubleArray(power.size + 1)
        for (i in power.indices) prefix[i + 1] = prefix[i] + power[i]
        return FloatArray(power.size) { i ->
            val a = max(0, i - radius)
            val b = min(power.size, i + radius + 1)
            SpectrumMeter.powerDb((prefix[b] - prefix[a]) / (b - a))
        }
    }

    /** how the energy splits between the regions people talk about, from the average power per bin */
    fun tone(average: FloatArray, binHz: Float): Tone {
        var total = 0.0
        val bands = DoubleArray(5)
        for (k in 1 until average.size) {
            val hz = k * binHz
            val band = when {
                hz < 20f -> 0
                hz < 250f -> 1
                hz < 4_000f -> 2
                hz < 12_000f -> 3
                else -> 4
            }
            bands[band] += average[k].toDouble()
            total += average[k]
        }
        fun share(band: Int): Float = if (total <= 0.0 || bands[band] <= 0.0) -120f else (10.0 * log10(bands[band] / total)).toFloat().coerceAtLeast(-120f)
        return Tone(subDb = share(0), bassDb = share(1), midDb = share(2), trebleDb = share(3), airDb = share(4))
    }

    /** dynamics out of 50 (dr 4 is nothing, dr 14 full marks), true peak and clipping out of 25 each */
    fun mastering(dr: Int, truePeakDb: Float, clippedRuns: Int, durationMs: Long): Mastering {
        val dynamics = (((dr - 4f) / 10f).coerceIn(0f, 1f) * 50f).roundToInt()
        // a true peak at -1 dbtp or under leaves room for any converter; +1.5 and over clips on most
        val peaks = (((1.5f - truePeakDb) / 2.5f).coerceIn(0f, 1f) * 25f).roundToInt()
        val minutes = (durationMs / 60_000f).coerceAtLeast(0.5f)
        val clipping = (25f - clippedRuns / minutes * 5f).coerceIn(0f, 25f).roundToInt()
        return Mastering(score = dynamics + peaks + clipping, dynamics = dynamics, peaks = peaks, clipping = clipping)
    }
}
