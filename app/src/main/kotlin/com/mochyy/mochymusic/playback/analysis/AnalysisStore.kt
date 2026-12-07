package com.mochyy.mochymusic.playback.analysis

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** finished reports on disk, so a song is only ever read whole once; the spectrogram's bytes squeeze down well */
internal class AnalysisStore(context: Context) {
    private val dir = File(context.cacheDir, "audio-analysis-v1")

    fun read(key: String): AudioReport? = runCatching {
        val file = fileOf(key)
        if (!file.exists()) return null
        DataInputStream(BufferedInputStream(GZIPInputStream(file.inputStream()))).use { it.readReport() }
    }.getOrNull()

    fun write(key: String, report: AudioReport) {
        runCatching {
            dir.mkdirs()
            val target = fileOf(key)
            val temp = File(dir, target.name + ".tmp")
            DataOutputStream(BufferedOutputStream(GZIPOutputStream(temp.outputStream()))).use { it.writeReport(report) }
            // written whole, then swapped in, so a crash mid-write never leaves half a report to misread
            temp.renameTo(target)
            prune()
        }
    }

    private fun prune() {
        val files = dir.listFiles { file -> !file.name.endsWith(".tmp") } ?: return
        if (files.size <= MaxReports) return
        files.sortedByDescending { it.lastModified() }.drop(MaxReports).forEach { it.delete() }
    }

