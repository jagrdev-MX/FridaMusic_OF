package com.mochyy.mochymusic.playback.analysis

import androidx.media3.common.util.UnstableApi
import com.mochyy.mochymusic.crossmix.StreamingTrackAnalyzer
import com.mochyy.mochymusic.crossmix.TrackAnalysis
import com.mochyy.mochymusic.playback.StreamFacts
import com.mochyy.mochymusic.playback.audio.StreamPcmDecoder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** one whole song through every meter in a single pass; [tempo] also hears it when crossmix has no bpm and key for it yet; [close] it if the read is dropped */
@UnstableApi
internal class AudioAnalyzer(
    private val format: StreamPcmDecoder.PcmFormat,
    expectedFrames: Long,
    private val tempo: StreamingTrackAnalyzer?,
) {
    private val rate = format.sampleRate
    private val channels = format.channels
    private val codec = StreamFacts.codecOf(format.mime, format.codecs)
    private val lossless = codec in LosslessCodecs

    private val levels = Array(channels) { ChannelMeter(rate) }
    private val truePeaks = Array(channels) { TruePeakMeter() }
    private val loudness = LoudnessMeter(rate, channels)
    private val spectrum = SpectrumMeter(rate, channels, expectedFrames)
    private var frames = 0L

    // the spectrogram and the tempo are the heavy parts, so each reads its own copy of the song on a helper thread
    @Volatile private var previewAsked = false
    @Volatile private var latestPreview: ByteArray? = null
    private val spectrumLane = AnalysisLane("audio-analysis-spectrum") { block, count ->
        spectrum.add(block, count)
        if (previewAsked) {
            previewAsked = false
            latestPreview = spectrum.preview()
        }
    }
    private val tempoLane = tempo?.let { analyzer -> AnalysisLane("audio-analysis-tempo") { block, count -> feedTempo(block, count, analyzer) } }

    // lossless samples sit on an integer grid; the lowest bit any of them uses says how many bits really carry sound
    private var gridBits = 0
    private var offGrid = 0L

    private var sumLeft = 0.0
    private var sumRight = 0.0
    private var leftSquares = 0.0
    private var rightSquares = 0.0
    private var crossProducts = 0.0
    private var secondLeft = 0.0
    private var secondRight = 0.0
    private var secondCross = 0.0
    private var secondFill = 0
    private var outOfPhaseSeconds = 0

    private var firstLoud = -1L
    private var lastLoud = -1L
    private val gapWindow = max(1, rate / 20)
    private var windowPeak = 0f
    private var windowFill = 0
    private var quietWindows = 0
    private var gaps = 0
    private var gapFrames = 0L

    private val tempoStep = rate.toDouble() / StreamingTrackAnalyzer.SampleRate
    private val tempoOut = FloatArray(8_192)
    private var tempoCount = 0
    private var tempoPosition = 0.0
    private var tempoPrevious = 0f

    val decodedMs: Long get() = frames * 1_000L / rate

    /** interleaved samples, [count] frames of them */
    fun add(samples: FloatArray, count: Int) {
        spectrumLane.submit(samples, count * channels, count)
        tempoLane?.submit(samples, count * channels, count)
        for (c in 0 until channels) {
            levels[c].add(samples, c, channels, count, frames)
            truePeaks[c].add(samples, c, channels, count, frames)
        }
        loudness.add(samples, count)
        if (lossless) readGrid(samples, count * channels)
        readStereoAndSilence(samples, count)
        frames += count
    }

    /** the spectrogram as the spectrum lane last drew it; asking has it draw a fresh one after its next block */
    fun spectrogramPreview(): ByteArray? {
        previewAsked = true
        return latestPreview
    }

    fun close() {
        spectrumLane.close()
        tempoLane?.close()
    }

    private fun readGrid(samples: FloatArray, count: Int) {
        for (i in 0 until count) {
            val scaled = samples[i] * 8_388_608f
            val rounded = Math.round(scaled)
            if (abs(scaled - rounded) > 0.001f) offGrid++ else gridBits = gridBits or abs(rounded)
        }
    }

    private fun readStereoAndSilence(samples: FloatArray, count: Int) {
        for (f in 0 until count) {
            val base = f * channels
            var loudest = 0f
            for (c in 0 until channels) loudest = max(loudest, abs(samples[base + c]))
            if (loudest > SilenceLevel) {
                if (firstLoud < 0) firstLoud = frames + f
                lastLoud = frames + f
            }
            if (loudest > windowPeak) windowPeak = loudest
            if (++windowFill == gapWindow) closeGapWindow()
            if (channels < 2) continue
            val l = samples[base].toDouble()
            val r = samples[base + 1].toDouble()
            sumLeft += l
            sumRight += r
            leftSquares += l * l
            rightSquares += r * r
            crossProducts += l * r
            secondLeft += l * l
            secondRight += r * r
            secondCross += l * r
            if (++secondFill == rate) closeSecond()
        }
    }

    // a second where the sides cancel out more than they agree, and it's loud enough to hear (over -50 dbfs)
    private fun closeSecond() {
        val energy = (secondLeft + secondRight) / (2.0 * rate)
        if (energy > 1e-5 && secondLeft > 0.0 && secondRight > 0.0) {
            val correlation = secondCross / sqrt(secondLeft * secondRight)
            if (correlation < -0.2) outOfPhaseSeconds++
        }
        secondLeft = 0.0
        secondRight = 0.0
        secondCross = 0.0
        secondFill = 0
    }

    // 50 ms windows: a run of quiet ones a second and a half long, between two loud ones, is a gap inside the song
    private fun closeGapWindow() {
        if (windowPeak > SilenceLevel) {
            if (firstLoud >= 0 && quietWindows.toLong() * gapWindow >= rate * 3L / 2) {
                gaps++
                gapFrames += quietWindows.toLong() * gapWindow
            }
            quietWindows = 0
        } else if (firstLoud >= 0) {
            quietWindows++
        }
        windowPeak = 0f
        windowFill = 0
    }

    // mono at the crossmix analyser's rate, the same straight-line resampling crossmix uses itself
    private fun feedTempo(samples: FloatArray, count: Int, analyzer: StreamingTrackAnalyzer) {
        for (f in 0 until count) {
            var sum = 0f
            val base = f * channels
            for (c in 0 until channels) sum += samples[base + c]
            val current = sum / channels
            while (tempoPosition <= 1.0) {
                tempoOut[tempoCount++] = tempoPrevious + (current - tempoPrevious) * tempoPosition.toFloat()
                if (tempoCount == tempoOut.size) {
                    analyzer.feed(tempoOut, tempoCount)
                    tempoCount = 0
                }
                tempoPosition += tempoStep
            }
            tempoPosition -= 1.0
            tempoPrevious = current
        }
    }

    /** the tempo and key it worked out, kept for crossmix and mix it; null when it wasn't listening or the song was too short */
    var tempoResult: TrackAnalysis? = null
        private set

    fun finish(tookMs: Long, cachedMusic: Music?): AudioReport {
        spectrumLane.finish()
        tempoLane?.finish()
        val durationMs = frames * 1_000L / rate
        val perChannel = levels.map { it.finish() }
        val loudest = perChannel.indices.maxByOrNull { levels[it].peak } ?: 0
        val peak = levels.maxOf { it.peak }
        val truePeakIndex = truePeaks.indices.maxByOrNull { truePeaks[it].peak } ?: 0
        // the standard's filter doesn't pass the samples through exactly, so the true peak never reads under the sample peak
        val truePeak = max(truePeaks[truePeakIndex].peak, peak)
        val squares = levels.sumOf { it.sumSquares }
        val dr = perChannel.map { it.dr }.average().takeIf { !it.isNaN() }?.roundToInt() ?: 0
        val (average, peakPower) = spectrum.longTerm()

        if (tempo != null) {
            if (tempoCount > 0) tempo.feed(tempoOut, tempoCount)
            tempoResult = tempo.finish(complete = true)
        }
        val music = tempoResult?.let { Music(bpm = if (it.isBeatReliable) it.bpm else null, key = it.key) } ?: cachedMusic

        return AudioReport(
            file = FileFacts(
                codec = codec,
                mime = format.mime,
                sampleRate = rate,
                channels = channels,
                durationMs = durationMs,
                frames = frames,
                sizeBytes = format.sizeBytes,
                statedBitrate = format.bitrate,
                sourceBits = format.sourceBits,
                decodedEncoding = format.encoding,
                lossless = lossless,
            ),
            levels = Levels(
                channels = perChannel,
                peakDb = ChannelMeter.db(peak.toDouble()),
                peakAtMs = perChannel[loudest].peakAtMs,
                truePeakDb = ChannelMeter.db(truePeak.toDouble()),
                truePeakAtMs = truePeaks[truePeakIndex].peakAt * 1_000L / rate,
                interSampleOvers = truePeaks.sumOf { it.overs },
                rmsDb = ChannelMeter.db(sqrt(squares / (frames.coerceAtLeast(1) * channels))),
                dr = dr,
                effectiveBits = effectiveBits(),
            ),
            loudness = loudness.finish(curveStepMs = 1_000),
            stereo = stereo(),
            tone = FidelityCheck.tone(average, spectrum.binHz),
            spectrum = spectrum.spectrum(),
            spectrogram = spectrum.spectrogram(),
            fidelity = FidelityCheck.judge(average, peakPower, spectrum.binHz, rate, lossless),
            mastering = FidelityCheck.mastering(dr, ChannelMeter.db(truePeak.toDouble()), perChannel.sumOf { it.clippedRuns }, durationMs),
            silence = Silence(
                leadingMs = if (firstLoud < 0) durationMs else firstLoud * 1_000L / rate,
                trailingMs = if (lastLoud < 0) 0L else (frames - 1 - lastLoud).coerceAtLeast(0L) * 1_000L / rate,
                gaps = gaps,
                gapsMs = gapFrames * 1_000L / rate,
            ),
            music = music,
            tookMs = tookMs,
        )
    }

    // a lossy decode, or a float master, has no grid to read; a 16-bit decode can only ever show 16
    private fun effectiveBits(): Int? {
        if (!lossless || gridBits == 0) return null
        val samples = frames * channels
        if (offGrid > samples / 1_000) return null
        return 24 - Integer.numberOfTrailingZeros(gridBits)
    }

    private fun stereo(): Stereo? {
        if (channels < 2 || frames == 0L) return null
        val n = frames.toDouble()
        val varianceLeft = n * leftSquares - sumLeft * sumLeft
        val varianceRight = n * rightSquares - sumRight * sumRight
        val correlation = if (varianceLeft > 0.0 && varianceRight > 0.0) {
            ((n * crossProducts - sumLeft * sumRight) / sqrt(varianceLeft * varianceRight)).toFloat()
        } else {
            1f
        }
        val mid = leftSquares + rightSquares + 2 * crossProducts
        val side = (leftSquares + rightSquares - 2 * crossProducts).coerceAtLeast(0.0)
        val sideToMid = if (mid > 0.0 && side > 0.0) (10.0 * log10(side / mid)).toFloat() else -120f
        return Stereo(
            correlation = correlation.coerceIn(-1f, 1f),
            balanceDb = if (leftSquares > 0.0 && rightSquares > 0.0) (10.0 * log10(leftSquares / rightSquares)).toFloat() else 0f,
            sideToMidDb = sideToMid,
            outOfPhaseSeconds = outOfPhaseSeconds,
            effectivelyMono = sideToMid < -60f,
        )
    }

    companion object {
        private val LosslessCodecs = setOf("FLAC", "ALAC", "PCM")
        // -60 dbfs: quieter than this at the start or end of a song is silence, not a fade
        private const val SilenceLevel = 0.001f
    }
}
