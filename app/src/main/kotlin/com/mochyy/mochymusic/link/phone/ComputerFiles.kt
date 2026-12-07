// ComputerFiles.kt

package com.mochyy.mochymusic.link.phone

import com.mochyy.mochymusic.link.LinkAuth
import com.mochyy.mochymusic.link.LinkCredentials
import com.mochyy.mochymusic.link.LinkWire
import com.mochyy.mochymusic.models.MediaMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

// the song files each paired computer shares, where the computer is and how to sign a link to it, so this phone can stream them and save them
object ComputerFiles {
    // a computer's list is asked for again after this long while it stays around
    const val FreshForMs = 5 * 60_000L

    // the player caches a computer's stream under this, so it never mixes with youtube's copy of a song
    private const val CacheKeyPrefix = "computer|"

    data class ComputerSong(val deviceId: String, val song: MediaMetadata, val bytes: Long, val mime: String, val fileName: String?)

    private class Place(val baseUrl: String, val auth: LinkCredentials, val fetchedAt: Long)

    private val places = ConcurrentHashMap<String, Place>()

    private val _songs = MutableStateFlow<Map<String, ComputerSong>>(emptyMap())

    // every shared song by its id, whichever computer has it
    val songs: StateFlow<Map<String, ComputerSong>> = _songs.asStateFlow()

    fun stale(deviceId: String, now: Long = System.currentTimeMillis()): Boolean =
        places[deviceId]?.let { now - it.fetchedAt > FreshForMs } ?: true

    // asks the computer for its list; blocking, so it's called off the main thread
    fun fetch(deviceId: String, baseUrl: String, auth: LinkCredentials) {
        val list = runCatching {
            LinkWire.get("$baseUrl/files", auth).use { response ->
                if (!response.isSuccessful) return
                JSONArray(response.body.string().ifBlank { "[]" })
            }
        }.getOrNull() ?: return
        places[deviceId] = Place(baseUrl, auth, System.currentTimeMillis())
        val found = (0 until list.length()).mapNotNull { i ->
            val file = list.optJSONObject(i) ?: return@mapNotNull null
            val id = file.optString("id").ifBlank { return@mapNotNull null }
            val artist = file.optString("artist").takeIf { it.isNotBlank() && it != "null" }
            val song = MediaMetadata(
                id = id,
                title = file.optString("title").ifBlank { id },
                artists = listOfNotNull(artist?.let { MediaMetadata.Artist(id = null, name = it) }),
                duration = file.optInt("duration", -1),
                thumbnailUrl = if (file.optBoolean("art")) signed(baseUrl, auth, "/art/$id") else null,
            )
            ComputerSong(deviceId, song, file.optLong("bytes"), file.optString("mime"), file.optString("name").takeIf { it.isNotBlank() && it != "null" })
        }
        _songs.update { all -> all.filterValues { it.deviceId != deviceId } + found.associateBy { it.song.id } }
    }

    // an unlinked computer takes its songs with it
    fun forget(deviceId: String) {
        places.remove(deviceId)
        _songs.update { all -> all.filterValues { it.deviceId != deviceId } }
    }

    fun has(songId: String): Boolean = _songs.value.containsKey(songId)

    fun of(deviceId: String): List<ComputerSong> = _songs.value.values.filter { it.deviceId == deviceId }

    // where to stream a song from right now, null when no computer around has it; signed in the query, since the player sends no headers of ours
    fun streamUrl(songId: String): String? {
        val found = _songs.value[songId] ?: return null
        val place = places[found.deviceId] ?: return null
        return signed(place.baseUrl, place.auth, "/file/$songId")
    }

    fun cacheKeyOf(songId: String) = "$CacheKeyPrefix$songId"

    private fun signed(baseUrl: String, auth: LinkCredentials, path: String): String {
        val query = LinkAuth.signedQuery(auth, path, System.currentTimeMillis() + LinkAuth.LinkGoodForMs)
        val encoded = path.substringBeforeLast('/') + "/" + URLEncoder.encode(path.substringAfterLast('/'), "UTF-8")
        return "$baseUrl$encoded?$query"
    }
}