    private fun fileOf(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) })
    }

    private fun DataOutputStream.writeReport(r: AudioReport) {
        writeInt(Version)
        writeLong(r.tookMs)
        with(r.file) {
            writeUTF(codec.orEmpty()); writeUTF(mime); writeInt(sampleRate); writeInt(channels); writeLong(durationMs)
            writeLong(frames); writeLong(sizeBytes); writeInt(statedBitrate ?: 0); writeInt(sourceBits ?: 0); writeInt(decodedEncoding); writeBoolean(lossless)
        }
        with(r.levels) {
            writeInt(channels.size)
            channels.forEach { c ->
                writeFloat(c.peakDb); writeLong(c.peakAtMs); writeFloat(c.rmsDb); writeFloat(c.dr); writeFloat(c.dcPercent)
                writeInt(c.clippedRuns); writeLong(c.overs)
            }
            writeFloat(peakDb); writeLong(peakAtMs); writeFloat(truePeakDb); writeLong(truePeakAtMs); writeLong(interSampleOvers)
            writeFloat(rmsDb); writeInt(dr); writeInt(effectiveBits ?: 0)
        }
        with(r.loudness) {
            writeFloat(integratedLufs); writeFloat(rangeLu); writeFloat(maxMomentaryLufs); writeLong(maxMomentaryAtMs)
            writeFloat(maxShortTermLufs); writeLong(maxShortTermAtMs); writeFloats(curve); writeInt(curveStepMs)
        }
        writeBoolean(r.stereo != null)
        r.stereo?.run {
            writeFloat(correlation); writeFloat(balanceDb); writeFloat(sideToMidDb); writeInt(outOfPhaseSeconds); writeBoolean(effectivelyMono)
        }
        with(r.tone) { writeFloat(subDb); writeFloat(bassDb); writeFloat(midDb); writeFloat(trebleDb); writeFloat(airDb) }
        with(r.spectrum) { writeFloat(nyquistHz); writeFloats(averageDb); writeFloats(peakDb) }
        with(r.spectrogram) {
            writeInt(columns); writeInt(rows); writeFloat(logLowHz); writeFloat(nyquistHz)
            allGrids().forEach { grid ->
                writeInt(grid?.size ?: -1)
                grid?.let(::write)
            }
        }
        with(r.fidelity) { writeInt(verdict.ordinal); writeFloat(confidence); writeFloat(cutoffHz ?: -1f); writeFloat(reachHz) }
        with(r.mastering) { writeInt(score); writeInt(dynamics); writeInt(peaks); writeInt(clipping) }
        with(r.silence) { writeLong(leadingMs); writeLong(trailingMs); writeInt(gaps); writeLong(gapsMs) }
        writeBoolean(r.music != null)
        r.music?.run { writeFloat(bpm ?: -1f); writeUTF(key.orEmpty()) }
    }

    private fun DataInputStream.readReport(): AudioReport? {
        if (readInt() != Version) return null
        val tookMs = readLong()
        val file = FileFacts(
            codec = readUTF().ifEmpty { null }, mime = readUTF(), sampleRate = readInt(), channels = readInt(), durationMs = readLong(),
            frames = readLong(), sizeBytes = readLong(), statedBitrate = readInt().takeIf { it > 0 }, sourceBits = readInt().takeIf { it > 0 },
            decodedEncoding = readInt(), lossless = readBoolean(),
        )
        val channels = List(readInt().coerceIn(0, 16)) {
            ChannelLevels(
                peakDb = readFloat(), peakAtMs = readLong(), rmsDb = readFloat(), dr = readFloat(), dcPercent = readFloat(),
                clippedRuns = readInt(), overs = readLong(),
            )
        }
        val levels = Levels(
            channels = channels, peakDb = readFloat(), peakAtMs = readLong(), truePeakDb = readFloat(), truePeakAtMs = readLong(),
            interSampleOvers = readLong(), rmsDb = readFloat(), dr = readInt(), effectiveBits = readInt().takeIf { it > 0 },
        )
        val loudness = Loudness(
            integratedLufs = readFloat(), rangeLu = readFloat(), maxMomentaryLufs = readFloat(), maxMomentaryAtMs = readLong(),
            maxShortTermLufs = readFloat(), maxShortTermAtMs = readLong(), curve = readFloats(), curveStepMs = readInt(),
        )
        val stereo = if (readBoolean()) {
            Stereo(correlation = readFloat(), balanceDb = readFloat(), sideToMidDb = readFloat(), outOfPhaseSeconds = readInt(), effectivelyMono = readBoolean())
        } else null
        val tone = Tone(subDb = readFloat(), bassDb = readFloat(), midDb = readFloat(), trebleDb = readFloat(), airDb = readFloat())
        val spectrum = Spectrum(nyquistHz = readFloat(), averageDb = readFloats(), peakDb = readFloats())
        val columns = readInt()
        val rows = readInt()
        val logLowHz = readFloat()
        val nyquistHz = readFloat()
        val grids = Array(6) {
            val size = readInt()
            if (size < 0) null else ByteArray(size.coerceAtMost(MaxGrid)).also(::readFully)
        }
        val spectrogram = Spectrogram(columns, rows, logLowHz, nyquistHz, grids)
        val fidelity = Fidelity(
            verdict = Fidelity.Verdict.entries.getOrNull(readInt()) ?: return null, confidence = readFloat(),
            cutoffHz = readFloat().takeIf { it > 0f }, reachHz = readFloat(),
        )
        val mastering = Mastering(score = readInt(), dynamics = readInt(), peaks = readInt(), clipping = readInt())
        val silence = Silence(leadingMs = readLong(), trailingMs = readLong(), gaps = readInt(), gapsMs = readLong())
        val music = if (readBoolean()) Music(bpm = readFloat().takeIf { it > 0f }, key = readUTF().ifEmpty { null }) else null
        return AudioReport(file, levels, loudness, stereo, tone, spectrum, spectrogram, fidelity, mastering, silence, music, tookMs)
    }

    private fun DataOutputStream.writeFloats(values: FloatArray) {
        writeInt(values.size)
        values.forEach(::writeFloat)
    }

    private fun DataInputStream.readFloats(): FloatArray = FloatArray(readInt().coerceIn(0, MaxGrid)) { readFloat() }

    private companion object {
        // 2: the stream's stated bitrate
        const val Version = 2
        const val MaxReports = 40
        const val MaxGrid = 1_000_000
    }
}
