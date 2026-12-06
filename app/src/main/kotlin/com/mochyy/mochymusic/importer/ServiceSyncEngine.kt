// ServiceSyncEngine.kt

package com.mochyy.mochymusic.importer

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.constants.AppleMusicAutoSyncKey
import com.mochyy.mochymusic.constants.AppleMusicSyncHistoryKey
import com.mochyy.mochymusic.constants.AppleMusicSyncLikesKey
import com.mochyy.mochymusic.constants.AppleMusicSyncPlaylistsKey
import com.mochyy.mochymusic.constants.LastAppleMusicSyncKey
import com.mochyy.mochymusic.constants.LastSpotifySyncKey
import com.mochyy.mochymusic.constants.SpotifyAutoSyncKey
import com.mochyy.mochymusic.constants.SpotifySyncHistoryKey
import com.mochyy.mochymusic.constants.SpotifySyncLikesKey
import com.mochyy.mochymusic.constants.SpotifySyncPlaylistsKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Event
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.extensions.isInternetConnected
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class ServiceSyncStatus(
    val running: Boolean = false,
    val label: String = "",
    val message: String? = null,
    val lastSyncedAtSec: Long = 0L,
    val archivedHistoryCount: Int = 0,
)

/**
 * Low-RAM, low-CPU two-way library sync & permanent all-time listening history archive engine
 * for separate Spotify and Apple Music service packs.
 */
