package com.mochyy.mochymusic.playback.analysis

// what the audio analysis sheet shows about one song, worked out from every decoded sample

class AudioReport(
    val file: FileFacts,
    val levels: Levels,
    val loudness: Loudness,
    /** null for a mono file */
    val stereo: Stereo?,
    val tone: Tone,
    val spectrum: Spectrum,
    val spectrogram: Spectrogram,
    val fidelity: Fidelity,
    val mastering: Mastering,
    val silence: Silence,
    val music: Music?,
    /** how long the whole read took, decode included */
    val tookMs: Long,
)

class FileFacts(
    /** "FLAC", "OPUS"... */
    val codec: String?,
    val mime: String,
    val sampleRate: Int,
    val channels: Int,
    val durationMs: Long,
    /** samples per channel */
    val frames: Long,
    /** -1 when the source never said */
    val sizeBytes: Long,
    /** bits per second as the stream says, for streams with no single file size (hls, dash) */
    val statedBitrate: Int?,
    /** what a lossless file says it was mastered at */
    val sourceBits: Int?,
    /** the pcm the phone's decoder gave, one of android's pcm encodings */
    val decodedEncoding: Int,
    val lossless: Boolean,
)

class ChannelLevels(
    val peakDb: Float,
    val peakAtMs: Long,
    val rmsDb: Float,
    /** this channel's dr before the channels are averaged */
    val dr: Float,
    val dcPercent: Float,
    /** runs of 3 or more samples stuck at full scale */
    val clippedRuns: Int,
    /** samples a lossy decoder put past full scale, which clip once they're made 16-bit */
    val overs: Long,
)

class Levels(
    val channels: List<ChannelLevels>,
    val peakDb: Float,
    val peakAtMs: Long,
    val truePeakDb: Float,
    val truePeakAtMs: Long,
    /** oversampled points past 0 dbfs */
    val interSampleOvers: Long,
    val rmsDb: Float,
    /** the dr meter's score, the channels averaged and rounded */
    val dr: Int,
    /** the bits that carry sound, read off the samples; null for lossy audio, which has no fixed grid */
    val effectiveBits: Int?,
)

class Loudness(
    val integratedLufs: Float,
    val rangeLu: Float,
    val maxMomentaryLufs: Float,
    val maxMomentaryAtMs: Long,
    val maxShortTermLufs: Float,
    val maxShortTermAtMs: Long,
    /** short-term loudness, one value per [curveStepMs] */
    val curve: FloatArray,
    val curveStepMs: Int,
)

class Stereo(
    /** -1 opposite, 0 unrelated, +1 the same in both ears */
    val correlation: Float,
    /** positive leans left */
    val balanceDb: Float,
    val sideToMidDb: Float,
    /** seconds where the two sides mostly cancel each other, which vanish on a mono speaker */
    val outOfPhaseSeconds: Int,
    val effectivelyMono: Boolean,
)

/** how much of the song's energy sits in each region, db against the whole */
class Tone(val subDb: Float, val bassDb: Float, val midDb: Float, val trebleDb: Float, val airDb: Float)

/** the song's long-term spectrum from 0 hz to nyquist, evenly spaced, in db where a full-scale sine reads 0 */
class Spectrum(val nyquistHz: Float, val averageDb: FloatArray, val peakDb: FloatArray)

class Spectrogram(
    val columns: Int,
    val rows: Int,
    /** where the log view's bottom row sits; the linear view starts at 0 hz */
    val logLowHz: Float,
    val nyquistHz: Float,
    /** one grid per [Spectrogram.Channel] and [Spectrogram.Scale], column after column, lowest row first; null where there's no such channel */
    private val grids: Array<ByteArray?>,
) {
    enum class Channel { All, Left, Right }
    enum class Scale { Log, Linear }

    fun grid(channel: Channel, scale: Scale): ByteArray? = grids[channel.ordinal * 2 + scale.ordinal]

    internal fun allGrids(): Array<ByteArray?> = grids

    companion object {
        /** a cell's byte runs from [FloorDb] (0) up to 0 db (255) */
        const val FloorDb = -140f

        fun dbOf(cell: Byte): Float = (cell.toInt() and 0xFF) / 255f * -FloorDb + FloorDb
    }
}

class Fidelity(
    val verdict: Verdict,
    /** 0..1, how sure the verdict is */
    val confidence: Float,
    /** where a codec's sharp low-pass sits, when there is one */
    val cutoffHz: Float?,
    /** how high the song's content really reaches */
    val reachHz: Float,
) {
    enum class Verdict { Lossless, LossyTranscode, Upsampled, LossyStream, Unclear }
}

/** 0 to 100 overall, out of 50 for dynamics and 25 each for peaks and clipping */
class Mastering(val score: Int, val dynamics: Int, val peaks: Int, val clipping: Int)

class Silence(val leadingMs: Long, val trailingMs: Long, val gaps: Int, val gapsMs: Long)

class Music(val bpm: Float?, val key: String?)
