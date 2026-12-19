package com.mochyy.mochymusic.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.playback.audio.AudioSpectrum
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow

// moves a playing song onto a better copy with no gap: found while the first copy plays, loaded on a muted second player, lined up to the same moment of music, matched in loudness, then faded in
@UnstableApi
internal class QualityUpgradeDirector(private val scope: () -> CoroutineScope, private val host: Host) {

    interface Host {
        val currentPlayer: ExoPlayer
        // only an audible transition owns the players; a planned next song can be
        // stood down while the current song moves to its better copy.
        fun canPrepare(): Boolean
        fun suspendPlannedTransition(): Long
        fun resumePlannedTransition(reservation: Long)
        // nothing else owns the volume or a second player right now: a crossfade, crossmix, casting or an exclusive dac
        fun canSwap(): Boolean
        // the end of the song that belongs to crossfade or crossmix, which the swap keeps clear of
        fun tailReservedMs(): Long
        // the player volume that plays this share of the song's level, through the volume curve
        fun volumeFor(share: Float): Float
        // how long the copy gets to load, Audio Quality's provider wait
        fun waitMs(): Long
        // the better copy, asked of the providers ahead of youtube, off the main thread; null when none has it
        suspend fun find(mediaId: String): Found?
        fun onMissed(mediaId: String, rejectedProviderId: String?)
        // a muted, paused second player on the same queue and song, loading the found copy
        fun createStandby(found: Found, positionMs: Long): ExoPlayer
        // the copy becomes the player everything follows, the old one plays on underneath it for the fade
        fun promote(standby: ExoPlayer, outgoing: ExoPlayer, found: Found)
        // the fade is over or called off: the new player gets its whole volume and the old one goes
        fun finish(outgoing: ExoPlayer, reservation: Long)
        fun discard(standby: ExoPlayer)
        fun spectrumOf(player: ExoPlayer): AudioSpectrum?
        // what the player's own gains (replaygain, normalization) do to its song, in db
        fun heardGainDb(player: ExoPlayer): Float
        fun setMatch(player: ExoPlayer, linear: Float)
        // a line in the app's playback log, the only place a release build says why a swap didn't happen
        fun note(mediaId: String, message: String)
    }

    class Found(
        val mediaId: String,
        val providerId: String,
        val providerName: String,
        val stream: SourceStream,
        val fromCodec: String,
        val toCodec: String,
    )

    private val _notice = MutableStateFlow<QualityUpgradeNotice?>(null)
    val notice: StateFlow<QualityUpgradeNotice?> = _notice.asStateFlow()

    // the second player while it loads, so its track events stay out of the badge until it's heard
    var standby: ExoPlayer? = null
        private set

    private var job: Job? = null
    private var target: String? = null