@Singleton
class ServiceSyncEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Timber.w(e, "ServiceSyncEngine coroutine failed")
        },
    )
    private val mutex = Mutex()
    private val lastAutoSyncMs = ConcurrentHashMap<String, Long>()

    private val _status = MutableStateFlow<Map<String, ServiceSyncStatus>>(emptyMap())
    val status: StateFlow<Map<String, ServiceSyncStatus>> = _status.asStateFlow()

    fun refreshMeta(serviceId: String) {
        scope.launch {
            val lastKey = if (serviceId == ServiceIds.SPOTIFY) LastSpotifySyncKey else LastAppleMusicSyncKey
            val lastSec = runCatching { context.dataStore.get(lastKey, 0L) }.getOrDefault(0L)
            val archived = ServiceHistoryArchive.count(context, serviceId)
            updateStatus(serviceId) {
                it.copy(lastSyncedAtSec = lastSec, archivedHistoryCount = archived)
            }
        }
    }

    /** gently syncs any signed-in external service whose auto-sync toggle is on, honoring a 5-minute cooldown */
    fun syncConnectedInBackground() {
        if (!context.isInternetConnected()) return
        listOf(ServiceIds.SPOTIFY, ServiceIds.APPLE_MUSIC).forEach { serviceId ->
            if (!ServiceIntegrationBackend.isSignedIn(serviceId)) return@forEach
            val now = System.currentTimeMillis()
            val last = lastAutoSyncMs[serviceId] ?: 0L
            if (now - last < AUTO_SYNC_COOLDOWN_MS) return@forEach
            scope.launch {
                val autoKey = if (serviceId == ServiceIds.SPOTIFY) SpotifyAutoSyncKey else AppleMusicAutoSyncKey
                if (context.dataStore.get(autoKey, true)) {
                    lastAutoSyncMs[serviceId] = System.currentTimeMillis()
                    runSync(serviceId, manual = false)
                }
            }
        }
    }

    /** runs an explicit full sync (all-time history + likes + playlists) for Spotify or Apple Music */
    fun syncNow(serviceId: String) {
        scope.launch { runSync(serviceId, manual = true) }
    }

    /** pulls only listening history into the permanent archive & Mochy's Room Event/Stats database */
    fun syncHistoryNow(serviceId: String) {
        scope.launch {
            if (!ServiceIntegrationBackend.isSignedIn(serviceId)) return@launch
            if (!context.isInternetConnected()) {
                updateStatus(serviceId) { it.copy(message = "Offline — history sync will resume when connected.") }
                return@launch
            }
            mutex.withLock {
                updateStatus(serviceId) { it.copy(running = true, label = "Syncing all-time history…", message = null) }
                try {
                    val added = syncHistoryLocked(serviceId)
                    val archived = ServiceHistoryArchive.count(context, serviceId)
                    val msg = if (added == 0) {
                        "All-time history is up to date ($archived archived listens)."
                    } else {
                        "Added $added new ${if (added == 1) "listen" else "listens"} ($archived total archived)."
                    }
                    updateStatus(serviceId) {
                        it.copy(running = false, label = "", message = msg, archivedHistoryCount = archived)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "History sync failed for %s", serviceId)
                    updateStatus(serviceId) { it.copy(running = false, label = "", message = e.message ?: "History sync failed.") }
                }
            }
        }
    }

    fun clearMessage(serviceId: String) {
        updateStatus(serviceId) { it.copy(message = null) }
    }

    /** records a completed local Mochy listen into signed-in services' permanent all-time archives (zero network cost) */
    fun recordLocalPlay(song: MediaMetadata, playTimeMs: Long) {
        if (song.localUri != null || song.id.startsWith("LOCAL_")) return
        val now = System.currentTimeMillis()
        val artistStr = song.artists.joinToString(", ") { it.name }
        listOf(ServiceIds.SPOTIFY, ServiceIds.APPLE_MUSIC).forEach { serviceId ->
            if (!ServiceIntegrationBackend.isSignedIn(serviceId)) return@forEach
            scope.launch {
                val track = IntegrationTrack(
                    id = null,
                    title = song.title,
                    artist = artistStr,
                    album = song.album?.title,
                    durationMs = song.duration.takeIf { it > 0 }?.times(1000L) ?: playTimeMs,
                    artworkUrl = song.thumbnailUrl,
                    shareUrl = ServiceLinkResolver.cachedLink(serviceId, song),
                    playedAtMs = now,
                )
                ServiceHistoryArchive.appendLocalPlay(context, serviceId, track, playedAtMs = now)
                val count = ServiceHistoryArchive.count(context, serviceId)
                updateStatus(serviceId) { it.copy(archivedHistoryCount = count) }
            }
        }
    }

    /** two-way write: pushes a Like/Unlike action from Mochy back to signed-in Spotify & Apple Music accounts */
    fun pushLikeBySongIdIfEnabled(song: SongEntity) {
        if (song.isLocal || !context.isInternetConnected()) return
        scope.launch {
            val full = database.song(song.id).firstOrNull()
            val artists = full?.artists?.map { it.name }.orEmpty()
            val album = full?.album?.title ?: song.albumName
            val durationMs = song.duration.takeIf { it > 0 }?.times(1000L)
            pushLikeIfEnabled(song.title, artists, album, durationMs, song.liked)
        }
    }

    /** two-way write: pushes a Like/Unlike action from Mochy back to signed-in Spotify & Apple Music accounts */
    fun pushLikeIfEnabled(
        title: String,
        artists: List<String>,
        album: String?,
        durationMs: Long?,
        liked: Boolean,
    ) {
        if (!context.isInternetConnected()) return
        scope.launch {
            listOf(
                ServiceIds.SPOTIFY to SpotifySyncLikesKey,
                ServiceIds.APPLE_MUSIC to AppleMusicSyncLikesKey,
            ).forEach { (serviceId, toggleKey) ->
                if (!ServiceIntegrationBackend.isSignedIn(serviceId)) return@forEach
                if (!context.dataStore.get(toggleKey, true)) return@forEach
                val mod = ServiceIntegrationBackend.module(serviceId) ?: return@forEach
                val link = runCatching { mod.matchTrackLink(title, artists, album, durationMs, null) }.getOrNull() ?: return@forEach
                val trackId = extractIdFromShareUrl(link) ?: return@forEach
                runCatching { mod.setTrackLiked(trackId, liked) }
            }
        }
    }

    /** two-way write: pushes a local rename of a Spotify/Apple-linked playlist back to the remote service */
    fun pushPlaylistRenameIfLinked(playlistId: String, newName: String) {
        if (!context.isInternetConnected()) return
        scope.launch {
            val imported = database.getImportedPlaylist(playlistId) ?: return@launch
            val remoteId = imported.remoteId ?: return@launch
            val serviceId = when (imported.source) {
                ImportSource.SPOTIFY.key -> ServiceIds.SPOTIFY
                ImportSource.APPLE_MUSIC.key -> ServiceIds.APPLE_MUSIC
                else -> return@launch
            }
            val toggleKey = if (serviceId == ServiceIds.SPOTIFY) SpotifySyncPlaylistsKey else AppleMusicSyncPlaylistsKey
            if (!ServiceIntegrationBackend.isSignedIn(serviceId) || !context.dataStore.get(toggleKey, true)) return@launch
            ServiceIntegrationBackend.module(serviceId)?.let { mod ->
                runCatching { mod.renameServicePlaylist(remoteId, newName) }
            }
        }
    }

    /** two-way write: pushes newly added songs in a Spotify/Apple-linked playlist back to the remote service */
    fun pushPlaylistTracksAddedIfLinked(playlistId: String, songs: List<MediaMetadata>) {
        if (songs.isEmpty() || !context.isInternetConnected()) return
        scope.launch {
            val imported = database.getImportedPlaylist(playlistId) ?: return@launch
            val remoteId = imported.remoteId ?: return@launch
            val serviceId = when (imported.source) {
                ImportSource.SPOTIFY.key -> ServiceIds.SPOTIFY
                ImportSource.APPLE_MUSIC.key -> ServiceIds.APPLE_MUSIC
                else -> return@launch
            }
            val toggleKey = if (serviceId == ServiceIds.SPOTIFY) SpotifySyncPlaylistsKey else AppleMusicSyncPlaylistsKey
            if (!ServiceIntegrationBackend.isSignedIn(serviceId) || !context.dataStore.get(toggleKey, true)) return@launch
            val mod = ServiceIntegrationBackend.module(serviceId) ?: return@launch
            val remoteTrackIds = songs.mapNotNull { song ->
                val link = runCatching {
                    mod.matchTrackLink(
                        title = song.title,
                        artists = song.artists.map { it.name },
                        album = song.album?.title,
                        durationMs = song.duration.takeIf { it > 0 }?.times(1000L),
                    )
                }.getOrNull()
                link?.let(::extractIdFromShareUrl)
            }
            if (remoteTrackIds.isNotEmpty()) {
                runCatching { mod.addTracksToPlaylist(remoteId, remoteTrackIds) }
            }
        }
    }

    private suspend fun runSync(serviceId: String, manual: Boolean) {
        val mod = ServiceIntegrationBackend.module(serviceId) ?: return
        if (!ServiceIntegrationBackend.isSignedIn(serviceId)) return
        if (!context.isInternetConnected()) {
            if (manual) updateStatus(serviceId) { it.copy(message = "No internet connection.") }
            return
        }

        val isSpotify = serviceId == ServiceIds.SPOTIFY
        val syncHistory = context.dataStore.get(if (isSpotify) SpotifySyncHistoryKey else AppleMusicSyncHistoryKey, true)
        val syncLikes = context.dataStore.get(if (isSpotify) SpotifySyncLikesKey else AppleMusicSyncLikesKey, true)
        val syncPlaylists = context.dataStore.get(if (isSpotify) SpotifySyncPlaylistsKey else AppleMusicSyncPlaylistsKey, true)

        mutex.withLock {
            updateStatus(serviceId) { it.copy(running = true, label = "Syncing ${mod.info.name}…", message = null) }
            try {
                var historyAdded = 0
                var likesAdded = 0
                var playlistsUpdated = 0

                if (syncHistory) {
                    updateStatus(serviceId) { it.copy(label = "Archiving listening history…") }
                    historyAdded = syncHistoryLocked(serviceId)
                }
                if (syncLikes || syncPlaylists) {
                    val remoteLists = mod.playlists(limit = if (manual) 200 else 50)
                    if (syncLikes) {
                        val likedCol = remoteLists.firstOrNull { it.isLiked }
                        if (likedCol != null) {
                            updateStatus(serviceId) { it.copy(label = "Syncing liked songs…") }
                            likesAdded = syncLikedCollectionLocked(serviceId, likedCol, maxTracks = if (manual) 300 else 60)
                        }
                    }
                    if (syncPlaylists) {
                        val userPlaylists = remoteLists.filterNot { it.isLiked || it.isLibrary }
                        updateStatus(serviceId) { it.copy(label = "Syncing playlists…") }
                        playlistsUpdated = syncPlaylistsLocked(serviceId, userPlaylists, maxPlaylists = if (manual) 40 else 8)
                    }
                }

                val nowSec = System.currentTimeMillis() / 1000L
                val lastKey = if (isSpotify) LastSpotifySyncKey else LastAppleMusicSyncKey
                context.dataStore.edit { it[lastKey] = nowSec }
                val archived = ServiceHistoryArchive.count(context, serviceId)

                val summary = buildList {
                    if (historyAdded > 0) add("$historyAdded new listens archived")
                    if (likesAdded > 0) add("$likesAdded liked songs synced")
                    if (playlistsUpdated > 0) add("$playlistsUpdated playlists updated")
                }.joinToString(" · ").ifEmpty { "Everything is up to date ($archived archived listens)." }

                updateStatus(serviceId) {
                    it.copy(
                        running = false,
                        label = "",
                        message = if (manual) summary else null,
                        lastSyncedAtSec = nowSec,
                        archivedHistoryCount = archived,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Sync failed for %s", serviceId)
                updateStatus(serviceId) {
                    it.copy(
                        running = false,
                        label = "",
                        message = if (manual) (e.message ?: "Sync failed.") else null,
                    )
                }
            }
        }
    }

    private suspend fun syncHistoryLocked(serviceId: String): Int {
        val mod = ServiceIntegrationBackend.module(serviceId) ?: return 0
        val source = importSourceOf(serviceId)
        val recent = mod.listeningHistory(limit = 50)
        if (recent.isEmpty()) return 0

        val unmirrored = ServiceHistoryArchive.mergeRemote(context, serviceId, recent)
        if (unmirrored.isEmpty()) return 0

        val matcher = TrackMatcher(ImportMatches.get(context), source)
        val mirroredKeys = HashSet<String>()
        val toInsert = mutableListOf<Pair<com.mochyy.mochymusic.module.catalog.SongItem, ServiceHistoryArchive.ArchivedEntry>>()

        for (entry in unmirrored.take(50)) {
            val matched = matcher.match(entry.track.toImportedTrack()) ?: continue
            toInsert += matched to entry
            mirroredKeys += entry.key
        }
        matcher.flush()

        if (toInsert.isNotEmpty()) {
            val zone = ZoneId.systemDefault()
            database.withTransaction {
                for ((songItem, archived) in toInsert) {
                    val meta = songItem.toMediaMetadata()
                    insert(meta)
                    val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(archived.playedAtMs), zone)
                    val playTime = archived.track.durationMs?.takeIf { it > 0 }
                        ?: songItem.duration?.times(1000L)?.takeIf { it > 0 }
                        ?: 180_000L
                    insert(Event(songId = songItem.id, timestamp = ldt, playTime = playTime))
                    incrementPlayCount(songItem.id, ldt.year, ldt.monthValue)
                }
            }
            ServiceHistoryArchive.markMirrored(context, serviceId, mirroredKeys)
        }
        return toInsert.size
    }

    private suspend fun syncLikedCollectionLocked(
        serviceId: String,
        likedPlaylist: IntegrationPlaylist,
        maxTracks: Int,
    ): Int {
        val mod = ServiceIntegrationBackend.module(serviceId) ?: return 0
        val source = importSourceOf(serviceId)
        val remoteTracks = mod.playlistTracks(likedPlaylist).take(maxTracks)
        if (remoteTracks.isEmpty()) return 0

        val matcher = TrackMatcher(ImportMatches.get(context), source)
        val matched = remoteTracks.mapNotNull { t ->
            matcher.match(t.toImportedTrack())?.let { item -> t to item }
        }.distinctBy { it.second.id }
        matcher.flush()
        if (matched.isEmpty()) return 0

        var added = 0
        val zone = ZoneId.systemDefault()
        database.withTransaction {
            for ((srcTrack, item) in matched) {
                insert(item.toMediaMetadata())
                val existing = getSongById(item.id)?.song
                if (existing != null && !existing.liked) {
                    val likedAt = srcTrack.addedAtMs?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) }
                        ?: LocalDateTime.now()
                    update(existing.copy(liked = true, likedDate = likedAt, inLibrary = existing.inLibrary ?: likedAt))
                    added++
                }
            }
        }
        return added
    }

    private suspend fun syncPlaylistsLocked(
        serviceId: String,
        remotePlaylists: List<IntegrationPlaylist>,
        maxPlaylists: Int,
    ): Int {
        val mod = ServiceIntegrationBackend.module(serviceId) ?: return 0
        val source = importSourceOf(serviceId)
        val record = PlaylistSourceRecord(database)
        val existingImported = database.importedPlaylists().first()
            .filter { it.source == source.key && it.remoteId != null }
            .associateBy { it.remoteId }
        val matcher = TrackMatcher(ImportMatches.get(context), source)
        var updatedCount = 0

        // Sync already-imported playlists for this service (keeps RAM/CPU low and respects user choice!)
        val targets = remotePlaylists.filter { it.id in existingImported }.take(maxPlaylists)
        for (remote in targets) {
            val imp = existingImported[remote.id] ?: continue
            val localPlaylist = database.playlist(imp.playlistId).first() ?: continue
            val tracks = mod.playlistTracks(remote).map { it.toImportedTrack() }
            if (tracks.isEmpty()) continue

            val fresh = record.newTracks(imp.playlistId, tracks)
            if (fresh.isEmpty()) continue

            val matched = fresh.mapNotNull { t -> matcher.match(t) }.distinctBy { it.id }
            if (matched.isEmpty()) continue

            val existingSongs = database.playlistSongs(imp.playlistId).first()
            val existingIds = existingSongs.mapTo(HashSet()) { it.song.id }
            var nextPos = (existingSongs.maxOfOrNull { it.map.position } ?: -1) + 1
            val toAdd = matched.filter { it.id !in existingIds }
            if (toAdd.isNotEmpty()) {
                database.withTransaction {
                    toAdd.forEach { item ->
                        insert(item.toMediaMetadata())
                        insert(PlaylistSongMap(songId = item.id, playlistId = localPlaylist.id, position = nextPos++))
                    }
                }
                updatedCount++
            }
            record.remember(
                source = source,
                playlistId = imp.playlistId,
                tracks = tracks,
                origin = PlaylistOrigin(remoteId = remote.id, remoteUrl = remote.shareUrl),
            )
        }
        matcher.flush()
        return updatedCount
    }

    private fun importSourceOf(serviceId: String): ImportSource = when (serviceId) {
        ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
        ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
        else -> ImportSource.OTHER
    }

    private fun extractIdFromShareUrl(url: String): String? =
        url.substringBefore('?').trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }

    private fun updateStatus(serviceId: String, transform: (ServiceSyncStatus) -> ServiceSyncStatus) {
        _status.update { map ->
            val current = map[serviceId] ?: ServiceSyncStatus()
            map + (serviceId to transform(current))
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Accessor {
        fun serviceSyncEngine(): ServiceSyncEngine
    }

    companion object {
        private const val AUTO_SYNC_COOLDOWN_MS = 5L * 60 * 1000

        fun from(context: Context): ServiceSyncEngine? = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, Accessor::class.java).serviceSyncEngine()
        }.getOrNull()
    }
}
