// source-agnostic catalog, stream, and sync router: zero built-in backends; delegates only to an active .mochypck catalog module

package com.mochyy.mochymusic.backend

import com.mochyy.mochymusic.module.CatalogModule
import com.mochyy.mochymusic.module.CatalogSessionConfig
import com.mochyy.mochymusic.module.catalog.AccountInfo
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.AlbumPage
import com.mochyy.mochymusic.module.catalog.ArtistItemsContinuationPage
import com.mochyy.mochymusic.module.catalog.ArtistItemsPage
import com.mochyy.mochymusic.module.catalog.ArtistPage
import com.mochyy.mochymusic.module.catalog.BackendAudioStream
import com.mochyy.mochymusic.module.catalog.BackendVideoStreams
import com.mochyy.mochymusic.module.catalog.ReplayMarker
import com.mochyy.mochymusic.module.catalog.BrowseEndpoint
import com.mochyy.mochymusic.module.catalog.BrowseResult
import com.mochyy.mochymusic.module.catalog.CaptionCue
import com.mochyy.mochymusic.module.catalog.CaptionTrackInfo
import com.mochyy.mochymusic.module.catalog.CatalogLocale
import com.mochyy.mochymusic.module.catalog.ChartsPage
import com.mochyy.mochymusic.module.catalog.ExplorePage
import com.mochyy.mochymusic.module.catalog.HistoryPage
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.IpVersion
import com.mochyy.mochymusic.module.catalog.LibraryContinuationPage
import com.mochyy.mochymusic.module.catalog.LibraryPage
import com.mochyy.mochymusic.module.catalog.MediaInfo
import com.mochyy.mochymusic.module.catalog.MoodAndGenres
import com.mochyy.mochymusic.module.catalog.NextResult
import com.mochyy.mochymusic.module.catalog.PlaylistContinuationPage
import com.mochyy.mochymusic.module.catalog.PlaylistPage
import com.mochyy.mochymusic.module.catalog.RelatedPage
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SearchResult
import com.mochyy.mochymusic.module.catalog.SearchSuggestions
import com.mochyy.mochymusic.module.catalog.SearchSummaryPage
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.StreamTrackingInfo
import com.mochyy.mochymusic.module.catalog.VideoCaptionsInfo
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.Proxy
import kotlin.random.Random

/** thrown when a caller asks for online catalog data while no catalog .mochypck is installed */
class NoBackendInstalledException(
    message: String = "No source pack (.fridapck) installed. FridaMusic is running in local offline mode.",
) : IOException(message)

/** thrown when a caller asks for network media while offline mode is active */
class OfflineModeException(
    message: String = "Offline mode is enabled",
) : IOException(message)

class NoPackAnswerException : IOException("No answer from source pack")

/** single runtime gateway for catalog, search, browse, radio, audio/video streams, and sync */
object CatalogBackend {

    @Volatile
    private var activeModule: CatalogModule? = null

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _activeProviderName = MutableStateFlow<String?>(null)
    val activeProviderName: StateFlow<String?> = _activeProviderName.asStateFlow()

    val activeModuleId: String?
        get() = activeModule?.info?.id

    @Volatile
    var locale: CatalogLocale = CatalogLocale("US", "en")
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var cookie: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var visitorData: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var dataSyncId: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var authUser: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var pageId: String? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var useLoginForBrowse: Boolean = false
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var offline: Boolean = false
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var ipVersion: IpVersion = IpVersion.AUTO
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var proxy: Proxy? = null

    @Volatile
    var proxyAuth: String? = null

    @Volatile
    var streamEngine: String = "innertubex"
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var accountIsPremium: Boolean? = null
        set(value) {
            field = value
            pushConfig()
        }

    @Volatile
    var onPremiumDetected: ((Boolean) -> Unit)? = null

    val hasSessionToken: Boolean
        get() = activeModule?.hasSessionToken() == true

    /** called by ModuleRegistry whenever active modules or .mochypck packs change */
    fun setActive(module: CatalogModule?) {
        activeModule = module
        _isAvailable.value = module != null
        _activeProviderName.value = module?.info?.name
        if (module != null) {
            pushConfig()
            module.currentVisitorData()?.takeIf { it.isNotBlank() }?.let { visitorData = it }
        }
    }

