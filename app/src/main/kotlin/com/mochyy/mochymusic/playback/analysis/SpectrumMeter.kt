package com.mochyy.mochymusic.playback.analysis

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** the song's spectrogram and long-term spectrum: a blackman-harris stft where a full-scale sine reads 0 db, both channels in one fft */
internal class SpectrumMeter(sampleRate: Int, private val channels: Int, expectedFrames: Long) {
    private val fftSize = when {
        sampleRate <= 48_000 -> 4_096
        sampleRate <= 96_000 -> 8_192
        else -> 16_384
    }
    private val half = fftSize / 2
    private val mask = fftSize - 1
    private val stereo = channels > 1
    val nyquistHz = sampleRate / 2f
    val binHz = sampleRate.toFloat() / fftSize

    // a long song steps further between frames, so a column never holds more than a dozen or so of them
    private val expected = expectedFrames.coerceAtLeast(sampleRate.toLong())
    private val hop = max(fftSize / 4, ceil(expected.toDouble() / (Columns * MaxFramesPerColumn)).toInt())

    private val window = FloatArray(fftSize) { i ->
        val x = 2.0 * PI * i / (fftSize - 1)
        (0.35875 - 0.48829 * cos(x) + 0.14128 * cos(2 * x) - 0.01168 * cos(3 * x)).toFloat()
    }
    // a full-scale sine's bin is the window's sum over two; this squared brings it to 1, 0 db
    private val calibration = 1f / (window.sum() / 2f).pow(2)
    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)
    private val cosTable = FloatArray(half) { cos(2.0 * PI * it / fftSize).toFloat() }
    private val sinTable = FloatArray(half) { sin(2.0 * PI * it / fftSize).toFloat() }
    private val reversed = IntArray(fftSize).also { table ->
        val bits = log2(fftSize.toDouble()).toInt()
        for (i in table.indices) table[i] = Integer.reverse(i) ushr (32 - bits)
    }

    private val left = FloatArray(fftSize)
    private val right = FloatArray(fftSize)
    private var written = 0L
    private var nextStart = 0L

    private val powerLeft = FloatArray(half + 1)
    private val powerRight = FloatArray(half + 1)
    private val powerAll = FloatArray(half + 1)
    private val averagePower = DoubleArray(half + 1)
    private val peakPower = FloatArray(half + 1)
    private var spectra = 0

    // each grid's rows as fractional bin edges, log from 20 hz and linear from 0 hz
    private val logLow = FloatArray(Rows)
    private val logHigh = FloatArray(Rows)
    private val linLow = FloatArray(Rows)
    private val linHigh = FloatArray(Rows)
    private val sums = Array(if (stereo) 6 else 2) { FloatArray(Columns * Rows) }
    private val columnFrames = IntArray(Columns)
    private var lastColumn = -1

    init {
        val ratio = (nyquistHz / LogLowHz).toDouble()
        for (r in 0 until Rows) {
            logLow[r] = (LogLowHz * ratio.pow(r.toDouble() / Rows)).toFloat() / binHz
            logHigh[r] = (LogLowHz * ratio.pow((r + 1.0) / Rows)).toFloat() / binHz
            linLow[r] = r * half.toFloat() / Rows
            linHigh[r] = (r + 1) * half.toFloat() / Rows
        }
    }

    /** interleaved samples; only the first two channels are drawn */
    fun add(samples: FloatArray, frames: Int) {
        for (f in 0 until frames) {
            val base = f * channels
            val at = (written and mask.toLong()).toInt()
            left[at] = samples[base]
            right[at] = if (stereo) samples[base + 1] else 0f
            written++
            if (written - nextStart == fftSize.toLong()) {
                analyseFrame()
                nextStart += hop
            }
        }
    }

    private fun analyseFrame() {
        val oldest = (written and mask.toLong()).toInt()
        for (i in 0 until fftSize) {
            val at = (oldest + i) and mask
            val j = reversed[i]
            re[j] = left[at] * window[i]
            im[j] = right[at] * window[i]
        }
        fft()
        // the two real channels sit in one complex transform: left is its even part, right its odd part
        for (k in 0..half) {
            val nk = (fftSize - k) and mask
            val ar = re[k]
            val ai = im[k]
            val br = re[nk]
            val bi = im[nk]
            val l = ((ar + br) * (ar + br) + (ai - bi) * (ai - bi)) * 0.25f * calibration
            powerLeft[k] = l
            if (stereo) {
                val r = ((ar - br) * (ar - br) + (ai + bi) * (ai + bi)) * 0.25f * calibration
                powerRight[k] = r
                powerAll[k] = (l + r) * 0.5f
                averagePower[k] += powerAll[k].toDouble()
                if (max(l, r) > peakPower[k]) peakPower[k] = max(l, r)
            } else {
                powerAll[k] = l
                averagePower[k] += l.toDouble()
                if (l > peakPower[k]) peakPower[k] = l
            }
        }
        spectra++

        val centre = nextStart + half
        val column = (centre * Columns / expected).toInt().coerceIn(0, Columns - 1)
        if (column > lastColumn) lastColumn = column
        columnFrames[column]++
        val base = column * Rows
        fold(powerAll, logLow, logHigh, sums[0], base)
        fold(powerAll, linLow, linHigh, sums[1], base)
        if (stereo) {
            fold(powerLeft, logLow, logHigh, sums[2], base)
            fold(powerLeft, linLow, linHigh, sums[3], base)
            fold(powerRight, logLow, logHigh, sums[4], base)
            fold(powerRight, linLow, linHigh, sums[5], base)
        }
    }

    // a row wider than a bin takes its loudest bin, so a tone never thins out; a narrower one reads between its two bins
    private fun fold(power: FloatArray, low: FloatArray, high: FloatArray, into: FloatArray, base: Int) {
        for (r in 0 until Rows) {
            val a = low[r]
            val b = high[r]
            val value = if (b - a < 1f) {
                val x = (a + b) * 0.5f
                val i0 = x.toInt().coerceIn(0, half - 1)
                val u = x - i0
                power[i0] * (1f - u) + power[i0 + 1] * u
            } else {
                var loudest = 0f
                val to = min(b.toInt(), half)
                for (i in a.toInt()..to) if (power[i] > loudest) loudest = power[i]
                loudest
            }
            into[base + r] += value
        }
    }

    /** the log view of everything so far, for drawing while the rest decodes */
    fun preview(): ByteArray = quantize(sums[0], remap = false)

    /** the average power per bin over the song, and the loudest each bin got, 0..nyquist */
    fun longTerm(): Pair<FloatArray, FloatArray> {
        val count = spectra.coerceAtLeast(1)
        return FloatArray(half + 1) { (averagePower[it] / count).toFloat() } to peakPower.copyOf()
    }

    fun spectrum(points: Int = SpectrumPoints): Spectrum {
        val (average, peak) = longTerm()
        val perPoint = (half + 1f) / points
        val averageDb = FloatArray(points)
        val peakDb = FloatArray(points)
        for (p in 0 until points) {
            val from = (p * perPoint).toInt()
            val to = max(from, ((p + 1) * perPoint).toInt() - 1).coerceAtMost(half)
            var sum = 0.0
            var loudest = 0f
            for (k in from..to) {
                sum += average[k]
                if (peak[k] > loudest) loudest = peak[k]
            }
            averageDb[p] = powerDb(sum / (to - from + 1))
            peakDb[p] = powerDb(loudest.toDouble())
        }
        return Spectrum(nyquistHz, averageDb, peakDb)
    }

    fun spectrogram(): Spectrogram {
        val grids = arrayOfNulls<ByteArray>(6)
        grids[0] = quantize(sums[0], remap = true)
        grids[1] = quantize(sums[1], remap = true)
        if (stereo) for (g in 2 until 6) grids[g] = quantize(sums[g], remap = true)
        return Spectrogram(Columns, Rows, LogLowHz, nyquistHz, grids)
    }

    // the mean power of each cell in db as a byte; a song shorter than it said is stretched over the whole width
    private fun quantize(sum: FloatArray, remap: Boolean): ByteArray {
        val out = ByteArray(Columns * Rows)
        val used = lastColumn + 1
        if (used <= 0) return out
        val stretch = remap && used < Columns * 0.98f
        var lastFilled = -1
        for (c in 0 until Columns) {
            val source = if (stretch) (c.toLong() * used / Columns).toInt() else c
            if (!stretch && c >= used) break
            // a column no frame landed in (a long song's wide steps) repeats the one before it
            val from = if (columnFrames[source] > 0) source.also { lastFilled = it } else lastFilled
            if (from < 0) continue
            val frames = columnFrames[from].toFloat()
            for (r in 0 until Rows) {
                val db = powerDb((sum[from * Rows + r] / frames).toDouble())
                out[c * Rows + r] = (((db - Spectrogram.FloorDb) / -Spectrogram.FloorDb) * 255f).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /** in place, on re/im already in bit-reversed order */
    private fun fft() {
        var size = 2
        while (size <= fftSize) {
            val halfSize = size / 2
            val step = fftSize / size
            var start = 0
            while (start < fftSize) {
                var k = 0
                for (j in start until start + halfSize) {
                    val c = cosTable[k]
                    val s = -sinTable[k]
                    val l = j + halfSize
                    val tr = re[l] * c - im[l] * s
                    val ti = re[l] * s + im[l] * c
                    re[l] = re[j] - tr
                    im[l] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    k += step
                }
                start += size
            }
            size *= 2
        }
    }

    companion object {
        const val Columns = 800
        const val Rows = 256
        const val LogLowHz = 20f
        const val SpectrumPoints = 1_024
        private const val MaxFramesPerColumn = 16

        fun powerDb(power: Double): Float = if (power <= 1e-30) -300f else (10.0 * log10(power)).toFloat()
    }
}
