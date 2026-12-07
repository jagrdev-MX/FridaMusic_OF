// LinkControlRoutes.kt

package com.mochyy.mochymusic.link

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.PlayerStyleKey
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extensions.togglePlayPause
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.player.info.streamCardsNow
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// what a paired phone may ask of the device it controls: what's on, play this, line that up, skip, and the settings it may change here
internal class LinkControlRoutes(
    context: Context,
    private val onOpenPlayer: () -> Unit = {},
    private val onSync: () -> Unit = {},
) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val settings = LinkSettings(context)

    // asked of the system, so worked out on the first call instead of while the app starts
    private val styles by lazy { LinkSettings.stylesOn(this.context) }

    // songs go straight to the service: a phone that is itself steering something mustn't pass them on again
    fun handle(request: LinkRequest, connection: PlayerConnection): LinkResponse {
        val body = if (request.method == "POST") runCatching { JSONObject(request.bodyText()) }.getOrNull() ?: JSONObject() else JSONObject()
        return when (request.path) {
            "/now" -> LinkResponse.json(now(connection).toString())
            "/play" -> {
                val songs = LinkSongs.listFromJson(body.optJSONArray("songs"))
                if (songs.isEmpty()) return LinkResponse.status(400)
                val start = body.optInt("index").coerceIn(0, songs.lastIndex)
                onMain {
                    connection.service.playQueue(
                        ListQueue(
                            title = body.optString("title").ifBlank { null },
                            items = songs.map { it.toMediaItem() },
                            startIndex = start,
                            position = body.optLong("position"),
                        ),
                    )
                    onOpenPlayer()
                }
                ok()
            }
            "/next" -> {
                val songs = LinkSongs.listFromJson(body.optJSONArray("songs"))
                onMain { connection.service.playNext(songs.map { it.toMediaItem() }) }
                ok()
            }
            "/queue" -> {
                val songs = LinkSongs.listFromJson(body.optJSONArray("songs"))
                onMain { connection.service.addToQueue(songs.map { it.toMediaItem() }) }
                ok()
            }
            "/jump" -> {
                val index = body.optInt("index", -1)
                onMain {
                    val player = connection.player
                    if (index in 0 until player.mediaItemCount) {
                        player.seekToDefaultPosition(index)
                        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) player.prepare()
                        player.playWhenReady = true
                    }
                }
                ok()
            }
            "/remove" -> {
                val index = body.optInt("index", -1)
                onMain {
                    val player = connection.player
                    // the song playing stays, the same as on the queue page
                    if (index in 0 until player.mediaItemCount && index != player.currentMediaItemIndex) player.removeMediaItem(index)
                }
                ok()
            }
            "/control" -> control(connection, body)
            // older phones change the look through here instead of the settings
            "/style" -> {
                val style = body.optString("style")
                if (styles.none { it.name == style }) return LinkResponse.status(400)
                settings.write("playerStyle", style)
                onMain(onOpenPlayer)
                ok()
            }
            "/settings" -> {
                // a controller's settings land here as a whole set, one key at a time from an older phone
                val values = body.optJSONObject("values")
                when {
                    request.method != "POST" -> Unit
                    values != null -> settings.writeAll(values)
                    !settings.write(body.optString("key"), body.opt("value")) -> return LinkResponse.status(400)
                }
                LinkResponse.json(JSONObject().put("settings", settings.read()).toString())
            }
            else -> LinkResponse.status(404)
        }
    }

    // always this phone's own player, so one that is itself steering something doesn't pass the button on
    private fun control(connection: PlayerConnection, body: JSONObject): LinkResponse {
        val position = body.optLong("position", -1L)
        when (val action = body.optString("action")) {
            "sync" -> onSync()
            "like" -> like(connection, if (body.has("value")) body.optBoolean("value") else null)
            else -> onMain {
                when (action) {
                    "toggle" -> connection.player.togglePlayPause()
                    "play" -> connection.playHere()
                    "pause" -> connection.pauseHere()
                    "next" -> connection.seekToNextHere()
                    "previous" -> connection.seekToPreviousHere()
                    "seek" -> if (position >= 0) connection.seekToHere(position)
                    "volume" -> setVolume(connection, body.optDouble("value", -1.0))
                    "volume_up" -> stepVolume(connection, up = true)
                    "volume_down" -> stepVolume(connection, up = false)
                    "shuffle" -> connection.player.shuffleModeEnabled = body.optBoolean("value", !connection.player.shuffleModeEnabled)
                    "repeat" -> body.optInt("value", -1).takeIf { it in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL }?.let { connection.player.repeatMode = it }
                    "video" -> {
                        val on = body.optBoolean("value", !(LinkPlayer.remoteVideo.value ?: false))
                        LinkPlayer.setRemoteVideo(on)
                    }
                    "radio" -> runCatching { connection.service.startRadioSeamlessly() }
                    "sleep_timer" -> {
                        val payload = body.optJSONObject("value")
                        val timer = connection.service.sleepTimer
                        when {
                            payload == null -> Unit
                            payload.optBoolean("clear") -> timer.clear()
                            payload.optBoolean("endOfSong") -> timer.start(-1)
                            payload.optLong("seconds", 0L) > 0L -> timer.startSeconds(payload.optLong("seconds"))
                        }
                    }
                    "open" -> onOpenPlayer()
                }
            }
        }
        return ok()
    }

    // a controller that says which way it wants the heart only flips it when it isn't that way yet, so the two can't end up opposite
    private fun like(connection: PlayerConnection, wanted: Boolean?) {
        var songId: String? = null
        onMainAndWait { songId = connection.player.currentMediaItem?.mediaId }
        val liked = songId?.let { id -> runCatching { connection.database.getSongByIdBlocking(id)?.song?.liked }.getOrNull() } == true
        if (wanted == null || wanted != liked) onMain { connection.toggleLikeHere() }
    }

    // what this device is playing and what comes after it, read on the main thread where the player lives
    private fun now(connection: PlayerConnection): JSONObject {
        var json = JSONObject()
        onMainAndWait {
            val player = connection.player
            val song = connection.localMetadata
            json = JSONObject()
                .put("playing", connection.isPlaying.value)
                .put("shuffle", player.shuffleModeEnabled)
                .put("repeat", player.repeatMode)
                .put("position", player.currentPosition.coerceAtLeast(0L))
                .put("duration", player.duration.coerceAtLeast(0L))
                .put("index", player.currentMediaItemIndex)
                .put("volume", volumeOf(connection))
                .put("upNext", upNext(player))
                .apply { song?.let { put("song", LinkSongs.toJson(it)) } }
        }
        val songId = json.optJSONObject("song")?.optString("id")
        val liked = songId?.let { id -> runCatching { connection.database.getSongByIdBlocking(id)?.song?.liked }.getOrNull() } == true
        val style = runBlocking { context.dataStore.data.first()[PlayerStyleKey] }
        songId?.let { id -> streamOf(connection, id, json.optLong("duration"))?.let { json.put("stream", it) } }
        return json
            .put("liked", liked)
            .put("style", style ?: PlayerStyle.FLAGSHIP.name)
            .put("styles", JSONArray(styles.map { JSONObject().put("name", it.name).put("label", it.selectorName) }))
    }

    // the stream info cards for the song playing here, so a computer steering this phone shows what this phone's own sheet would
    private fun streamOf(connection: PlayerConnection, songId: String, durationMs: Long): JSONObject? {
        val service = connection.service
        val from = service.playingFrom.value[songId] ?: return null
        val cards = runCatching { streamCardsNow(context, service, songId, durationMs) }.getOrNull() ?: return null
        val wire = JSONArray(cards.map { card -> JSONObject().put("title", card.title).put("lines", JSONArray(card.lines.map { (label, value) -> JSONArray().put(label).put(value) })) })
        return JSONObject().put("songId", songId).put("provider", from.name).put("cards", wire)
    }

    // the device's media volume as a share of its range, the one its own volume keys move; a tv with a fixed volume gives mochy's own instead
    private fun volumeOf(connection: PlayerConnection): Double {
        val player = connection.player
        val info = player.deviceInfo
        val range = info.maxVolume - info.minVolume
        if (range <= 0) return connection.service.playerVolume.value.toDouble()
        return ((player.deviceVolume - info.minVolume).toDouble() / range).coerceIn(0.0, 1.0)
    }

    // a step of the device's own volume, shown with its usual volume panel, so a tv looks the same as when its remote does it
    private fun setVolume(connection: PlayerConnection, value: Double) {
        if (value !in 0.0..1.0) return
        val player = connection.player
        val info = player.deviceInfo
        val range = info.maxVolume - info.minVolume
        if (range <= 0) {
            connection.service.playerVolume.value = value.toFloat()
            return
        }
        player.setDeviceVolume(info.minVolume + kotlin.math.round(value * range).toInt(), C.VOLUME_FLAG_SHOW_UI)
    }

    // one of the device's own volume steps, what its remote's volume key does
    private fun stepVolume(connection: PlayerConnection, up: Boolean) {
        val player = connection.player
        val info = player.deviceInfo
        if (info.maxVolume - info.minVolume <= 0) {
            val volume = connection.service.playerVolume
            volume.value = (volume.value + if (up) AppVolumeStep else -AppVolumeStep).coerceIn(0f, 1f)
            return
        }
        if (up) player.increaseDeviceVolume(C.VOLUME_FLAG_SHOW_UI) else player.decreaseDeviceVolume(C.VOLUME_FLAG_SHOW_UI)
    }

    // the songs still to play, in the order they will, shuffle included
    private fun upNext(player: Player): JSONArray {
        val out = JSONArray()
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return out
        var index = player.currentMediaItemIndex
        while (out.length() < MaxUpNext) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            val song = player.getMediaItemAt(index).metadata ?: continue
            out.put(JSONObject().put("index", index).put("song", LinkSongs.toJson(song)))
        }
        return out
    }

    private fun ok() = LinkResponse.json("{}")

    private fun onMain(block: () -> Unit) {
        main.post(block)
    }

    private fun onMainAndWait(block: () -> Unit) {
        val done = CountDownLatch(1)
        main.post {
            try {
                block()
            } finally {
                done.countDown()
            }
        }
        done.await(2, TimeUnit.SECONDS)
    }

    private companion object {
        const val MaxUpNext = 25
        const val AppVolumeStep = 0.1f
    }
}