    private fun pushConfig() {
        val m = activeModule ?: return
        runCatching {
            m.configureSession(
                CatalogSessionConfig(
                    locale = locale,
                    cookie = cookie,
                    visitorData = visitorData,
                    dataSyncId = dataSyncId,
                    useLoginForBrowse = useLoginForBrowse,
                    offline = offline,
                    ipVersion = ipVersion,
                    streamEngine = streamEngine,
                    accountIsPremium = accountIsPremium,
                ).also { config ->
                    config.authUser = authUser
                    config.pageId = pageId
                },
            )
        }
    }

    private inline fun <T> withBackend(block: (CatalogModule) -> T): Result<T> {
        if (offline) return Result.failure(IOException("Offline mode is enabled"))
        val module = activeModule ?: return Result.failure(NoBackendInstalledException())
        return runCatching { block(module) }
    }

    private inline fun <T> withBackendNonNull(block: (CatalogModule) -> T?): Result<T> =
        withBackend(block).mapCatching { it ?: throw NoPackAnswerException() }

    fun clearGuestSession() {
        visitorData = null
        dataSyncId = null
        activeModule?.clearGuestSession()
    }

    suspend fun refreshVisitorData(): Result<String> = withBackendNonNull { it.refreshVisitorData() }.onSuccess { visitorData = it }

    suspend fun prewarm() {
        if (!offline) activeModule?.let { runCatching { it.prewarm() } }
    }

    fun trimMemory() {
        activeModule?.let { runCatching { it.trimMemory() } }
    }

    suspend fun releaseWebViews() {
        activeModule?.let { runCatching { it.releaseWebViews() } }
    }

    fun forceRefreshStream(itemId: String) {
        activeModule?.let { runCatching { it.forceRefreshStream(itemId) } }
    }

    fun newPlaybackNonce(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        return CharArray(16) { alphabet[Random.nextInt(alphabet.length)] }.concatToString()
    }

    // ---- search and suggestions ----

    suspend fun searchSuggestions(query: String): Result<SearchSuggestions> =
        withBackend { it.searchSuggestions(query) }

    suspend fun searchSummary(query: String): Result<SearchSummaryPage> =
        withBackend { it.searchSummary(query) }

    suspend fun search(query: String, filter: SearchFilter): Result<SearchResult> =
        withBackend { it.search(query, filter) }

    suspend fun searchContinuation(continuation: String): Result<SearchResult> =
        withBackend { it.searchContinuation(continuation) }

    // ---- home, explore, charts, browse ----

    suspend fun home(continuation: String? = null, params: String? = null): Result<HomePage> =
        withBackend { it.home(continuation, params) }

    suspend fun explore(): Result<ExplorePage> =
        withBackend { it.explore() }

    suspend fun getChartsPage(continuation: String? = null): Result<ChartsPage> =
        withBackend { it.charts(continuation) }

    suspend fun moodAndGenres(): Result<List<MoodAndGenres>> =
        withBackend { it.moodAndGenres() }

    suspend fun newReleaseAlbums(): Result<List<AlbumItem>> =
        withBackend { it.newReleaseAlbums() }

    suspend fun browse(browseId: String, params: String? = null): Result<BrowseResult> =
        withBackend { it.browse(browseId, params) }

    // ---- entities ----

    suspend fun artist(browseId: String): Result<ArtistPage> =
        withBackendNonNull { it.artist(browseId) }

    suspend fun artistItems(endpoint: BrowseEndpoint): Result<ArtistItemsPage> =
        withBackendNonNull { it.artistItems(endpoint) }

    suspend fun artistItemsContinuation(continuation: String): Result<ArtistItemsContinuationPage> =
        withBackendNonNull { it.artistItemsContinuation(continuation) }

    suspend fun album(browseId: String, withSongs: Boolean = true): Result<AlbumPage> =
        withBackendNonNull { it.album(browseId, withSongs) }

