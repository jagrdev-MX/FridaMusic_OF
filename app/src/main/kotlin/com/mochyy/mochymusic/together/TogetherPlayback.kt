package com.mochyy.mochymusic.together

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.link.LinkPlayer
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs

/** Uses the existing media session and source selection; each phone fetches its own stream. */
internal class TogetherPlayback(private val together: Together, private val scope: CoroutineScope) {
    private var conn: PlayerConnection? = null
    private var listened: Player? = null
    private var listener: Player.Listener? = null
    private var playerJob: Job? = null
    private var monitor: Job? = null
    private var attachJob: Job? = null
    private var readyJob: Job? = null
    private var startJob: Job? = null
    private var barrierWatchdog: Job? = null
    private var lastHostId: String? = null
    private var sentNextId: String? = null
    private val acceptedSuggestions = mutableSetOf<String>()
    private var quietUntil = 0L
    private var loadAt = 0L
    private var lastSeek = 0L
    private var unavailableId: String? = null
    private var hostWantedPlaying = false
    private data class SavedQueue(
        val items: List<MediaItem>, val index: Int, val position: Long,
        val playing: Boolean, val repeat: Int, val shuffle: Boolean,
    )
    private var beforeRoom: SavedQueue? = null
    private val ytId = Regex("[A-Za-z0-9_-]{11}")
    private val isHost get() = together.room.value?.isHost == true

    fun attach() {
        if (attachJob?.isActive == true || monitor?.isActive == true) return
        attachJob = scope.launch {
            while (isActive && together.room.value != null) {
                val found = LinkPlayer.current()
                if (found != null) { bind(found); return@launch }
                delay(250)
            }
        }
    }

