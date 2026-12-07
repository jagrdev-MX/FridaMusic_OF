// source-agnostic video stream selector built from a backend pack's resolved formats

package com.mochyy.mochymusic.utils

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams

data class VideoStreams(
    val videoId: String,
    val tracks: List<VideoTrack>,
    val headers: Map<String, String>,
    val expiresAtMs: Long,
    val durationMs: Long,
    val sharpTracks: List<VideoTrack> = emptyList(),
) {
    // expire a minute early so a video just starting doesn't hit a dead link mid-stream
    val isExpired: Boolean get() = System.currentTimeMillis() > expiresAtMs - 60_000L

    val sizes: List<Int> get() = (tracks + sharpTracks).map { it.lines }.distinct().sortedDescending()

    fun tracksFor(lines: Int): List<VideoTrack> =
        if (sharpTracks.isNotEmpty() && lines > (tracks.lastOrNull()?.lines ?: 0)) sharpTracks else tracks

    fun trackFor(lines: Int): VideoTrack? {
        val family = tracksFor(lines)
        return family.lastOrNull { it.lines <= lines } ?: family.firstOrNull()
    }
}

val List<VideoTrack>.chunked: Boolean get() = isNotEmpty() && all { it.chunked }

data class VideoTrack(
    val itag: Int,
    val url: String,
    val mimeType: String,
    val codecs: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val initRange: LongRange?,
    val indexRange: LongRange?,
    val contentLength: Long?,
    val lines: Int = videoLines(width, height),
) {
    val shortSide: Int get() = minOf(width, height)
    val chunked: Boolean get() = initRange != null && indexRange != null
}

private val CodecsPattern = Regex("codecs=\"([^\"]+)\"")
private val LineSteps = intArrayOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)
private val CodecFamilies = listOf("avc1", "vp9", "vp09", "av01")
private val SharpFamilies = listOf(
    listOf("vp9", "vp09") to "video/x-vnd.on2.vp9",
    listOf("av01") to "video/av01",
)

internal fun videoLines(width: Int, height: Int): Int {
    val shortSide = minOf(width, height)
    if (shortSide <= 0) return 0
    val fromLongSide = maxOf(width, height) * 9 / 16
    val raw = maxOf(shortSide, fromLongSide)
    return LineSteps.minBy { kotlin.math.abs(it - raw) }
}

/** turns a backend pack's raw video formats into device-filtered video tracks */
fun BackendVideoStreams.toVideoStreams(): VideoStreams? {
    val pictures = formats.filter { !it.isAudioOnly && it.width > 0 && it.height > 0 && it.bitrate > 0 }
    if (pictures.isEmpty()) return null
    val mainRaw = pickFamily(pictures)
    if (mainRaw.isEmpty()) return null
    val mainTracks = mainRaw.map { it.toTrack() }
    val maxMain = mainTracks.maxOf { it.lines }
    val sharpTracks = pickSharp(pictures, maxMain).map { it.toTrack() }
    val durationMs = pictures.firstNotNullOfOrNull { it.durationMs?.takeIf { d -> d > 0 } } ?: 0L
    return VideoStreams(
        videoId = videoId,
        tracks = mainTracks,
        headers = headers,
        expiresAtMs = System.currentTimeMillis() + expiresInSeconds * 1000L,
        durationMs = durationMs,
        sharpTracks = sharpTracks,
    )
}

private fun BackendVideoFormat.codecs(): String = CodecsPattern.find(mimeType)?.groupValues?.get(1).orEmpty()

private fun BackendVideoFormat.toTrack(): VideoTrack {
    val init = if (initRangeStart != null && initRangeEnd != null && initRangeEnd!! >= initRangeStart!!) initRangeStart!!..initRangeEnd!! else null
    val index = if (indexRangeStart != null && indexRangeEnd != null && indexRangeEnd!! >= indexRangeStart!!) indexRangeStart!!..indexRangeEnd!! else null
    return VideoTrack(
        itag = itag,
        url = url,
        mimeType = mimeType.substringBefore(';').trim(),
        codecs = codecs(),
        width = width,
        height = height,
        fps = fps ?: 30,
        bitrate = bitrate,
        initRange = init,
        indexRange = index,
        contentLength = contentLength,
        lines = videoLines(width, height),
    )
}

private fun pickFamily(pictures: List<BackendVideoFormat>): List<BackendVideoFormat> {
    for (family in CodecFamilies) {
        val matches = pictures.filter { it.codecs().startsWith(family) }
        if (matches.isNotEmpty()) return matches.onePerSize()
    }
    return pictures.onePerSize()
}

private fun pickSharp(pictures: List<BackendVideoFormat>, aboveLines: Int): List<BackendVideoFormat> {
    for ((prefixes, decoderType) in SharpFamilies) {
        val matches = pictures
            .filter { f -> prefixes.any { f.codecs().startsWith(it) } }
            .onePerSize()
            .filter { HardwareDecoders.canPlay(decoderType, it.width, it.height, it.fps ?: 30) }
        if (matches.any { videoLines(it.width, it.height) > aboveLines }) return matches
    }
    return emptyList()
}

private fun List<BackendVideoFormat>.onePerSize(): List<BackendVideoFormat> =
    groupBy { videoLines(it.width, it.height) }
        .map { (_, same) -> same.minWith(compareBy({ it.fps ?: 30 }, { it.bitrate })) }
        .sortedBy { videoLines(it.width, it.height) }

private object HardwareDecoders {
    private val byType = java.util.concurrent.ConcurrentHashMap<String, List<MediaCodecInfo.VideoCapabilities>>()

    fun canPlay(type: String, width: Int, height: Int, fps: Int): Boolean =
        byType.getOrPut(type) { find(type) }.any { caps ->
            runCatching {
                caps.areSizeAndRateSupported(width, height, fps.toDouble()) ||
                    caps.areSizeAndRateSupported(height, width, fps.toDouble())
            }.getOrDefault(false)
        }

    private fun find(type: String): List<MediaCodecInfo.VideoCapabilities> =
        runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info -> !info.isEncoder && info.supportedTypes.any { it.equals(type, ignoreCase = true) } && info.isHardware() }
                .mapNotNull { runCatching { it.getCapabilitiesForType(type).videoCapabilities }.getOrNull() }
        }.getOrDefault(emptyList())

    private fun MediaCodecInfo.isHardware(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return isHardwareAccelerated
        val lower = name.lowercase()
        return !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.") && !lower.contains(".sw.")
    }
}
