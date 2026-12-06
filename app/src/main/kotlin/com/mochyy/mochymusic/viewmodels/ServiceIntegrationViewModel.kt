package com.mochyy.mochymusic.viewmodels

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.LinkImportException
import com.mochyy.mochymusic.importer.LinkImporter
import com.mochyy.mochymusic.importer.ParsedImport
import com.mochyy.mochymusic.importer.PlaylistAuthor
import com.mochyy.mochymusic.importer.PlaylistOrigin
import com.mochyy.mochymusic.importer.account.AccountService
import com.mochyy.mochymusic.importer.toImportedTrack
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationProfile
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.applemusic.AppleMusicModule
import com.mochyy.mochymusic.module.spotify.SpotifyModule
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.settings.importsync.clearWebSession
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

enum class IntegrationTab {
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
    val accountState: AccountState = AccountState.SignedOut,
    val profile: IntegrationProfile? = null,
    val verifying: Boolean = false,
    val selectedTab: IntegrationTab = IntegrationTab.Playlists,
    val playlists: List<IntegrationPlaylist> = emptyList(),
    val albums: List<IntegrationAlbum> = emptyList(),
    val history: List<IntegrationHistoryEntry> = emptyList(),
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
)

@HiltViewModel
class ServiceIntegrationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val registry: ModuleRegistry,
    private val modules: SourceModules,
) : ViewModel() {

    private val _state = MutableStateFlow(ServiceIntegrationUiState())
    val state: StateFlow<ServiceIntegrationUiState> = _state.asStateFlow()

    private var boundServiceId: String? = null
    private var entriesJob: Job? = null
    private var tabJob: Job? = null
    private var previewJob: Job? = null
    private var linkJob: Job? = null
    private var importJob: Job? = null

    fun bind(serviceId: String) {
        if (boundServiceId == serviceId) {
            refreshAccountSnapshot()
            return
        }
        boundServiceId = serviceId
        tabJob?.cancel()
        previewJob?.cancel()
        linkJob?.cancel()
        importJob?.cancel()
        entriesJob?.cancel()

        val mod = module(serviceId)
        _state.value = ServiceIntegrationUiState(
            serviceId = serviceId,
            serviceName = mod?.info?.name ?: serviceId,
            accountState = mod?.accountState() ?: AccountState.SignedOut,
            profile = mod?.profile(),
        )

        entriesJob = viewModelScope.launch {
            modules.entries.collect {
                val prevSignedIn = _state.value.accountState is AccountState.SignedIn
                val current = module(serviceId)
                val acct = current?.accountState() ?: AccountState.SignedOut
                val prof = current?.profile()
                _state.update {
                    it.copy(
                        serviceName = current?.info?.name ?: it.serviceName,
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
        val mod = module(id) ?: return
        val acct = mod.accountState()
        val wasSignedIn = _state.value.accountState is AccountState.SignedIn
        _state.update {
            it.copy(
                serviceName = mod.info.name,
                accountState = acct,
                profile = mod.profile(),
            )
        }
        if (acct is AccountState.SignedIn && (!wasSignedIn || !isCurrentTabLoaded())) {
            loadActiveTab(force = false)
        }
    }

    fun onSignedInComplete() {
        modules.refresh()
        if (boundServiceId == SpotifyModule.Id) {
            CanvasBackend.warmUp()
        }
        refreshAccountSnapshot()
        loadActiveTab(force = true)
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
        previewJob?.cancel()
        module(id)?.signOut()
        modules.setEnabled(id, false)
        when (id) {
            AppleMusicModule.Id -> clearWebSession(AccountService.APPLE_MUSIC.webOrigins)
            SpotifyModule.Id -> {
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
        if (_state.value.accountState is AccountState.SignedIn && !isTabLoaded(tab)) {
            loadActiveTab(force = false)
        }
    }

    fun refreshActiveTab() {
        if (_state.value.accountState !is AccountState.SignedIn) return
        loadActiveTab(force = true)
    }

    private fun isCurrentTabLoaded(): Boolean = isTabLoaded(_state.value.selectedTab)

    private fun isTabLoaded(tab: IntegrationTab): Boolean = when (tab) {
        IntegrationTab.Playlists -> _state.value.playlistsLoaded
        IntegrationTab.Albums -> _state.value.albumsLoaded
        IntegrationTab.History -> _state.value.historyLoaded
    }

    private fun loadActiveTab(force: Boolean) {
        val id = boundServiceId ?: return
        val mod = module(id) ?: return
        val tab = _state.value.selectedTab
        if (!force && isTabLoaded(tab)) return

        tabJob?.cancel()
        _state.update { it.copy(loadingTab = true, tabError = null) }
        tabJob = viewModelScope.launch {
            try {
                when (tab) {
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
                        val list = withContext(Dispatchers.IO) { mod.listeningHistory(limit = 50) }
                        _state.update {
                            it.copy(
                                history = list,
                                historyLoaded = true,
                                loadingTab = false,
                                profile = mod.profile() ?: it.profile,
                                accountState = mod.accountState(),
                            )
                        }
                    }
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
        val entries = _state.value.history
        if (entries.isEmpty()) return
        val name = "${_state.value.serviceName} Recent History"
        val tracks = entries.map { it.track.toImportedTrack() }
        val cover = entries.firstNotNullOfOrNull { it.track.artworkUrl }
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

    private fun clearLoadedCollections() {
        _state.update {
            it.copy(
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
        AppleMusicModule.Id -> ImportSource.APPLE_MUSIC
        SpotifyModule.Id -> ImportSource.SPOTIFY
        else -> null
    }

    override fun onCleared() {
        super.onCleared()
        tabJob?.cancel()
        previewJob?.cancel()
        linkJob?.cancel()
        importJob?.cancel()
        entriesJob?.cancel()
    }
}
