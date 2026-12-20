// HomeViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.constants.HomeSearchProviderKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.CatalogArtistRef as Artist
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.flow.combine
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.module.catalog.BrowseEndpoint
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.module.catalog.filterYoutubeShorts
import com.mochyy.mochymusic.module.catalog.ChartsPage
import com.mochyy.mochymusic.module.catalog.ExplorePage
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.ArtistPage
import com.mochyy.mochymusic.backend.completed
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HideYoutubeShortsKey
import com.mochyy.mochymusic.constants.OfflineModeKey
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.QuickPicks
import com.mochyy.mochymusic.constants.QuickPicksKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Album
import com.mochyy.mochymusic.db.entities.LocalItem
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.db.entities.SpeedDialItem
import com.mochyy.mochymusic.extensions.filterVideoSongs
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.models.ArtistGroup
import com.mochyy.mochymusic.models.SimilarRecommendation
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.utils.ArtistVideos
import com.mochyy.mochymusic.utils.FeedVideoKind
import com.mochyy.mochymusic.utils.HomeVideo
import com.mochyy.mochymusic.utils.AiMusicFilter
import com.mochyy.mochymusic.utils.NotRecommended
import com.mochyy.mochymusic.utils.isAiMusic
import com.mochyy.mochymusic.utils.withoutAi
import com.mochyy.mochymusic.utils.SongVersions
import com.mochyy.mochymusic.utils.SyncUtils
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import com.mochyy.mochymusic.constants.LastPlayedLikedSongsTimeKey
import com.mochyy.mochymusic.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DailyDiscoverItem(
    val seed: Song,
    val recommendation: CatalogItem,
    val relatedEndpoint: BrowseEndpoint?
)

