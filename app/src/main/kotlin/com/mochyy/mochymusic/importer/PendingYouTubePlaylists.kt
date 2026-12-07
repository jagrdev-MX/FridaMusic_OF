// PendingYouTubePlaylists.kt

package com.mochyy.mochymusic.importer

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Durable offline queue and remote-state memory for native two-way YouTube Music playlist sync.
 *
 * Tracks:
 * - pending local playlist creations (retries mirroring to YouTube on next sync),
 * - pending local playlist deletions / unsaves (pushed before pulling so deleted playlists never resurrect),
 * - pending local renames (pushed before pulling so YouTube's old title never overwrites local edits),
 * - pending track reorders,
 * - last-seen remote playlist IDs (guards against short/hiccup reads wiping local playlists),
 * - lightweight metadata fingerprints per browseId so unchanged playlists skip deep song-list fetches during auto-sync.
 */
object PendingYouTubePlaylists {

    private const val FILE_NAME = "yt_pending_playlists.json"
    private const val AUTO_DEEP_SYNC_STALE_MS = 6L * 60 * 60 * 1000
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class PendingCreate(
        val playlistId: String,
        val name: String,
    )

    @Serializable
    data class PendingDelete(
        val browseId: String,
        val isEditable: Boolean = true,
    )

    @Serializable
    data class PendingRename(
        val playlistId: String,
        val browseId: String,
        val newName: String,
    )

    @Serializable
    data class PendingReorder(
        val playlistId: String,
        val browseId: String,
        val setVideoId: String,
        val successorSetVideoId: String? = null,
    )

    @Serializable
    data class PlaylistFingerprint(
        val title: String,
        val thumbnail: String? = null,
        val songCountText: String? = null,
        val syncedAtMs: Long = 0L,
    )

    @Serializable
    data class State(
        val creates: List<PendingCreate> = emptyList(),
        val deletes: List<PendingDelete> = emptyList(),
        val renames: List<PendingRename> = emptyList(),
        val reorders: List<PendingReorder> = emptyList(),
        val seenRemoteIds: Set<String>? = null,
        val fingerprints: Map<String, PlaylistFingerprint> = emptyMap(),
    )

    fun readState(context: Context): State = synchronized(lock) { loadLocked(context) }

    fun pendingOperationCount(context: Context): Int = synchronized(lock) {
        val s = loadLocked(context)
        s.creates.size + s.deletes.size + s.renames.size + s.reorders.size
    }

    fun addCreate(context: Context, playlistId: String, name: String) = update(context) { s ->
        val filtered = s.creates.filterNot { it.playlistId == playlistId }
        s.copy(creates = filtered + PendingCreate(playlistId, name))
    }

    fun confirmCreate(context: Context, playlistId: String) = update(context) { s ->
        s.copy(creates = s.creates.filterNot { it.playlistId == playlistId })
    }

    fun addDelete(context: Context, browseId: String, isEditable: Boolean, playlistId: String? = null) = update(context) { s ->
        val filteredDeletes = s.deletes.filterNot { it.browseId == browseId }
        val filteredRenames = s.renames.filterNot { it.browseId == browseId || (playlistId != null && it.playlistId == playlistId) }
        val filteredReorders = s.reorders.filterNot { it.browseId == browseId || (playlistId != null && it.playlistId == playlistId) }
        val filteredCreates = if (playlistId != null) s.creates.filterNot { it.playlistId == playlistId } else s.creates
        s.copy(
            creates = filteredCreates,
            deletes = filteredDeletes + PendingDelete(browseId, isEditable),
            renames = filteredRenames,
            reorders = filteredReorders,
            seenRemoteIds = s.seenRemoteIds?.minus(browseId),
            fingerprints = s.fingerprints - browseId,
        )
    }

    fun confirmDelete(context: Context, browseId: String) = update(context) { s ->
        s.copy(
            deletes = s.deletes.filterNot { it.browseId == browseId },
            seenRemoteIds = s.seenRemoteIds?.minus(browseId),
            fingerprints = s.fingerprints - browseId,
        )
    }

    fun addRename(context: Context, playlistId: String, browseId: String, newName: String) = update(context) { s ->
        val filtered = s.renames.filterNot { it.playlistId == playlistId || it.browseId == browseId }
        s.copy(renames = filtered + PendingRename(playlistId, browseId, newName))
    }

    fun confirmRename(context: Context, browseId: String) = update(context) { s ->
        s.copy(renames = s.renames.filterNot { it.browseId == browseId })
    }

    fun addReorder(context: Context, playlistId: String, browseId: String, setVideoId: String, successorSetVideoId: String?) = update(context) { s ->
        val filtered = s.reorders.filterNot { it.browseId == browseId && it.setVideoId == setVideoId }
        s.copy(reorders = (filtered + PendingReorder(playlistId, browseId, setVideoId, successorSetVideoId)).takeLast(100))
    }

    fun confirmReorder(context: Context, browseId: String, setVideoId: String) = update(context) { s ->
        s.copy(reorders = s.reorders.filterNot { it.browseId == browseId && it.setVideoId == setVideoId })
    }

    fun pendingRenameFor(context: Context, browseId: String): String? =
        readState(context).renames.firstOrNull { it.browseId == browseId }?.newName

    /**
     * Computes which locally-linked YouTube playlists were genuinely deleted on YouTube,
     * applying the same short-read and mass-wipe hiccup guards as [YouTubeLikesMemory].
     * Returns null when the remote list can't be trusted (short read or suspicious wipe).
     */
    fun droppedRemotePlaylists(
        localLinkedBrowseIds: Collection<String>,
        seenRemote: Set<String>?,
        remoteIds: Set<String>,
        wholeList: Boolean,
        pendingDeletes: Set<String> = emptySet(),
    ): Set<String>? {
        if (!wholeList) return null
        if (seenRemote == null) return emptySet()
        // an empty list when YouTube previously had >=3 playlists is almost certainly a transient API hiccup
        if (remoteIds.isEmpty() && seenRemote.size >= 3) return null
        val dropped = localLinkedBrowseIds.filterTo(LinkedHashSet()) { id ->
            id in seenRemote && id !in remoteIds && id !in pendingDeletes
        }
        // refuse to wipe if a single hiccup claims >10 playlists AND >1/3 of known playlists vanished at once
        if (dropped.size > 10 && seenRemote.isNotEmpty() && dropped.size * 3 > seenRemote.size) return null
        return dropped
    }

    fun rememberSeenRemote(context: Context, remoteIds: Set<String>) = update(context) { s ->
        s.copy(seenRemoteIds = remoteIds)
    }

    fun mergeSeenRemote(context: Context, remoteIds: Set<String>) = update(context) { s ->
        s.copy(seenRemoteIds = s.seenRemoteIds.orEmpty() + remoteIds)
    }

    /**
     * Returns true when a synced playlist needs a full song-list fetch during auto-sync.
     * Skips unchanged, recently synced playlists with no pending local changes to cut CPU/RAM/network usage.
     */
    fun shouldDeepSync(
        context: Context,
        playlistId: String,
        browseId: String,
        title: String,
        thumbnail: String?,
        songCountText: String?,
        localSongCount: Int,
        manual: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (manual) return true
        if (PlaylistAddedHere.added(context, playlistId).isNotEmpty()) return true
        if (PlaylistAddedHere.pendingRemovals(context, playlistId).isNotEmpty()) return true
        val state = readState(context)
        if (state.reorders.any { it.browseId == browseId }) return true
        val prev = state.fingerprints[browseId] ?: return true
        if (nowMs - prev.syncedAtMs > AUTO_DEEP_SYNC_STALE_MS) return true
        if (prev.title != title || prev.thumbnail != thumbnail || prev.songCountText != songCountText) return true
        // also check numeric remote count mismatch against local count
        val remoteCount = songCountText?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() }
        if (remoteCount != null && remoteCount != localSongCount) return true
        return false
    }

    fun recordSynced(
        context: Context,
        browseId: String,
        title: String,
        thumbnail: String?,
        songCountText: String?,
        nowMs: Long = System.currentTimeMillis(),
    ) = update(context) { s ->
        s.copy(
            seenRemoteIds = (s.seenRemoteIds.orEmpty() + browseId),
            fingerprints = s.fingerprints + (browseId to PlaylistFingerprint(title, thumbnail, songCountText, nowMs)),
        )
    }

    fun invalidateFingerprint(context: Context, browseId: String) = update(context) { s ->
        s.copy(fingerprints = s.fingerprints - browseId)
    }

    fun clear(context: Context) {
        synchronized(lock) { file(context).delete() }
    }

    private fun update(context: Context, transform: (State) -> State) {
        synchronized(lock) {
            val next = transform(loadLocked(context))
            writeLocked(context, next)
        }
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun loadLocked(context: Context): State = runCatching {
        val f = file(context)
        if (!f.exists()) return State()
        json.decodeFromString<State>(f.readText())
    }.getOrDefault(State())

    private fun writeLocked(context: Context, state: State) {
        runCatching {
            val target = file(context)
            val tmp = File(target.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(state))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
