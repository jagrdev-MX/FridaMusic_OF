// SyncUndo.kt

package com.mochyy.mochymusic.importer

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.constants.YtSyncHoldKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.utils.dataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime

/** saves what the last full sync is about to change, so an undo can put it back */
object SyncUndo {
    private const val FILE_NAME = "yt_sync_undo.json"
    private const val LIKE_DELAY_MS = 150L
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Journal(
        val likedSongs: Map<String, String?>,
        val librarySongs: Map<String, String>,
        val playlists: Map<String, List<Entry>>,
        val pushedLikes: List<String> = emptyList(),
        val removedPlaylists: List<RemovedPlaylist> = emptyList(),
    )

    @Serializable
    private data class Entry(val songId: String, val setVideoId: String? = null)

    @Serializable
    private data class RemovedPlaylist(
        val id: String,
        val name: String,
        val browseId: String? = null,
        val thumbnailUrl: String? = null,
        val isEditable: Boolean = true,
        val description: String? = null,
        val entries: List<Entry> = emptyList(),
    )

    fun canUndo(context: Context): Boolean = synchronized(lock) { file(context).exists() }

    fun clear(context: Context) {
        synchronized(lock) { file(context).delete() }
    }

    /** replaces the saved state with what the phone holds right now, before a sync touches it */
    suspend fun begin(context: Context, database: MusicDatabase) {
        // read bare columns instead of full song and playlist joins so auto-sync stays light on ram and sqlite
        val syncedIds = database.syncedPlaylistIds()
        val entriesByPlaylist = database.syncedPlaylistEntries().groupBy { it.playlistId }
        val journal = Journal(
            likedSongs = database.likedSongSnapshots().associate { it.id to it.likedDate?.toString() },
            librarySongs = database.librarySongSnapshots().associate { it.id to it.inLibrary.toString() },
            playlists = syncedIds.associateWith { id ->
                entriesByPlaylist[id].orEmpty().map { Entry(it.songId, it.setVideoId) }
            },
        )
        synchronized(lock) { write(context, journal) }
    }

