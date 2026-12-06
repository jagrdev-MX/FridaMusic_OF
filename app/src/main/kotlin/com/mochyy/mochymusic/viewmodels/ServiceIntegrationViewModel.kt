package com.mochyy.mochymusic.viewmodels

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.LinkImportException
import com.mochyy.mochymusic.importer.LinkImporter
import com.mochyy.mochymusic.importer.ParsedImport
import com.mochyy.mochymusic.importer.PlaylistAuthor
import com.mochyy.mochymusic.importer.PlaylistOrigin
import com.mochyy.mochymusic.importer.ServiceHistoryArchive
import com.mochyy.mochymusic.importer.ServiceSyncEngine
import com.mochyy.mochymusic.importer.ServiceSyncStatus
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.importer.toImportedTrack
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationProfile
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTopStats
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.settings.importsync.clearWebSession
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

enum class IntegrationTab {
    ForYou,
    Search,
    Playlists,
    Albums,
    History,
}

data class CollectionPreview(
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val shareUrl: String?,
    val loading: Boolean = true,
    val tracks: List<IntegrationTrack> = emptyList(),
    val error: String? = null,
    val playlist: IntegrationPlaylist? = null,
    val album: IntegrationAlbum? = null,
)

data class ServiceIntegrationUiState(
    val serviceId: String = "",
    val serviceName: String = "",
    val installed: Boolean = false,
    val supportsTopStats: Boolean = false,
    val supportsRadio: Boolean = false,
    val supportsWriteLikes: Boolean = false,
    val accountState: AccountState = AccountState.SignedOut,
    val profile: IntegrationProfile? = null,
    val verifying: Boolean = false,
    val syncStatus: ServiceSyncStatus = ServiceSyncStatus(),
    val selectedTab: IntegrationTab = IntegrationTab.ForYou,
    val shelves: List<IntegrationShelf> = emptyList(),
    val forYouLoaded: Boolean = false,
    val topStats: IntegrationTopStats? = null,
    val topStatsRange: String = "short_term",
    val loadingTopStats: Boolean = false,
    val searchQuery: String = "",
    val searchResult: IntegrationSearchResult? = null,
    val searching: Boolean = false,
    val playlists: List<IntegrationPlaylist> = emptyList(),
    val albums: List<IntegrationAlbum> = emptyList(),
    val history: List<IntegrationHistoryEntry> = emptyList(),
    val archivedHistory: List<ServiceHistoryArchive.ArchivedEntry> = emptyList(),
    val playlistsLoaded: Boolean = false,
    val albumsLoaded: Boolean = false,
    val historyLoaded: Boolean = false,
    val loadingTab: Boolean = false,
    val tabError: String? = null,
    val linkInput: String = "",
    val linkResolving: Boolean = false,
    val linkError: String? = null,
    val preview: CollectionPreview? = null,
    val preparingImport: Boolean = false,
    val busyTrackKey: String? = null,
)

