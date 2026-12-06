// SyncUtils.kt

package com.mochyy.mochymusic.utils

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.completed
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.LastFullSyncKey
import com.mochyy.mochymusic.constants.SYNC_COOLDOWN
import com.mochyy.mochymusic.constants.SelectedYtmPlaylistsKey
import com.mochyy.mochymusic.constants.YtExcludeImportsKey
import com.mochyy.mochymusic.constants.YtHistoryLastSeenKey
import com.mochyy.mochymusic.constants.YtPullHistoryKey
import com.mochyy.mochymusic.constants.YtSyncAlbumsKey
import com.mochyy.mochymusic.constants.YtSyncArtistsKey
import com.mochyy.mochymusic.constants.YtSyncHoldKey
import com.mochyy.mochymusic.constants.YtSyncLibraryKey
import com.mochyy.mochymusic.constants.YtSyncLikedSongsKey
import com.mochyy.mochymusic.constants.YtSyncPlaylistsKey
import com.mochyy.mochymusic.constants.YtSyncSourcesTaggedKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.Event
import com.mochyy.mochymusic.db.entities.ImportedPlaylist
import com.mochyy.mochymusic.db.entities.ImportedSong
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.db.entities.PlaylistSongMap
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.extensions.isInternetConnected
import com.mochyy.mochymusic.extensions.isSyncEnabled
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.PendingYouTubeLikes
import com.mochyy.mochymusic.importer.PendingYouTubePlaylists
import com.mochyy.mochymusic.importer.PlaylistAddedHere
import com.mochyy.mochymusic.importer.ServiceSyncEngine
import com.mochyy.mochymusic.importer.SyncUndo
import com.mochyy.mochymusic.importer.YouTubeLikesMemory
import com.mochyy.mochymusic.importer.YouTubePlaylistMirror
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.parseCookieString
import com.mochyy.mochymusic.playlistcover.PlaylistCoverStore
import com.mochyy.mochymusic.scrobble.Scrobbler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed class SyncOperation {
    data object FullSync : SyncOperation()
    data object LikedSongs : SyncOperation()
    data object LibrarySongs : SyncOperation()
    data object UploadedSongs : SyncOperation()
    data object LikedAlbums : SyncOperation()
    data object UploadedAlbums : SyncOperation()
    data object ArtistsSubscriptions : SyncOperation()
    data object SavedPlaylists : SyncOperation()
    data object AutoSyncPlaylists : SyncOperation()
    data class SinglePlaylist(val browseId: String, val playlistId: String) : SyncOperation()
    data class LikeSong(val song: SongEntity) : SyncOperation()
    data class History(val maxRequests: Int = 8) : SyncOperation()
    data object FlushPendingPlaylists : SyncOperation()
    data object CleanupDuplicates : SyncOperation()
    data object ClearAllSynced : SyncOperation()
}

sealed class SyncStatus {
    data object Idle : SyncStatus()
    data object Syncing : SyncStatus()
    data class Error(val message: String) : SyncStatus()
    data object Completed : SyncStatus()
}

data class SyncState(
    val overallStatus: SyncStatus = SyncStatus.Idle,
    val likedSongs: SyncStatus = SyncStatus.Idle,
    val librarySongs: SyncStatus = SyncStatus.Idle,
    val uploadedSongs: SyncStatus = SyncStatus.Idle,
    val likedAlbums: SyncStatus = SyncStatus.Idle,
    val uploadedAlbums: SyncStatus = SyncStatus.Idle,
    val artists: SyncStatus = SyncStatus.Idle,
    val playlists: SyncStatus = SyncStatus.Idle,
    val history: SyncStatus = SyncStatus.Idle,
    val currentOperation: String = "",
    val lastSyncedAtSec: Long = 0L,
)