    // the likes the phone had right before the last full sync, with their dates
    fun likedBefore(context: Context): Map<String, LocalDateTime?> {
        val journal = synchronized(lock) { read(context) } ?: return emptyMap()
        return journal.likedSongs.mapValues { (_, date) -> date?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } }
    }

    /** likes the sync sent up to YouTube, so an undo can take them off again */
    fun recordPushedLikes(context: Context, ids: Collection<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val journal = read(context) ?: return
            write(context, journal.copy(pushedLikes = (journal.pushedLikes + ids).distinct()))
        }
    }

    /** remembers a synced playlist removed because YouTube dropped it, so Sync Undo can restore it locally */
    fun recordRemovedPlaylist(
        context: Context,
        playlist: PlaylistEntity,
        entries: List<Pair<String, String?>>,
    ) {
        synchronized(lock) {
            val journal = read(context) ?: return
            val snapshot = RemovedPlaylist(
                id = playlist.id,
                name = playlist.name,
                browseId = playlist.browseId,
                thumbnailUrl = playlist.thumbnailUrl,
                isEditable = playlist.isEditable,
                description = playlist.description,
                entries = entries.map { Entry(it.first, it.second) },
            )
            val kept = journal.removedPlaylists.filterNot { it.id == playlist.id }
            write(context, journal.copy(removedPlaylists = kept + snapshot))
        }
    }

    // puts likes, library and playlist songs back, then holds YouTube pulls; withYouTube also unlikes what the sync pushed
    suspend fun undo(context: Context, database: MusicDatabase, withYouTube: Boolean): Int {
        val journal = synchronized(lock) { read(context) } ?: return 0
        restoreLocal(database, journal)
        var failed = 0
        if (withYouTube) {
            journal.pushedLikes.forEach { id ->
                if (CatalogBackend.likeVideo(id, false).isFailure) failed++
                delay(LIKE_DELAY_MS)
            }
        }
        synchronized(lock) { file(context).delete() }
        context.dataStore.edit { it[YtSyncHoldKey] = true }
        return failed
    }

    private suspend fun restoreLocal(database: MusicDatabase, journal: Journal) {
        // batch song lookups instead of N+1 getSongById queries
        val allNeededSongIds = buildSet {
            addAll(journal.likedSongs.keys)
            addAll(journal.librarySongs.keys)
            journal.playlists.values.forEach { list -> list.forEach { add(it.songId) } }
            journal.removedPlaylists.forEach { p -> p.entries.forEach { add(it.songId) } }
        }
        val songsById = HashMap<String, SongEntity>(allNeededSongIds.size)
        allNeededSongIds.chunked(500).forEach { chunk ->
            database.getSongsByIds(chunk).forEach { songsById[it.id] = it.song }
        }

        val likeWrites = mutableListOf<SongEntity>()
        database.likedSongsByNameAsc().first().map { it.song }
            .filter { it.id !in journal.likedSongs }
            .forEach { likeWrites += it.copy(liked = false, likedDate = null) }
        for ((id, date) in journal.likedSongs) {
            val song = songsById[id] ?: continue
            val wanted = date?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
            if (!song.liked || song.likedDate != wanted) likeWrites += song.copy(liked = true, likedDate = wanted)
        }

        val libraryWrites = mutableListOf<Pair<String, LocalDateTime?>>()
        database.songsByNameAsc().first().map { it.song }
            .filter { it.inLibrary != null && it.id !in journal.librarySongs }
            .forEach { libraryWrites += it.id to null }
        for ((id, date) in journal.librarySongs) {
            val song = songsById[id] ?: continue
            val wanted = runCatching { LocalDateTime.parse(date) }.getOrNull() ?: continue
            if (song.inLibrary != wanted) libraryWrites += id to wanted
        }

        val playlistRewrites = journal.playlists.mapNotNull { (playlistId, entries) ->
            if (database.playlist(playlistId).first() == null) return@mapNotNull null
            val now = database.playlistSongs(playlistId).first()
                .sortedBy { it.map.position }
                .map { Entry(it.map.songId, it.map.setVideoId) }
            val usable = entries.filter { it.songId in songsById }
            if (now == usable) null else playlistId to usable
        }

        val playlistsToRestore = journal.removedPlaylists.filter { removed ->
            database.playlist(removed.id).first() == null
        }

        database.withTransaction {
            likeWrites.forEach { update(it) }
            libraryWrites.forEach { (id, date) -> inLibrary(id, date) }
            playlistsToRestore.forEach { removed ->
                insert(
                    PlaylistEntity(
                        id = removed.id,
                        name = removed.name,
                        browseId = removed.browseId,
                        thumbnailUrl = removed.thumbnailUrl,
                        isEditable = removed.isEditable,
                        bookmarkedAt = LocalDateTime.now(),
                        description = removed.description,
                    ),
                )
                removed.entries.filter { it.songId in songsById }.forEachIndexed { index, entry ->
                    insert(PlaylistSongMap(playlistId = removed.id, songId = entry.songId, position = index, setVideoId = entry.setVideoId))
                }
            }
            playlistRewrites.forEach { (playlistId, entries) ->
                clearPlaylist(playlistId)
                entries.forEachIndexed { index, entry ->
                    insert(PlaylistSongMap(playlistId = playlistId, songId = entry.songId, position = index, setVideoId = entry.setVideoId))
                }
            }
        }
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun read(context: Context): Journal? = runCatching {
        file(context).takeIf { it.exists() }?.readText()?.let { json.decodeFromString<Journal>(it) }
    }.getOrNull()

    private fun write(context: Context, journal: Journal) {
        runCatching {
            val target = file(context)
            val tmp = File(target.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(journal))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
