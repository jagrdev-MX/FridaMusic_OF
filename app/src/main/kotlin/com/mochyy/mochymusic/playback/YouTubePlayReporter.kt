// reports listening history and watch time through the active catalog .mochypck when signed in; silent no-op offline

package com.mochyy.mochymusic.playback

import android.os.SystemClock
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.catalog.StreamTrackingInfo
import com.mochyy.mochymusic.utils.reportException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class YouTubePlayReporter(
    private val scope: () -> CoroutineScope,
    private val positionMs: () -> Long,
) {
    var isEnabled = true
        set(value) {
            field = value
            if (!value) drop()
        }

    var countAfterMs = DEFAULT_COUNT_AFTER_MS

    private val network = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val offeredTracking = ConcurrentHashMap<String, OfferedTracking>()
    private var listen: Listen? = null

    fun offerTracking(videoId: String, tracking: StreamTrackingInfo?) {
        tracking ?: return
        val now = SystemClock.elapsedRealtime()
        offeredTracking.values.removeIf { now - it.offeredAt > TRACKING_FRESH_MS }
        offeredTracking[videoId] = OfferedTracking(tracking, now)
    }

    fun onSongStart(metadata: MediaMetadata?, durationMs: Long) {
        onSongStop()
        if (!isEnabled || metadata == null || metadata.localUri != null || !CatalogBackend.isAvailable.value || CatalogBackend.cookie.isNullOrBlank()) return
        val lengthMs = if (durationMs > 0) durationMs else metadata.duration * 1000L
        listen = Listen(metadata.id, lengthMs, trackingFor(metadata.id))
        resume()
    }

    fun onPlayingChanged(isPlaying: Boolean, metadata: MediaMetadata?, durationMs: Long) {
        if (listen != null && metadata?.id != null && metadata.id != listen?.videoId) {
            onSongStop()
        }
        when {
            !isPlaying -> pause()
            listen == null -> onSongStart(metadata, durationMs)
            else -> resume()
        }
    }

    fun onJump(fromMs: Long, toMs: Long, sameSong: Boolean) {
        val listen = listen ?: return
        if (listen.runningSince == 0L) return
        listen.timer?.cancel()
        endStretch(listen, fromMs)
        if (sameSong) startStretch(listen, toMs)
    }

    fun onSongStop() {
        val listen = listen ?: return
        this.listen = null
        listen.timer?.cancel()
        endStretch(listen, positionMs())
        if (listen.counted) report(listen, final = true) else listen.tracking.cancel()
    }

    fun release() {
        drop()
        offeredTracking.clear()
        network.coroutineContext[Job]?.cancel()
    }

    private fun drop() {
        val listen = listen ?: return
        this.listen = null
        listen.timer?.cancel()
        listen.tracking.cancel()
    }

    private fun resume() {
        val listen = listen ?: return
        if (listen.runningSince == 0L) startStretch(listen, positionMs())
    }

    private fun pause() {
        val listen = listen ?: return
        listen.timer?.cancel()
        endStretch(listen, positionMs())
    }

    private fun startStretch(listen: Listen, atMs: Long) {
        listen.runningSince = SystemClock.elapsedRealtime()
        listen.stretchStartMs = atMs
        val dueAtHeardMs = if (listen.counted) listen.reportedAtHeardMs + WATCHTIME_EVERY_MS else countAfterMs
        listen.timer = scope().launch {
            delay((dueAtHeardMs - listen.heardMs).coerceAtLeast(0))
            val nowMs = positionMs()
            endStretch(listen, nowMs)
            report(listen, final = false)
            startStretch(listen, nowMs)
        }
    }

    private fun endStretch(listen: Listen, atMs: Long) {
        if (listen.runningSince == 0L) return
        listen.heardMs += SystemClock.elapsedRealtime() - listen.runningSince
        listen.runningSince = 0
        if (atMs > listen.stretchStartMs) listen.unsent += Stretch(listen.stretchStartMs, atMs)
    }

    private fun report(listen: Listen, final: Boolean) {
        val sendsPlay = !listen.counted
        listen.counted = true
        listen.reportedAtHeardMs = listen.heardMs
        val playedSec = listen.heardMs / 1000.0
        val totalSec = (listen.lengthMs / 1000.0).coerceAtLeast(0.0)
        listen.unsent.clear()
        val previous = listen.sending
        listen.sending = network.launch {
            previous?.join()
            val tracking = listen.tracking.await() ?: return@launch
            if (sendsPlay) {
                CatalogBackend.registerPlayback(tracking, listen.cpn)
                    .onSuccess { recordSentPlay(listen.videoId) }
                    .onFailure(::reportException)
            }
            if (playedSec > 0.0) {
                CatalogBackend.reportWatchtime(tracking, listen.cpn, playedSec, totalSec).onFailure(::reportException)
            }
        }
    }

    private fun trackingFor(videoId: String): Deferred<StreamTrackingInfo?> {
        val offered = offeredTracking.remove(videoId)
        if (offered != null && SystemClock.elapsedRealtime() - offered.offeredAt <= TRACKING_FRESH_MS) {
            return CompletableDeferred(offered.tracking)
        }
        return CompletableDeferred(null)
    }

    companion object {
        const val DEFAULT_COUNT_AFTER_MS = 30_000L

        // songs this phone told youtube about, and when, so the history pull doesn't copy them back at full length
        private val sentPlays = ConcurrentHashMap<String, Long>()
        private const val SENT_PLAYS_TTL_MS = 24L * 60 * 60 * 1000
        private const val MAX_SENT_PLAYS = 256

        fun sentPlayAt(videoId: String): Long? = sentPlays[videoId]

        private fun recordSentPlay(videoId: String) {
            val now = System.currentTimeMillis()
            sentPlays[videoId] = now
            if (sentPlays.size > MAX_SENT_PLAYS) trimMemory()
        }

        fun trimMemory() {
            val cutoff = System.currentTimeMillis() - SENT_PLAYS_TTL_MS
            sentPlays.entries.removeIf { it.value < cutoff }
            if (sentPlays.size > MAX_SENT_PLAYS) {
                sentPlays.entries.sortedBy { it.value }.take(sentPlays.size - MAX_SENT_PLAYS)
                    .forEach { sentPlays.remove(it.key) }
            }
        }

        fun clearSentPlays() {
            sentPlays.clear()
        }

        // about how often youtube's own player sends watch time once a song has counted
        private const val WATCHTIME_EVERY_MS = 40_000L
        private const val TRACKING_FRESH_MS = 15 * 60_000L
    }
}

private class Listen(val videoId: String, val lengthMs: Long, val tracking: Deferred<StreamTrackingInfo?>) {
    val cpn = CatalogBackend.newPlaybackNonce()
    val startedAt = SystemClock.elapsedRealtime()
    var heardMs = 0L
    var runningSince = 0L
    var stretchStartMs = 0L
    val unsent = mutableListOf<Stretch>()
    var counted = false
    var reportedAtHeardMs = 0L
    var timer: Job? = null
    var sending: Job? = null
}

private class Stretch(val fromMs: Long, val toMs: Long)

private class OfferedTracking(val tracking: StreamTrackingInfo, val offeredAt: Long)