@HiltViewModel
class ServiceIntegrationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val registry: ModuleRegistry,
    private val modules: SourceModules,
    private val serviceSyncEngine: ServiceSyncEngine,
) : ViewModel() {

    private val _state = MutableStateFlow(ServiceIntegrationUiState())
    val state: StateFlow<ServiceIntegrationUiState> = _state.asStateFlow()

    private var boundServiceId: String? = null
    private var entriesJob: Job? = null
    private var syncStatusJob: Job? = null
    private var tabJob: Job? = null
    private var topStatsJob: Job? = null
    private var searchJob: Job? = null
    private var previewJob: Job? = null
    private var linkJob: Job? = null
    private var importJob: Job? = null

    fun bind(serviceId: String) {
        if (boundServiceId == serviceId) {
            refreshAccountSnapshot()
            refreshArchivedHistory(serviceId)
            return
        }
        boundServiceId = serviceId
        tabJob?.cancel()
        topStatsJob?.cancel()
        searchJob?.cancel()
        previewJob?.cancel()
        linkJob?.cancel()
        importJob?.cancel()
        entriesJob?.cancel()
        syncStatusJob?.cancel()

        val mod = module(serviceId)
        val caps = mod?.integrationCapabilities.orEmpty()
        _state.value = ServiceIntegrationUiState(
            serviceId = serviceId,
            serviceName = mod?.info?.name ?: serviceId,
            installed = mod != null,
            supportsTopStats = IntegrationCapability.TopStats in caps,
            supportsRadio = IntegrationCapability.Radio in caps,
            supportsWriteLikes = IntegrationCapability.WriteLibrary in caps,
            accountState = mod?.accountState() ?: AccountState.SignedOut,
            profile = mod?.profile(),
            syncStatus = serviceSyncEngine.status.value[serviceId] ?: ServiceSyncStatus(),
        )

        serviceSyncEngine.refreshMeta(serviceId)
        refreshArchivedHistory(serviceId)

        syncStatusJob = viewModelScope.launch {
            serviceSyncEngine.status.collect { map ->
                val status = map[serviceId] ?: ServiceSyncStatus()
                val prevCount = _state.value.syncStatus.archivedHistoryCount
                _state.update { it.copy(syncStatus = status) }
                if (status.archivedHistoryCount != prevCount || !status.running) {
                    refreshArchivedHistory(serviceId)
                }
            }
        }

        entriesJob = viewModelScope.launch {
            modules.entries.collect {
                val prevSignedIn = _state.value.accountState is AccountState.SignedIn
                val current = module(serviceId)
                val currentCaps = current?.integrationCapabilities.orEmpty()
                val acct = current?.accountState() ?: AccountState.SignedOut
                val prof = current?.profile()
                _state.update {
                    it.copy(
                        serviceName = current?.info?.name ?: it.serviceName,
                        installed = current != null,
                        supportsTopStats = IntegrationCapability.TopStats in currentCaps,
                        supportsRadio = IntegrationCapability.Radio in currentCaps,
                        supportsWriteLikes = IntegrationCapability.WriteLibrary in currentCaps,
                        accountState = acct,
                        profile = prof,
                    )
                }
                if (acct is AccountState.SignedIn && !prevSignedIn) {
                    loadActiveTab(force = true)
                } else if (acct !is AccountState.SignedIn && prevSignedIn) {
                    clearLoadedCollections()
                }
            }
        }

        if (mod?.accountState() is AccountState.SignedIn) {
            loadActiveTab(force = false)
        }
    }

    fun module(serviceId: String = _state.value.serviceId): ServiceIntegrationModule? =
        ServiceIntegrationBackend.module(serviceId)
            ?: (registry.module(serviceId) as? ServiceIntegrationModule)

    fun refreshAccountSnapshot() {
        val id = boundServiceId ?: return
        val mod = module(id)
        val caps = mod?.integrationCapabilities.orEmpty()
        val acct = mod?.accountState() ?: AccountState.SignedOut
        val wasSignedIn = _state.value.accountState is AccountState.SignedIn
        _state.update {
            it.copy(
                serviceName = mod?.info?.name ?: it.serviceName,
                installed = mod != null,
                supportsTopStats = IntegrationCapability.TopStats in caps,
                supportsRadio = IntegrationCapability.Radio in caps,
                supportsWriteLikes = IntegrationCapability.WriteLibrary in caps,
                accountState = acct,
                profile = mod?.profile(),
            )
        }
        if (acct is AccountState.SignedIn && (!wasSignedIn || !isCurrentTabLoaded())) {
            loadActiveTab(force = false)
        }
    }

    fun onSignedInComplete() {
        modules.refresh()
        val id = boundServiceId
        if (id == ServiceIds.SPOTIFY) {
            CanvasBackend.warmUp()
        }
        refreshAccountSnapshot()
        if (id != null) {
            serviceSyncEngine.syncConnectedInBackground()
        }
        loadActiveTab(force = true)
    }

    fun syncNow() {
        val id = boundServiceId ?: return
        serviceSyncEngine.syncNow(id)
    }

    fun syncHistoryNow() {
        val id = boundServiceId ?: return
        serviceSyncEngine.syncHistoryNow(id)
    }

    fun verifyAccount() {
        val id = boundServiceId ?: return
        val mod = module(id) ?: return
        if (_state.value.verifying) return
        _state.update { it.copy(verifying = true, tabError = null) }
        viewModelScope.launch {
            val verified = withContext(Dispatchers.IO) {
                runCatching { mod.verifyAccount() }.getOrElse { mod.accountState() }
            }
            modules.refresh()
            _state.update {
                it.copy(
                    verifying = false,
                    accountState = verified,
                    profile = mod.profile(),
                )
            }
            if (verified is AccountState.SignedIn) {
                loadActiveTab(force = true)
            }
        }
    }

    fun signOut() {
        val id = boundServiceId ?: return
        tabJob?.cancel()
        topStatsJob?.cancel()
        searchJob?.cancel()
        previewJob?.cancel()
        module(id)?.signOut()
        modules.setEnabled(id, false)
        when (id) {
            ServiceIds.APPLE_MUSIC -> clearWebSession(AccountService.APPLE_MUSIC.webOrigins)
            ServiceIds.SPOTIFY -> {
                clearWebSession(AccountService.SPOTIFY.webOrigins)
                CanvasBackend.forgetSession()
            }
        }
        ServiceIntegrationBackend.trimMemory()
        clearLoadedCollections()
        _state.update {
            it.copy(
                accountState = AccountState.SignedOut,
                profile = null,
                preview = null,
            )
        }
    }

    fun selectTab(tab: IntegrationTab) {
        if (_state.value.selectedTab == tab) return
        _state.update { it.copy(selectedTab = tab, tabError = null) }
        if (tab == IntegrationTab.Search) return
        if (_state.value.accountState is AccountState.SignedIn && !isTabLoaded(tab)) {
            loadActiveTab(force = false)
        }
    }

    fun refreshActiveTab() {
        if (_state.value.accountState !is AccountState.SignedIn) return
        if (_state.value.selectedTab == IntegrationTab.Search) {
            runSearch()
            return
        }
        loadActiveTab(force = true)
    }

    private fun isCurrentTabLoaded(): Boolean = isTabLoaded(_state.value.selectedTab)

    private fun isTabLoaded(tab: IntegrationTab): Boolean = when (tab) {
        IntegrationTab.ForYou -> _state.value.forYouLoaded
        IntegrationTab.Search -> true
        IntegrationTab.Playlists -> _state.value.playlistsLoaded
        IntegrationTab.Albums -> _state.value.albumsLoaded
        IntegrationTab.History -> _state.value.historyLoaded
    }

    private fun refreshArchivedHistory(serviceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val archive = ServiceHistoryArchive.read(context, serviceId)
            _state.update { it.copy(archivedHistory = archive) }
        }
    }

    private fun loadActiveTab(force: Boolean) {
        val id = boundServiceId ?: return
        val mod = module(id) ?: return
        val tab = _state.value.selectedTab
        if (tab == IntegrationTab.Search) return
        if (!force && isTabLoaded(tab)) return

        tabJob?.cancel()
        _state.update { it.copy(loadingTab = true, tabError = null) }
        tabJob = viewModelScope.launch {
            try {
                when (tab) {
                    IntegrationTab.ForYou -> {
                        val (shelves, stats) = withContext(Dispatchers.IO) {
                            coroutineScope {
                                val s = async { mod.personalizedShelves() }
                                val t = async {
                                    if (IntegrationCapability.TopStats in mod.integrationCapabilities) {
                                        runCatching { mod.topStats(_state.value.topStatsRange, 10) }.getOrNull()
                                    } else {
                                        null
                                    }
                                }
                                s.await() to t.await()
                            }
                        }
                        _state.update {
                            it.copy(
                                shelves = shelves,
                                topStats = stats ?: it.topStats,
                                forYouLoaded = true,
                                loadingTab = false,
                                profile = mod.profile() ?: it.profile,
                                accountState = mod.accountState(),
                            )
                        }
                    }

                    IntegrationTab.Playlists -> {
                        val list = withContext(Dispatchers.IO) { mod.playlists(limit = 200) }
                        _state.update {
                            it.copy(
                                playlists = list,
                                playlistsLoaded = true,
                                loadingTab = false,
                                profile = mod.profile() ?: it.profile,
                                accountState = mod.accountState(),
                            )
                        }
                    }

                    IntegrationTab.Albums -> {
                        val list = withContext(Dispatchers.IO) { mod.savedAlbums(limit = 200) }
                        _state.update {
                            it.copy(
                                albums = list,
                                albumsLoaded = true,
                                loadingTab = false,
                                profile = mod.profile() ?: it.profile,
                                accountState = mod.accountState(),
                            )
                        }
                    }

                    IntegrationTab.History -> {
                        val (list, archive) = withContext(Dispatchers.IO) {
                            val remote = mod.listeningHistory(limit = 50)
                            if (remote.isNotEmpty()) {
                                ServiceHistoryArchive.mergeRemote(context, id, remote)
                            }
                            remote to ServiceHistoryArchive.read(context, id)
                        }
                        serviceSyncEngine.refreshMeta(id)
                        _state.update {
                            it.copy(
                                history = list,
                                archivedHistory = archive,
                                historyLoaded = true,
                                loadingTab = false,
                                profile = mod.profile() ?: it.profile,
                                accountState = mod.accountState(),
                            )
                        }
                    }

                    IntegrationTab.Search -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Failed loading %s for %s", tab, id)
                _state.update {
                    it.copy(
                        loadingTab = false,
                        tabError = e.message ?: "Couldn't load from ${mod.info.name}.",
                        accountState = mod.accountState(),
                    )
                }
            }
        }
    }

    // ---- Spotify Top Stats & Direct Search ----

    fun selectTopStatsRange(range: String) {
        if (_state.value.topStatsRange == range && _state.value.topStats != null) return
        val mod = module() ?: return
        _state.update { it.copy(topStatsRange = range, loadingTopStats = true) }
        topStatsJob?.cancel()
        topStatsJob = viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                runCatching { mod.topStats(range, 10) }.getOrNull()
            }
            _state.update { it.copy(topStats = stats ?: it.topStats, loadingTopStats = false) }
        }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun runSearch() {
        val q = _state.value.searchQuery.trim()
        val mod = module() ?: return
        if (q.isBlank()) return
        searchJob?.cancel()
        _state.update { it.copy(searching = true, tabError = null) }
        searchJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { mod.search(q, limit = 20) }
                _state.update { it.copy(searchResult = result, searching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Search failed for %s", _state.value.serviceId)
                _state.update { it.copy(searching = false, tabError = e.message ?: "Search failed.") }
            }
        }
    }

    // ---- Direct Playback, Smart Radio & Two-Way Like ----

    fun playTrack(track: IntegrationTrack, playerConnection: PlayerConnection?) {
        if (playerConnection == null) return
        val source = importSourceFor(_state.value.serviceId) ?: ImportSource.OTHER
        val key = trackBusyKey(track)
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busyTrackKey = key) }
            try {
                val matcher = TrackMatcher(ImportMatches.get(context), source)
                val matched = matcher.match(track.toImportedTrack())
                matcher.flush()
                if (matched != null) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(YouTubeQueue.radio(matched.toMediaMetadata()))
                    }
                } else {
                    TopToaster.show(text = "Couldn't match \"${track.title}\" for playback", thumbnail = track.artworkUrl)
                }
            } finally {
                _state.update { if (it.busyTrackKey == key) it.copy(busyTrackKey = null) else it }
            }
        }
    }

    fun startSmartRadio(seed: IntegrationTrack, playerConnection: PlayerConnection?) {
        if (playerConnection == null) return
        val mod = module() ?: return
        val source = importSourceFor(_state.value.serviceId) ?: ImportSource.OTHER
        val key = trackBusyKey(seed)
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busyTrackKey = key) }
            try {
                val recs = runCatching {
                    mod.recommendations(seedTracks = listOfNotNull(seed.id), limit = 16)
                }.getOrDefault(emptyList())
                val tracks = (listOf(seed) + recs).distinctBy { it.id ?: "${it.title}|${it.artist}" }
                val matcher = TrackMatcher(ImportMatches.get(context), source)
                val gate = Semaphore(4)
                val items = coroutineScope {
                    tracks.take(15).map { t ->
                        async { gate.withPermit { runCatching { matcher.match(t.toImportedTrack()) }.getOrNull() } }
                    }.awaitAll().filterNotNull().distinctBy { it.id }
                }
                matcher.flush()
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${seed.title} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show(text = "Started ${mod.info.name} Radio (${items.size} songs)", thumbnail = seed.artworkUrl)
                } else {
                    TopToaster.show(text = "Couldn't start radio for \"${seed.title}\"", thumbnail = seed.artworkUrl)
                }
            } finally {
                _state.update { if (it.busyTrackKey == key) it.copy(busyTrackKey = null) else it }
            }
        }
    }

    fun startArtistRadio(artist: IntegrationArtist, playerConnection: PlayerConnection?) {
        if (playerConnection == null) return
        val mod = module() ?: return
        val source = importSourceFor(_state.value.serviceId) ?: ImportSource.OTHER
        val key = "artist:${artist.id}"
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busyTrackKey = key) }
            try {
                val recs = runCatching {
                    mod.recommendations(seedArtists = listOf(artist.id), limit = 16)
                }.getOrDefault(emptyList())
                val matcher = TrackMatcher(ImportMatches.get(context), source)
                val gate = Semaphore(4)
                val items = coroutineScope {
                    recs.take(15).map { t ->
                        async { gate.withPermit { runCatching { matcher.match(t.toImportedTrack()) }.getOrNull() } }
                    }.awaitAll().filterNotNull().distinctBy { it.id }
                }
                matcher.flush()
                if (items.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = "${artist.name} Radio",
                                items = items.map { it.toMediaItem() },
                            ),
                        )
                    }
                    TopToaster.show(text = "Started ${artist.name} Radio", thumbnail = artist.artworkUrl)
                } else {
                    TopToaster.show(text = "Couldn't start radio for ${artist.name}", thumbnail = artist.artworkUrl)
                }
            } finally {
                _state.update { if (it.busyTrackKey == key) it.copy(busyTrackKey = null) else it }
            }
        }
    }

    fun saveTrackToService(track: IntegrationTrack) {
        val mod = module() ?: return
        val trackId = track.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching { mod.setTrackLiked(trackId, true) }.getOrDefault(false)
            TopToaster.show(
                text = if (ok) "Saved \"${track.title}\" to ${mod.info.name}" else "Couldn't save track to ${mod.info.name}",
                thumbnail = track.artworkUrl,
            )
        }
    }

    // ---- collection inspection ----

    fun openPlaylist(playlist: IntegrationPlaylist) {
        val mod = module() ?: return
        previewJob?.cancel()
        _state.update {
            it.copy(
                preview = CollectionPreview(
                    title = playlist.name,
                    subtitle = listOfNotNull(
                        playlist.ownerName?.let { o -> "by $o" },
                        playlist.trackCount?.let { c -> "$c songs" },
                    ).joinToString(" · ").ifBlank { playlist.description },
                    artworkUrl = playlist.artworkUrl,
                    shareUrl = playlist.shareUrl,
                    loading = true,
                    playlist = playlist,
                ),
            )
        }
        previewJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { mod.playlistTracks(playlist) }
                _state.update { s ->
                    val current = s.preview ?: return@update s
                    s.copy(preview = current.copy(loading = false, tracks = tracks))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Failed reading playlist %s", playlist.id)
                _state.update { s ->
                    val current = s.preview ?: return@update s
                    s.copy(preview = current.copy(loading = false, error = e.message ?: "Couldn't read tracks."))
                }
            }
        }
    }

    fun openAlbum(album: IntegrationAlbum) {
        val mod = module() ?: return
        previewJob?.cancel()
        _state.update {
            it.copy(
                preview = CollectionPreview(
                    title = album.name,
                    subtitle = listOfNotNull(
                        album.artist.takeIf { a -> a.isNotBlank() },
                        album.releaseYear,
                        album.trackCount?.let { c -> "$c songs" },
                    ).joinToString(" · ").ifBlank { null },
                    artworkUrl = album.artworkUrl,
                    shareUrl = album.shareUrl,
                    loading = true,
                    album = album,
                ),
            )
        }
        previewJob = viewModelScope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { mod.albumTracks(album) }
                _state.update { s ->
                    val current = s.preview ?: return@update s
                    s.copy(preview = current.copy(loading = false, tracks = tracks))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Failed reading album %s", album.id)
                _state.update { s ->
                    val current = s.preview ?: return@update s
                    s.copy(preview = current.copy(loading = false, error = e.message ?: "Couldn't read tracks."))
                }
            }
        }
    }

    fun closePreview() {
        previewJob?.cancel()
        _state.update { it.copy(preview = null) }
    }

    // ---- 1-tap import & link resolve ----

    fun importPlaylist(
        playlist: IntegrationPlaylist,
        preloadedTracks: List<IntegrationTrack>? = null,
        onReady: (ParsedImport, String) -> Unit,
    ) {
        val mod = module() ?: return
        val provider = importSourceFor(mod.info.id)
        importJob?.cancel()
        _state.update { it.copy(preparingImport = true) }
        importJob = viewModelScope.launch {
            try {
                val rawTracks = preloadedTracks?.takeIf { it.isNotEmpty() }
                    ?: withContext(Dispatchers.IO) { mod.playlistTracks(playlist) }
                val tracks = rawTracks.map { it.toImportedTrack() }
                if (tracks.isEmpty()) {
                    TopToaster.show(text = context.getString(R.string.svc_integration_no_tracks), iconRes = R.drawable.error)
                    return@launch
                }
                val parsed = when {
                    playlist.isLiked -> ParsedImport(
                        likedSongs = tracks,
                        playlists = emptyMap(),
                        provider = provider,
                    )

                    playlist.isLibrary -> ParsedImport(
                        likedSongs = emptyList(),
                        librarySongs = tracks,
                        playlists = emptyMap(),
                        provider = provider,
                    )

                    else -> ParsedImport(
                        likedSongs = emptyList(),
                        playlists = mapOf(playlist.name to tracks),
                        provider = provider,
                        playlistCovers = playlist.artworkUrl?.let { mapOf(playlist.name to it) }.orEmpty(),
                        playlistOrigins = mapOf(
                            playlist.name to PlaylistOrigin(
                                remoteId = playlist.id,
                                remoteUrl = playlist.shareUrl,
                                author = playlist.ownerName?.let { PlaylistAuthor(it, profileUrl = playlist.ownerUrl) },
                            ),
                        ),
                    )
                }
                onReady(parsed, mod.info.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Playlist import preparation failed")
                TopToaster.show(text = e.message ?: "Couldn't read playlist.", iconRes = R.drawable.error)
            } finally {
                _state.update { it.copy(preparingImport = false) }
            }
        }
    }

    fun importAlbum(
        album: IntegrationAlbum,
        preloadedTracks: List<IntegrationTrack>? = null,
        onReady: (ParsedImport, String) -> Unit,
    ) {
        val mod = module() ?: return
        val provider = importSourceFor(mod.info.id)
        importJob?.cancel()
        _state.update { it.copy(preparingImport = true) }
        importJob = viewModelScope.launch {
            try {
                val rawTracks = preloadedTracks?.takeIf { it.isNotEmpty() }
                    ?: withContext(Dispatchers.IO) { mod.albumTracks(album) }
                val tracks = rawTracks.map { it.toImportedTrack() }
                if (tracks.isEmpty()) {
                    TopToaster.show(text = context.getString(R.string.svc_integration_no_tracks), iconRes = R.drawable.error)
                    return@launch
                }
                val title = if (album.artist.isNotBlank()) "${album.name} — ${album.artist}" else album.name
                val parsed = ParsedImport(
                    likedSongs = emptyList(),
                    playlists = mapOf(title to tracks),
                    provider = provider,
                    playlistCovers = album.artworkUrl?.let { mapOf(title to it) }.orEmpty(),
                    playlistOrigins = mapOf(
                        title to PlaylistOrigin(
                            remoteId = album.id,
                            remoteUrl = album.shareUrl,
                            author = album.artist.takeIf { it.isNotBlank() }?.let { PlaylistAuthor(it) },
                        ),
                    ),
                )
                onReady(parsed, mod.info.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Album import preparation failed")
                TopToaster.show(text = e.message ?: "Couldn't read album.", iconRes = R.drawable.error)
            } finally {
                _state.update { it.copy(preparingImport = false) }
            }
        }
    }

    fun importHistoryAsPlaylist(onReady: (ParsedImport, String) -> Unit) {
        val tracksFromArchive = _state.value.archivedHistory.take(100).map { it.track }
        val rawTracks = tracksFromArchive.ifEmpty { _state.value.history.map { it.track } }
        if (rawTracks.isEmpty()) return
        val name = "${_state.value.serviceName} All-Time History"
        val tracks = rawTracks.map { it.toImportedTrack() }
        val cover = rawTracks.firstNotNullOfOrNull { it.artworkUrl }
        val parsed = ParsedImport(
            likedSongs = emptyList(),
            playlists = mapOf(name to tracks),
            provider = importSourceFor(_state.value.serviceId),
            playlistCovers = cover?.let { mapOf(name to it) }.orEmpty(),
        )
        onReady(parsed, _state.value.serviceName)
    }

    fun updateLinkInput(value: String) {
        _state.update { it.copy(linkInput = value, linkError = null) }
    }

    fun resolveLinkInput(onReady: (ParsedImport, String) -> Unit) {
        val raw = _state.value.linkInput.trim()
        if (raw.isBlank()) return
        linkJob?.cancel()
        _state.update { it.copy(linkResolving = true, linkError = null) }
        linkJob = viewModelScope.launch {
            try {
                val source = LinkImporter.detect(raw)?.label ?: _state.value.serviceName
                val parsed = withContext(Dispatchers.IO) { LinkImporter.fetch(raw) }
                _state.update { it.copy(linkResolving = false, linkInput = "", linkError = null) }
                onReady(parsed, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LinkImportException) {
                _state.update { it.copy(linkResolving = false, linkError = e.message ?: "Couldn't read that link.") }
            } catch (e: Exception) {
                Timber.w(e, "Integration link import failed")
                _state.update { it.copy(linkResolving = false, linkError = "Couldn't read that link.") }
            }
        }
    }

    fun copyLink(url: String, label: String = _state.value.serviceName) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, url))
        TopToaster.show(text = context.getString(R.string.link_copied), iconRes = R.drawable.link)
    }

    fun trackBusyKey(track: IntegrationTrack): String = "${track.id ?: track.title}|${track.artist}"

    private fun clearLoadedCollections() {
        _state.update {
            it.copy(
                shelves = emptyList(),
                forYouLoaded = false,
                topStats = null,
                searchResult = null,
                playlists = emptyList(),
                albums = emptyList(),
                history = emptyList(),
                playlistsLoaded = false,
                albumsLoaded = false,
                historyLoaded = false,
                loadingTab = false,
                tabError = null,
            )
        }
    }

    private fun importSourceFor(serviceId: String): ImportSource? = when (serviceId) {
        ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
        ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
        else -> null
    }

    override fun onCleared() {
        super.onCleared()
        tabJob?.cancel()
        topStatsJob?.cancel()
        searchJob?.cancel()
        previewJob?.cancel()
        linkJob?.cancel()
        importJob?.cancel()
        entriesJob?.cancel()
        syncStatusJob?.cancel()
    }
}
