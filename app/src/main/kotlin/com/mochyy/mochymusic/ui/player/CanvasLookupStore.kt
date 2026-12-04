// CanvasLookupStore.kt

package com.mochyy.mochymusic.ui.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mochyy.mochymusic.module.catalog.CanvasArtwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

// how long a found cover is trusted before the sources are asked again
private const val FoundForMs = 30L * 24 * 60 * 60 * 1000

// a song with no cover is asked about again after half a day, in case one turns up or a source was only down for a moment
private const val MissingForMs = 12L * 60 * 60 * 1000

// a megabyte or so of names and links at most
private const val MaxSongs = 4000

// a burst of songs starting is written to the phone once
private const val SaveDelayMs = 3_000L

private const val FileName = "canvas_lookups.json"

// which animated cover each song got, kept on the phone so a song seen before doesn't ask apple music, tidal and spotify again after every restart
internal object CanvasLookupStore {
    @Serializable
    private class Entry(val artwork: CanvasArtwork? = null, val at: Long = 0L)

    // what a lookup already knows: the cover, or null when the song is known to have none
    class Known(val artwork: CanvasArtwork?)

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), Entry.serializer())
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var entries: LinkedHashMap<String, Entry>? = null
    private var saveJob: Job? = null
    private var dirty = false

    // the sources and their order are part of it, so turning spotify on or reordering asks again
    fun keyFor(sources: String, storefront: String, title: String, artist: String, album: String?, durationSec: Int?): String =
        listOf(sources, storefront, title.lowercase(), artist.lowercase(), album?.lowercase().orEmpty(), durationSec?.toString().orEmpty())
            .joinToString("|")

    suspend fun find(context: Context, key: String): Known? = lock.withLock {
        val map = load(context)
        val entry = map[key] ?: return@withLock null
        val life = if (entry.artwork != null) FoundForMs else MissingForMs
        if (System.currentTimeMillis() - entry.at > life) {
            map.remove(key)
            scheduleSave(context)
            return@withLock null
        }
        Known(entry.artwork)
    }

    suspend fun keep(context: Context, key: String, artwork: CanvasArtwork?) {
        // offline every source answers nothing, and that mustn't stick as "this song has no cover"
        if (artwork == null && !online(context)) return
        lock.withLock {
            val map = load(context)
            map[key] = Entry(artwork, System.currentTimeMillis())
            while (map.size > MaxSongs) map.remove(map.keys.first())
            scheduleSave(context)
        }
    }

    suspend fun clear(context: Context) = lock.withLock {
        saveJob?.cancel()
        saveJob = null
        dirty = false
        entries = null
        withContext(Dispatchers.IO) { file(context).delete() }
    }

    fun bytes(context: Context): Long = file(context).length()

    // lets go of the copy in memory while the app is hidden; the next lookup reads it back from the phone
    fun trimMemory() {
        scope.launch { lock.withLock { if (!dirty) entries = null } }
    }

    // called holding the lock
    private suspend fun load(context: Context): LinkedHashMap<String, Entry> {
        entries?.let { return it }
        val read = withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString(serializer, file(context).readText()) }.getOrNull()
        }
        // in the order they were last used, so the oldest is the one dropped once it's full
        val map = LinkedHashMap<String, Entry>(maxOf(16, read?.size ?: 0), 0.75f, true)
        read?.let(map::putAll)
        entries = map
        return map
    }

    // called holding the lock
    private fun scheduleSave(context: Context) {
        dirty = true
        if (saveJob?.isActive == true) return
        val app = context.applicationContext
        saveJob = scope.launch {
            delay(SaveDelayMs)
            lock.withLock {
                saveJob = null
                val map = entries ?: return@withLock
                dirty = false
                // a side file swapped in, so a crash mid-write can't leave half a list behind
                runCatching {
                    val target = file(app)
                    val temp = File(target.parentFile, "$FileName.tmp")
                    temp.writeText(json.encodeToString(serializer, map))
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                }
            }
        }
    }

    private fun file(context: Context) = File(context.applicationContext.cacheDir, FileName)

    // a network that actually reaches the internet, not just a wifi with a login page in front of it
    private fun online(context: Context): Boolean = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)
}