    suspend fun albumSongs(playlistId: String): Result<List<SongItem>> =
        withBackend { it.albumSongs(playlistId) }

    suspend fun playlist(playlistId: String): Result<PlaylistPage> =
        withBackendNonNull { it.playlist(playlistId) }

    suspend fun playlistContinuation(continuation: String): Result<PlaylistContinuationPage> =
        withBackendNonNull { it.playlistContinuation(continuation) }

    suspend fun getMediaInfo(videoId: String): Result<MediaInfo> =
        withBackendNonNull { it.mediaInfo(videoId) }

    suspend fun getChannelId(browseId: String): String =
        withBackend { it.channelId(browseId).orEmpty() }.getOrDefault("")

    // ---- queues and radio ----

    suspend fun next(endpoint: WatchEndpoint, continuation: String? = null): Result<NextResult> =
        withBackendNonNull { it.next(endpoint, continuation) }

    suspend fun related(endpoint: BrowseEndpoint): Result<RelatedPage> =
        withBackendNonNull { it.related(endpoint) }

    suspend fun queue(videoIds: List<String>? = null, playlistId: String? = null): Result<List<SongItem>> =
        withBackend { it.queue(videoIds, playlistId) }

    // ---- audio and video stream resolution ----

    suspend fun resolveAudioStream(
        videoId: String,
        playlistId: String? = null,
        quality: String = "AUTO",
        networkMetered: Boolean = false,
        preferVideo: Boolean = false,
        preferStudio: Boolean = false,
        preferMp4: Boolean = false,
    ): Result<BackendAudioStream> = withBackendNonNull {
        it.resolveAudioStream(videoId, playlistId, quality, networkMetered, preferVideo, preferStudio, preferMp4)
    }.onSuccess { stream ->
        if (stream.isPremium && accountIsPremium != true) {
            accountIsPremium = true
            onPremiumDetected?.invoke(true)
        }
    }

    suspend fun resolveVideoStreams(videoId: String): Result<BackendVideoStreams> =
        withBackendNonNull { it.resolveVideoStreams(videoId) }

    // ---- captions and transcripts ----

    suspend fun captions(videoId: String): Result<String> =
        withBackendNonNull { it.captions(videoId) }

    suspend fun videoCaptions(videoId: String): Result<VideoCaptionsInfo> =
        withBackendNonNull { it.videoCaptions(videoId) }

    suspend fun captionCues(captions: VideoCaptionsInfo, track: CaptionTrackInfo): Result<List<CaptionCue>> =
        withBackend { it.captionCues(captions, track) }

    suspend fun transcript(videoId: String): Result<String> =
        withBackendNonNull { it.transcript(videoId) }

    suspend fun mostReplayed(videoId: String): Result<List<ReplayMarker>> =
        withBackendNonNull { it.mostReplayed(videoId) }

    // ---- account and playlist sync ----

    suspend fun accountInfo(): Result<AccountInfo> =
        withBackendNonNull { it.accountInfo() }

    suspend fun musicHistory(hlOverride: String? = null, maxRequests: Int = 1): Result<HistoryPage> =
        withBackendNonNull { it.musicHistory(hlOverride, maxRequests) }

    suspend fun library(browseId: String, tabIndex: Int = 0): Result<LibraryPage> =
        withBackendNonNull { it.library(browseId, tabIndex) }

    suspend fun libraryContinuation(continuation: String): Result<LibraryContinuationPage> =
        withBackendNonNull { it.libraryContinuation(continuation) }

    suspend fun likeVideo(videoId: String, like: Boolean): Result<Unit> =
        withBackend { if (!it.likeVideo(videoId, like)) throw IOException("Like failed") }

    suspend fun likePlaylist(playlistId: String, like: Boolean): Result<Unit> =
        withBackend { if (!it.likePlaylist(playlistId, like)) throw IOException("Like playlist failed") }

    suspend fun subscribeChannel(channelId: String, subscribe: Boolean): Result<Unit> =
        withBackend { if (!it.subscribeChannel(channelId, subscribe)) throw IOException("Subscribe failed") }

