// runtime routers for cover, canvas, and extended metadata providers supplied by installed .mochypck packs; empty by default in offline byos mode

package com.mochyy.mochymusic.backend

import com.mochyy.mochymusic.module.CanvasModule
import com.mochyy.mochymusic.module.CoverModule
import com.mochyy.mochymusic.module.ExtendedMetadataModule
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.ArtistEditorial
import com.mochyy.mochymusic.module.catalog.CanvasArtwork
import com.mochyy.mochymusic.module.catalog.CoverCandidate
import com.mochyy.mochymusic.module.catalog.SongDetailBundle
import com.mochyy.mochymusic.utils.OfflineMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** routes track cover search and artist profile image lookups exclusively to active CoverModule providers */
object CoverBackend {
    @Volatile
    var providers: List<CoverModule> = emptyList()
        private set

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    fun setProviders(list: List<CoverModule>) {
        providers = list
        _isAvailable.value = list.isNotEmpty()
    }

    suspend fun searchCovers(track: TrackQuery): List<CoverCandidate> = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty()) return@withContext emptyList()
        providers.flatMap { provider ->
            runCatching {
                withTimeoutOrNull(12_000L) { provider.searchCovers(track) }.orEmpty()
            }.onFailure {
                if (it is CancellationException) throw it
                Timber.tag("CoverBackend").w(it, "Cover provider %s failed", provider.info.id)
            }.getOrDefault(emptyList())
        }.distinctBy { it.url }
    }

    suspend fun resolveArtistImage(artistName: String, artistId: String? = null): String? = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty() || artistName.isBlank()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(10_000L) { provider.resolveArtistImage(artistName, artistId) }
            }.onFailure {
                if (it is CancellationException) throw it
                Timber.tag("CoverBackend").w(it, "Artist image provider %s failed", provider.info.id)
            }.getOrNull()
            if (!found.isNullOrBlank()) return@withContext found
        }
        null
    }
}

/** routes animated track canvases, artist backgrounds, and artist videos exclusively to active CanvasModule providers */
object CanvasBackend {
    @Volatile
    var providers: List<CanvasModule> = emptyList()
        private set

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val editorialCache = LinkedHashMap<String, ArtistEditorial>(64, 0.75f, true)

    fun setProviders(list: List<CanvasModule>) {
        providers = list
        _isAvailable.value = list.isNotEmpty()
    }

    suspend fun canvasForTrack(
        track: TrackQuery,
        preferredOrder: List<String> = emptyList(),
        allowSpotify: Boolean = false,
        storefront: String = "us",
    ): CanvasArtwork? = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(12_000L) { provider.canvasForTrack(track, preferredOrder, allowSpotify, storefront) }
            }.onFailure {
                if (it is CancellationException) throw it
                Timber.tag("CanvasBackend").w(it, "Canvas provider %s failed", provider.info.id)
            }.getOrNull()
            if (found != null && !found.preferredAnimationUrl.isNullOrBlank()) return@withContext found
        }
        null
    }

    @Synchronized
    fun cachedEditorial(artistName: String): ArtistEditorial? = editorialCache[artistName.trim().lowercase()]

    suspend fun artistEditorial(artistName: String): ArtistEditorial? = withContext(Dispatchers.IO) {
        val key = artistName.trim().lowercase()
        if (key.isEmpty()) return@withContext null
        cachedEditorial(key)?.let { return@withContext it }
        if (OfflineMode.isOn || providers.isEmpty()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(12_000L) { provider.artistEditorial(artistName) }
            }.onFailure {
                if (it is CancellationException) throw it
                Timber.tag("CanvasBackend").w(it, "Artist editorial provider %s failed", provider.info.id)
            }.getOrNull()
            if (found != null) {
                synchronized(this@CanvasBackend) {
                    editorialCache[key] = found
                    if (editorialCache.size > 64) editorialCache.remove(editorialCache.keys.first())
                }
                return@withContext found
            }
        }
        null
    }

    suspend fun artistVideoCanvas(track: TrackQuery): CanvasArtwork? = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(10_000L) { provider.artistVideoCanvas(track) }
            }.onFailure {
                if (it is CancellationException) throw it
            }.getOrNull()
            if (found != null) return@withContext found
        }
        null
    }

    fun warmUp() {
        providers.forEach { runCatching { it.warmUpCanvas() } }
    }

    fun forgetSession() {
        providers.forEach { runCatching { it.forgetCanvasSession() } }
    }

    fun hasSpotifySession(): Boolean = providers.any { runCatching { it.hasSpotifyCanvasSession() }.getOrDefault(false) }

    fun trimMemory() {
        synchronized(this) { editorialCache.clear() }
        providers.forEach { runCatching { it.trimCanvasMemory() } }
    }
}

/** routes multi-source song facts, album descriptions, and artist genres exclusively to installed ExtendedMetadataModule providers */
object ExtendedMetadataBackend {
    @Volatile
    var providers: List<ExtendedMetadataModule> = emptyList()
        private set

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    fun setProviders(list: List<ExtendedMetadataModule>) {
        providers = list
        _isAvailable.value = list.isNotEmpty()
    }

    suspend fun songDetailBundle(track: TrackQuery): SongDetailBundle? = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(15_000L) { provider.songDetailBundle(track) }
            }.onFailure {
                if (it is CancellationException) throw it
                Timber.tag("ExtendedMetadata").w(it, "Metadata provider %s failed", provider.info.id)
            }.getOrNull()
            if (found != null && (found.sources.isNotEmpty() || !found.description.isNullOrBlank())) return@withContext found
        }
        null
    }

    suspend fun albumAbout(albumTitle: String, artistName: String?): String? = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty() || albumTitle.isBlank()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(12_000L) { provider.albumAbout(albumTitle, artistName) }
            }.onFailure {
                if (it is CancellationException) throw it
            }.getOrNull()
            if (!found.isNullOrBlank()) return@withContext found
        }
        null
    }

    suspend fun artistGenre(artistName: String): String? = withContext(Dispatchers.IO) {
        if (OfflineMode.isOn || providers.isEmpty() || artistName.isBlank()) return@withContext null
        for (provider in providers) {
            val found = runCatching {
                withTimeoutOrNull(8_000L) { provider.artistGenre(artistName) }
            }.onFailure {
                if (it is CancellationException) throw it
            }.getOrNull()
            if (!found.isNullOrBlank()) return@withContext found
        }
        null
    }
}
