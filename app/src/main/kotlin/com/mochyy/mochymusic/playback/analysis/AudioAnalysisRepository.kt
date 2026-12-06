package com.mochyy.mochymusic.playback.analysis

import android.content.Context
import android.os.SystemClock
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.mochyy.mochymusic.crossmix.CrossmixAnalysisRepository
import com.mochyy.mochymusic.crossmix.StreamingTrackAnalyzer
import androidx.core.net.toUri
import androidx.media3.exoplayer.source.MediaSource
import com.mochyy.mochymusic.playback.audio.StreamPcmDecoder
import com.mochyy.mochymusic.playback.custom.CustomStreamResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

/** the audio analysis sheet's whole-song read: it only runs while the sheet is open, and what it finds is kept */
@OptIn(UnstableApi::class)
class AudioAnalysisRepository(
    private val context: Context,
    private val crossmix: CrossmixAnalysisRepository,
    private val dataSourceFactory: () -> DataSource.Factory,
    /** the stream a song is playing from when a module, the phone or a backend found it; null for youtube's */
    private val playingStream: (mediaId: String) -> CustomStreamResult?,
    /** sources built the way playback builds them, playing that stream (or youtube's song when it's null) */
    private val mediaSourceFactory: (CustomStreamResult?) -> MediaSource.Factory,
) {
    sealed interface State {
        val key: String

        class Reading(override val key: String, val decodedMs: Long, val totalMs: Long, val preview: ByteArray?) : State {
            val progress: Float get() = if (totalMs > 0) (decodedMs.toFloat() / totalMs).coerceIn(0f, 1f) else 0f
        }

        class Done(override val key: String, val report: AudioReport) : State

        class Failed(override val key: String, val reason: String) : State
    }

    private val store = AnalysisStore(context)
    private val memory = LruCache<String, AudioReport>(3)
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    // nice 4: under the ui and audio threads, retires after 30 s idle so the analysis thread doesn't linger forever
    private val dispatcher = java.util.concurrent.ThreadPoolExecutor(
        1,
        1,
        30L,
        java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.LinkedBlockingQueue(),
    ) { runnable ->
        Thread({
            android.os.Process.setThreadPriority(ReadPriority)
            runnable.run()
        }, "audio-analysis").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var job: Job? = null

    /** one report per song and per place it came from, since another provider hands over another file */
    fun keyOf(item: MediaItem, providerId: String?): String =
        listOf(item.mediaId, item.localConfiguration?.customCacheKey.orEmpty(), providerId.orEmpty()).joinToString("|")

    /** reads [item] whole, or shows the report kept for it; [again] throws the kept one away and reads it fresh */
    fun start(item: MediaItem, key: String, fallbackDurationMs: Long, again: Boolean = false) {
        val current = _state.value
        if (!again && current?.key == key && (current is State.Done || job?.isActive == true)) return
        job?.cancel()
        _state.value = State.Reading(key, 0L, fallbackDurationMs, null)
        job = scope.launch {
            if (!again) {
                val kept = memory.get(key) ?: store.read(key)?.also { memory.put(key, it) }
                if (kept != null) {
                    _state.value = State.Done(key, kept)
                    return@launch
                }
            }
            try {
                val report = measure(item, key, fallbackDurationMs)
                memory.put(key, report)
                store.write(key, report)
                _state.value = State.Done(key, report)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.w("AudioAnalysis", "couldn't read ${item.mediaId}", error)
                _state.value = State.Failed(key, error.message ?: error.javaClass.simpleName)
            }
        }
    }

    /** the sheet closed: a read still going stops, nobody is waiting on it anymore */
    fun stop(key: String) {
        val current = _state.value
        if (current?.key != key || current !is State.Reading) return
        job?.cancel()
        _state.value = null
    }

    fun trimMemory() {
        memory.evictAll()
    }

    fun release() {
        scope.coroutineContext[Job]?.cancel()
        dispatcher.close()
        memory.evictAll()
    }

    // a plain file (youtube's, a module's flac or mp3, one on the phone) is read straight; hls, dash, drm and anything the extractor can't open go through a player
    private suspend fun measure(item: MediaItem, key: String, fallbackDurationMs: Long): AudioReport {
        val stream = playingStream(item.mediaId)
        if (stream == null || isPlainFile(stream)) {
            try {
                val uri = stream?.streamUrl?.toUri() ?: item.localConfiguration?.uri ?: error("nothing to read")
                // the same key playback used, so the bytes it already fetched are read from the cache
                val cacheKey = stream?.cacheKey ?: item.localConfiguration?.customCacheKey?.takeIf { it.isNotBlank() } ?: item.mediaId
                return read(item, key, fallbackDurationMs) { onFormat, onPcm ->
                    StreamPcmDecoder.decodeFloat(dataSourceFactory(), uri, cacheKey, MaxSongUs, onFormat, onPcm)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.i("AudioAnalysis", "the extractor couldn't read ${item.mediaId}, trying a player: ${error.message}")
            }
        }
        return read(item, key, fallbackDurationMs) { onFormat, onPcm ->
            PlayerPcmReader(context, mediaSourceFactory(stream)).decode(item, fallbackDurationMs * 1_000L, onFormat, onPcm)
        }
    }

    private fun isPlainFile(stream: CustomStreamResult): Boolean {
        val path = stream.streamUrl.substringBefore('?').lowercase()
        return !stream.isHls && !stream.isDash && stream.widevineLicense == null && stream.decryptionKey.isNullOrBlank() &&
            !stream.streamUrl.startsWith("data:") && !path.endsWith(".m3u8") && !path.endsWith(".mpd")
    }

    private suspend fun read(
        item: MediaItem,
        key: String,
        fallbackDurationMs: Long,
        decode: suspend (
            onFormat: (StreamPcmDecoder.PcmFormat) -> Unit,
            onPcm: (samples: FloatArray, frames: Int, presentationUs: Long) -> Unit,
        ) -> StreamPcmDecoder.Outcome,
    ): AudioReport {
        val startedAt = SystemClock.elapsedRealtime()
        val running = coroutineContext[Job]
        // crossmix may have the tempo and key already; otherwise the same read works them out for it too
        val known = crossmix.cachedFromDisk(item.mediaId)?.takeIf { it.complete }
        var analyzer: AudioAnalyzer? = null
        var first: StreamPcmDecoder.PcmFormat? = null
        var totalMs = fallbackDurationMs
        var publishedAt = 0L
        var previewAt = 0L
        var preview: ByteArray? = null

        try {
            val outcome = decode(
                { format ->
                    val opened = first
                    if (opened == null) {
                        first = format
                        val durationUs = format.durationUs.takeIf { it > 0 } ?: (fallbackDurationMs * 1_000L)
                        totalMs = durationUs / 1_000L
                        analyzer = AudioAnalyzer(
                            format = format,
                            expectedFrames = durationUs * format.sampleRate / 1_000_000L,
                            tempo = if (known == null) StreamingTrackAnalyzer() else null,
                        )
                    } else if (opened.sampleRate != format.sampleRate || opened.channels != format.channels) {
                        error("the stream changed format halfway through")
                    }
                },
            ) { samples, frames, _ ->
                val reading = analyzer ?: return@decode
                reading.add(samples, frames)
                val now = SystemClock.uptimeMillis()
                if (now - publishedAt >= PublishEveryMs && running?.isActive != false) {
                    publishedAt = now
                    if (now - previewAt >= PreviewEveryMs) {
                        previewAt = now
                        reading.spectrogramPreview()?.let { preview = it }
                    }
                    _state.value = State.Reading(key, reading.decodedMs, totalMs, preview)
                }
            }

            val done = analyzer ?: error("no audio came through")
            if (done.decodedMs < 1_000L) error("only ${done.decodedMs} ms of audio came through")
            val report = done.finish(
                tookMs = SystemClock.elapsedRealtime() - startedAt,
                cachedMusic = known?.let { Music(bpm = if (it.isBeatReliable) it.bpm else null, key = it.key) },
            )
            // only a read that got to the end is a whole song's tempo map
            if (outcome.reachedEnd) done.tempoResult?.let { crossmix.keep(item.mediaId, it) }
            return report
        } finally {
            // a dropped read still has its helper threads waiting for more
            analyzer?.close()
        }
    }

    private companion object {
        const val ReadPriority = 4
        const val MaxSongUs = 60L * 60_000_000L
        const val PublishEveryMs = 250L
        const val PreviewEveryMs = 700L
    }
}
