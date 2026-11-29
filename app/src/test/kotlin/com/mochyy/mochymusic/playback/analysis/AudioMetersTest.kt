package com.mochyy.mochymusic.playback.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

// the meters against the reference signals their standards publish, so a refactor can't quietly drift them
class AudioMetersTest {

    private fun stereoSine(rate: Int, hz: Double, amplitude: Double, seconds: Double, phase: Double = 0.0): FloatArray {
        val frames = (rate * seconds).toInt()
        return FloatArray(frames * 2) { i ->
            (amplitude * sin(2 * PI * hz * (i / 2) / rate + phase)).toFloat()
        }
    }

    private fun db(amplitude: Double): Double = 20 * log10(amplitude)

    @Test
    fun loudnessOfTech3341Sine() {
        // ebu tech 3341 case 1: a stereo 1 khz sine at -23 dbfs reads -23 lufs
        for (rate in listOf(44_100, 48_000)) {
            val meter = LoudnessMeter(rate, 2)
            val samples = stereoSine(rate, 1_000.0, 10.0.pow(-23.0 / 20), 20.0)
            meter.add(samples, samples.size / 2)
            val result = meter.finish(1_000)
            assertEquals("integrated at $rate", -23.0, result.integratedLufs.toDouble(), 0.1)
            assertEquals("momentary at $rate", -23.0, result.maxMomentaryLufs.toDouble(), 0.1)
        }
    }

    @Test
    fun loudnessRangeOfTech3342Steps() {
        // ebu tech 3342 case 1: 20 s at -20 dbfs then 20 s at -30 dbfs is a range of 10 lu
        val rate = 48_000
        val loud = stereoSine(rate, 1_000.0, 10.0.pow(-20.0 / 20), 20.0)
        val quiet = stereoSine(rate, 1_000.0, 10.0.pow(-30.0 / 20), 20.0)
        val meter = LoudnessMeter(rate, 2)
        meter.add(loud, loud.size / 2)
        meter.add(quiet, quiet.size / 2)
        assertEquals(10.0, meter.finish(1_000).rangeLu.toDouble(), 1.0)
    }

    @Test
    fun truePeakFindsThePeakBetweenSamples() {
        // a quarter-rate sine at 45 degrees never lands a sample on its crest: samples read -3 db under it
        val rate = 48_000
        val samples = stereoSine(rate, 12_000.0, 0.5, 1.0, phase = PI / 4)
        val samplePeak = samples.maxOf { abs(it) }
        val meter = TruePeakMeter()
        meter.add(samples, 0, 2, samples.size / 2, 0L)
        assertEquals(db(0.5) - 3.01, db(samplePeak.toDouble()), 0.05)
        assertEquals(db(0.5), db(meter.peak.toDouble()), 0.4)
    }

    @Test
    fun channelLevelsOfFullScaleSine() {
        val rate = 44_100
        val samples = stereoSine(rate, 997.0, 1.0, 10.0)
        val meter = ChannelMeter(rate)
        meter.add(samples, 0, 2, samples.size / 2, 0L)
        val levels = meter.finish()
        assertEquals(0.0, levels.peakDb.toDouble(), 0.01)
        assertEquals(-3.01, levels.rmsDb.toDouble(), 0.02)
        // a steady sine has no dynamics at all: dr 0
        assertEquals(0.0, levels.dr.toDouble(), 0.1)
    }

    @Test
    fun spectrumReadsFullScaleSineAtZeroDb() {
        val rate = 48_000
        // right on a bin of the 4096-point transform, so there's no scalloping in the way
        val hz = 100 * rate / 4_096.0
        val samples = stereoSine(rate, hz, 1.0, 3.0)
        val meter = SpectrumMeter(rate, 2, (samples.size / 2).toLong())
        meter.add(samples, samples.size / 2)
        val (average, _) = meter.longTerm()
        assertEquals(0.0, 10 * log10(average[100].toDouble()), 0.05)
    }

    // a dense comb of random-phase tones up to [topHz], falling off gently, with dither noise under it
    private fun music(rate: Int, topHz: Double, seconds: Double, random: Random): FloatArray {
        val frames = (rate * seconds).toInt()
        val out = FloatArray(frames * 2)
        var hz = 60.0
        while (hz < topHz) {
            val amplitude = 0.004 * (if (hz > 4_000) 4_000 / hz else 1.0)
            val phaseLeft = random.nextDouble(2 * PI)
            val phaseRight = random.nextDouble(2 * PI)
            val step = 2 * PI * hz / rate
            for (f in 0 until frames) {
                out[f * 2] += (amplitude * sin(step * f + phaseLeft)).toFloat()
                out[f * 2 + 1] += (amplitude * sin(step * f + phaseRight)).toFloat()
            }
            hz += 37.0 + random.nextDouble(20.0)
        }
        // 16-bit dither, about -101 dbfs
        for (i in out.indices) out[i] += ((random.nextDouble() - random.nextDouble()) / 32_768.0).toFloat()
        return out
    }

    private fun judge(samples: FloatArray, rate: Int, lossless: Boolean): Fidelity {
        val meter = SpectrumMeter(rate, 2, (samples.size / 2).toLong())
        meter.add(samples, samples.size / 2)
        val (average, peak) = meter.longTerm()
        return FidelityCheck.judge(average, peak, meter.binHz, rate, lossless)
    }

    @Test
    fun lossyCutoffInLosslessFileIsFlagged() {
        val rate = 44_100
        val fidelity = judge(music(rate, 16_000.0, 4.0, Random(7)), rate, lossless = true)
        assertEquals(Fidelity.Verdict.LossyTranscode, fidelity.verdict)
        val cutoff = fidelity.cutoffHz ?: error("no cutoff found")
        assertEquals(16_000.0, cutoff.toDouble(), 300.0)
        assertTrue("confidence ${fidelity.confidence}", fidelity.confidence > 0.9f)
    }

    @Test
    fun fullBandMasterPassesAsLossless() {
        val rate = 44_100
        val fidelity = judge(music(rate, 21_800.0, 4.0, Random(11)), rate, lossless = true)
        assertEquals(Fidelity.Verdict.Lossless, fidelity.verdict)
        assertTrue("reach ${fidelity.reachHz}", fidelity.reachHz > 20_000f)
    }

    @Test
    fun hiResMadeFromCdIsUpsampled() {
        val rate = 96_000
        val fidelity = judge(music(rate, 21_500.0, 3.0, Random(3)), rate, lossless = true)
        assertEquals(Fidelity.Verdict.Upsampled, fidelity.verdict)
    }
}
