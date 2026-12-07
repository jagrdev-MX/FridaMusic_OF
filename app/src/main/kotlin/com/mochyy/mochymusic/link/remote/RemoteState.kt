// RemoteState.kt

package com.mochyy.mochymusic.link.remote

import androidx.compose.runtime.Immutable
import androidx.media3.common.Player
import com.mochyy.mochymusic.link.DeviceKind
import com.mochyy.mochymusic.link.LinkSongs
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.ui.player.info.StatCard
import org.json.JSONObject

// the device a phone is steering, as the pill and the player show it
@Immutable
data class RemoteTarget(val id: String, val name: String, val kind: DeviceKind)

// one song still to play on the steered device, with its place in that device's queue
@Immutable
data class RemoteQueueItem(val index: Int, val song: MediaMetadata)

// what the steered device said it plays, and when it said it, so the seek bar can run on between asks
@Immutable
data class RemoteNow(
    val song: MediaMetadata?,
    val playing: Boolean,
    val position: Long,
    val duration: Long,
    val liked: Boolean,
    val upNext: List<RemoteQueueItem>,
    val readAt: Long,
    // the device's volume, 0 to 1; null from a device too old to say
    val volume: Float? = null,
    // where the playing song sits in the device's own queue
    val index: Int = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    // the stream info of the song playing there, as the device's own sheet shows it; null from a device too old to say
    val stream: RemoteStream? = null,
) {
    // where the song is now, carried on from the last answer while it plays
    fun positionAt(now: Long): Long {
        if (!playing) return position
        val moved = position + (now - readAt)
        return if (duration > 0) moved.coerceAtMost(duration) else moved
    }

    companion object {
        fun fromJson(json: JSONObject, readAt: Long): RemoteNow {
            val queue = json.optJSONArray("upNext")
            return RemoteNow(
                song = json.optJSONObject("song")?.let(LinkSongs::fromJson),
                playing = json.optBoolean("playing"),
                position = json.optLong("position"),
                duration = json.optLong("duration"),
                liked = json.optBoolean("liked"),
                upNext = (0 until (queue?.length() ?: 0)).mapNotNull { i ->
                    val item = queue?.optJSONObject(i) ?: return@mapNotNull null
                    val song = item.optJSONObject("song")?.let(LinkSongs::fromJson) ?: return@mapNotNull null
                    RemoteQueueItem(item.optInt("index"), song)
                },
                readAt = readAt,
                volume = if (json.has("volume")) json.optDouble("volume").toFloat().coerceIn(0f, 1f) else null,
                index = json.optInt("index"),
                shuffle = json.optBoolean("shuffle"),
                repeat = json.optInt("repeat", Player.REPEAT_MODE_OFF).coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL),
                stream = json.optJSONObject("stream")?.let(RemoteStream::fromJson),
            )
        }
    }
}

// a steered device's stream info: which song it's about, where it plays from, and its cards of label and value lines
@Immutable
data class RemoteStream(val songId: String, val provider: String, val from: String?, val cards: List<StatCard>) {
    companion object {
        fun fromJson(json: JSONObject): RemoteStream {
            val cards = json.optJSONArray("cards")
            return RemoteStream(
                songId = json.optString("songId"),
                provider = json.optString("provider"),
                from = json.optString("from").takeIf { it.isNotBlank() && it != "null" },
                cards = (0 until (cards?.length() ?: 0)).mapNotNull { i ->
                    val card = cards?.optJSONObject(i) ?: return@mapNotNull null
                    val lines = card.optJSONArray("lines")
                    StatCard(
                        title = card.optString("title"),
                        lines = (0 until (lines?.length() ?: 0)).mapNotNull { j ->
                            val line = lines?.optJSONArray(j) ?: return@mapNotNull null
                            line.optString(0) to line.optString(1)
                        },
                    )
                },
            )
        }
    }
}