@Singleton
class SyncUtils @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val scrobbler: Scrobbler,
    private val serviceSyncEngine: ServiceSyncEngine,
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Timber.e(throwable, "Sync coroutine exception")
        }
    }

    private val syncJob = SupervisorJob()
    private val syncScope = CoroutineScope(Dispatchers.IO + syncJob + exceptionHandler)

    private val syncChannel = Channel<SyncOperation>(Channel.BUFFERED)
    private val queuedOps = ConcurrentHashMap.newKeySet<SyncOperation>()
    private val lastSectionSyncAt = ConcurrentHashMap<String, Long>()
    private val syncMutex = Mutex()
    private var processingJob: Job? = null

    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    companion object {
        private const val MAX_RETRIES = 3
        private const val INITIAL_RETRY_DELAY_MS = 1000L
        private const val DB_OPERATION_DELAY_MS = 35L
        private const val SECTION_COOLDOWN_MS = 90_000L
        const val HISTORY_PAGES_AUTO = 6
        const val HISTORY_PAGES_FULL = 40
        private val DayFormatters = listOf("MMMM d, yyyy", "MMM d, yyyy", "d MMMM yyyy", "d MMM yyyy")
            .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }
        private val DayNoYearFormatters = listOf("MMMM d", "MMM d", "d MMMM", "d MMM")
            .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }
        private val MonthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    }

    init {
        syncScope.launch {
            val last = runCatching { context.dataStore.get(LastFullSyncKey, 0L) }.getOrDefault(0L)
            if (last > 0L) updateState { copy(lastSyncedAtSec = last) }
        }
        startProcessingQueue()
    }

    private fun startProcessingQueue() {
        processingJob = syncScope.launch {
            for (operation in syncChannel) {
                queuedOps.remove(operation)
                try {
                    processOperation(operation)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Error processing sync operation: $operation")
                }
            }
        }
    }

    private fun enqueue(operation: SyncOperation) {
        // LikeSong carries distinct payloads and always runs; deduplicate identical pull/flush ops
        if (operation !is SyncOperation.LikeSong && !queuedOps.add(operation)) return
        syncScope.launch {
            syncChannel.send(operation)
        }
    }

    private fun isFresh(sectionKey: String): Boolean {
        val last = lastSectionSyncAt[sectionKey] ?: return false
        return System.currentTimeMillis() - last < SECTION_COOLDOWN_MS
    }

    private fun markFresh(sectionKey: String) {
        lastSectionSyncAt[sectionKey] = System.currentTimeMillis()
    }

    private suspend fun processOperation(operation: SyncOperation) {
        when (operation) {
            is SyncOperation.FullSync -> syncMutex.withLock { executeFullSync(manual = false) }
            is SyncOperation.LikedSongs -> if (!isFresh("liked")) syncMutex.withLock { executeSyncLikedSongs() }
            is SyncOperation.LibrarySongs -> if (!isFresh("library")) syncMutex.withLock { executeSyncLibrarySongs() }
            is SyncOperation.UploadedSongs -> if (!isFresh("uploaded")) syncMutex.withLock { executeSyncUploadedSongs() }
            is SyncOperation.LikedAlbums -> if (!isFresh("albums")) syncMutex.withLock { executeSyncLikedAlbums() }
            is SyncOperation.UploadedAlbums -> if (!isFresh("uploaded_albums")) syncMutex.withLock { executeSyncUploadedAlbums() }
            is SyncOperation.ArtistsSubscriptions -> if (!isFresh("artists")) syncMutex.withLock { executeSyncArtistsSubscriptions() }
            is SyncOperation.SavedPlaylists -> if (!isFresh("playlists")) syncMutex.withLock { executeSyncSavedPlaylists(manual = false) }
            is SyncOperation.AutoSyncPlaylists -> syncMutex.withLock { executeSyncAutoSyncPlaylists() }
            is SyncOperation.SinglePlaylist -> syncMutex.withLock { executeSyncPlaylist(operation.browseId, operation.playlistId) }
            is SyncOperation.LikeSong -> executeLikeSong(operation.song)
            is SyncOperation.History -> syncMutex.withLock {
                runCatching { pullYouTubeHistory(operation.maxRequests, manual = false) }
                    .onFailure { Timber.e(it, "Failed to sync YouTube history") }
            }
            is SyncOperation.FlushPendingPlaylists -> syncMutex.withLock { flushPendingPlaylistMutations() }
            is SyncOperation.CleanupDuplicates -> syncMutex.withLock { executeCleanupDuplicatePlaylists() }
            is SyncOperation.ClearAllSynced -> syncMutex.withLock { executeClearAllSyncedContent() }
        }
    }

    suspend fun hasYouTubeAccount(): Boolean = isLoggedIn()

    private suspend fun isLoggedIn(): Boolean {
        return try {
            val cookie = context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                .first()
            cookie?.let {
                val parsed = parseCookieString(it)
                "SAPISID" in parsed || "__Secure-3PAPISID" in parsed
            } ?: false
        } catch (e: Exception) {
            Timber.e(e, "Error checking login status")
            false
        }
    }

    /** Retries a Result-returning YouTube call with exponential backoff, unwrapping Result.failure so retries actually fire. */
    private suspend fun <T> withRetryResult(
        maxRetries: Int = MAX_RETRIES,
        initialDelay: Long = INITIAL_RETRY_DELAY_MS,
        block: suspend () -> Result<T>
    ): Result<T> {
        var currentDelay = initialDelay
        var lastError: Throwable? = null
        repeat(maxRetries) { attempt ->
            try {
                val result = block()
                if (result.isSuccess) return result
                lastError = result.exceptionOrNull()
                Timber.w(lastError, "Attempt ${attempt + 1}/$maxRetries failed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Timber.w(e, "Attempt ${attempt + 1}/$maxRetries threw")
            }
            if (attempt < maxRetries - 1) {
                delay(currentDelay)
                currentDelay *= 2
            }
        }
        return Result.failure(lastError ?: Exception("Max retries exceeded"))
    }

    private fun updateState(update: SyncState.() -> SyncState) {
        _syncState.value = _syncState.value.update()
    }

    fun pendingOperationsCount(): Int =
        PendingYouTubeLikes.readStates(context).size + PendingYouTubePlaylists.pendingOperationCount(context)

    fun performFullSync() = enqueue(SyncOperation.FullSync)

    suspend fun performFullSyncSuspend(manual: Boolean = false) {
        if (!isLoggedIn()) {
            Timber.w("Skipping full sync - user not logged in")
            return
        }
        syncMutex.withLock { executeFullSync(manual) }
    }

    fun tryAutoSync() {
        serviceSyncEngine.syncConnectedInBackground()
        syncScope.launch {
            if (!isLoggedIn()) {
                Timber.d("Skipping auto sync - user not logged in")
                return@launch
            }
            if (!context.isSyncEnabled() || !context.isInternetConnected()) {
                return@launch
            }

            // always flush pending local playlist mutations quickly if any are waiting
            if (PendingYouTubePlaylists.pendingOperationCount(context) > 0) {
                enqueue(SyncOperation.FlushPendingPlaylists)
            }

            val lastSync = context.dataStore.get(LastFullSyncKey, 0L)
            val currentTime = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
            if (lastSync > 0 && (currentTime - lastSync) < SYNC_COOLDOWN) {
                return@launch
            }

            enqueue(SyncOperation.FullSync)
        }
    }

    fun runAllSyncs() = performFullSync()

    fun likeSong(s: SongEntity) {
        enqueue(SyncOperation.LikeSong(s))
        serviceSyncEngine.pushLikeBySongIdIfEnabled(s)
    }
    fun syncLikedSongs() = enqueue(SyncOperation.LikedSongs)
    fun syncLibrarySongs() = enqueue(SyncOperation.LibrarySongs)
    fun syncUploadedSongs() = enqueue(SyncOperation.UploadedSongs)
    fun syncLikedAlbums() = enqueue(SyncOperation.LikedAlbums)
    fun syncUploadedAlbums() = enqueue(SyncOperation.UploadedAlbums)
    fun syncArtistsSubscriptions() = enqueue(SyncOperation.ArtistsSubscriptions)
    fun syncSavedPlaylists() = enqueue(SyncOperation.SavedPlaylists)
    fun syncAutoSyncPlaylists() = enqueue(SyncOperation.AutoSyncPlaylists)

    fun syncPlaylist(browseId: String, playlistId: String) {
        enqueue(SyncOperation.SinglePlaylist(browseId, playlistId))
    }

    // the playlist menu's sync, which waits so the screen can say whether youtube answered
    suspend fun syncPlaylistNow(browseId: String, playlistId: String): Boolean =
        syncMutex.withLock { executeSyncPlaylist(browseId, playlistId).isSuccess }

    fun syncAllAlbums() {
        enqueue(SyncOperation.LikedAlbums)
        enqueue(SyncOperation.UploadedAlbums)
    }

    fun syncAllArtists() = enqueue(SyncOperation.ArtistsSubscriptions)
    fun syncHistory(maxRequests: Int = HISTORY_PAGES_AUTO) = enqueue(SyncOperation.History(maxRequests))
    fun cleanupDuplicatePlaylists() = enqueue(SyncOperation.CleanupDuplicates)
    fun clearAllSyncedContent() = enqueue(SyncOperation.ClearAllSynced)

    // ---- native-like application-scoped playlist CRUD sync (never cancelled by UI dismiss) ----

    /** Queues creation of a local playlist on YouTube and attempts immediately if online & signed in. */
    fun queuePlaylistCreate(playlistId: String, name: String) {
        PendingYouTubePlaylists.addCreate(context, playlistId, name)
        enqueue(SyncOperation.FlushPendingPlaylists)
    }

    /**
     * Deletes a synced playlist both locally (already deleted by caller or deleted here) and remotely.
     * Persists the remote delete first so offline/failed calls never resurrect on next sync, and runs
     * on application-scoped [syncScope] so dismissing the dialog or leaving the screen never cancels it.
     */
    fun deleteSyncedPlaylist(playlist: PlaylistEntity, deleteLocally: Boolean = false) {
        val browseId = playlist.browseId
        PlaylistAddedHere.clearPlaylist(context, playlist.id)
        if (browseId != null) {
            PendingYouTubePlaylists.addDelete(context, browseId, playlist.isEditable, playlist.id)
        }
        syncScope.launch {
            runCatching {
                database.withTransaction {
                    deleteImportedPlaylist(playlist.id)
                    if (deleteLocally) {
                        clearPlaylist(playlist.id)
                        delete(playlist)
                    }
                }
            }
            PlaylistCoverStore.deleteStale(context.applicationContext, playlist.id, null)
            if (browseId != null && isLoggedIn() && context.isInternetConnected()) {
                val ok = if (playlist.isEditable) {
                    withRetryResult(maxRetries = 2) { CatalogBackend.deletePlaylist(browseId) }.isSuccess
                } else {
                    withRetryResult(maxRetries = 2) { CatalogBackend.likePlaylist(browseId, false) }.isSuccess
                }
                if (ok) PendingYouTubePlaylists.confirmDelete(context, browseId)
            }
        }
    }

    /** Queues a playlist rename and pushes it on application-scoped [syncScope]. */
    fun renameSyncedPlaylist(playlistId: String, browseId: String?, isEditable: Boolean, newName: String) {
        if (browseId == null || !isEditable) return
        PendingYouTubePlaylists.addRename(context, playlistId, browseId, newName)
        syncScope.launch {
            if (!isLoggedIn() || !context.isInternetConnected()) return@launch
            if (withRetryResult(maxRetries = 2) { CatalogBackend.renamePlaylist(browseId, newName) }.isSuccess) {
                PendingYouTubePlaylists.confirmRename(context, browseId)
                PendingYouTubePlaylists.invalidateFingerprint(context, browseId)
            }
        }
    }

    /** Queues a playlist track reorder and pushes it on application-scoped [syncScope]. */
    fun reorderSyncedPlaylist(playlistId: String, browseId: String?, setVideoId: String, successorSetVideoId: String?) {
        if (browseId == null) return
        PendingYouTubePlaylists.addReorder(context, playlistId, browseId, setVideoId, successorSetVideoId)
        syncScope.launch {
            if (!isLoggedIn() || !context.isInternetConnected()) return@launch
            if (withRetryResult(maxRetries = 2) {
                    CatalogBackend.moveSongPlaylist(browseId, setVideoId, successorSetVideoId)
                }.isSuccess
            ) {
                PendingYouTubePlaylists.confirmReorder(context, browseId, setVideoId)
                PendingYouTubePlaylists.invalidateFingerprint(context, browseId)
            }
        }
    }

    /** Removes one or more songs from a synced playlist on YouTube on application-scoped [syncScope]. */
    fun removeSongsFromSyncedPlaylist(playlistId: String, browseId: String?, songs: List<Pair<String, String?>>) {
        if (browseId == null || songs.isEmpty()) return
        PlaylistAddedHere.addRemoval(context, playlistId, songs.map { it.first })
        PendingYouTubePlaylists.invalidateFingerprint(context, browseId)
        syncScope.launch {
            if (!isLoggedIn() || !context.isInternetConnected()) return@launch
            var remoteIndex: Map<String, ArrayDeque<String>>? = null
            for ((songId, setVideoId) in songs) {
                val resolved = setVideoId ?: run {
                    if (remoteIndex == null) {
                        val remote = CatalogBackend.playlist(browseId).completed().getOrNull()?.songs.orEmpty()
                        remoteIndex = remote.filter { it.setVideoId != null }
                            .groupBy({ it.id }, { it.setVideoId!! })
                            .mapValues { ArrayDeque(it.value) }
                    }
                    remoteIndex?.get(songId)?.removeFirstOrNull()
                }
                if (resolved != null && CatalogBackend.removeFromPlaylist(browseId, songId, resolved).isSuccess) {
                    PlaylistAddedHere.confirmRemoved(context, playlistId, listOf(songId))
                }
                delay(80)
            }
        }
    }

    suspend fun syncLikedSongsSuspend() = syncMutex.withLock { executeSyncLikedSongs() }
    suspend fun syncLibrarySongsSuspend() = syncMutex.withLock { executeSyncLibrarySongs() }
    suspend fun syncUploadedSongsSuspend() = syncMutex.withLock { executeSyncUploadedSongs() }
    suspend fun syncLikedAlbumsSuspend() = syncMutex.withLock { executeSyncLikedAlbums() }
    suspend fun syncUploadedAlbumsSuspend() = syncMutex.withLock { executeSyncUploadedAlbums() }
    suspend fun syncArtistsSubscriptionsSuspend() = syncMutex.withLock { executeSyncArtistsSubscriptions() }
    suspend fun syncSavedPlaylistsSuspend() { syncMutex.withLock { executeSyncSavedPlaylists(manual = true) } }
    suspend fun syncAutoSyncPlaylistsSuspend() = syncMutex.withLock { executeSyncAutoSyncPlaylists() }
    suspend fun cleanupDuplicatePlaylistsSuspend() = syncMutex.withLock { executeCleanupDuplicatePlaylists() }
    suspend fun clearAllSyncedContentSuspend() = syncMutex.withLock { executeClearAllSyncedContent() }

    suspend fun syncAllAlbumsSuspend() = syncMutex.withLock {
        executeSyncLikedAlbums()
        executeSyncUploadedAlbums()
    }

    suspend fun syncAllArtistsSuspend() = syncMutex.withLock {
        executeSyncArtistsSubscriptions()
    }

    private suspend fun executeFullSync(manual: Boolean) = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping full sync - user not logged in")
            return@withContext
        }
        if (!manual && context.dataStore.get(YtSyncHoldKey, false)) {
            Timber.d("Skipping auto sync - an undo is holding YouTube pulls")
            return@withContext
        }

        SyncUndo.begin(context, database)
        updateState { copy(overallStatus = SyncStatus.Syncing, currentOperation = "Starting sync…") }

        try {
            if (context.dataStore.get(YtSyncLikedSongsKey, true)) {
                executeSyncLikedSongs()
                delay(DB_OPERATION_DELAY_MS)
            }

            if (context.dataStore.get(YtSyncLibraryKey, true)) {
                executeSyncLibrarySongs()
                delay(DB_OPERATION_DELAY_MS)
                executeSyncUploadedSongs()
                delay(DB_OPERATION_DELAY_MS)
            }

            if (context.dataStore.get(YtSyncAlbumsKey, true)) {
                executeSyncLikedAlbums()
                delay(DB_OPERATION_DELAY_MS)
                executeSyncUploadedAlbums()
                delay(DB_OPERATION_DELAY_MS)
            }

            if (context.dataStore.get(YtSyncArtistsKey, true)) {
                executeSyncArtistsSubscriptions()
                delay(DB_OPERATION_DELAY_MS)
            }

            if (context.dataStore.get(YtSyncPlaylistsKey, true)) {
                val syncedBrowseIds = executeSyncSavedPlaylists(manual = manual)
                delay(DB_OPERATION_DELAY_MS)
                executeSyncAutoSyncPlaylists(skipBrowseIds = syncedBrowseIds)
            }

            if (!manual && context.dataStore.get(YtPullHistoryKey, true)) {
                delay(DB_OPERATION_DELAY_MS)
                runCatching { pullYouTubeHistory(HISTORY_PAGES_AUTO, manual = false) }
                    .onFailure { Timber.w(it, "Auto history pull failed") }
            }

            val syncedAt = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
            context.dataStore.edit {
                it[YtSyncSourcesTaggedKey] = true
                it[LastFullSyncKey] = syncedAt
            }
            updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "", lastSyncedAtSec = syncedAt) }
            Timber.d("Full sync completed successfully (manual=$manual)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Error during full sync")
            updateState { copy(overallStatus = SyncStatus.Error(e.message ?: "Unknown error"), currentOperation = "") }
        }
    }

    /** Flushes pending playlist deletes, renames, creates, and reorders to YouTube before pulling remote state. */
    private suspend fun flushPendingPlaylistMutations() = withContext(Dispatchers.IO) {
        if (!isLoggedIn() || !context.isInternetConnected()) return@withContext
        val state = PendingYouTubePlaylists.readState(context)

        // 1. Deletes & unsaves first so they never come back during the pull below
        for (pending in state.deletes) {
            val ok = if (pending.isEditable) {
                CatalogBackend.deletePlaylist(pending.browseId).isSuccess
            } else {
                CatalogBackend.likePlaylist(pending.browseId, false).isSuccess
            }
            if (ok) PendingYouTubePlaylists.confirmDelete(context, pending.browseId)
            delay(100)
        }

        // 2. Renames before pull so remote old titles never overwrite local renames
        for (pending in state.renames) {
            if (CatalogBackend.renamePlaylist(pending.browseId, pending.newName).isSuccess) {
                PendingYouTubePlaylists.confirmRename(context, pending.browseId)
                PendingYouTubePlaylists.invalidateFingerprint(context, pending.browseId)
            }
            delay(100)
        }

        // 3. Creates (playlists created while offline or when createPlaylist failed)
        for (pending in state.creates) {
            val existing = database.playlist(pending.playlistId).first()?.playlist
            if (existing == null || existing.browseId != null) {
                PendingYouTubePlaylists.confirmCreate(context, pending.playlistId)
                continue
            }
            if (YouTubePlaylistMirror.mirror(database, pending.playlistId, existing.name)) {
                PendingYouTubePlaylists.confirmCreate(context, pending.playlistId)
            }
            delay(200)
        }

        // 4. Track reorders
        for (pending in state.reorders) {
            if (CatalogBackend.moveSongPlaylist(pending.browseId, pending.setVideoId, pending.successorSetVideoId).isSuccess) {
                PendingYouTubePlaylists.confirmReorder(context, pending.browseId, pending.setVideoId)
                PendingYouTubePlaylists.invalidateFingerprint(context, pending.browseId)
            }
            delay(100)
        }
    }

    /** Songs imported from another service, when the user keeps those off YouTube Music. */
    private fun excludedFromYouTube(): Set<String> {
        if (!context.dataStore.get(YtExcludeImportsKey, false)) return emptySet()
        return database.importedSongIdsExcept(ImportSource.YOUTUBE_MUSIC.key).toSet()
    }

    /** See [YtSyncSourcesTaggedKey]: until one full sync has run, everything YouTube has is marked. */
    private fun sourcesTagged(): Boolean = context.dataStore.get(YtSyncSourcesTaggedKey, false)

    /** Marks a song as one YouTube brought in, so the Library lists it under YouTube Music. */
    private fun MusicDatabase.tagFromYouTube(songId: String, now: LocalDateTime) =
        insert(ImportedSong(songId = songId, source = ImportSource.YOUTUBE_MUSIC.key, importedAt = now))

    private suspend fun executeLikeSong(s: SongEntity) = withContext(Dispatchers.IO) {
        // before the YouTube check: a love on Last.fm or Libre.fm doesn't need a YouTube account
        val artist = database.song(s.id).firstOrNull()?.artists?.firstOrNull()?.name
        if (artist != null) scrobbler.love(artist, s.title, s.liked)

        if (s.isLocal) return@withContext
        if (s.id in excludedFromYouTube()) return@withContext

        if (!isLoggedIn()) {
            Timber.w("Skipping likeSong - user not logged in")
            return@withContext
        }

        PendingYouTubeLikes.set(context, s.id, s.liked)

        if (!context.isInternetConnected()) {
            Timber.d("Offline: queued ${if (s.liked) "like" else "unlike"} for ${s.id}")
            return@withContext
        }

        withRetryResult {
            CatalogBackend.likeVideo(s.id, s.liked)
        }.onSuccess {
            PendingYouTubeLikes.remove(context, listOf(s.id))
            if (s.liked) {
                YouTubeLikesMemory.markSeen(context, s.id)
            } else {
                YouTubeLikesMemory.unmarkSeen(context, s.id)
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync like=${s.liked} for ${s.id}; will retry on next sync")
        }
    }

    private suspend fun executeSyncLikedSongs() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping syncLikedSongs - user not logged in")
            return@withContext
        }

        updateState { copy(likedSongs = SyncStatus.Syncing, currentOperation = "Syncing liked songs") }
        YouTubeLikesMemory.exclusive { pullLikedSongs() }
    }

    private suspend fun pullLikedSongs() {
        withRetryResult {
            CatalogBackend.playlist("LM").completed()
        }.onSuccess { page ->
            try {
                val rawRemoteSongs = page.songs
                val rawRemoteIds = rawRemoteSongs.map { it.id }.toSet()
                val localSongs = database.likedSongsByNameAsc().first()
                val localIds = localSongs.map { it.id }.toSet()
                val excluded = excludedFromYouTube()

                val pendingStates = PendingYouTubeLikes.readStates(context)
                val pushedLikes = mutableSetOf<String>()
                val keptLikes = mutableSetOf<String>()
                val pushedUnlikes = mutableSetOf<String>()
                val keptUnlikes = mutableSetOf<String>()

                if (pendingStates.isNotEmpty()) {
                    val donePending = mutableSetOf<String>()
                    for ((id, wantedLiked) in pendingStates) {
                        val isLikedLocally = id in localIds
                        if (wantedLiked) {
                            when {
                                !isLikedLocally || id in rawRemoteIds -> donePending += id
                                id in excluded -> {
                                    keptLikes += id
                                    donePending += id
                                }
                                else -> {
                                    if (CatalogBackend.likeVideo(id, true).isSuccess) {
                                        pushedLikes += id
                                        donePending += id
                                    } else {
                                        keptLikes += id
                                    }
                                    delay(120)
                                }
                            }
                        } else {
                            when {
                                isLikedLocally || id !in rawRemoteIds -> donePending += id
                                id in excluded -> {
                                    keptUnlikes += id
                                    donePending += id
                                }
                                else -> {
                                    if (CatalogBackend.likeVideo(id, false).isSuccess) {
                                        pushedUnlikes += id
                                        donePending += id
                                    } else {
                                        keptUnlikes += id
                                    }
                                    delay(120)
                                }
                            }
                        }
                    }
                    PendingYouTubeLikes.remove(context, donePending)
                    SyncUndo.recordPushedLikes(context, pushedLikes)
                }

                val suppressedUnlikes = pushedUnlikes + keptUnlikes
                val remoteSongs = rawRemoteSongs.filterNot { it.id in suppressedUnlikes }
                val remoteIds = remoteSongs.map { it.id }.toSet()
                val effectiveRemoteIds = remoteIds + pushedLikes

                unlikeDroppedOnYouTube(
                    localSongs = localSongs,
                    remoteIds = effectiveRemoteIds,
                    wholeList = page.songsContinuation == null,
                    keep = pushedLikes + keptLikes,
                )

                val now = LocalDateTime.now()
                val tagAll = !sourcesTagged()
                val existingById = HashMap<String, Song>(remoteSongs.size)
                localSongs.forEach { existingById[it.id] = it }
                val missingIds = remoteSongs.map { it.id }.filter { it !in existingById }
                missingIds.chunked(500).forEach { chunk ->
                    database.getSongsByIds(chunk).forEach { existingById[it.id] = it }
                }

                val localOrder = localSongs
                    .filter { it.id in remoteIds }
                    .sortedByDescending { it.song.likedDate ?: LocalDateTime.MIN }
                    .map { it.id }
                val remoteOrder = remoteSongs.map { it.id }.filter { it in existingById && existingById[it]?.song?.liked == true }
                val orderChanged = localOrder != remoteOrder

                remoteSongs.withIndex().chunked(100).forEach { batch ->
                    val work = batch.filter { (_, song) ->
                        val dbSong = existingById[song.id]
                        tagAll ||
                            dbSong == null ||
                            !dbSong.song.liked ||
                            dbSong.song.likedDate == null ||
                            orderChanged ||
                            dbSong.song.isVideo != song.isVideoSong
                    }
                    if (work.isEmpty()) return@forEach
                    database.withTransaction {
                        work.forEach { (index, song) ->
                            val dbSong = existingById[song.id]
                            val isVideoSong = song.isVideoSong
                            val timestamp = now.minusSeconds(index.toLong())
                            if (tagAll || dbSong == null || !dbSong.song.liked) tagFromYouTube(song.id, now)
                            if (dbSong == null) {
                                insert(song.toMediaMetadata()) {
                                    it.copy(liked = true, likedDate = timestamp, isVideo = isVideoSong)
                                }
                            } else {
                                val nextLikedDate = if (!dbSong.song.liked || dbSong.song.likedDate == null || orderChanged) {
                                    timestamp
                                } else {
                                    dbSong.song.likedDate
                                }
                                if (!dbSong.song.liked || dbSong.song.likedDate != nextLikedDate || dbSong.song.isVideo != isVideoSong) {
                                    update(dbSong.song.copy(liked = true, likedDate = nextLikedDate, isVideo = isVideoSong))
                                }
                            }
                        }
                    }
                }

                markFresh("liked")
                updateState { copy(likedSongs = SyncStatus.Completed) }
                Timber.d("Synced ${remoteSongs.size} liked songs (pushed +${pushedLikes.size}/-${pushedUnlikes.size})")
            } catch (e: Exception) {
                Timber.e(e, "Error processing liked songs")
                updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync liked songs after retries")
            updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun unlikeDroppedOnYouTube(localSongs: List<Song>, remoteIds: Set<String>, wholeList: Boolean, keep: Set<String>) {
        val seen = YouTubeLikesMemory.seen(context)
        val droppedIds = YouTubeLikesMemory.droppedOnYouTube(localSongs.map { it.id }, seen, remoteIds, wholeList, keep)
        if (droppedIds == null) {
            Timber.w("Liked songs list can't be trusted (${remoteIds.size} songs, whole list: $wholeList), keeping every like")
            YouTubeLikesMemory.rememberSeen(context, seen.orEmpty() + remoteIds)
            return
        }
        val dropped = localSongs.filter { it.id in droppedIds }
        if (dropped.isNotEmpty()) {
            YouTubeLikesMemory.recordRemoved(context, dropped.associate { it.id to it.song.likedDate })
            dropped.chunked(100).forEach { chunk ->
                database.withTransaction {
                    chunk.forEach { song -> update(song.song.localToggleLike()) }
                }
            }
        }
        YouTubeLikesMemory.rememberSeen(context, remoteIds)
    }

    private suspend fun executeSyncLibrarySongs() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping syncLibrarySongs - user not logged in")
            return@withContext
        }

        updateState { copy(librarySongs = SyncStatus.Syncing, currentOperation = "Syncing library songs") }

        withRetryResult {
            CatalogBackend.library("FEmusic_liked_videos").completed()
        }.onSuccess { page ->
            try {
                val remoteSongs = page.items.filterIsInstance<SongItem>().reversed()
                val remoteIds = remoteSongs.map { it.id }.toSet()
                val localSongs = database.songsByNameAsc().first()
                val importedIds = (
                    database.importedSongIdsExcept(ImportSource.YOUTUBE_MUSIC.key) +
                        database.importSessionSongIds()
                    ).toSet()

                val wholeList = page.continuation == null
                if (!wholeList) Timber.w("Library songs came back short (${remoteIds.size}), keeping every song")
                val leaving = if (wholeList) localSongs.filterNot { it.song.isLocal || it.id in remoteIds || it.id in importedIds } else emptyList()
                if (leaving.isNotEmpty()) {
                    leaving.chunked(100).forEach { chunk ->
                        database.withTransaction {
                            chunk.forEach { song -> update(song.song.toggleLibrary(syncToYouTube = false)) }
                        }
                    }
                }

                val now = LocalDateTime.now()
                val tagAll = !sourcesTagged()
                val existingById = HashMap<String, Song>(remoteSongs.size)
                localSongs.forEach { existingById[it.id] = it }
                val missingIds = remoteSongs.map { it.id }.filter { it !in existingById }
                missingIds.chunked(500).forEach { chunk ->
                    database.getSongsByIds(chunk).forEach { existingById[it.id] = it }
                }

                remoteSongs.chunked(100).forEach { batch ->
                    val work = batch.filter { song ->
                        val dbSong = existingById[song.id]
                        tagAll || dbSong == null || dbSong.song.inLibrary == null
                    }
                    if (work.isEmpty()) return@forEach
                    database.withTransaction {
                        work.forEach { song ->
                            val dbSong = existingById[song.id]
                            if (tagAll || dbSong == null || dbSong.song.inLibrary == null) tagFromYouTube(song.id, now)
                            if (dbSong == null) {
                                insert(song.toMediaMetadata()) { it.toggleLibrary(syncToYouTube = false) }
                            } else if (dbSong.song.inLibrary == null) {
                                update(dbSong.song.toggleLibrary(syncToYouTube = false, byLike = dbSong.song.liked))
                            }
                        }
                    }
                }

                markFresh("library")
                updateState { copy(librarySongs = SyncStatus.Completed) }
                Timber.d("Synced ${remoteSongs.size} library songs")
            } catch (e: Exception) {
                Timber.e(e, "Error processing library songs")
                updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync library songs after retries")
            updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncUploadedSongs() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext

        updateState { copy(uploadedSongs = SyncStatus.Syncing, currentOperation = "Syncing uploaded songs") }

        withRetryResult {
            CatalogBackend.library("FEmusic_library_privately_owned_tracks", tabIndex = 1).completed()
        }.onSuccess { page ->
            try {
                val remoteSongs = page.items.filterIsInstance<SongItem>().reversed()
                val remoteIds = remoteSongs.map { it.id }.toSet()
                val localSongs = database.uploadedSongsByNameAsc().first()

                val songsToRemove = if (page.continuation == null) localSongs.filterNot { it.id in remoteIds } else emptyList()
                if (songsToRemove.isNotEmpty()) {
                    database.withTransaction {
                        songsToRemove.forEach { song -> update(song.song.toggleUploaded()) }
                    }
                }

                val existingById = HashMap<String, Song>(remoteSongs.size)
                localSongs.forEach { existingById[it.id] = it }
                val missingIds = remoteSongs.map { it.id }.filter { it !in existingById }
                missingIds.chunked(500).forEach { chunk ->
                    database.getSongsByIds(chunk).forEach { existingById[it.id] = it }
                }
                remoteSongs.chunked(100).forEach { batch ->
                    val work = batch.filter { song ->
                        val dbSong = existingById[song.id]
                        dbSong == null || !dbSong.song.isUploaded
                    }
                    if (work.isEmpty()) return@forEach
                    database.withTransaction {
                        work.forEach { song ->
                            val dbSong = existingById[song.id]
                            if (dbSong == null) {
                                insert(song.toMediaMetadata()) { it.toggleUploaded() }
                            } else if (!dbSong.song.isUploaded) {
                                update(dbSong.song.toggleUploaded())
                            }
                        }
                    }
                }

                markFresh("uploaded")
                updateState { copy(uploadedSongs = SyncStatus.Completed) }
                Timber.d("Synced ${remoteSongs.size} uploaded songs")
            } catch (e: Exception) {
                Timber.e(e, "Error processing uploaded songs")
                updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync uploaded songs after retries")
            updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncLikedAlbums() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext

        updateState { copy(likedAlbums = SyncStatus.Syncing, currentOperation = "Syncing liked albums") }

        withRetryResult {
            CatalogBackend.library("FEmusic_liked_albums").completed()
        }.onSuccess { page ->
            try {
                val remoteAlbums = page.items.filterIsInstance<AlbumItem>().reversed()
                val remoteIds = remoteAlbums.map { it.id }.toSet()
                val localAlbums = database.albumsLikedByNameAsc().first()

                if (page.continuation == null) {
                    val dropped = localAlbums.filterNot { it.id in remoteIds }
                    if (dropped.isNotEmpty()) {
                        database.withTransaction {
                            dropped.forEach { album -> update(album.album.copy(bookmarkedAt = null)) }
                        }
                    }
                }

                val localAlbumsById = localAlbums.associateBy { it.id }
                remoteAlbums.forEach { album ->
                    try {
                        if (localAlbumsById[album.id]?.album?.bookmarkedAt != null) return@forEach
                        val dbAlbum = database.album(album.id).firstOrNull()
                        if (dbAlbum != null) {
                            if (dbAlbum.album.bookmarkedAt == null) {
                                database.update(dbAlbum.album.localToggleLike())
                            }
                        } else {
                            CatalogBackend.album(album.browseId).onSuccess { albumPage ->
                                database.insert(albumPage)
                                database.album(album.id).firstOrNull()?.let { newDbAlbum ->
                                    database.update(newDbAlbum.album.localToggleLike())
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to process album: ${album.id}")
                    }
                }

                markFresh("albums")
                updateState { copy(likedAlbums = SyncStatus.Completed) }
                Timber.d("Synced ${remoteAlbums.size} liked albums")
            } catch (e: Exception) {
                Timber.e(e, "Error processing liked albums")
                updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync liked albums after retries")
            updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncUploadedAlbums() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext

        updateState { copy(uploadedAlbums = SyncStatus.Syncing, currentOperation = "Syncing uploaded albums") }

        withRetryResult {
            CatalogBackend.library("FEmusic_library_privately_owned_releases").completed()
        }.onSuccess { page ->
            try {
                val remoteAlbums = page.items.filterIsInstance<AlbumItem>().reversed()
                val remoteIds = remoteAlbums.map { it.id }.toSet()
                val localAlbums = database.albumsUploadedByNameAsc().first()

                if (page.continuation == null) {
                    val dropped = localAlbums.filterNot { it.id in remoteIds }
                    if (dropped.isNotEmpty()) {
                        database.withTransaction {
                            dropped.forEach { album -> update(album.album.toggleUploaded()) }
                        }
                    }
                }

                val localAlbumsById = localAlbums.associateBy { it.id }
                remoteAlbums.forEach { album ->
                    try {
                        if (localAlbumsById[album.id]?.album?.isUploaded == true) return@forEach
                        val dbAlbum = database.album(album.id).firstOrNull()
                        if (dbAlbum != null) {
                            if (!dbAlbum.album.isUploaded) {
                                database.update(dbAlbum.album.toggleUploaded())
                            }
                        } else {
                            CatalogBackend.album(album.browseId).onSuccess { albumPage ->
                                database.insert(albumPage)
                                database.album(album.id).firstOrNull()?.let { newDbAlbum ->
                                    database.update(newDbAlbum.album.toggleUploaded())
                                }
                            }.onFailure { reportException(it) }
                        }
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to process uploaded album: ${album.id}")
                    }
                }

                markFresh("uploaded_albums")
                updateState { copy(uploadedAlbums = SyncStatus.Completed) }
                Timber.d("Synced ${remoteAlbums.size} uploaded albums")
            } catch (e: Exception) {
                Timber.e(e, "Error processing uploaded albums")
                updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync uploaded albums after retries")
            updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncArtistsSubscriptions() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext

        updateState { copy(artists = SyncStatus.Syncing, currentOperation = "Syncing artist subscriptions") }

        withRetryResult {
            CatalogBackend.library("FEmusic_library_corpus_artists").completed()
        }.onSuccess { page ->
            try {
                val remoteArtists = page.items.filterIsInstance<ArtistItem>()
                val remoteIds = remoteArtists.map { it.id }.toSet()
                val localArtists = database.artistsBookmarkedByNameAsc().first()

                if (page.continuation == null) {
                    val dropped = localArtists.filterNot { it.id in remoteIds }
                    if (dropped.isNotEmpty()) {
                        database.withTransaction {
                            dropped.forEach { artist -> update(artist.artist.copy(bookmarkedAt = null)) }
                        }
                    }
                }

                val localArtistsById = localArtists.associateBy { it.id }
                val pendingArtists = mutableListOf<Pair<ArtistItem, Pair<ArtistEntity?, String?>>>()
                remoteArtists.forEach { artist ->
                    try {
                        val existing = localArtistsById[artist.id]?.artist ?: database.artist(artist.id).firstOrNull()?.artist
                        val needsChannelFetch = (existing == null || existing.channelId == null) && artist.channelId == null && artist.id.startsWith("UC")
                        val channelId = artist.channelId ?: existing?.channelId ?: if (needsChannelFetch) {
                            runCatching { CatalogBackend.getChannelId(artist.id).takeIf { it.isNotEmpty() } }.getOrNull()
                        } else null
                        val needsWrite = existing == null ||
                            existing.bookmarkedAt == null ||
                            (existing.channelId == null && channelId != null) ||
                            existing.name != artist.title ||
                            existing.thumbnailUrl != artist.thumbnail
                        if (needsWrite) pendingArtists.add(artist to (existing to channelId))
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to process artist: ${artist.id}")
                    }
                }
                if (pendingArtists.isNotEmpty()) {
                    database.withTransaction {
                        val now = LocalDateTime.now()
                        pendingArtists.forEach { (artist, pair) ->
                            val (existing, channelId) = pair
                            if (existing == null) {
                                insert(
                                    ArtistEntity(
                                        id = artist.id,
                                        name = artist.title,
                                        thumbnailUrl = artist.thumbnail,
                                        channelId = channelId,
                                        bookmarkedAt = now
                                    )
                                )
                            } else {
                                update(
                                    existing.copy(
                                        name = artist.title,
                                        thumbnailUrl = artist.thumbnail,
                                        channelId = channelId ?: existing.channelId,
                                        bookmarkedAt = existing.bookmarkedAt ?: now,
                                        lastUpdateTime = now
                                    )
                                )
                            }
                        }
                    }
                }

                markFresh("artists")
                updateState { copy(artists = SyncStatus.Completed) }
                Timber.d("Synced ${remoteArtists.size} artist subscriptions")
            } catch (e: Exception) {
                Timber.e(e, "Error processing artist subscriptions")
                updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync artist subscriptions after retries")
            updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncSavedPlaylists(manual: Boolean): Set<String> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext emptySet()

        updateState { copy(playlists = SyncStatus.Syncing, currentOperation = "Syncing playlists") }
        val syncedBrowseIds = HashSet<String>()

        // 1. Push any queued local creates, deletes, renames and reorders BEFORE pulling YouTube's list
        flushPendingPlaylistMutations()

        withRetryResult {
            CatalogBackend.library("FEmusic_liked_playlists").completed()
        }.onSuccess { page ->
            try {
                val pendingState = PendingYouTubePlaylists.readState(context)
                val pendingDeleteIds = pendingState.deletes.mapTo(HashSet()) { it.browseId }

                val allRemotePlaylists = page.items.filterIsInstance<PlaylistItem>()
                    .filterNot { it.id == "LM" || it.id == "SE" || it.id in pendingDeleteIds }
                    .reversed()
                val remoteIds = allRemotePlaylists.map { it.id }.toSet()

                val localPlaylists = database.playlistsByNameAsc().first()
                val localByBrowseId = localPlaylists.mapNotNull { p -> p.playlist.browseId?.let { it to p } }.toMap()

                // 2. True two-way remote deletion with short-read and mass-wipe hiccup protection + SyncUndo backup
                val wholeList = page.continuation == null
                val droppedBrowseIds = PendingYouTubePlaylists.droppedRemotePlaylists(
                    localLinkedBrowseIds = localByBrowseId.keys,
                    seenRemote = pendingState.seenRemoteIds,
                    remoteIds = remoteIds,
                    wholeList = wholeList,
                    pendingDeletes = pendingDeleteIds,
                )
                if (droppedBrowseIds == null) {
                    Timber.w("Saved playlists list can't be trusted (${remoteIds.size}, whole=$wholeList), keeping local copies")
                    PendingYouTubePlaylists.mergeSeenRemote(context, remoteIds)
                } else {
                    if (droppedBrowseIds.isNotEmpty()) {
                        val toRemove = localPlaylists.filter { it.playlist.browseId in droppedBrowseIds }
                        // snapshot into SyncUndo before deleting so the user can always recover
                        for (playlist in toRemove) {
                            val entries = database.playlistSongs(playlist.id).first()
                                .sortedBy { it.map.position }
                                .map { it.map.songId to it.map.setVideoId }
                            SyncUndo.recordRemovedPlaylist(context, playlist.playlist, entries)
                        }
                        database.withTransaction {
                            toRemove.forEach { playlist ->
                                clearPlaylist(playlist.id)
                                deleteImportedPlaylist(playlist.id)
                                delete(playlist.playlist)
                            }
                        }
                        toRemove.forEach { playlist ->
                            PlaylistAddedHere.clearPlaylist(context, playlist.id)
                            PlaylistCoverStore.deleteStale(context.applicationContext, playlist.id, null)
                        }
                        Timber.d("Removed ${toRemove.size} playlists deleted remotely on YouTube")
                    }
                    PendingYouTubePlaylists.rememberSeenRemote(context, remoteIds)
                }

                // onboarding's playlist filter: picked IDs + already linked playlists stay in sync; empty means all
                val picked = context.dataStore.get(SelectedYtmPlaylistsKey, "")
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                val linkedIds = localByBrowseId.keys
                val remotePlaylists = if (picked.isEmpty()) allRemotePlaylists
                else allRemotePlaylists.filter { it.id in picked || it.id in linkedIds }

                val tagAll = !sourcesTagged()
                var deepSyncedCount = 0
                var skippedCount = 0

                for (playlist in remotePlaylists) {
                    try {
                        val localWrapped = localByBrowseId[playlist.id]
                        var playlistEntity = localWrapped?.playlist
                        val created = playlistEntity == null
                        val pendingLocalTitle = PendingYouTubePlaylists.pendingRenameFor(context, playlist.id)
                        val effectiveItem = if (pendingLocalTitle != null) playlist.copy(title = pendingLocalTitle) else playlist

                        if (playlistEntity == null) {
                            playlistEntity = PlaylistEntity(
                                name = effectiveItem.title,
                                browseId = effectiveItem.id,
                                thumbnailUrl = effectiveItem.thumbnail,
                                isEditable = effectiveItem.isEditable,
                                bookmarkedAt = LocalDateTime.now(),
                                remoteSongCount = effectiveItem.songCountText?.let {
                                    Regex("""\d+""").find(it)?.value?.toIntOrNull()
                                },
                                playEndpointParams = effectiveItem.playEndpoint?.params,
                                shuffleEndpointParams = effectiveItem.shuffleEndpoint?.params,
                                radioEndpointParams = effectiveItem.radioEndpoint?.params
                            )
                            database.insert(playlistEntity)
                        } else {
                            database.update(playlistEntity, effectiveItem)
                        }

                        if (created || tagAll) {
                            database.insert(
                                ImportedPlaylist(
                                    playlistId = playlistEntity.id,
                                    source = ImportSource.YOUTUBE_MUSIC.key,
                                    sessionId = null,
                                    importedAt = LocalDateTime.now(),
                                ),
                            )
                        }

                        // Low RAM/CPU smart diffing: skip full tracklist network fetch on auto-sync when unchanged & fresh
                        val needsDeep = created || PendingYouTubePlaylists.shouldDeepSync(
                            context = context,
                            playlistId = playlistEntity.id,
                            browseId = playlist.id,
                            title = effectiveItem.title,
                            thumbnail = effectiveItem.thumbnail,
                            songCountText = effectiveItem.songCountText,
                            localSongCount = localWrapped?.songCount ?: 0,
                            manual = manual,
                        )
                        if (needsDeep) {
                            if (executeSyncPlaylist(playlist.id, playlistEntity.id).isSuccess) {
                                PendingYouTubePlaylists.recordSynced(
                                    context = context,
                                    browseId = playlist.id,
                                    title = effectiveItem.title,
                                    thumbnail = effectiveItem.thumbnail,
                                    songCountText = effectiveItem.songCountText,
                                )
                            }
                            deepSyncedCount++
                        } else {
                            skippedCount++
                        }
                        syncedBrowseIds.add(playlist.id)
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to sync playlist ${playlist.title}")
                    }
                }

                markFresh("playlists")
                updateState { copy(playlists = SyncStatus.Completed) }
                Timber.d("Synced ${remotePlaylists.size} playlists (deep=$deepSyncedCount, skippedUnchanged=$skippedCount)")
            } catch (e: Exception) {
                Timber.e(e, "Error processing saved playlists")
                updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync saved playlists after retries")
            updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
        syncedBrowseIds
    }

    private suspend fun executeSyncAutoSyncPlaylists(skipBrowseIds: Set<String> = emptySet()) = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext
        try {
            val autoSyncPlaylists = database.playlistsByNameAsc().first()
                .filter { it.playlist.isAutoSync && it.playlist.browseId != null && it.playlist.browseId !in skipBrowseIds }
            autoSyncPlaylists.forEach { playlist ->
                try {
                    executeSyncPlaylist(playlist.playlist.browseId!!, playlist.playlist.id)
                } catch (e: Exception) {
                    Timber.e(e, "Failed to sync auto-sync playlist ${playlist.playlist.name}")
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Error syncing auto-sync playlists")
        }
    }

    private suspend fun executeSyncPlaylist(browseId: String, playlistId: String) = withContext(Dispatchers.IO) {
        withRetryResult {
            CatalogBackend.playlist(browseId).completed()
        }.onSuccess { page ->
            try {
                val remoteSongs = page.songs.map(SongItem::toMediaMetadata)
                if (page.songsContinuation != null) {
                    Timber.w("syncPlaylist: Remote list came back short ($browseId), leaving local playlist as is")
                    return@onSuccess
                }

                val loggedIn = isLoggedIn() && context.isInternetConnected()
                val localEntries = database.playlistSongs(playlistId).first()
                    .sortedBy { it.map.position }
                val localIds = localEntries.map { it.song.id }
                val localIdSet = localIds.toSet()
                val localFileIds = localEntries.filter { it.song.song.isLocal }.map { it.song.id }
                val localFileIdSet = localFileIds.toSet()

                val rawRemoteIds = remoteSongs.map { it.id }
                val rawRemoteIdSet = rawRemoteIds.toSet()

                val pendingAdds = PlaylistAddedHere.added(context, playlistId).filter { it in localIdSet }
                val pendingRemovals = PlaylistAddedHere.pendingRemovals(context, playlistId).filter { it !in localIdSet }.toSet()

                // 1. Push any pending local removals that YouTube still has.
                val pushedRemovals = mutableSetOf<String>()
                val failedRemovals = mutableSetOf<String>()
                if (loggedIn && pendingRemovals.isNotEmpty()) {
                    for (song in remoteSongs) {
                        if (song.id !in pendingRemovals) continue
                        val svid = song.setVideoId
                        if (svid != null && CatalogBackend.removeFromPlaylist(browseId, song.id, svid).isSuccess) {
                            pushedRemovals += song.id
                        } else {
                            failedRemovals += song.id
                        }
                        delay(80)
                    }
                } else {
                    failedRemovals += pendingRemovals.filter { it in rawRemoteIdSet }
                }

                // 2. Push any pending local additions that YouTube doesn't have yet.
                val toPushAdds = pendingAdds.filter { it !in rawRemoteIdSet && it !in localFileIdSet }
                val pushedAddSetVideoIds = HashMap<String, ArrayDeque<String>>()
                val pushedAdds = mutableSetOf<String>()
                if (loggedIn && toPushAdds.isNotEmpty()) {
                    CatalogBackend.addVideosToPlaylistWithSetVideoIds(browseId, toPushAdds).getOrNull().orEmpty().forEach { (vid, svid) ->
                        if (vid in toPushAdds) pushedAdds += vid
                        pushedAddSetVideoIds.getOrPut(vid) { ArrayDeque() }.addLast(svid)
                    }
                }

                val suppressedRemovals = pushedRemovals + failedRemovals
                val effectiveRemoteSongs = remoteSongs.filterNot { it.id in suppressedRemovals }
                val effectiveRemoteIds = effectiveRemoteSongs.map { it.id } + pushedAdds.filterNot { it in rawRemoteIdSet }
                val effectiveRemoteIdSet = effectiveRemoteIds.toSet()

                val stillPendingAdds = (pendingAdds.filterNot { it in effectiveRemoteIdSet } + localFileIds).distinct()
                val mergedIds = stillPendingAdds + effectiveRemoteIds.filter { it !in stillPendingAdds }

                PlaylistAddedHere.remember(
                    context = context,
                    playlistId = playlistId,
                    remoteIds = effectiveRemoteIds,
                    stillAdded = stillPendingAdds.filterNot { it in localFileIdSet },
                    stillRemoved = failedRemovals,
                )

                val remoteSetVideoIdQueues = HashMap<String, ArrayDeque<String>>()
                effectiveRemoteSongs.forEach { song ->
                    song.setVideoId?.let { svid ->
                        remoteSetVideoIdQueues.getOrPut(song.id) { ArrayDeque() }.addLast(svid)
                    }
                }
                pushedAddSetVideoIds.forEach { (vid, q) ->
                    val dest = remoteSetVideoIdQueues.getOrPut(vid) { ArrayDeque() }
                    q.forEach { dest.addLast(it) }
                }

                val hasMissingSetVideoIds = localEntries.any { entry ->
                    entry.map.setVideoId == null && remoteSetVideoIdQueues[entry.song.id]?.isNotEmpty() == true
                }

                if (mergedIds == localIds && !hasMissingSetVideoIds) return@onSuccess

                val remoteById = effectiveRemoteSongs.associateBy { it.id }
                val localSetVideoIds = localEntries
                    .filter { it.map.setVideoId != null }
                    .groupBy({ it.song.id }, { it.map.setVideoId!! })
                    .mapValues { ArrayDeque(it.value) }
                val existingSongIds = mergedIds.chunked(500).flatMap { database.getSongsByIds(it) }.mapTo(HashSet()) { it.id }
                val localRowIds = localEntries
                    .sortedBy { it.map.id }
                    .groupBy({ it.song.id }, { it.map.id })
                    .mapValues { ArrayDeque(it.value) }
                database.withTransaction {
                    database.clearPlaylist(playlistId)
                    mergedIds.forEachIndexed { idx, id ->
                        val song = remoteById[id]
                        if (song != null && existingSongIds.add(song.id)) {
                            database.insert(song)
                        }
                        val setVideoId = remoteSetVideoIdQueues[id]?.removeFirstOrNull()
                            ?: localSetVideoIds[id]?.removeFirstOrNull()
                        database.insert(
                            PlaylistSongMap(
                                id = localRowIds[id]?.removeFirstOrNull() ?: 0,
                                songId = id,
                                playlistId = playlistId,
                                position = idx,
                                setVideoId = setVideoId,
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Error processing playlist sync ($browseId)")
            }
        }.onFailure { e ->
            Timber.e(e, "syncPlaylist: Failed after retries ($browseId)")
        }
    }

    /**
     * Copies YouTube Music watch history into Mochy's local play history with bounded RAM/DB reads:
     * - queries only the time window covered by fetched buckets instead of the entire event table,
     * - stops early at [YtHistoryLastSeenKey] on auto-sync,
     * - preserves multiple plays of the same song within broad date buckets,
     * - updates both [totalPlayTime] and monthly [playCount].
     */
    suspend fun pullYouTubeHistory(maxRequests: Int = HISTORY_PAGES_FULL, manual: Boolean = true): Int = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext 0
        updateState { copy(history = SyncStatus.Syncing, currentOperation = "Syncing YouTube history") }
        try {
            val page = withRetryResult {
                CatalogBackend.musicHistory(hlOverride = "en", maxRequests = maxRequests)
            }.getOrThrow()
            val sections = page.sections.orEmpty()
            if (sections.isEmpty()) {
                updateState { copy(history = SyncStatus.Completed) }
                return@withContext 0
            }

            val today = LocalDate.now()
            val now = LocalDateTime.now()
            val lastSeenCursor = if (!manual) context.dataStore.get(YtHistoryLastSeenKey, "").ifBlank { null } else null

            // Resolve section buckets first so we know the exact lower-bound timestamp to query in SQLite
            var older = today.plusDays(1)
            val resolvedSections = sections.map { section ->
                val bucket = historyBucketFor(section.title, today)
                    ?: HistoryBucket(older.minusDays(7).coerceAtMost(today), older.minusDays(1).coerceAtMost(today))
                if (bucket.from.isBefore(older)) older = bucket.from
                section to bucket
            }
            val minEpochMs = older.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

            // Bounded bare query: only reads rows from minEpochMs onward instead of the whole event table
            val existing = HashMap<String, MutableList<LocalDate>>()
            database.recapEvents(minEpochMs, Long.MAX_VALUE).forEach { row ->
                val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(row.timestamp), ZoneOffset.UTC).toLocalDate()
                existing.getOrPut(row.songId) { mutableListOf() } += date
            }

            val toInsert = mutableListOf<Triple<SongItem, LocalDateTime, Long>>()
            var newestCursor: String? = null
            var hitCursor = false

            for ((section, bucket) in resolvedSections) {
                if (hitCursor) break
                val seenInBucketCount = HashMap<String, Int>()
                section.songs.forEachIndexed { index, song ->
                    if (hitCursor) return@forEachIndexed
                    val cursor = "${song.id}|${section.title.trim().lowercase(Locale.ENGLISH)}"
                    if (newestCursor == null) newestCursor = cursor
                    if (lastSeenCursor != null && cursor == lastSeenCursor) {
                        hitCursor = true
                        return@forEachIndexed
                    }

                    val occurrence = (seenInBucketCount[song.id] ?: 0) + 1
                    seenInBucketCount[song.id] = occurrence

                    val localInBucket = existing[song.id]?.count { !it.isBefore(bucket.from) && !it.isAfter(bucket.to) } ?: 0
                    if (localInBucket >= occurrence) return@forEachIndexed

                    val sentOn = com.mochyy.mochymusic.playback.YouTubePlayReporter.sentPlayAt(song.id)
                        ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                    if (sentOn != null && occurrence == 1 && !sentOn.isBefore(bucket.from) && !sentOn.isAfter(bucket.to)) {
                        return@forEachIndexed
                    }

                    val timestamp = bucket.anchor(now).minusMinutes(index * 4L)
                        .coerceAtLeast(bucket.from.atStartOfDay())
                    val playTimeMs = (song.duration ?: 0) * 1000L
                    toInsert += Triple(song, timestamp, playTimeMs)
                    existing.getOrPut(song.id) { mutableListOf() } += timestamp.toLocalDate()
                }
            }

            toInsert.chunked(100).forEach { chunk ->
                database.withTransaction {
                    chunk.forEach { (song, timestamp, playTimeMs) ->
                        insert(song.toMediaMetadata())
                        insert(Event(songId = song.id, timestamp = timestamp, playTime = playTimeMs))
                        if (playTimeMs > 0) incrementTotalPlayTime(song.id, playTimeMs)
                        incrementPlayCount(song.id, timestamp.year, timestamp.monthValue)
                    }
                }
            }

            newestCursor?.let { cursor ->
                context.dataStore.edit { it[YtHistoryLastSeenKey] = cursor }
            }
            updateState { copy(history = SyncStatus.Completed) }
            Timber.d("pullYouTubeHistory: Copied ${toInsert.size} new plays (bounded from $older, hitCursor=$hitCursor)")
            toInsert.size
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateState { copy(history = SyncStatus.Error(e.message ?: "Unknown error")) }
            throw e
        }
    }

    private class HistoryBucket(val from: LocalDate, val to: LocalDate) {
        fun anchor(now: LocalDateTime): LocalDateTime =
            if (to == now.toLocalDate()) now else to.atTime(21, 0)
    }

    private fun historyBucketFor(title: String, today: LocalDate): HistoryBucket? {
        val thisMonday = today.with(DayOfWeek.MONDAY)
        return when (title.trim().lowercase(Locale.ENGLISH)) {
            "today" -> HistoryBucket(today, today)
            "yesterday" -> today.minusDays(1).let { HistoryBucket(it, it) }
            "this week" -> {
                val to = today.minusDays(2)
                if (to.isBefore(thisMonday)) HistoryBucket(thisMonday, thisMonday) else HistoryBucket(thisMonday, to)
            }
            "last week" -> HistoryBucket(thisMonday.minusDays(7), thisMonday.minusDays(1))
            "this month" -> HistoryBucket(today.withDayOfMonth(1), today)
            "last month" -> YearMonth.from(today).minusMonths(1).let { HistoryBucket(it.atDay(1), it.atEndOfMonth()) }
            "this year" -> HistoryBucket(today.withDayOfYear(1), today)
            "last year" -> today.minusYears(1).let { HistoryBucket(it.withDayOfYear(1), it.withDayOfYear(it.lengthOfYear())) }
            else -> parseHistoryDay(title.trim(), today)?.let { HistoryBucket(it, it) }
                ?: parseHistoryMonth(title.trim(), today)?.let { month -> HistoryBucket(month.atDay(1), minOf(month.atEndOfMonth(), today)) }
                ?: title.trim().toIntOrNull()?.takeIf { it in 2000..today.year }?.let { year ->
                    HistoryBucket(LocalDate.of(year, 1, 1), minOf(LocalDate.of(year, 12, 31), today))
                }
        }
    }

    private fun parseHistoryDay(title: String, today: LocalDate): LocalDate? {
        DayOfWeek.entries.firstOrNull { it.name.equals(title, ignoreCase = true) }?.let { weekday ->
            var day = today.minusDays(2)
            while (day.dayOfWeek != weekday) day = day.minusDays(1)
            return day
        }
        for (formatter in DayFormatters) {
            runCatching { return LocalDate.parse(title, formatter) }
        }
        for (formatter in DayNoYearFormatters) {
            runCatching {
                val monthDay = java.time.MonthDay.parse(title, formatter)
                val thisYear = monthDay.atYear(today.year)
                return if (thisYear.isAfter(today)) thisYear.minusYears(1) else thisYear
            }
        }
        return null
    }

    private fun parseHistoryMonth(title: String, today: LocalDate): YearMonth? {
        runCatching { return YearMonth.parse(title, MonthYearFormatter) }
        return runCatching {
            val month = java.time.Month.valueOf(title.uppercase(Locale.ENGLISH))
            val thisYear = YearMonth.of(today.year, month)
            if (thisYear.isAfter(YearMonth.from(today))) thisYear.minusYears(1) else thisYear
        }.getOrNull()
    }

    private fun LocalDateTime.coerceAtLeast(min: LocalDateTime): LocalDateTime = if (isBefore(min)) min else this
    private fun LocalDate.coerceAtMost(max: LocalDate): LocalDate = if (isAfter(max)) max else this

    private suspend fun executeCleanupDuplicatePlaylists() = withContext(Dispatchers.IO) {
        try {
            val allPlaylists = database.playlistsByNameAsc().first()
            val browseIdGroups = allPlaylists
                .filter { it.playlist.browseId != null }
                .groupBy { it.playlist.browseId }

            val duplicates = browseIdGroups.values.flatMap { group ->
                if (group.size <= 1) emptyList()
                else {
                    val toKeep = group.maxByOrNull { it.songCount } ?: group.first()
                    group.filter { it.id != toKeep.id }
                }
            }
            if (duplicates.isNotEmpty()) {
                database.withTransaction {
                    duplicates.forEach { dup ->
                        clearPlaylist(dup.id)
                        deleteImportedPlaylist(dup.id)
                        delete(dup.playlist)
                    }
                }
                Timber.d("Cleaned up ${duplicates.size} duplicate synced playlists")
            }
        } catch (e: Exception) {
            Timber.e(e, "Error cleaning up duplicate playlists")
        }
    }

    private suspend fun executeClearAllSyncedContent() = withContext(Dispatchers.IO) {
        updateState { copy(overallStatus = SyncStatus.Syncing, currentOperation = "Clearing synced content") }

        try {
            database.withTransaction {
                database.likedSongsByNameAsc().first().forEach {
                    update(it.song.copy(liked = false, likedDate = null))
                }
                database.songsByNameAsc().first().forEach {
                    if (it.song.inLibrary != null && !it.song.isLocal) {
                        update(it.song.copy(inLibrary = null))
                    }
                }
                database.albumsLikedByNameAsc().first().forEach {
                    update(it.album.copy(bookmarkedAt = null))
                }
                database.artistsBookmarkedByNameAsc().first().forEach {
                    update(it.artist.copy(bookmarkedAt = null))
                }
                database.playlistsByNameAsc().first().forEach {
                    if (it.playlist.browseId != null) {
                        clearPlaylist(it.playlist.id)
                        deleteImportedPlaylist(it.playlist.id)
                        delete(it.playlist)
                    }
                }
                database.uploadedSongsByNameAsc().first().forEach {
                    update(it.song.copy(isUploaded = false))
                }
                database.albumsUploadedByCreateDateAsc().first().forEach {
                    update(it.album.copy(isUploaded = false))
                }
            }

            PendingYouTubePlaylists.clear(context)
            lastSectionSyncAt.clear()
            updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "") }
        } catch (e: Exception) {
            Timber.e(e, "clearAllSyncedContent: Error during cleanup")
            updateState { copy(overallStatus = SyncStatus.Error(e.message ?: "Unknown error"), currentOperation = "") }
        }
    }

    fun cancelAllSyncs() {
        processingJob?.cancel()
        queuedOps.clear()
        startProcessingQueue()
        updateState { SyncState(lastSyncedAtSec = lastSyncedAtSec) }
    }
}