    fun start(mediaId: String) {
        if (target == mediaId && job?.isActive == true) return
        cancel()
        target = mediaId
        host.note(mediaId, "Looking for a better audio source")
        job = scope().launch {
            // a player call going wrong ends this try, never the app
            try {
                run(mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(Tag).w(e, "Quality upgrade for $mediaId stopped")
                if (host.currentPlayer.currentMediaItem?.mediaId == mediaId) host.onMissed(mediaId, null)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        target = null
    }

    private suspend fun run(mediaId: String) {
        val found = try {
            withContext(Dispatchers.IO) { host.find(mediaId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (found == null) {
            host.onMissed(mediaId, null)
            return
        }
        var why = "it stopped"
        val outgoing = host.currentPlayer
        if (outgoing.currentMediaItem?.mediaId != mediaId) return
        val reservation = host.suspendPlannedTransition()
        var copy: ExoPlayer? = null
        var promoted = false
        var interrupted = false
        try {
            if (!awaitPreparationRoom(outgoing, mediaId)) {
                interrupted = true
                val remaining = outgoing.duration - outgoing.currentPosition
                if (host.currentPlayer === outgoing && outgoing.currentMediaItem?.mediaId == mediaId &&
                    outgoing.isPlaying && (outgoing.duration <= 0L || remaining > host.tailReservedMs() + MinRoomMs)
                ) {
                    host.note(mediaId, "Another transition delayed the quality upgrade; retrying")
                    host.onMissed(mediaId, null)
                }
                return
            }
            if (!host.canSwap()) {
                interrupted = true
                return
            }
            val loading = host.createStandby(found, outgoing.currentPosition + LoadLeadMs)
            copy = loading
            standby = loading
            why = "its copy didn't load"
            if (!awaitReady(loading, host.waitMs())) return
            why = "this phone can't decode its copy"
            // a copy no decoder here takes would fade the song into silence
            if (!loading.currentTracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)) return
            why = "its copy runs ${abs(loading.duration - outgoing.duration) / 1000} s off, another recording"
            if (!QualityAutoUpgrade.durationMatches(outgoing.duration, loading.duration)) return
            _notice.value = QualityUpgradeNotice(mediaId, found.fromCodec, found.toCodec, found.providerName)
            why = "the two copies couldn't be lined up"
            val offsetMs = lineUp(loading, outgoing, mediaId) ?: return
            if (host.currentPlayer !== outgoing || !host.canSwap()) {
                interrupted = true
                return
            }
            standby = null
            host.promote(loading, outgoing, found)
            promoted = true
            fade(loading, outgoing, offsetMs)
        } finally {
            if (standby === copy) standby = null
            if (promoted) host.finish(outgoing, reservation) else copy?.let(host::discard)
            if (!promoted) host.resumePlannedTransition(reservation)
            if (_notice.value?.mediaId == mediaId) _notice.value = null
            // a copy that wouldn't load or line up isn't tried again on every seek; a skip isn't a miss
            if (!promoted && !interrupted && currentCoroutineContext().isActive &&
                host.currentPlayer === outgoing && outgoing.currentMediaItem?.mediaId == mediaId && outgoing.isPlaying) {
                host.onMissed(mediaId, found.providerId)
                host.note(mediaId, "Stayed on ${found.fromCodec}: $why")
            }
        }
    }

    private suspend fun awaitPreparationRoom(main: ExoPlayer, mediaId: String): Boolean =
        withTimeoutOrNull(host.waitMs().coerceIn(5_000L, 15_000L)) {
            while (host.currentPlayer === main && main.currentMediaItem?.mediaId == mediaId) {
                if (main.playbackState == Player.STATE_ENDED || main.playerError != null) return@withTimeoutOrNull false
                val duration = main.duration
                if (duration > 0L && duration - main.currentPosition <= host.tailReservedMs() + MinRoomMs) return@withTimeoutOrNull false
                if (main.isPlaying && host.canPrepare()) return@withTimeoutOrNull true
                delay(WaitPollMs)
            }
            false
        } ?: false

    // starts the copy, muted, at the moment of music the main player is at: by the two clocks first, then by the music itself, and returns where it sits against the main
    private suspend fun lineUp(copy: ExoPlayer, main: ExoPlayer, mediaId: String): Long? {
        var startLatencyMs = FirstStartLatencyMs
        var leadMs = StartLeadMs
        var offsetMs = 0L
        var match: CopyMatch? = null
        var lastError = Long.MAX_VALUE
        repeat(MaxTries) {
            if (!awaitPlayable(copy, main, mediaId)) return null
            val drift = startTogether(copy, main, offsetMs, startLatencyMs, leadMs)
            if (copy.playerError != null) return null
            if (drift == null) {
                // the main got there before the copy was ready, so it gets more of a head start
                leadMs = (leadMs * 2).coerceAtMost(MaxLeadMs)
                return@repeat
            }
            val error = drift - offsetMs
            lastError = error
            if (abs(error) > ClockToleranceMs) {
                // the copy came in late or early by this much, so next time it's started that much sooner or later
                startLatencyMs -= error
                return@repeat
            }
            if (match == null) {
                val heard = listenToBoth(copy, main) ?: return@repeat
                match = heard
                val wanted = if (heard.sure) -heard.lagMs else 0L
                if (abs(wanted - offsetMs) > MusicToleranceMs) {
                    offsetMs = wanted
                    lastError = Long.MAX_VALUE
                    return@repeat
                }
            }
            applyLevel(copy, main, match)
            return offsetMs
        }
        if (abs(lastError) > LooseToleranceMs) return null
        applyLevel(copy, main, match)
        return offsetMs
    }

    // waits until the main is really playing and nothing else is using a second player, the copy held still meanwhile; false once the song or the player changed, or the song is too near its end
    private suspend fun awaitPlayable(copy: ExoPlayer, main: ExoPlayer, mediaId: String): Boolean {
        while (true) {
            if (host.currentPlayer !== main || main.currentMediaItem?.mediaId != mediaId) return false
            if (main.playbackState == Player.STATE_ENDED || main.playerError != null) return false
            if (main.isPlaying && host.canSwap()) break
            if (copy.playWhenReady) copy.pause()
            delay(WaitPollMs)
        }
        val duration = main.duration
        return duration <= 0L || duration - main.currentPosition > host.tailReservedMs() + MinRoomMs
    }

    // seeks the copy just ahead of the main, starts it as the main reaches that spot and says how far apart the two clocks are; null when the main got there first
    private suspend fun startTogether(copy: ExoPlayer, main: ExoPlayer, offsetMs: Long, startLatencyMs: Long, leadMs: Long): Long? {
        copy.pause()
        val spot = main.currentPosition + leadMs
        copy.seekTo(spot + offsetMs)
        if (!awaitReady(copy, SeekTimeoutMs)) return null
        val startAt = spot - startLatencyMs
        if (main.currentPosition > startAt) return null
        while (true) {
            val left = startAt - main.currentPosition
            if (left <= 0L) break
            delay(if (left > 24L) left - 12L else 1L)
        }
        copy.play()
        listen(copy, main)
        val started = withTimeoutOrNull(PlayTimeoutMs) {
            while (!copy.isPlaying) {
                listen(copy, main)
                delay(FrameMs)
            }
            true
        }
        if (started == null) return null
        // a seek gives the copy a new audio track, whose position is a guess until its timestamps come in about a second later
        val settleUntil = SystemClock.elapsedRealtime() + SettleMs
        while (SystemClock.elapsedRealtime() < settleUntil) {
            listen(copy, main)
            delay(FrameMs)
        }
        val drifts = ArrayList<Long>(DriftSamples)
        repeat(DriftSamples) {
            if (!copy.isPlaying || !main.isPlaying) return null
            drifts += copy.currentPosition - main.currentPosition
            listen(copy, main)
            delay(FrameMs)
        }
        drifts.sort()
        return drifts[drifts.size / 2]
    }

    // lets both play side by side long enough to compare the music, then lines the spectra up; null when either stopped meanwhile
    private suspend fun listenToBoth(copy: ExoPlayer, main: ExoPlayer): CopyMatch? {
        val until = SystemClock.elapsedRealtime() + ListenMs
        while (SystemClock.elapsedRealtime() < until) {
            if (!copy.isPlaying || !main.isPlaying) return null
            listen(copy, main)
            delay(FrameMs)
        }
        val mainAt = main.currentPosition
        val copyAt = copy.currentPosition
        val mainFrames = host.spectrumOf(main)?.frames(mainAt - LookBackMs, mainAt + LookAheadMs).orEmpty()
        val copyFrames = host.spectrumOf(copy)?.frames(copyAt - LookBackMs, copyAt + LookAheadMs).orEmpty()
        // an offloaded player hands no pcm over, so there's nothing to compare and the clocks have to do
        return withContext(Dispatchers.Default) { QualityAutoUpgrade.compare(mainFrames, copyFrames) } ?: CopyMatch(0L, sure = false, levelDb = null)
    }

    // the copy is trimmed down to what the main is heard at, so the end of the fade doesn't jump in loudness
    private fun applyLevel(copy: ExoPlayer, main: ExoPlayer, match: CopyMatch?) {
        val raw = match?.levelDb ?: return
        val trimDb = (host.heardGainDb(main) - host.heardGainDb(copy) - raw).coerceIn(-MaxTrimDb, 0f)
        if (trimDb > -MinTrimDb) return
        host.setMatch(copy, 10f.pow(trimDb / 20f))
    }

    private fun listen(copy: ExoPlayer, main: ExoPlayer) {
        host.spectrumOf(copy)?.listen()
        host.spectrumOf(main)?.listen()
    }

    // the two are the same music lined up, so their shares always add to one; an equal-power curve would swell in the middle
    private suspend fun fade(copy: ExoPlayer, outgoing: ExoPlayer, offsetMs: Long) {
        var heardMs = 0L
        var last = SystemClock.elapsedRealtime()
        while (heardMs < FadeMs) {
            delay(FrameMs)
            val now = SystemClock.elapsedRealtime()
            // a pause or a seek mid-fade ends it there, the two would come back apart
            if (!copy.playWhenReady || copy.playbackState != Player.STATE_READY) return
            if (abs(copy.currentPosition - outgoing.currentPosition - offsetMs) > BrokenAlignmentMs) return
            if (copy.isPlaying) heardMs += now - last
            last = now
            val progress = (heardMs.toFloat() / FadeMs).coerceIn(0f, 1f)
            val share = ((1.0 - cos(PI * progress)) / 2.0).toFloat()
            copy.volume = host.volumeFor(share)
            outgoing.volume = host.volumeFor(1f - share)
        }
    }

    // true once the player has enough to play, false on an error or after the wait
    private suspend fun awaitReady(player: ExoPlayer, timeoutMs: Long): Boolean = withTimeoutOrNull(timeoutMs) {
        while (player.playbackState != Player.STATE_READY) {
            if (player.playerError != null || player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                return@withTimeoutOrNull false
            }
            delay(WaitPollMs)
        }
        true
    } ?: false

    private companion object {
        const val Tag = "QualityUpgrade"
        // the copy starts loading a little ahead of the song, where it'll be picked up from
        const val LoadLeadMs = 1_500L
        const val SeekTimeoutMs = 5_000L
        const val PlayTimeoutMs = 1_500L
        const val StartLeadMs = 450L
        const val MaxLeadMs = 2_000L
        // a guess at how long a started player takes to be heard, learned on every try
        const val FirstStartLatencyMs = 60L
        const val SettleMs = 1_200L
        // about 400 ms of frames, so the position steps the player reports average out
        const val DriftSamples = 25
        const val MaxTries = 4
        const val ClockToleranceMs = 15L
        const val LooseToleranceMs = 40L
        const val MusicToleranceMs = 10L
        const val ListenMs = 1_800L
        const val LookBackMs = 2_600L
        const val LookAheadMs = 400L
        // room left after the swap before crossfade or crossmix want the song's end
        const val MinRoomMs = 8_000L
        const val MaxTrimDb = 12f
        const val MinTrimDb = 0.4f
        const val FadeMs = 600L
        const val BrokenAlignmentMs = 150L
        const val FrameMs = 16L
        const val WaitPollMs = 50L
    }
}
