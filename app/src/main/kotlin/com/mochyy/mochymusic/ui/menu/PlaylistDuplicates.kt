// PlaylistDuplicates.kt

package com.mochyy.mochymusic.ui.menu

import android.content.Context
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.completed
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.PlaylistSong
import com.mochyy.mochymusic.extensions.isUserLoggedIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/** one row of a duplicate group: exact means the very same song as the group's first, otherwise another upload of it like its music video */
data class DuplicateRow(val song: PlaylistSong, val exact: Boolean)

/** a song that's in the playlist more than once, in playlist order, so the first copy is the one that stays by default */
data class DuplicateGroup(val rows: List<DuplicateRow>) {
    // the copies ticked when the sheet opens: only the very same song again, other versions wait for you to pick them
    val preselected: List<Int> get() = rows.drop(1).filter { it.exact }.map { it.song.map.id }
}

// what youtube adds to a video's title without making it another song; a remix, a live take or a sped up one stays its own song
private val VideoDecorations = Regex("""(?i)\s*[(\[]\s*(official\s*)?(music\s*)?(video|audio|lyric\s*video|lyrics?|visuali[sz]er|mv|m/v|hd|4k)\s*[)\]]""")

// two different songs can share a title on one artist ("Intro"), so a version only counts when the lengths are close or one is a video
private const val VersionLengthSlackSeconds = 30

private fun sameSongKey(row: PlaylistSong): String {
    val artist = row.song.artists.firstOrNull()?.name?.trim()?.lowercase()
    val title = row.song.song.title.replace(VideoDecorations, "").trim().lowercase()
    if (artist.isNullOrEmpty() || title.isEmpty()) return "id:${row.song.id}"
    return "$artist\u0000$title"
}

private fun looksLikeSameRecording(first: PlaylistSong, other: PlaylistSong): Boolean {
    if (first.song.song.isVideo || other.song.song.isVideo) return true
    val a = first.song.song.duration
    val b = other.song.song.duration
    return a <= 0 || b <= 0 || kotlin.math.abs(a - b) <= VersionLengthSlackSeconds
}

// goes through the playlist in its own order, so the copy you added first is the one that stays
fun findDuplicates(rows: List<PlaylistSong>): List<DuplicateGroup> {
    val byKey = LinkedHashMap<String, MutableList<PlaylistSong>>()
    rows.sortedWith(compareBy({ it.map.position }, { it.map.id })).forEach { row ->
        byKey.getOrPut(sameSongKey(row)) { mutableListOf() }.add(row)
    }
    return byKey.values.mapNotNull { group ->
        if (group.size < 2) return@mapNotNull null
        val first = group.first()
        val kept = group.filter { it === first || it.song.id == first.song.id || looksLikeSameRecording(first, it) }
        if (kept.size < 2) return@mapNotNull null
        DuplicateGroup(kept.map { DuplicateRow(it, exact = it.song.id == first.song.id) })
    }
}

// takes the picked rows out of the playlist on this phone, quick enough to wait for before the sheet closes
suspend fun removeDuplicateRows(database: MusicDatabase, playlist: Playlist, picked: List<PlaylistSong>) {
    if (picked.isEmpty()) return
    database.withTransaction {
        picked.forEach { delete(it.map) }
        // close the gaps, so moving songs around later still lines up
        playlistSongMaps(playlist.id, 0).forEachIndexed { index, map ->
            if (map.position != index) update(map.copy(position = index))
        }
    }
}

// then the same copies leave youtube's playlist, for one that's synced
suspend fun removeDuplicatesOnYouTube(
    context: Context,
    database: MusicDatabase,
    playlist: Playlist,
    picked: List<PlaylistSong>,
) = withContext(Dispatchers.IO) {
    val browseId = playlist.playlist.browseId ?: return@withContext
    if (picked.isEmpty() || !context.isUserLoggedIn()) return@withContext

    val kept = database.playlistSongs(playlist.id).first()
    val keptIds = kept.mapTo(HashSet()) { it.song.id }
    val (extraCopies, goneSongs) = picked.partition { it.song.id in keptIds }

    // a song that left the playlist goes the usual way, which keeps it pending for the next sync if youtube can't be reached
    goneSongs.forEach { row ->
        removeFromPlaylistKeepingSync(context, database, playlist.id, browseId, row.song.id, row.map.setVideoId)
    }
    if (extraCopies.isNotEmpty()) removeExtraCopiesOnYouTube(browseId, extraCopies, kept)
}

// a song still in the playlist can't be marked as removed (sync would take every copy), so its extra copies go one by one by their own youtube entry
private suspend fun removeExtraCopiesOnYouTube(browseId: String, copies: List<PlaylistSong>, kept: List<PlaylistSong>) {
    val remote = CatalogBackend.playlist(browseId).completed().getOrNull()?.songs ?: run {
        Timber.w("Couldn't read playlist $browseId to remove its duplicates there, the next sync brings them back")
        return
    }
    copies.groupBy { it.song.id }.forEach { (songId, removedRows) ->
        val onYouTube = remote.filter { it.id == songId }.mapNotNull { it.setVideoId }
        val keptEntries = kept.filter { it.song.id == songId }.mapNotNullTo(HashSet()) { it.map.setVideoId }
        // youtube may have fewer copies than we had, it never drops below the ones you kept
        val canRemove = (onYouTube.size - kept.count { it.song.id == songId }).coerceAtLeast(0)
        val ownEntries = removedRows.mapNotNull { it.map.setVideoId }.filter { it in onYouTube }
        val others = onYouTube.filter { it !in keptEntries && it !in ownEntries }.asReversed()
        (ownEntries + others).distinct().take(minOf(removedRows.size, canRemove)).forEach { entry ->
            CatalogBackend.removeFromPlaylist(browseId, songId, entry)
                .onFailure { Timber.w(it, "Couldn't remove a duplicate of $songId from $browseId") }
            delay(100)
        }
    }
}