    suspend fun toggleSongLibrary(songId: String, addToLibrary: Boolean): Result<Unit> =
        withBackend { if (!it.toggleSongLibrary(songId, addToLibrary)) throw IOException("Library toggle failed") }

    suspend fun feedback(tokens: List<String>): Result<Unit> =
        withBackend { if (!it.feedback(tokens)) throw IOException("Feedback failed") }

    suspend fun createPlaylist(title: String): String =
        withBackendNonNull { it.createPlaylist(title) }.getOrThrow()

    suspend fun renamePlaylist(playlistId: String, name: String): Result<Unit> =
        withBackend { if (!it.renamePlaylist(playlistId, name)) throw IOException("Rename failed") }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> =
        withBackend { if (!it.deletePlaylist(playlistId)) throw IOException("Delete failed") }

    suspend fun addToPlaylist(playlistId: String, videoId: String): Result<Unit> =
        withBackend { if (!it.addToPlaylist(playlistId, videoId)) throw IOException("Add to playlist failed") }

    suspend fun addVideosToPlaylist(playlistId: String, videoIds: List<String>): Result<Unit> =
        withBackend { if (!it.addVideosToPlaylist(playlistId, videoIds)) throw IOException("Add videos failed") }

    suspend fun addVideosToPlaylistWithSetVideoIds(playlistId: String, videoIds: List<String>): Result<List<Pair<String, String>>> =
        withBackend { it.addVideosToPlaylistWithSetVideoIds(playlistId, videoIds) }

    suspend fun addPlaylistToPlaylist(playlistId: String, addPlaylistId: String): Result<Unit> =
        withBackend { if (!it.addPlaylistToPlaylist(playlistId, addPlaylistId)) throw IOException("Add playlist failed") }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String): Result<Unit> =
        withBackend { if (!it.removeFromPlaylist(playlistId, videoId, setVideoId)) throw IOException("Remove from playlist failed") }

    suspend fun moveSongPlaylist(playlistId: String, setVideoId: String, successorSetVideoId: String?): Result<Unit> =
        withBackend { if (!it.moveSongPlaylist(playlistId, setVideoId, successorSetVideoId)) throw IOException("Move song failed") }

    suspend fun registerPlayback(tracking: StreamTrackingInfo, cpn: String): Result<Unit> =
        withBackend { if (!it.registerPlayback(tracking, cpn)) throw IOException("Playback registration failed") }

    suspend fun reportWatchtime(tracking: StreamTrackingInfo, cpn: String, playedSeconds: Double, totalSeconds: Double): Result<Unit> =
        withBackend { if (!it.reportWatchtime(tracking, cpn, playedSeconds, totalSeconds)) throw IOException("Watchtime report failed") }
}

/** walks continuation pages of a playlist until exhausted or the cap is reached */
@JvmName("completedPlaylistPage")
suspend fun Result<PlaylistPage>.completed(): Result<PlaylistPage> = runCatching {
    val page = getOrThrow()
    val songs = page.songs.toMutableList()
    var continuation = page.songsContinuation
    val seen = HashSet<String>()
    var requests = 0
    while (continuation != null && requests < 50 && seen.add(continuation)) {
        requests++
        val next = CatalogBackend.playlistContinuation(continuation).getOrNull() ?: break
        if (next.songs.isEmpty()) break
        songs += next.songs
        continuation = next.continuation
    }
    page.copy(songs = songs, songsContinuation = continuation)
}

/** walks continuation pages of a library shelf until exhausted or the cap is reached */
@JvmName("completedLibraryPage")
suspend fun Result<LibraryPage>.completed(): Result<LibraryPage> = runCatching {
    val page = getOrThrow()
    val items = page.items.toMutableList()
    var continuation = page.continuation
    val seen = HashSet<String>()
    var requests = 0
    while (continuation != null && requests < 50 && seen.add(continuation)) {
        requests++
        val next = CatalogBackend.libraryContinuation(continuation).getOrNull() ?: break
        if (next.items.isEmpty()) break
        items += next.items
        continuation = next.continuation
    }
    page.copy(items = items, continuation = continuation)
}
