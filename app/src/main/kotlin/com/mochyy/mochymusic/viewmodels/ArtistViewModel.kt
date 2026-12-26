// ArtistViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CanvasBackend
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistEditorial
import com.mochyy.mochymusic.module.catalog.ArtistPage
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.module.catalog.filterYoutubeShorts
import com.mochyy.mochymusic.ui.player.appleArtworkUrl
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HideYoutubeShortsKey
import com.mochyy.mochymusic.constants.ShowArtistVideoKey
import com.mochyy.mochymusic.constants.MutedArtistReleaseNotificationsKey
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.extensions.filterExplicit
import com.mochyy.mochymusic.extensions.filterExplicitAlbums
import com.mochyy.mochymusic.utils.ArtistHeader
import com.mochyy.mochymusic.utils.ArtistBannerLook
import com.mochyy.mochymusic.utils.ArtistPageCache
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import com.mochyy.mochymusic.ui.utils.resize
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import com.mochyy.mochymusic.extensions.filterVideoSongs as filterVideoSongsLocal

// the card under the artist's buttons, their newest release or for an artist with none listed their top song, and the album or song is what the card's play and save act on
data class ArtistRelease(
    val label: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val dateLabel: String?,
    val album: AlbumItem? = null,
    val song: SongItem? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val artistId = savedStateHandle.get<String>("artistId")!!

    // a page opened a moment ago comes straight back while the fresh copy loads
    private val _page = MutableStateFlow(ArtistPageCache.page(artistId))
    val page: StateFlow<ArtistPage?> = _page

    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed

    private val _apple = MutableStateFlow<ArtistEditorial?>(null)
    val apple: StateFlow<ArtistEditorial?> = _apple

    // a song's canvas, only looked for when Apple has no motion for the banner
    private val _canvasMotion = MutableStateFlow<String?>(null)

    // null until apple and the canvas search have both answered, so the page knows whether the banner stays the bare photo
    private val _bannerLook = MutableStateFlow(ArtistPageCache.bannerLook(artistId))
    val bannerLook: StateFlow<ArtistBannerLook?> = _bannerLook

    private val _subscribed = MutableStateFlow<Boolean?>(null)
    val subscribed: StateFlow<Boolean?> = _subscribed

    val libraryArtist = database.artist(artistId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)
    val releaseAlertEnabled = context.dataStore.data
        .map { artistId !in it[MutedArtistReleaseNotificationsKey].orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun toggleReleaseAlerts() {
        if (libraryArtist.value?.artist?.bookmarkedAt == null) return
        viewModelScope.launch {
            context.dataStore.edit { prefs ->
                val muted = prefs[MutedArtistReleaseNotificationsKey].orEmpty().toMutableSet()
                if (!muted.add(artistId)) muted.remove(artistId)
                prefs[MutedArtistReleaseNotificationsKey] = muted
            }
        }
    }
    val librarySongs = context.dataStore.data
        .map { (it[HideExplicitKey] ?: false) to (it[HideVideoSongsKey] ?: false) }
        .distinctUntilChanged()
        .flatMapLatest { (hideExplicit, hideVideoSongs) ->
            database.artistSongsPreview(artistId).map { it.filterExplicit(hideExplicit).filterVideoSongsLocal(hideVideoSongs) }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val libraryAlbums = context.dataStore.data
        .map { it[HideExplicitKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideExplicit ->
            database.artistAlbumsPreview(artistId).map { it.filterExplicitAlbums(hideExplicit) }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** the round photo from YouTube Music, the banner, motion and name logo from Apple Music */
    val header: StateFlow<ArtistHeader?> = combine(_page, libraryArtist, _apple, _canvasMotion) { page, library, apple, canvas ->
        val name = page?.artist?.title ?: library?.artist?.name ?: return@combine null
        val photo = page?.artist?.thumbnail ?: library?.artist?.thumbnailUrl
        ArtistHeader(
            id = artistId,
            name = name,
            avatarUrl = photo?.resize(544, 544),
            bannerUrl = apple?.previewFrameUrl?.let { appleArtworkUrl(it, 1200, 1200) }
                ?: photo?.resize(1200, 1200)
                ?: apple?.bannerUrl?.let { appleArtworkUrl(it, 2400, 600) },
            motionUrl = apple?.motionSquareUrl ?: apple?.motionVideoUrl ?: canvas,
            logoUrl = apple?.logoUrl?.let { url ->
                val aspect = apple?.logoAspect ?: 3f
                appleArtworkUrl(url, 900, (900 / aspect).toInt().coerceAtLeast(1), format = "webp")
            },
            logoAspect = apple?.logoAspect,
        ).also(ArtistPageCache::putHeader)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ArtistPageCache.header(artistId))

    val release: StateFlow<ArtistRelease?> = combine(_page, _apple) { page, apple ->
        page?.let { pickRelease(it, apple) }
    }.stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** whether the newest release is in the library, for the card's + button */
    val releaseSaved: StateFlow<Boolean> = release
        .flatMapLatest { rel ->
            val id = rel?.album?.browseId
            if (id == null) kotlinx.coroutines.flow.flowOf(false)
            else database.album(id).map { it?.album?.bookmarkedAt != null }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, false)

    init {
        viewModelScope.launch {
            context.dataStore.data
                .map {
                    Triple(
                        it[HideExplicitKey] ?: false,
                        it[HideVideoSongsKey] ?: false,
                        it[HideYoutubeShortsKey] ?: true
                    )
                }
                .distinctUntilChanged()
                .collect {
                    fetchArtistsFromYTM()
                }
        }

        // Apple only needs the name, so it starts as soon as the library or YouTube has one
        viewModelScope.launch {
            val name = combine(_page, libraryArtist) { page, library -> page?.artist?.title ?: library?.artist?.name }
                .filterNotNull()
                .first()
            val editorial = withContext(Dispatchers.IO) {
                CanvasBackend.cachedEditorial(name)
                    ?: CanvasBackend.artistEditorial(name)
            }
            _apple.value = editorial
            val appleMotion = editorial?.motionSquareUrl != null || editorial?.motionVideoUrl != null
            if (!appleMotion) findCanvasMotion()
            val look = ArtistBannerLook(
                hasStill = editorial?.previewFrameUrl != null,
                hasMotion = appleMotion || _canvasMotion.value != null,
            )
            ArtistPageCache.putBannerLook(artistId, look)
            _bannerLook.value = look
        }
    }

    fun fetchArtistsFromYTM() {
        viewModelScope.launch {
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
            val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
            if (!CatalogBackend.isAvailable.value) return@launch
            CatalogBackend.artist(artistId)
                .onSuccess { page ->
                    val filteredSections = page.sections
                        .map { section ->
                            section.copy(items = section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts))
                        }
                        .filter { section -> section.items.isNotEmpty() }

                    val filtered = page.copy(sections = filteredSections)
                    _page.value = filtered
                    _loadFailed.value = false
                    _subscribed.value = page.subscribed
                    ArtistPageCache.putPage(artistId, filtered)
                }.onFailure {
                    if (_page.value == null) _loadFailed.value = true
                    reportException(it)
                }
        }
    }

    /** the library's heart: kept on this device, apart from following the channel on YouTube */
    fun toggleLike() {
        val page = _page.value
        database.transaction {
            val artist = libraryArtist.value?.artist
            if (artist != null) {
                update(artist.localToggleLike())
            } else if (page != null) {
                insert(
                    ArtistEntity(
                        id = page.artist.id,
                        name = page.artist.title,
                        channelId = page.artist.channelId,
                        thumbnailUrl = page.artist.thumbnail,
                    ).localToggleLike()
                )
            }
        }
    }

    /** follows the channel on the signed-in YouTube account; flips at once and backs out on failure */
    fun toggleSubscribe() {
        val channelId = _page.value?.artist?.channelId ?: return
        val target = _subscribed.value != true
        _subscribed.value = target
        viewModelScope.launch(Dispatchers.IO) {
            CatalogBackend.subscribeChannel(channelId, target).onFailure {
                _subscribed.value = !target
                reportException(it)
            }
        }
    }

    /** every top song, from the shelf's own page when there is one, else the five the shelf shows */
    suspend fun topSongs(): List<SongItem> {
        val section = _page.value?.sections?.firstOrNull { section ->
            (section.items.firstOrNull() as? SongItem)?.album != null
        } ?: return emptyList()
        val shown = section.items.filterIsInstance<SongItem>()
        val more = section.moreEndpoint ?: return shown
        val all = withContext(Dispatchers.IO) {
            withTimeoutOrNull(8_000) { CatalogBackend.artistItems(more).getOrNull() }
        }?.items?.filterIsInstance<SongItem>()
        return all?.takeIf { it.isNotEmpty() } ?: shown
    }

    /** the + on the release card: saves the album to the library, fetching it first if it's new */
    fun toggleReleaseSaved() {
        val album = release.value?.album ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = database.album(album.browseId).first()
            if (existing != null) {
                database.query { update(existing.album.toggleLike()) }
                return@launch
            }
            CatalogBackend.album(album.browseId).onSuccess { albumPage ->
                database.transaction { insert(albumPage) }
                database.album(album.browseId).first()?.let { saved ->
                    database.query { update(saved.album.toggleLike()) }
                }
            }.onFailure(::reportException)
        }
    }

    private suspend fun findCanvasMotion() {
        if (!context.dataStore.get(ShowArtistVideoKey, true)) return
        // a page that couldn't load (a local artist, no connection) has no songs to look through, and waiting on it would leave the banner unsettled forever
        val page = combine(_page, _loadFailed, ::Pair).first { (page, failed) -> page != null || failed }.first ?: return
        val songs = page.sections
            .firstOrNull { (it.items.firstOrNull() as? SongItem)?.album != null }
            ?.items?.filterIsInstance<SongItem>()
            ?.take(3)
            .orEmpty()
        for (song in songs) {
            val canvas = withContext(Dispatchers.IO) {
                runCatching {
                    CanvasBackend.artistVideoCanvas(TrackQuery(title = song.title, artists = listOf(page.artist.title)))
                }.getOrNull()
            }
            canvas?.preferredAnimationUrl?.let {
                _canvasMotion.value = it
                return
            }
        }
    }

    private fun pickRelease(page: ArtistPage, apple: ArtistEditorial?): ArtistRelease? {
        // albums come first on the page then singles and eps, neither shelf says which it is in a way that survives translation so the order does
        val albumShelves = page.sections.filter { it.items.firstOrNull() is AlbumItem }
        val candidates = albumShelves.flatMapIndexed { shelf, section ->
            section.items.filterIsInstance<AlbumItem>().take(8).map { it to (shelf > 0) }
        }
        val latest = apple?.latestRelease
        val matched = latest?.let { rel ->
            val wanted = normalize(rel.name)
            candidates.firstOrNull { normalize(it.first.title) == wanted }
                ?: candidates.firstOrNull { normalize(it.first.title).startsWith(wanted) || wanted.startsWith(normalize(it.first.title)) }
        }
        val pick = matched
            ?: candidates.maxWithOrNull(compareBy<Pair<AlbumItem, Boolean>> { it.first.year ?: 0 }.thenByDescending { candidates.indexOf(it) })

        if (pick == null) {
            val top = page.sections
                .firstOrNull { (it.items.firstOrNull() as? SongItem)?.album != null }
                ?.items?.firstOrNull() as? SongItem
                ?: return null
            return ArtistRelease(
                label = "Highlight",
                title = top.title,
                subtitle = top.album?.name ?: "Top song",
                thumbnailUrl = top.thumbnail,
                dateLabel = null,
                song = top,
            )
        }

        val (album, fromSingles) = pick
        val date = if (matched != null) latest?.releaseDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } else null
        val isSingle = if (matched != null) latest?.isSingle == true else fromSingles
        val recent = when {
            date != null -> ChronoUnit.DAYS.between(date, LocalDate.now()) in 0..120
            else -> album.year != null && album.year!! >= LocalDate.now().year
        }
        val kind = if (isSingle) "Single" else "Album"
        return ArtistRelease(
            label = if (recent) "New release" else "Latest release",
            title = album.title,
            subtitle = listOfNotNull(
                kind,
                latest?.trackCount?.takeIf { matched != null && it > 1 }?.let { "$it songs" },
            ).joinToString(" · "),
            thumbnailUrl = album.thumbnail,
            dateLabel = date?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
                ?: album.year?.toString(),
            album = album,
        )
    }

    private fun normalize(title: String): String =
        java.text.Normalizer.normalize(title.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), "")
}
