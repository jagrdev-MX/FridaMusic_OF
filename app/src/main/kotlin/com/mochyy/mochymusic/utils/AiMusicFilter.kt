// AiMusicFilter.kt

package com.mochyy.mochymusic.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.constants.DisableAiFilterKey
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extensions.metadata
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.CatalogArtistRef
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.isAiGeneratedText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** keeps ai-made music out of what youtube picks for you: songs whose names say so, and artists you marked as ai yourself */
object AiMusicFilter {
    const val PREFS_NAME = "ai_artists"
    private const val KEY_ARTISTS = "artists"

    // each marked artist is saved as its key, a tab, then its name, so the settings sheet can list them by name
    private const val SEPARATOR = '\t'

    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences

    @Volatile
    private var cached: Marked? = null

    // ticks on every mark and unmark, so the settings page and its sheet can show the new list
    private val changeCount = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = changeCount

    // keys are the artist's youtube id, or its lowercased name when youtube gave none
    private class Marked(val byKey: Map<String, String>) {
        val names: Set<String> = byKey.values.mapTo(HashSet()) { it.trim().lowercase() }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // the setting stores the filter being switched off, so it's on until someone turns it off
    val isOn: Boolean get() = !appContext.dataStore.get(DisableAiFilterKey, false)

    // artist key to name, for the settings sheet
    val artists: Map<String, String> get() = marked().byKey

    private fun marked(): Marked = cached ?: synchronized(this) {
        cached ?: Marked(
            prefs.getStringSet(KEY_ARTISTS, null).orEmpty().associate { entry ->
                entry.substringBefore(SEPARATOR) to entry.substringAfter(SEPARATOR)
            },
        ).also { cached = it }
    }

    // gives back the keys that weren't marked before, so an undo only takes those back out
    @Synchronized
    fun mark(artists: List<MediaMetadata.Artist>): Set<String> {
        val before = this.artists
        val added = artists.filter { it.name.isNotBlank() }.associate { keyFor(it.id, it.name) to it.name.trim() } - before.keys
        if (added.isNotEmpty()) save(before + added)
        return added.keys
    }

    @Synchronized
    fun unmark(keys: Collection<String>) = save(artists - keys.toSet())

    private fun save(next: Map<String, String>) {
        cached = Marked(next)
        prefs.edit { putStringSet(KEY_ARTISTS, next.mapTo(HashSet()) { (key, name) -> "$key$SEPARATOR$name" }) }
        changeCount.value++
    }

    private fun keyFor(id: String?, name: String) = id?.takeIf { it.isNotBlank() } ?: name.trim().lowercase()

    // an artist with an id only matches by id, so a real artist who shares a name with a marked one stays
    private fun isMarked(id: String?, name: String): Boolean {
        val marked = marked()
        if (marked.byKey.isEmpty()) return false
        if (!id.isNullOrBlank()) return id in marked.byKey
        return name.trim().lowercase() in marked.names
    }

    private fun anyMarked(artists: List<CatalogArtistRef>?) = artists.orEmpty().any { isMarked(it.id, it.name) }

    fun looksAi(item: CatalogItem): Boolean = isAiGeneratedText(item.title) || when (item) {
        is SongItem -> isAiGeneratedText(item.album?.name) || item.artists.any { isAiGeneratedText(it.name) } || anyMarked(item.artists)
        is AlbumItem -> item.artists.orEmpty().any { isAiGeneratedText(it.name) } || anyMarked(item.artists)
        is PlaylistItem -> isAiGeneratedText(item.author?.name)
        else -> false
    }

    fun looksAi(metadata: MediaMetadata): Boolean =
        isAiGeneratedText(metadata.title) || isAiGeneratedText(metadata.album?.title) ||
            metadata.artists.any { isAiGeneratedText(it.name) || isMarked(it.id, it.name) }

    // a song already in the database, which has names rather than a youtube item
    fun looksAi(song: Song): Boolean =
        isAiGeneratedText(song.song.title) || isAiGeneratedText(song.song.albumName) ||
            song.artists.any { isAiGeneratedText(it.name) || isMarked(it.id, it.name) }

    // songs on the phone are yours, only what comes from online gets judged
    fun looksAi(item: MediaItem): Boolean {
        if (item.mediaId.startsWith("LOCAL_")) return false
        return item.metadata?.let(::looksAi) == true
    }
}

fun CatalogItem.isAiMusic() = AiMusicFilter.looksAi(this)

fun Song.isAiMusic() = AiMusicFilter.looksAi(this)

fun <T : CatalogItem> List<T>.withoutAi(enabled: Boolean = AiMusicFilter.isOn): List<T> =
    if (enabled) filterNot { AiMusicFilter.looksAi(it) } else this

@JvmName("mediaItemsWithoutAi")
fun List<MediaItem>.withoutAi(enabled: Boolean = AiMusicFilter.isOn): List<MediaItem> =
    if (enabled) filterNot { AiMusicFilter.looksAi(it) } else this