    private fun bind(found: PlayerConnection) {
        conn = found
        if (!isHost && beforeRoom == null) rememberQueue(found)
        if (isHost) takeSuggestions(together.room.value?.suggestions.orEmpty())
        val observer = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (!isHost) together.unavailable()
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (isHost) {
                    if (mediaItem != null && mediaItem.mediaId != lastHostId) hostTrack(mediaItem)
                    sendNextUp()
                }
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (isHost) sendNextUp()
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (isHost && SystemClock.elapsedRealtime() >= quietUntil) publish()
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (isHost && reason == Player.DISCONTINUITY_REASON_SEEK && SystemClock.elapsedRealtime() >= quietUntil) publish()
            }
        }
        listener = observer
        playerJob = scope.launch {
            found.service.playerFlow.collect { next ->
                if (next == null || next === listened) return@collect
                listened?.removeListener(observer)
                next.addListener(observer)
                listened = next
                if (isHost) {
                    next.currentMediaItem?.let { if (it.mediaId != lastHostId) hostTrack(it) }
                    sendNextUp()
                }
            }
        }
        monitor = scope.launch {
            while (isActive && together.room.value != null) {
                delay(1_000)
                if (isHost) {
                    val item = found.player.currentMediaItem
                    if (item != null && item.mediaId != lastHostId) hostTrack(item)
                    else if (together.room.value?.state?.waiting == false) publish()
                } else follow()
            }
        }
        together.room.value?.state?.takeIf { !isHost && it.waiting }?.let { state ->
            state.track?.let { onLoad(state.rev, it, state.positionMs) }
        }
    }

    fun onRoleChanged(host: Boolean) {
        if (host) {
            lastHostId = together.room.value?.state?.track?.yt
            sentNextId = null
            conn?.player?.currentMediaItem?.let { if (lastHostId != it.mediaId) hostTrack(it) else publish() }
            sendNextUp()
        } else {
            conn?.let(::rememberQueue)
        }
    }

    fun onNext(track: RoomTrack?) {
        if (!isHost) track?.yt?.takeIf(ytId::matches)?.let { conn?.service?.warmRoomNext(it) }
    }

    fun takeSuggestions(items: List<RoomSuggestion>) {
        val connection = conn ?: return
        if (!isHost) return
        for (suggestion in items.asReversed()) {
            val id = suggestion.track.yt?.takeIf(ytId::matches) ?: continue
            if (!acceptedSuggestions.add(suggestion.id)) continue
            val track = suggestion.track
            val item = MediaMetadata(id = id, title = track.title,
                artists = track.artists.map { MediaMetadata.Artist(null, it) },
                duration = track.durationMs?.div(1000)?.toInt() ?: -1,
                thumbnailUrl = track.thumb).toMediaItem()
            connection.playNext(item)
            together.send(buildJsonObject { put("t", "unsuggest"); put("id", suggestion.id) })
        }
    }

    private fun sendNextUp() {
        val p = conn?.player ?: return
        if (!isHost) return
        val index = p.nextMediaItemIndex
        val next = if (index != androidx.media3.common.C.INDEX_UNSET) p.getMediaItemAt(index) else null
        if (next?.mediaId == sentNextId) return
        sentNextId = next?.mediaId
        val meta = next?.localConfiguration?.tag as? MediaMetadata
        val track = next?.let {
            RoomTrack(yt = it.mediaId.takeIf(ytId::matches),
                title = meta?.title ?: it.mediaMetadata.title?.toString() ?: return@let null,
                artists = meta?.artists?.map { artist -> artist.name }
                    ?: listOfNotNull(it.mediaMetadata.artist?.toString()),
                thumb = meta?.thumbnailUrl?.takeIf { url -> url.startsWith("https://") })
        }
        together.send(buildJsonObject {
            put("t", "next")
            put("track", track?.let { together.json.encodeToJsonElement(RoomTrack.serializer(), it) }
                ?: kotlinx.serialization.json.JsonNull)
        })
    }

    private fun rememberQueue(connection: PlayerConnection) {
        if (beforeRoom != null) return
        val player = runCatching { connection.player }.getOrNull() ?: return
        beforeRoom = SavedQueue(
            items = (0 until player.mediaItemCount).map(player::getMediaItemAt),
            index = player.currentMediaItemIndex.coerceAtLeast(0), position = player.currentPosition.coerceAtLeast(0),
            playing = player.playWhenReady, repeat = player.repeatMode, shuffle = player.shuffleModeEnabled,
        )
    }

    fun onState(state: RoomPlayState) {
        if (isHost) {
            val item = conn?.player?.currentMediaItem
            if (state.track == null && item != null) hostTrack(item)
            else if (lastHostId == null) lastHostId = state.track?.yt ?: item?.mediaId
        } else if (state.track != null) {
            if (state.waiting) onLoad(state.rev, state.track, state.positionMs)
            else follow()
        }
    }

    fun onLoad(rev: Int, track: RoomTrack, positionMs: Long) {
        readyJob?.cancel(); startJob?.cancel()
        if (isHost && track.yt == null) {
            together.send(buildJsonObject { put("t", "ready"); put("rev", rev) })
            return
        }
        if (!isHost && !load(track, positionMs)) {
            together.send(buildJsonObject { put("t", "ready"); put("rev", rev) })
            return
        }
        readyJob = scope.launch {
            val until = SystemClock.elapsedRealtime() + 5_500
            while (isActive && SystemClock.elapsedRealtime() < until) {
                val p = conn?.player
                if (p != null && p.currentMediaItem?.mediaId == track.yt && p.playbackState == Player.STATE_READY) break
                delay(80)
            }
            if (together.room.value?.state?.rev == rev) together.send(buildJsonObject { put("t", "ready"); put("rev", rev) })
        }
    }

    fun onStart(rev: Int, at: Long, positionMs: Long) {
        barrierWatchdog?.cancel()
        startJob?.cancel()
        startJob = scope.launch {
            together.clock.localAt(at)?.let { delay((it - SystemClock.elapsedRealtime()).coerceIn(0, 2_500)) }
            val state = together.room.value?.state ?: return@launch
            if (state.rev != rev) return@launch
            val p = conn?.player ?: return@launch
            if (isHost && !hostWantedPlaying) {
                p.pause()
                publish()
                return@launch
            }
            if (!isHost && p.currentMediaItem?.mediaId != state.track?.yt) {
                state.track?.let { load(it, positionMs) }
                return@launch
            }
            if (!isHost) {
                val late = (together.clock.serverNow() ?: at) - at
                val target = clamp(positionMs + late.coerceAtLeast(0), p.duration)
                if (abs(p.currentPosition - target) > 250) p.seekTo(target)
            }
            quietUntil = SystemClock.elapsedRealtime() + 1_000
            p.play()
        }
    }

    private fun hostTrack(item: MediaItem) {
        barrierWatchdog?.cancel()
        val meta = (item.localConfiguration?.tag as? MediaMetadata)
            ?: conn?.mediaMetadata?.value?.takeIf { it.id == item.mediaId }
        val title = meta?.title ?: item.mediaMetadata.title?.toString() ?: return
        val track = RoomTrack(
            yt = item.mediaId.takeIf(ytId::matches), title = title,
            artists = meta?.artists?.map { it.name } ?: listOfNotNull(item.mediaMetadata.artist?.toString()),
            durationMs = meta?.duration?.takeIf { it > 0 }?.times(1000L),
            thumb = meta?.thumbnailUrl?.takeIf { it.startsWith("https://") },
        )
        lastHostId = item.mediaId
        val p = conn?.player ?: return
        hostWantedPlaying = p.playWhenReady
        val guests = together.room.value?.members?.count { !it.away } ?: 1
        if (track.yt != null && guests > 1 && p.playWhenReady) {
            quietUntil = SystemClock.elapsedRealtime() + 1_000
            p.pause()
            // A missing barrier packet must not leave the host paused forever.
            barrierWatchdog = scope.launch { delay(7_500); if (isHost && together.room.value?.state?.waiting == true) p.play() }
        }
        together.send(buildJsonObject {
            put("t", "play"); put("positionMs", p.currentPosition.coerceAtLeast(0))
            put("track", together.json.encodeToJsonElement(RoomTrack.serializer(), track))
        })
    }

    private fun publish() {
        val p = conn?.player ?: return
        val state = together.room.value?.state ?: return
        if (state.waiting || state.track == null) return
        together.send(buildJsonObject {
            put("t", "state"); put("rev", state.rev)
            put("positionMs", p.currentPosition.coerceAtLeast(0))
            put("playing", p.playWhenReady && p.playbackState != Player.STATE_ENDED)
            put("speed", p.playbackParameters.speed)
        })
    }

    private fun load(track: RoomTrack, position: Long): Boolean {
        val c = conn ?: return false
        rememberQueue(c)
        val id = track.yt?.takeIf(ytId::matches) ?: run {
            c.player.pause()
            if (unavailableId != track.title) together.unavailable()
            unavailableId = track.title
            return false
        }
        unavailableId = null
        val p = c.player
        if (p.currentMediaItem?.mediaId == id) { p.pause(); p.seekTo(clamp(position, p.duration)); return true }
        loadAt = SystemClock.elapsedRealtime()
        quietUntil = loadAt + 1_000
        val metadata = MediaMetadata(id = id, title = track.title,
            artists = track.artists.map { MediaMetadata.Artist(null, it) },
            duration = track.durationMs?.div(1000)?.toInt() ?: -1, thumbnailUrl = track.thumb)
        c.service.playQueue(ListQueue(items = listOf(metadata.toMediaItem()), position = position.coerceAtLeast(0), disableShuffle = true), playWhenReady = false)
        return true
    }

    private fun follow() {
        val state = together.room.value?.takeIf { it.connected }?.state ?: return
        val track = state.track ?: return
        val p = conn?.player ?: return
        if (track.yt == null) { if (unavailableId != track.title) { p.pause(); together.unavailable(); unavailableId = track.title }; return }
        if (p.currentMediaItem?.mediaId != track.yt) {
            if (SystemClock.elapsedRealtime() - loadAt > 6_000) load(track, state.positionMs)
            return
        }
        if (state.waiting) return
        if (!state.playing) {
            if (p.playWhenReady) p.pause()
            if (abs(p.currentPosition - state.positionMs) > 1_500) p.seekTo(clamp(state.positionMs, p.duration))
            return
        }
        val expected = state.positionMs + (((together.clock.serverNow() ?: state.at) - state.at) * state.speed).toLong()
        if (!p.playWhenReady) p.play()
        val now = SystemClock.elapsedRealtime()
        if (p.playbackState == Player.STATE_READY && abs(p.currentPosition - expected) > 1_500 && now - lastSeek > 3_000) {
            lastSeek = now
            p.seekTo(clamp(expected, p.duration))
        }
    }

    private fun clamp(position: Long, duration: Long): Long = position.coerceAtLeast(0).let {
        if (duration > 0 && duration != androidx.media3.common.C.TIME_UNSET) it.coerceAtMost((duration - 250).coerceAtLeast(0)) else it
    }

    fun detach() {
        attachJob?.cancel(); monitor?.cancel(); playerJob?.cancel(); readyJob?.cancel(); startJob?.cancel(); barrierWatchdog?.cancel()
        listener?.let { listened?.removeListener(it) }
        beforeRoom?.let { saved ->
            conn?.let { connection ->
                if (saved.items.isNotEmpty()) connection.service.playQueue(
                    ListQueue(items = saved.items, startIndex = saved.index.coerceIn(saved.items.indices), position = saved.position),
                    playWhenReady = saved.playing,
                ) else runCatching { connection.player.pause(); connection.player.clearMediaItems() }
                runCatching { connection.player.repeatMode = saved.repeat; connection.player.shuffleModeEnabled = saved.shuffle }
            }
        }
        beforeRoom = null
        listened = null; listener = null; conn = null; lastHostId = null; sentNextId = null
        acceptedSuggestions.clear(); unavailableId = null; hostWantedPlaying = false
    }
}