@kotlinx.serialization.Serializable
data class CommunityPlaylistItem(
    val playlist: PlaylistItem,
    val songs: List<SongItem>
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
    val syncUtils: SyncUtils,
    musicImportService: com.mochyy.mochymusic.importer.MusicImportService,
) : ViewModel() {
    private val homeFeedCache = HomeFeedCache(context)
    enum class ReleaseLoadState { Loading, Ready, Empty, Error, Unavailable }
    val releaseLoadState = MutableStateFlow(ReleaseLoadState.Loading)
    val releaseMix = MutableStateFlow<PlaylistItem?>(null)

    private val releaseAlbums: List<AlbumItem>
        get() = explorePage.value?.newReleaseAlbums.orEmpty()

    private fun publishReleaseAlbums(albums: List<AlbumItem>) {
        explorePage.value = (explorePage.value ?: ExplorePage()).copy(newReleaseAlbums = albums)
    }

    val isRefreshing = MutableStateFlow(false)
    val isLoading = MutableStateFlow(false)

    private val quickPicksEnum = context.dataStore.data.map {
        it[QuickPicksKey].toEnum(QuickPicks.QUICK_PICKS)
    }.distinctUntilChanged()

    val quickPicks = MutableStateFlow<List<LocalItem>?>(null)
    val dailyDiscover = MutableStateFlow<List<DailyDiscoverItem>?>(null)
    val forgottenFavorites = MutableStateFlow<List<Song>?>(null)
    val keepListening = MutableStateFlow<List<LocalItem>?>(null)
    val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
    val accountPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
    val localPlaylists = MutableStateFlow<List<com.mochyy.mochymusic.db.entities.Playlist>?>(null)

    // a new install's hero, one song from each artist picked in onboarding until there's history, null while it's being asked for, empty when there's nothing to ask or the asking failed
    val starterSongs = MutableStateFlow<List<StarterSong>?>(null)

    /** Library artists (onboarding's picks on a new install), for the hero before there's any history. */
    val libraryArtists = database.artists(com.mochyy.mochymusic.constants.ArtistSortType.CREATE_DATE, true)
        .map { artists -> artists.filter { it.artist.isYouTubeArtist }.take(5) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    val homePage = MutableStateFlow<HomePage?>(null)
    val explorePage = MutableStateFlow<ExplorePage?>(null)
    val communityPlaylists = MutableStateFlow<List<CommunityPlaylistItem>?>(null)
    val selectedChip = MutableStateFlow<HomePage.Chip?>(null)
    private val previousHomePage = MutableStateFlow<HomePage?>(null)

    val recentlyPlayed = MutableStateFlow<List<LocalItem>?>(null)

    val mostPlayedSongsForHome = MutableStateFlow<List<Song>?>(null)

    val recentHistorySongs = MutableStateFlow<List<Song>?>(null)

    val artistListItems = MutableStateFlow<List<ArtistGroup>?>(null)

    val allTimeHits = MutableStateFlow<List<CatalogItem>?>(null)

    val liveShows = MutableStateFlow<List<HomeVideo>?>(null)
    val musicVideos = MutableStateFlow<List<HomeVideo>?>(null)

    /** "Because you like", "More like", genre and new-release rows, in the order Home shows them */
    val homeCategories = MutableStateFlow<List<HomeCategory>?>(null)
    private val categoryParts = ConcurrentHashMap<HomeCategory.Kind, List<HomeCategory>>()

    /** name of the installed service module currently replacing Home & algorithm (e.g. "Spotify", "Apple Music"), or null for default catalog */
    val activeHomeServiceName = MutableStateFlow<String?>(null)

    /** YouTube's own all-video shelves in the feed, by section index */
    val feedVideoKinds: StateFlow<Map<Int, FeedVideoKind>> = homePage
        .map { page ->
            page?.sections.orEmpty()
                .mapIndexedNotNull { index, section ->
                    ArtistVideos.feedShelfKind(section.title, section.items)?.let { index to it }
                }
                .toMap()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // the feed's other all-video shelves, already turned into banners: cleaning each title builds a regex, which hitched the frame the row scrolled in
    val feedVideoRows: StateFlow<Map<Int, List<HomeVideo>>> = homePage
        .map { page ->
            page?.sections.orEmpty()
                .mapIndexedNotNull { index, section ->
                    if (ArtistVideos.feedShelfKind(section.title, section.items) != FeedVideoKind.Other) return@mapIndexedNotNull null
                    index to section.items.filterIsInstance<SongItem>().map(ArtistVideos::feedVideo)
                }
                .toMap()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    // youtube's live performances and music videos for you fold into home's rows of the same name so each shows once
    val liveRow: StateFlow<List<HomeVideo>?> = combine(liveShows, homePage, feedVideoKinds) { own, page, kinds ->
        ArtistVideos.merge(own, feedVideos(page, kinds, FeedVideoKind.Live))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val musicVideoRow: StateFlow<List<HomeVideo>?> = combine(musicVideos, homePage, feedVideoKinds) { own, page, kinds ->
        ArtistVideos.merge(own, feedVideos(page, kinds, FeedVideoKind.MusicVideos))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun feedVideos(page: HomePage?, kinds: Map<Int, FeedVideoKind>, kind: FeedVideoKind): List<HomeVideo> =
        page?.sections.orEmpty().flatMapIndexed { index, section ->
            if (kinds[index] == kind) section.items.filterIsInstance<SongItem>().map(ArtistVideos::feedVideo) else emptyList()
        }

    // one fetch per artist page per load, shared by every row that reads one
    private val artistPages = ConcurrentHashMap<String, Deferred<ArtistPage?>>()

    private suspend fun artistPage(id: String): ArtistPage? {
        val page = artistPages.computeIfAbsent(id) {
            viewModelScope.async(Dispatchers.IO) { CatalogBackend.artist(id).getOrNull() }
        }.await()
        // a failed fetch shouldn't stick for the rest of the load
        if (page == null) artistPages.remove(id)
        return page
    }

    private val recommender = HomeRecommender(database, ::artistPage)
    private val signals = ListeningSignals(context)

    val allLocalItems = MutableStateFlow<List<LocalItem>>(emptyList())
    val allYtItems = MutableStateFlow<List<CatalogItem>>(emptyList())

    val lastPlayedSong = database.recentEvents(1)
        .map { it.firstOrNull()?.song?.toMediaMetadata() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    // what you pinned, the same pins Library shows; Home lists them in their own row
    val pinnedItems: StateFlow<List<CatalogItem>> = database.pinnedItems()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    // youtube's own speed dial shelf, pulled out of the feed so it can live behind the hero
    private val youTubeSpeedDial = homePage
        .map { page -> page?.sections?.firstOrNull { it.isSpeedDial }?.items.orEmpty() }
        .distinctUntilChanged()

    // your pins first, then youtube's speed dial; only a short one gets topped up from what you play
    val speedDialItems: StateFlow<List<CatalogItem>> =
        combine(
            pinnedItems,
            youTubeSpeedDial,
            keepListening,
            quickPicks
        ) { pinned, fromYouTube, keepListening, quick ->
            val filled = (pinned + fromYouTube).distinctBy { it.id }.toMutableList()
            val targetSize = 27

            if (filled.size < targetSize) {

                keepListening?.let { k ->
                    val needed = targetSize - filled.size
                    val available = k.filter { item ->
                        filled.none { p -> p.id == item.id }
                    }.mapNotNull { item ->
                        when (item) {
                            is Song -> SongItem(
                                id = item.id,
                                title = item.title,
                                artists = item.artists.map { Artist(name = it.name, id = it.id) },
                                thumbnail = item.thumbnailUrl ?: "",
                                explicit = false
                            )
                            is Album -> AlbumItem(
                                browseId = item.id,
                                playlistId = item.album.playlistId ?: "",
                                title = item.title,
                                artists = item.artists.map { Artist(name = it.name, id = it.id) },
                                year = item.album.year,
                                thumbnail = item.thumbnailUrl ?: ""
                            )
                            is com.mochyy.mochymusic.db.entities.Playlist -> com.mochyy.mochymusic.module.catalog.PlaylistItem(
                                id = item.id,
                                title = item.title,
                                author = Artist(name = "Local Playlist", id = null),
                                songCountText = item.songCount.toString() + " songs",
                                thumbnail = item.thumbnails.firstOrNull() ?: "",
                                playEndpoint = null,
                                shuffleEndpoint = null,
                                radioEndpoint = null
                            )
                            else -> null
                        }
                    }
                    filled.addAll(available.take(needed))
                }
            }

            if (filled.size < targetSize) {

                quick?.let { q ->
                    val needed = targetSize - filled.size
                    val available = q.filter { item ->
                        filled.none { p -> p.id == item.id }
                    }.mapNotNull { item ->
                        when (item) {
                            is Song -> SongItem(
                                id = item.id,
                                title = item.title,
                                artists = item.artists.map { Artist(name = it.name, id = it.id) },
                                thumbnail = item.thumbnailUrl ?: "",
                                explicit = false
                            )
                            is com.mochyy.mochymusic.db.entities.Playlist -> com.mochyy.mochymusic.module.catalog.PlaylistItem(
                                id = item.id,
                                title = item.title,
                                author = Artist(name = "Local Playlist", id = null),
                                songCountText = item.songCount.toString() + " songs",
                                thumbnail = item.thumbnails.firstOrNull() ?: "",
                                playEndpoint = null,
                                shuffleEndpoint = null,
                                radioEndpoint = null
                            )
                            else -> null
                        }
                    }
                    filled.addAll(available.take(needed))
                }
            }

            filled
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val accountName = MutableStateFlow(context.getString(R.string.home_guest))
    val accountImageUrl = MutableStateFlow<String?>(null)

    fun togglePin(item: CatalogItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val speedDialItem = SpeedDialItem.fromYTItem(item)
            val isPinned = database.speedDialDao.isPinned(speedDialItem.id).first()
            if (isPinned) {
                database.speedDialDao.delete(speedDialItem.id)
            } else {
                database.pinToSpeedDial(speedDialItem)
            }
        }
    }

    private suspend fun getDailyDiscover() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)

        // read bounded recent/top plays plus bare song ids instead of loading every joined event row into ram
        val recent = database.recentEvents(100).first().map { it.song }.distinctBy { it.id }
        val mostPlayed = database.mostPlayedSongs(0L, limit = 20).first()
        val likedSongs = database.likedSongsByCreateDateAsc().first()
        if (recent.isEmpty() && likedSongs.isEmpty()) return

        // seeds from three directions so the cards don't all orbit one song, somthing you liked, something you play all the time and something you played just now, one seed per artist
        val hidden = NotRecommended.songs
        val seeds = buildList<Song> {
            fun takeFrom(songs: List<Song>, count: Int) {
                songs.shuffled()
                    .filter { song ->
                        song.id !in hidden &&
                            none { it.id == song.id } &&
                            none { it.artists.firstOrNull()?.id == song.artists.firstOrNull()?.id }
                    }
                    .take(count)
                    .forEach { add(it) }
            }
            takeFrom(likedSongs, 2)
            takeFrom(mostPlayed.take(20), 2)
            takeFrom(recent.take(15), 2)
            if (size < 5) takeFrom(recent, 5 - size)
        }

        // anything you've already heard isn't much of a discovery
        val heard = database.allPlayedSongIds().toHashSet()
        val hideAi = hidesAi()
        val items = java.util.Collections.synchronizedList(mutableListOf<DailyDiscoverItem>())

        kotlinx.coroutines.coroutineScope {
            seeds.map { seed ->
                launch(Dispatchers.IO) {
                    val endpoint = CatalogBackend.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                    if (endpoint != null) {
                        CatalogBackend.related(endpoint).onSuccess { page ->
                            val candidates = page.songs.filter { item ->
                                item.id != seed.id && item.id !in hidden &&
                                    !(hideVideoSongs && item.isVideoSong) &&
                                    !(hideExplicit && item.explicit) &&
                                    !(hideAi && item.isAiMusic())
                            }
                            val recommendation = candidates.filter { it.id !in heard }.shuffled().firstOrNull()
                                ?: candidates.shuffled().firstOrNull()

                            if (recommendation != null) {
                                items.add(
                                    DailyDiscoverItem(
                                        seed = seed,
                                        recommendation = recommendation,
                                        relatedEndpoint = endpoint
                                    )
                                )
                            }
                        }
                    }
                }
            }.forEach { it.join() }
        }

        // an empty result means the requests failed not that there's nothing to show, one card per artist so a single act can't take over the hero
        val found = items.toList()
            .distinctBy { it.recommendation.id }
            .distinctBy { (it.recommendation as? SongItem)?.artists?.firstOrNull()?.name ?: it.recommendation.id }
        if (found.isNotEmpty()) dailyDiscover.value = found.shuffled()
    }

    private suspend fun getQuickPicks() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        when (quickPicksEnum.first()) {
            QuickPicks.QUICK_PICKS -> {
                val thirtyDaysAgo = System.currentTimeMillis() - 86400000L * 30L
                val topSongs = database.mostPlayedSongs(fromTimeStamp = thirtyDaysAgo, limit = 20)
                    .first()
                    .filterVideoSongs(hideVideoSongs)
                    .filterNot { it.id in NotRecommended }

                quickPicks.value = topSongs.distinctBy { it.id }.take(20)
            }
            QuickPicks.LAST_LISTEN -> {
                val song = database.recentEvents(1).first().firstOrNull()?.song
                if (song != null && database.hasRelatedSongs(song.id)) {
                    val hideAi = hidesAi()
                    quickPicks.value = database.getRelatedSongs(song.id).first().filterVideoSongs(hideVideoSongs)
                        .filterNot { it.id in NotRecommended || (hideAi && it.isAiMusic()) }.shuffled().take(20)
                }
            }
        }
    }

    private suspend fun getCommunityPlaylists() {
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 4
        val artistSeeds = database.mostPlayedArtists(fromTimeStamp, limit = 10).first()
            .filter { it.artist.isYouTubeArtist }
            .shuffled().take(3)
        val songSeeds = database.mostPlayedSongs(fromTimeStamp, limit = 5).first()
            .shuffled().take(2)

        val candidatePlaylists = java.util.Collections.synchronizedList(mutableListOf<PlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            artistSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    artistPage(seed.id)?.let { page ->
                        page.sections.forEach { section ->
                            section.items.filterIsInstance<PlaylistItem>().forEach { playlist ->
                                if (playlist.author?.name != "YouTube Music" &&
                                    playlist.author?.name != "YouTube" &&
                                    playlist.author?.name != "Playlist" &&
                                    playlist.author?.name != seed.artist.name &&
                                    !playlist.id.startsWith("RD") &&
                                    !playlist.id.startsWith("OLAK")
                                ) {
                                    candidatePlaylists.add(playlist)
                                }
                            }
                        }
                    }
                }
            }

            songSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    val endpoint = CatalogBackend.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                    if (endpoint != null) {
                        CatalogBackend.related(endpoint).onSuccess { page ->
                            page.playlists.forEach { playlist ->
                                if (playlist.author?.name != "YouTube Music" &&
                                    playlist.author?.name != "YouTube" &&
                                    playlist.author?.name != "Playlist" &&
                                    !playlist.id.startsWith("RD") &&
                                    !playlist.id.startsWith("OLAK")
                                ) {
                                    candidatePlaylists.add(playlist)
                                }
                            }
                        }
                    }
                }
            }
        }

        val uniqueCandidates = candidatePlaylists.distinctBy { it.id }.shuffled().take(5)

        val playlists = java.util.Collections.synchronizedList(mutableListOf<CommunityPlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            uniqueCandidates.map { playlist ->
                launch(Dispatchers.IO) {
                    CatalogBackend.playlist(playlist.id).onSuccess { page ->
                        val songs = page.songs.take(10)
                        if (songs.isNotEmpty()) {

                            val songCountText = page.playlist.songCountText ?: playlist.songCountText
                            val updatedPlaylist = playlist.copy(songCountText = songCountText)
                            playlists.add(CommunityPlaylistItem(updatedPlaylist, songs))
                        }
                    }
                }
            }.forEach { it.join() }
        }

        // a failed fetch used to overwrite the cached section with nothing, which is how from the community vanished until the next lucky refresh
        val hideAi = hidesAi()
        val kept = playlists.mapNotNull { item ->
            if (hideAi && item.playlist.isAiMusic()) return@mapNotNull null
            item.copy(songs = item.songs.withoutAi(hideAi)).takeIf { it.songs.isNotEmpty() }
        }
        if (kept.isNotEmpty()) {
            val fresh = kept.shuffled()
            communityPlaylists.value = fresh
            homeFeedCache.saveCommunityPlaylists(fresh)
        }
    }

    private suspend fun loadRecentlyPlayed() {
        val songs = database.recentlyPlayedSongs(limit = 8).first()
        val albums = database.recentlyPlayedAlbums(limit = 6).first()
        val playlists = database.recentlyPlayedPlaylists(limit = 6).first()

        val merged = mutableListOf<LocalItem>()
        val maxLen = maxOf(songs.size, albums.size, playlists.size)
        for (i in 0 until maxLen) {
            songs.getOrNull(i)?.let { merged.add(it) }
            albums.getOrNull(i)?.let { merged.add(it) }
            playlists.getOrNull(i)?.let { merged.add(it) }
        }

        val lastPlayedLikedSongs = context.dataStore.get(LastPlayedLikedSongsTimeKey, 0L)
        if (System.currentTimeMillis() - lastPlayedLikedSongs < 86400000L * 7) {
            val likedCount = database.likedSongsCount().first()
            val likedPlaylistEntity = com.mochyy.mochymusic.db.entities.Playlist(
                playlist = com.mochyy.mochymusic.db.entities.PlaylistEntity(id = "liked", name = context.getString(R.string.liked), thumbnailUrl = likedCoverImage()),
                songCount = likedCount,
                songThumbnails = listOf()
            )
            merged.removeAll { it.id == "liked" }
            merged.add(0, likedPlaylistEntity)
        }

        recentlyPlayed.value = merged.distinctBy { it.id }.take(15)
    }

    private suspend fun loadMostPlayedForHome() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val thirtyDaysAgo = System.currentTimeMillis() - 86400000L * 30L
        mostPlayedSongsForHome.value = database.mostPlayedSongs(fromTimeStamp = thirtyDaysAgo, limit = 20)
            .first()
            .filterVideoSongs(hideVideoSongs)
            .distinctBy { it.id }
            .take(20)
    }

    private suspend fun loadRecentHistory() {
        recentHistorySongs.value = database.recentEvents(15).first().map { it.song }.distinctBy { it.id }
    }

    private suspend fun loadAllTimeHits() {

        var page = CatalogBackend.getChartsPage().onFailure { reportException(it) }.getOrNull()
        var section = page?.sections?.firstOrNull { it.chartType == ChartsPage.ChartType.TOP }
            ?: page?.sections?.firstOrNull { it.items.isNotEmpty() }
        if (section == null) {
            delay(1500)
            page = CatalogBackend.getChartsPage().onFailure { reportException(it) }.getOrNull()
            section = page?.sections?.firstOrNull { it.chartType == ChartsPage.ChartType.TOP }
                ?: page?.sections?.firstOrNull { it.items.isNotEmpty() }
        }
        // a chart is a list of songs here, even when YouTube ranks the videos
        val hits = section?.items?.distinctBy { it.id }?.withoutAi(hidesAi())?.take(20)?.let { SongVersions.preferSongs(it) }
        if (!hits.isNullOrEmpty()) {
            allTimeHits.value = hits
            homeFeedCache.saveAllTimeHits(hits)
        }
    }

    // live shows and music videos for you, the videos and live performances shelves off the pages of the artists you've played most this month, dealt out one artist at a time
    private suspend fun loadArtistVideos() {
        // the same switch that keeps video versions out of every other list
        if (context.dataStore.get(HideVideoSongsKey, false)) {
            liveShows.value = null
            musicVideos.value = null
            return
        }
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)

        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 30
        val artists = database.mostPlayedArtists(fromTimeStamp, limit = 10).first()
            .filter { it.artist.isYouTubeArtist }
            .sortedByDescending { it.timeListened ?: 0 }
            .take(6)
        if (artists.isEmpty()) return

        val perArtist = coroutineScope {
            artists.map { artist ->
                async(Dispatchers.IO) {
                    val shelves = ArtistVideos.shelves(artistPage(artist.id)?.sections.orEmpty())
                    // a few of each artist's six most popular, so a refresh doesn't show the same three
                    fun pick(videos: List<SongItem>) = videos.filterExplicit(hideExplicit)
                        .take(6).shuffled().take(3)
                        .map { ArtistVideos.homeVideo(it) }
                    pick(shelves.liveShows) to pick(shelves.musicVideos)
                }
            }.awaitAll()
        }

        val live = ArtistVideos.interleave(perArtist.map { it.first }, limit = 12).distinctBy { it.item.id }
        val liveIds = live.mapTo(HashSet()) { it.item.id }
        val official = ArtistVideos.interleave(
            perArtist.map { (_, videos) -> videos.filterNot { it.item.id in liveIds } },
            limit = 12,
        ).distinctBy { it.item.id }

        // Artist shelves are recommendation seeds. A bounded queue lookup supplies the
        // video's own credits; if it cannot answer, retain the catalog item's names.
        val canonical = (live + official).map { it.item.id }.distinct().chunked(12)
            .flatMap { ids -> CatalogBackend.queue(videoIds = ids).getOrNull().orEmpty() }
            .filter { it.artists.isNotEmpty() }.associateBy { it.id }
        fun credits(rows: List<com.mochyy.mochymusic.utils.HomeVideo>) = rows.map { video ->
            val own = canonical[video.item.id]
            val item = video.item.copy(artists = own?.artists?.takeIf { it.isNotEmpty() } ?: video.item.artists)
            ArtistVideos.feedVideo(item)
        }
        val liveWithCredits = credits(live)
        val officialWithCredits = credits(official)
        // nothing back (offline mid-load, a hiccup) keeps what's already on screen
        if (liveWithCredits.isNotEmpty()) {
            liveShows.value = liveWithCredits
            homeFeedCache.saveLiveShows(liveWithCredits)
        }
        if (officialWithCredits.isNotEmpty()) {
            musicVideos.value = officialWithCredits
            homeFeedCache.saveMusicVideos(officialWithCredits)
        }
    }

    /** Home's recommendation rows. each kind shows as soon as it's ready rather than waiting on the slowest */
    private suspend fun loadCategories() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val profile = recommender.profile(signals)
        val artistSeeds = profile.topArtists.take(8).shuffled().take(3)

        supervisorScope {
            launchSafely {
                publishCategories(
                    HomeCategory.Kind.BecauseYouLike,
                    recommender.becauseYouLike(profile, profile.songSeeds.take(4), hideExplicit),
                )
            }
            launchSafely {
                publishCategories(
                    HomeCategory.Kind.MoreLikeArtist,
                    recommender.moreLike(profile, artistSeeds, hideExplicit),
                )
            }
            launchSafely {
                val genres = recommender.genres(profile, hideExplicit)
                publishCategories(HomeCategory.Kind.YourGenre, genres.filter { it.kind == HomeCategory.Kind.YourGenre })
                publishCategories(HomeCategory.Kind.NewGenre, genres.filter { it.kind == HomeCategory.Kind.NewGenre })
            }
            launchSafely {
                recommender.newFromArtists(profile, hideExplicit)?.let {
                    publishCategories(HomeCategory.Kind.NewFromArtists, listOf(it))
                }
            }
        }
        homeCategories.value?.let { homeFeedCache.saveCategories(it) }
    }

    // an empty result is a failed request, so the rows already on screen stay
    @Synchronized
    private fun publishCategories(kind: HomeCategory.Kind, found: List<HomeCategory>) {
        val hideAi = hidesAi()
        val rows = found.mapNotNull { row -> row.copy(items = row.items.withoutAi(hideAi)).takeIf { it.items.isNotEmpty() } }
        if (rows.isEmpty()) return
        categoryParts[kind] = rows
        homeCategories.value = HomeRecommender.arrange(categoryParts.toMap())
    }

    private suspend fun loadLocalDataPhase() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)

        getQuickPicks()
        loadRecentlyPlayed()
        loadMostPlayedForHome()
        loadRecentHistory()

        forgottenFavorites.value = database.forgottenFavorites().first().distinctBy { it.id }
            .filterVideoSongs(hideVideoSongs).shuffled().take(20)

        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2
        val keepListeningSongs = database.mostPlayedSongs(fromTimeStamp, limit = 15, offset = 5).first()
            .filterVideoSongs(hideVideoSongs).shuffled().take(10)
        val keepListeningAlbums = database.mostPlayedAlbums(fromTimeStamp, limit = 8, offset = 2).first()
            .filter { it.album.thumbnailUrl != null }.shuffled().take(5)
        val keepListeningArtists = database.mostPlayedArtists(fromTimeStamp).first()
            .filter { it.artist.isYouTubeArtist && it.artist.thumbnailUrl != null }.shuffled().take(5)

        val mostPlayedSongsIds = keepListeningSongs.map { it.id }
        val playlists = database.playlistsByUpdatedDateAsc().first()
        val matchingPlaylistIds = if (mostPlayedSongsIds.isNotEmpty()) {
            database.playlistIdsContainingSongs(mostPlayedSongsIds).toSet()
        } else emptySet()
        val keepListeningPlaylists = playlists
            .filter { it.id in matchingPlaylistIds }
            .shuffled().take(3)

        keepListening.value = (keepListeningSongs + keepListeningAlbums + keepListeningArtists + keepListeningPlaylists).shuffled()

        val lastPlayedLikedSongs = context.dataStore.get(LastPlayedLikedSongsTimeKey, 0L)
        if (System.currentTimeMillis() - lastPlayedLikedSongs < 86400000L * 7) {
            val likedCount = database.likedSongsCount().first()
            val likedPlaylistEntity = com.mochyy.mochymusic.db.entities.Playlist(
                playlist = com.mochyy.mochymusic.db.entities.PlaylistEntity(id = "liked", name = context.getString(R.string.liked), thumbnailUrl = likedCoverImage()),
                songCount = likedCount,
                songThumbnails = listOf()
            )
            val newList = keepListening.value?.toMutableList() ?: mutableListOf()
            newList.removeAll { it.id == "liked" }
            newList.add(0, likedPlaylistEntity)
            keepListening.value = newList
        }

        localPlaylists.value = playlists.distinctBy { it.id }

        allLocalItems.value = (quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty())
            .filter { it is Song || it is Album || it is com.mochyy.mochymusic.db.entities.Playlist }
    }

    private suspend fun loadSimilarRecommendations() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2
        val hidden = NotRecommended.songs

        coroutineScope {
            val artistDeferreds = database.mostPlayedArtists(fromTimeStamp, limit = 15).first()
                .filter { it.artist.isYouTubeArtist }
                .shuffled().take(4)
                .map { artist ->
                    async(Dispatchers.IO) {
                        val items = mutableListOf<CatalogItem>()
                        artistPage(artist.id)?.let { page ->
                            page.sections.takeLast(3).forEach { section -> items += section.items }
                        }
                        SimilarRecommendation(
                            title = artist,
                            items = items
                                .distinctBy { item -> item.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .filterNot { it.id in hidden }
                                .shuffled()
                                .take(12)
                                .ifEmpty { return@async null }
                        )
                    }
                }

            val songDeferreds = database.mostPlayedSongs(fromTimeStamp, limit = 15).first()
                .filter { it.album != null }
                .shuffled().take(3)
                .map { song ->
                    async(Dispatchers.IO) {
                        val endpoint = CatalogBackend.next(WatchEndpoint(videoId = song.id)).getOrNull()?.relatedEndpoint
                            ?: return@async null
                        val page = CatalogBackend.related(endpoint).getOrNull() ?: return@async null
                        SimilarRecommendation(
                            title = song,
                            items = (page.songs.shuffled().take(10) +
                                    page.albums.shuffled().take(5) +
                                    page.artists.shuffled().take(3) +
                                    page.playlists.shuffled().take(3))
                                .distinctBy { it.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .filterNot { it.id in hidden }
                                .shuffled()
                                .ifEmpty { return@async null }
                        )
                    }
                }

            val albumDeferreds = database.mostPlayedAlbums(fromTimeStamp, limit = 10).first()
                .filter { it.album.thumbnailUrl != null }
                .shuffled().take(2)
                .map { album ->
                    async(Dispatchers.IO) {
                        val items = mutableListOf<CatalogItem>()
                        CatalogBackend.album(album.id).onSuccess { page ->
                            page.otherVersions.let { items += it }
                        }
                        album.artists.firstOrNull()?.id?.let { artistId ->
                            artistPage(artistId)?.let { page ->
                                page.sections.lastOrNull()?.items?.let { items += it }
                            }
                        }
                        SimilarRecommendation(
                            title = album,
                            items = items
                                .distinctBy { it.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .filterNot { it.id in hidden }
                                .shuffled()
                                .take(10)
                                .ifEmpty { return@async null }
                        )
                    }
                }

            val results = (artistDeferreds + songDeferreds + albumDeferreds).awaitAll()
            val nonNullResults = results.filterNotNull()
            // nothing came back: keep what the artist list already shows
            if (nonNullResults.isEmpty()) return@coroutineScope
            val hideAi = hidesAi()
            similarRecommendations.value = nonNullResults
                .mapNotNull { row -> row.copy(items = row.items.withoutAi(hideAi)).takeIf { it.items.isNotEmpty() } }
                .ifEmpty { return@coroutineScope }
                .shuffled()

            data class GroupAccumulator(
                var artistId: String?,
                var artistName: String,
                var artistThumbnailUrl: String?,
                val items: MutableList<CatalogItem> = mutableListOf(),
            )

            val groups = linkedMapOf<String, GroupAccumulator>()
            fun addToGroup(key: String, name: String, thumbnailUrl: String?, id: String?, item: CatalogItem?) {
                val group = groups.getOrPut(key) { GroupAccumulator(id, name, thumbnailUrl) }
                if (thumbnailUrl != null && group.artistThumbnailUrl == null) group.artistThumbnailUrl = thumbnailUrl
                if (item != null && group.items.none { it.id == item.id }) group.items.add(item)
            }

            nonNullResults.forEach { rec ->
                val seed = rec.title
                rec.items.forEach { item ->
                    when {
                        item is ArtistItem -> addToGroup(item.id ?: item.title, item.title, item.thumbnail, item.id, null)
                        seed is com.mochyy.mochymusic.db.entities.Artist -> addToGroup(seed.id, seed.title, seed.thumbnailUrl, seed.id, item)
                        else -> {
                            val itemArtist = when (item) {
                                is SongItem -> item.artists.firstOrNull()
                                is AlbumItem -> item.artists?.firstOrNull()
                                else -> null
                            }
                            if (itemArtist?.name != null) {
                                addToGroup(itemArtist.id ?: itemArtist.name, itemArtist.name, null, itemArtist.id, item)
                            }
                        }
                    }
                }
            }

            artistListItems.value = groups.values
                .filter { it.items.isNotEmpty() }
                .map {
                    ArtistGroup(
                        artistName = it.artistName,
                        artistId = it.artistId,
                        artistThumbnailUrl = it.artistThumbnailUrl,
                        items = it.items.take(5)
                    )
                }
                .shuffled()
                .take(15)
        }
    }

    private suspend fun loadStarterSongs() {
        if (database.eventCount().first() > 0) {
            starterSongs.value = emptyList()
            return
        }
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val picked = database.artists(com.mochyy.mochymusic.constants.ArtistSortType.CREATE_DATE, true).first()
            .filter { it.artist.isYouTubeArtist }
            .take(5)
        try {
            starterSongs.value = coroutineScope {
                picked.map { artist ->
                    async {
                        // an artist page leads with its top songs, one of the first few so a reinstall doesn't greet you with the very same card
                        val top = artistPage(artist.id)?.sections.orEmpty().firstNotNullOfOrNull { section ->
                            section.items.filterIsInstance<SongItem>().filterExplicit(hideExplicit).takeIf { it.isNotEmpty() }
                        } ?: return@async null
                        StarterSong(
                            song = top.take(3).random(),
                            artistName = artist.artist.name,
                            artistThumbnail = artist.artist.thumbnailUrl,
                        )
                    }
                }.awaitAll().filterNotNull()
            }
        } finally {
            // a failed or cancelled ask must not leave the hero waiting on it
            if (starterSongs.value == null) starterSongs.value = emptyList()
        }
    }

    private fun hidesAi() = AiMusicFilter.isOn

    private fun isCommunityOrTrendingSection(title: String): Boolean {
        val titleLower = title.lowercase()
        return "trending" in titleLower || "community" in titleLower
    }

    private suspend fun loadNetworkDataPhase() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
        val hideAi = hidesAi()
        val hidden = NotRecommended.songs

        // each source on its own, one failing request must not cancel the others which took whole sections down, and an unexpected throw shouldn't reach the crash handler
        supervisorScope {
            launchSafely { loadStarterSongs() }
            launchSafely { getDailyDiscover() }
            launchSafely { getCommunityPlaylists() }
            launchSafely { loadSimilarRecommendations() }
            launchSafely {
                CatalogBackend.home().onSuccess { page ->
                    val filteredSections = page.sections.mapNotNull { section ->
                        if (isCommunityOrTrendingSection(section.title)) return@mapNotNull null
                        val filteredItems = section.items
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                            .filterYoutubeShorts(hideYoutubeShorts)
                            .withoutAi(hideAi).distinctBy { it.id }
                            .filterNot { it.id in hidden }
                        if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
                    }
                    homePage.value = page.copy(sections = songVersionsOf(filteredSections))
                    filteredSections.flatMap { it.items }.filterIsInstance<PlaylistItem>()
                        .firstOrNull { it.isNewReleaseMix() }?.let { releaseMix.value = it }
                    homeFeedCache.saveHomePage(homePage.value!!)
                    page.sections.filter { it.isNewReleasesShelf() }
                        .flatMap { it.items.filterIsInstance<AlbumItem>() }
                        .takeIf { it.isNotEmpty() }?.let { candidates ->
                            val albums = prioritizeReleaseAlbums(
                                candidates.filterExplicit(hideExplicit).withoutAi(hideAi), database)
                            if (albums.isNotEmpty()) {
                                publishReleaseAlbums(prioritizeReleaseAlbums(releaseAlbums + albums, database))
                            }
                        }
                }.onFailure { reportException(it) }
            }
            launchSafely {
                releaseLoadState.value = ReleaseLoadState.Loading
                try {
                    val result = CatalogBackend.explore().onFailure { reportException(it) }
                    val explored = result.getOrNull()
                    fun eligible(items: List<AlbumItem>) = items.filterExplicit(hideExplicit)
                        .withoutAi(hideAi).filter { it.id.isNotBlank() && it.id != "null" }.distinctBy { it.id }
                    val primary = eligible(explored?.newReleaseAlbums.orEmpty())
                    val fallback = if (primary.isEmpty()) {
                        CatalogBackend.newReleaseAlbums().onFailure { reportException(it) }
                    } else null
                    // The full releases page can include playlists that the album-only API cannot
                    // represent. Keep all album rows returned by this endpoint as well.
                    val fullPage = CatalogBackend.browse("FEmusic_new_releases_albums")
                        .onFailure { reportException(it) }
                    val fullItems = fullPage.getOrNull()?.items.orEmpty().flatMap { it.items }
                        .filterExplicit(hideExplicit).withoutAi(hideAi)
                    fullItems.filterIsInstance<PlaylistItem>().firstOrNull { it.isNewReleaseMix() }
                        ?.let { releaseMix.value = it }
                    val homeReleases = homePage.value?.sections.orEmpty().filter { it.isNewReleasesShelf() }
                        .flatMap { it.items.filterIsInstance<AlbumItem>() }
                    val fresh = eligible(primary + fallback?.getOrNull().orEmpty() + fullItems.filterIsInstance<AlbumItem>() + homeReleases)
                    val albums = prioritizeReleaseAlbums(fresh.ifEmpty { eligible(releaseAlbums) }, database)
                    explorePage.value = (explored ?: explorePage.value ?: ExplorePage()).copy(newReleaseAlbums = albums)
                    // Do not replace a usable disk cache with an empty/error response.
                    if (albums.isNotEmpty()) homeFeedCache.saveExplorePage(explorePage.value!!)
                    releaseLoadState.value = when {
                        fresh.isEmpty() && (fallback?.isFailure == true || result.isFailure || fullPage.isFailure) -> ReleaseLoadState.Error
                        albums.isNotEmpty() || releaseMix.value != null -> ReleaseLoadState.Ready
                        else -> ReleaseLoadState.Empty
                    }
                    if (com.mochyy.mochymusic.BuildConfig.FRIDA_DISTRIBUTION == "local") {
                        android.util.Log.d("HomeReleases", "explore=${if (result.isSuccess) "success" else "error"} received=${explored?.newReleaseAlbums?.size ?: 0} filtered=${primary.size} fallback=${fallback?.let { if (it.isSuccess) "success" else "error" } ?: "skipped"} fallbackCount=${fallback?.getOrNull()?.size ?: 0} visibleAlbums=${albums.size} state=${releaseLoadState.value}")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    releaseLoadState.value = ReleaseLoadState.Error
                    reportException(e)
                }
            }
            launchSafely { loadAllTimeHits() }
            launchSafely { loadArtistVideos() }
            launchSafely { loadCategories() }
            if (CatalogBackend.cookie != null) {
                launchSafely { loadAccountPlaylists() }
            }
        }

        allYtItems.value = similarRecommendations.value?.flatMap { it.items }.orEmpty() +
                homePage.value?.sections?.flatMap { it.items }.orEmpty()
    }

    private fun CoroutineScope.launchSafely(block: suspend () -> Unit) = launch(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportException(e)
        }
    }

    private val loadMutex = Mutex()

    @Volatile
    private var reloadRequested = false

    // init, pull to refresh and the network back reload can all ask at once, overlapping runs used to race each other's writes so a request mid load now just queues one more pass
    private suspend fun load() {
        if (!loadMutex.tryLock()) {
            reloadRequested = true
            return
        }
        try {
            runLoadLocked()
        } finally {
            loadMutex.unlock()
        }
    }

    private suspend fun runLoadLocked() {
        do {
            reloadRequested = false
            loadOnce()
        } while (reloadRequested)
    }

    private suspend fun loadOnce() {
        isLoading.value = true
        signals.markRefreshed()
        artistPages.clear()

        selectedChip.value = null
        previousHomePage.value = null

        loadLocalDataPhase()
        isLoading.value = false

        val offlineMode = context.dataStore.get(OfflineModeKey, false)
        val hasCatalog = CatalogBackend.isAvailable.value
        val activeService = ServiceHomeProvider.activeModule(context)
        activeHomeServiceName.value = activeService?.info?.name
        if (offlineMode || !hasCatalog) releaseLoadState.value = ReleaseLoadState.Unavailable
        try {
            if (!offlineMode && activeService != null) {
                loadServiceHomePhase()
            } else if (!offlineMode && hasCatalog) {
                // set the cookie here rather than trusting the account collector to have run first, when it lost that race the account playlists were silently skipped
                context.dataStore.get(InnerTubeCookieKey, "").takeIf { it.isNotEmpty() }?.let { CatalogBackend.cookie = it }
                loadNetworkDataPhase()
            } else if (starterSongs.value == null) {
                starterSongs.value = emptyList()
            }
        } finally {
            // drop raw artist pages once the rows built from them are published
            artistPages.clear()
        }
        lastLoadAt = SystemClock.elapsedRealtime()
    }

    /** Completely replaces Mochy's online Home feed, Hero carousel & algorithm rows with the active service module (Spotify, Apple Music, etc.) */
    private suspend fun loadServiceHomePhase() {
        releaseMix.value = null
        releaseLoadState.value = ReleaseLoadState.Unavailable
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideAi = hidesAi()

        // Clear any YouTube-only shelves so the Home screen belongs purely to the active service module
        communityPlaylists.value = null
        liveShows.value = null
        musicVideos.value = null
        explorePage.value = null
        accountPlaylists.value = null
        similarRecommendations.value = null
        starterSongs.value = emptyList()
        categoryParts.clear()

        val feed = ServiceHomeProvider.loadHomeFeed(context, database, hideExplicit) ?: return
        activeHomeServiceName.value = feed.serviceName

        val filteredDaily = feed.dailyDiscover.filterNot { hideAi && (it.recommendation as? SongItem)?.isAiMusic() == true }
        if (filteredDaily.isNotEmpty()) {
            dailyDiscover.value = filteredDaily
        }

        val filteredCategories = feed.categories.mapNotNull { row ->
            row.copy(items = row.items.withoutAi(hideAi)).takeIf { it.items.isNotEmpty() }
        }
        if (filteredCategories.isNotEmpty()) {
            filteredCategories.groupBy { it.kind }.forEach { (k, v) -> categoryParts[k] = v }
            homeCategories.value = HomeRecommender.arrange(categoryParts.toMap())
        } else {
            homeCategories.value = emptyList()
        }

        val filteredSections = feed.homePage.sections.mapNotNull { section ->
            section.copy(items = section.items.withoutAi(hideAi)).takeIf { it.items.isNotEmpty() }
        }
        homePage.value = feed.homePage.copy(sections = filteredSections)
        allTimeHits.value = feed.allTimeHits.withoutAi(hideAi).takeIf { it.isNotEmpty() }
        artistListItems.value = feed.artistGroups.takeIf { it.isNotEmpty() }
        allYtItems.value = filteredSections.flatMap { it.items } + filteredCategories.flatMap { it.items }
    }

    private fun clearOnlineHomeForProviderSwitch() {
        releaseMix.value = null
        releaseLoadState.value = ReleaseLoadState.Loading
        homePage.value = null
        explorePage.value = null
        dailyDiscover.value = null
        communityPlaylists.value = null
        liveShows.value = null
        musicVideos.value = null
        allTimeHits.value = null
        artistListItems.value = null
        similarRecommendations.value = null
        accountPlaylists.value = null
        categoryParts.clear()
        homeCategories.value = null
    }

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore

    fun loadMoreYouTubeItems(continuation: String?) {
        if (continuation == null || _isLoadingMore.value || activeHomeServiceName.value != null) return
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
        val hideAi = hidesAi()

        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingMore.value = true
            val nextSections = CatalogBackend.home(continuation).getOrNull() ?: run {
                _isLoadingMore.value = false
                return@launch
            }

            // Only filter new rows. Refiltering old rows can erase a shelf already shown in Home.
            val nextPage = songVersionsOf(nextSections.sections).mapNotNull { section ->
                if (isCommunityOrTrendingSection(section.title)) return@mapNotNull null
                val filteredItems = section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts).withoutAi(hideAi).distinctBy { it.id }
                if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
            }
            homePage.value = nextSections.copy(
                chips = homePage.value?.chips,
                sections = homePage.value?.sections.orEmpty() + nextPage,
            )
            nextPage.flatMap { it.items }.filterIsInstance<PlaylistItem>()
                .firstOrNull { it.isNewReleaseMix() }?.let { releaseMix.value = it }
            run {
                val candidates = nextPage.filter { it.isNewReleasesShelf() }
                    .flatMap { it.items.filterIsInstance<AlbumItem>() }
                if (candidates.isNotEmpty()) {
                    val albums = prioritizeReleaseAlbums(releaseAlbums + candidates, database)
                    if (albums.isNotEmpty()) publishReleaseAlbums(albums)
                }
            }
            homePage.value?.let(homeFeedCache::saveHomePage)
            _isLoadingMore.value = false
        }
    }

    fun toggleChip(chip: HomePage.Chip?) {
        if (chip == null || chip == selectedChip.value && previousHomePage.value != null) {
            homePage.value = previousHomePage.value
            previousHomePage.value = null
            selectedChip.value = null
            return
        }

        if (selectedChip.value == null) {
            previousHomePage.value = homePage.value
        }

        viewModelScope.launch(Dispatchers.IO) {
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
            val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
            val hideAi = hidesAi()
            val nextSections = CatalogBackend.home(params = chip.endpoint?.params).getOrNull() ?: return@launch

            homePage.value = nextSections.copy(
                chips = homePage.value?.chips,
                sections = songVersionsOf(
                    nextSections.sections.map { section ->
                        section.copy(
                            items = section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)
                                .withoutAi(hideAi).distinctBy { it.id },
                        )
                    }
                )
            )
            selectedChip.value = chip
        }
    }

    /** the feed's song rows get song versions (see [SongVersions]); its video rows stay videos */
    private suspend fun songVersionsOf(sections: List<HomePage.Section>): List<HomePage.Section> = coroutineScope {
        sections.map { section ->
            async {
                if (ArtistVideos.feedShelfKind(section.title, section.items) != null) {
                    section
                } else {
                    section.copy(items = SongVersions.preferSongs(section.items))
                }
            }
        }.awaitAll()
    }

    @Volatile
    private var lastLoadAt = 0L
    private val listeningRefresh = Mutex()

    // home has no pull to refresh, it refreshes itself when your listening says it's worth it, two skips or four songs rebuild the listening rows, half an hour away reloads the page, never more than once a minute or on top of a running load
    fun onListeningBreak() {
        val sinceLoad = SystemClock.elapsedRealtime() - lastLoadAt
        if (lastLoadAt == 0L || sinceLoad < 60_000L || loadMutex.isLocked || listeningRefresh.isLocked) return
        val stale = sinceLoad > 30 * 60_000L
        val tasteMoved = signals.skipsSinceRefresh >= 2 || signals.playsSinceRefresh >= 4
        if (!stale && !tasteMoved) return
        viewModelScope.launch(Dispatchers.IO) {
            if (stale) load() else refreshFromListening()
        }
    }

    // only what grows from your listening, your own rows, the hero's picks and the recommendation and video rows, youtube's feed and the charts don't change with a skip
    private suspend fun refreshFromListening() {
        if (!listeningRefresh.tryLock()) return
        try {
            signals.markRefreshed()
            lastLoadAt = SystemClock.elapsedRealtime()
            artistPages.clear()
            loadLocalDataPhase()
            if (context.dataStore.get(OfflineModeKey, false)) return
            if (ServiceHomeProvider.isActive(context)) {
                loadServiceHomePhase()
                return
            }
            supervisorScope {
                launchSafely { getDailyDiscover() }
                launchSafely { loadCategories() }
                launchSafely { loadArtistVideos() }
            }
        } finally {
            artistPages.clear()
            listeningRefresh.unlock()
        }
    }

    private var listening: Job? = null
    private var listeningTo: PlayerConnection? = null
    private val unregisterMemoryTrim = com.mochyy.mochymusic.utils.AppMemory.register { level ->
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            artistPages.clear()
            if (selectedChip.value == null) previousHomePage.value = null
        }
    }

    override fun onCleared() {
        unregisterMemoryTrim()
        artistPages.clear()
        listening?.cancel()
        listening = null
        listeningTo = null
        super.onCleared()
    }

    /** follows the player to tell skips from songs played through; see [ListeningSignals] */
    fun attachPlayer(connection: PlayerConnection) {
        if (listeningTo === connection) return
        listeningTo = connection
        listening?.cancel()
        listening = viewModelScope.launch {
            var current: MediaMetadata? = null
            var playedMs = 0L
            var playingSince = -1L
            combine(connection.mediaMetadata, connection.isEffectivelyPlaying) { metadata, playing -> metadata to playing }
                .collect { (metadata, playing) ->
                    val now = SystemClock.elapsedRealtime()
                    if (playingSince >= 0) {
                        playedMs += now - playingSince
                        playingSince = -1L
                    }
                    if (metadata?.id != current?.id) {
                        current?.let { signals.onTrackLeft(it, playedMs) }
                        current = metadata
                        playedMs = 0L
                    }
                    if (playing && metadata != null) playingSince = now
                }
        }
    }

    private suspend fun loadAccountPlaylists() {
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
        CatalogBackend.library("FEmusic_liked_playlists").completed().onSuccess {
            accountPlaylists.value = it.items.filterIsInstance<PlaylistItem>().distinctBy { it.id }
                .filterNot { it.id == "SE" }
                .filterYoutubeShorts(hideYoutubeShorts).distinctBy { it.id }
        }.onFailure {
            reportException(it)
        }
    }

    fun refresh() {
        if (isRefreshing.value) return
        isRefreshing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                loadMutex.withLock { runLoadLocked() }
            } finally {
                isRefreshing.value = false
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            syncUtils.tryAutoSync()
        }
    }

    init {

        // every finished import brings new songs, playlists and likes: rebuild Home around them
        viewModelScope.launch {
            musicImportService.progress
                .map { it.isDone && it.matchedTracks > 0 }
                .distinctUntilChanged()
                .collect { finishedWithSongs -> if (finishedWithSongs) refresh() }
        }

        viewModelScope.launch(Dispatchers.IO) {
            // Only preload cached YouTube home feed when no external service module is replacing Home
            if (ServiceHomeProvider.isActive(context)) return@launch
            homeFeedCache.loadHomePage()?.let { cached ->
                if (homePage.value == null) {
                    // Older caches may contain shelves appended by the removed retention logic.
                    // These two editorial shelves come back only from the current Home response.
                    homePage.value = cached.copy(sections = cached.sections.filterNot { section ->
                        section.isRecapsShelf() || section.title.contains("recap", ignoreCase = true) ||
                            section.isFeaturedPlaylistsShelf()
                    })
                }
            }
            homeFeedCache.loadCommunityPlaylists()?.let { communityPlaylists.value = it }
            homeFeedCache.loadAllTimeHits()?.let { allTimeHits.value = it }
            homeFeedCache.loadExplorePage()?.let { cached ->
                val albums = prioritizeReleaseAlbums(cached.newReleaseAlbums
                    .filterExplicit(context.dataStore.get(HideExplicitKey, false)).withoutAi(hidesAi()), database)
                if (!ServiceHomeProvider.isActive(context)) {
                    if (explorePage.value == null) {
                        explorePage.value = cached.copy(newReleaseAlbums = albums)
                    } else if (releaseAlbums.isEmpty() && albums.isNotEmpty()) {
                        publishReleaseAlbums(albums)
                    }
                }
            }
            if (!context.dataStore.get(HideVideoSongsKey, false)) {
                homeFeedCache.loadLiveShows()?.let { liveShows.value = it }
                homeFeedCache.loadMusicVideos()?.let { musicVideos.value = it }
            }
            homeFeedCache.loadCategories()?.let { cached ->
                // seeded per kind, so a fresh kind arriving doesn't wipe the cached others
                cached.groupBy { it.kind }.forEach { (kind, rows) -> categoryParts.putIfAbsent(kind, rows) }
                if (homeCategories.value == null) homeCategories.value = cached
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .first()

            load()
        }

        viewModelScope.launch(Dispatchers.IO) {
            // its database writes ripple through every Home row; not while the launch intro plays
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            syncUtils.tryAutoSync()
        }

        // distinct so any other preference write no longer re-fetches the account, collectlatest so a cookie change mid fetch wins instead of being dropped
        viewModelScope.launch(Dispatchers.IO) {
            var isFirstCookie = true
            context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .collectLatest { cookie ->
                    val signedInLater = !isFirstCookie
                    isFirstCookie = false

                    if (!cookie.isNullOrEmpty()) {
                        CatalogBackend.cookie = cookie

                        CatalogBackend.accountInfo().onSuccess { info ->
                            accountName.value = info.name
                            accountImageUrl.value = info.thumbnailUrl
                        }.onFailure {
                            reportException(it)
                        }
                        // the first load() fetches these itself, a later sign-in has to do it here
                        if (signedInLater) loadAccountPlaylists()
                    } else {
                        accountName.value = context.getString(R.string.home_guest)
                        accountImageUrl.value = null
                        accountPlaylists.value = null
                    }
                }
        }

        viewModelScope.launch(Dispatchers.IO) {
            // automatically load catalog shelves as soon as a user installs a .mochypck catalog backend
            var seenInitial = false
            CatalogBackend.isAvailable.collect { available ->
                if (!seenInitial) {
                    seenInitial = true
                    return@collect
                }
                if (available) {
                    load()
                } else {
                    releaseLoadState.value = ReleaseLoadState.Unavailable
                    releaseMix.value = null
                    homePage.value = null
                    explorePage.value = null
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            // Live switch: whenever the user chooses or disables Spotify/Apple Music as Home & Search (or signs in/out),
            // immediately swap Mochy's Home feed & algorithm cleanly with zero restart required
            var seenInitial = false
            combine(
                context.dataStore.data
                    .map { (it[HomeSearchProviderKey] ?: "") to (it[SpotifyClientModeKey] ?: false) }
                    .distinctUntilChanged(),
                ServiceIntegrationBackend.stateVersion,
            ) { pref, ver -> pref to ver }.collect { _ ->
                val nextName = ServiceHomeProvider.activeModule(context)?.info?.name
                if (!seenInitial) {
                    seenInitial = true
                    activeHomeServiceName.value = nextName
                    return@collect
                }
                if (nextName != activeHomeServiceName.value) {
                    activeHomeServiceName.value = nextName
                    clearOnlineHomeForProviderSwitch()
                    load()
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[HideYoutubeShortsKey] ?: true }
                .distinctUntilChanged()
                .collect {
                    if (CatalogBackend.cookie != null && accountPlaylists.value != null) {
                        loadAccountPlaylists()
                    }
                }
        }
    }

    // liked songs' cover as a picture, so home's cards, their colours and the see-all list show it like any playlist's
    private suspend fun likedCoverImage(): String? = try {
        com.mochyy.mochymusic.ui.component.LikedCoverImage.url(context, database.likedCovers().first())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** a song by one of the artists picked in onboarding, put forward on a new install's hero */
data class StarterSong(
    val song: SongItem,
    val artistName: String,
    val artistThumbnail: String?,
)
