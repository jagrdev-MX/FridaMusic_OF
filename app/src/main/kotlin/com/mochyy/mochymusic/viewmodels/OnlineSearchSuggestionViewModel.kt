// OnlineSearchSuggestionViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.module.catalog.MediaUrlParser
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.SearchHistory
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class OnlineSearchSuggestionViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    database: MusicDatabase,
) : ViewModel() {
    val query = MutableStateFlow("")
    private val _viewState = MutableStateFlow(SearchSuggestionViewState())
    val viewState = _viewState.asStateFlow()
    private val retrySignal = MutableStateFlow(0)

    fun retry() { retrySignal.value++ }

    init {
        viewModelScope.launch {
            combine(query, retrySignal) { text, _ -> text }
                .flatMapLatest { text ->
                    flow {
                        emit(SearchSuggestionViewState(query = text, status = SearchSuggestionStatus.Loading))
                        if (text.isEmpty()) {
                            if (!com.mochyy.mochymusic.utils.OfflineMode.isOn && CatalogBackend.isAvailable.value &&
                                UserRecommendationsCache.songs.value.isEmpty()
                            ) {
                                val home = try {
                                    withTimeoutOrNull(SearchTimeoutMs) { CatalogBackend.home().getOrThrow() }
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) { null }
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                UserRecommendationsCache.songs.value = home?.sections
                                    ?.filterNot { it.isSpeedDial }
                                    ?.flatMap { it.items.filterIsInstance<SongItem>() }
                                    ?.distinctBy { it.id }
                                    ?.filterExplicit(hideExplicit)
                                    ?.filterVideoSongs(hideVideoSongs)
                                    ?.take(5).orEmpty()
                            }
                            emitAll(combine(database.searchHistory(), UserRecommendationsCache.songs) { history, songs ->
                                SearchSuggestionViewState(
                                    query = text, history = history,
                                    recommendedSongs = if (com.mochyy.mochymusic.utils.OfflineMode.isOn ||
                                        !CatalogBackend.isAvailable.value) emptyList() else songs.take(5),
                                )
                            })
                        } else {
                            delay(120)
                            val activeService = if (!com.mochyy.mochymusic.utils.OfflineMode.isOn)
                                ServiceHomeProvider.activeModule(context) else null
                            if (activeService != null) {
                                val searchRes = withTimeout(SearchTimeoutMs) {
                                    withContext(Dispatchers.IO) { activeService.search(text, limit = 8) }
                                }
                                val queries = buildList {
                                    searchRes.artists.take(3).forEach { add(it.name) }
                                    searchRes.tracks.take(4).forEach { add("${it.title} ${it.artist}".trim()) }
                                    searchRes.albums.take(2).forEach { add(it.name) }
                                }.distinct().take(5)
                                val importSource = when (activeService.serviceId) {
                                    ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
                                    ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
                                    else -> ImportSource.OTHER
                                }
                                val matcher = if (CatalogBackend.isAvailable.value)
                                    TrackMatcher(ImportMatches.get(context), importSource) else null
                                val matchedItems = withTimeout(SearchTimeoutMs) {
                                    withContext(Dispatchers.IO) {
                                        try {
                                            searchRes.tracks.take(6).map { track ->
                                                ServiceHomeProvider.toPlayableSongItem(track, activeService.serviceId, matcher)
                                            }.distinctBy { it.id }
                                        } finally { matcher?.flush() }
                                    }
                                }
                                emitAll(database.searchHistory(text).map { history ->
                                    val top = matchedItems.take(3)
                                    SearchSuggestionViewState(
                                        query = text, history = history.take(3),
                                        suggestions = queries.filter { q -> history.none { it.query.equals(q, true) } },
                                        topMatches = top, recommendedSongs = matchedItems.drop(3).take(3),
                                    )
                                })
                            } else if (com.mochyy.mochymusic.utils.OfflineMode.isOn || !CatalogBackend.isAvailable.value) {
                                emitAll(combine(
                                    database.searchHistory(text).map { it.take(3) },
                                    database.searchSongs(text, OfflinePreviewSize),
                                    database.searchAlbums(text, OfflinePreviewSize),
                                    database.searchArtists(text, OfflinePreviewSize),
                                    database.searchPlaylists(text, OfflinePreviewSize),
                                ) { history, songs, albums, artists, playlists ->
                                    SearchSuggestionViewState(
                                        query = text, history = history,
                                        items = com.mochyy.mochymusic.ui.screens.library.searchLibrary(
                                            text, songs, artists, albums, playlists,
                                        ).distinctBy { it.id },
                                        status = SearchSuggestionStatus.Offline,
                                    )
                                })
                            } else {
                                val parsedUrl = MediaUrlParser.parse(text)
                                val parsedItem = if (parsedUrl != null) withTimeout(SearchTimeoutMs) {
                                    fetchParsedUrlItem(parsedUrl)
                                } else null
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                var providerFailed = false
                                val result = if (parsedUrl != null) null else try {
                                    withTimeout(SearchTimeoutMs) { CatalogBackend.searchSuggestions(text).getOrThrow() }
                                } catch (cancel: CancellationException) {
                                    if (cancel !is kotlinx.coroutines.TimeoutCancellationException) throw cancel
                                    providerFailed = true
                                    null
                                } catch (_: Exception) {
                                    providerFailed = true
                                    null
                                }
                                val rawItems = (listOfNotNull(parsedItem) + result?.recommendedItems.orEmpty())
                                    .distinctBy { it.id }.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs)
                                val suggestedSongs = rawItems.filterIsInstance<SongItem>()
                                val extraSongs = if (parsedUrl == null && suggestedSongs.size < 3) try {
                                    withTimeout(SearchTimeoutMs) {
                                        CatalogBackend.search(text, SearchFilter.FILTER_SONG).getOrThrow().items
                                            .filterIsInstance<SongItem>().filterExplicit(hideExplicit)
                                            .filterVideoSongs(hideVideoSongs).take(6)
                                    }
                                } catch (cancel: CancellationException) {
                                    if (cancel !is kotlinx.coroutines.TimeoutCancellationException) throw cancel
                                    emptyList()
                                } catch (_: Exception) { emptyList() } else emptyList()
                                val songs = (suggestedSongs + extraSongs).distinctBy { it.id }
                                val top = songs.take(3)
                                val topIds = top.mapTo(HashSet()) { it.id }
                                val recs = (songs.drop(3) + UserRecommendationsCache.songs.value)
                                    .distinctBy { it.id }.filter { it.id !in topIds }
                                    .filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).take(3)
                                val recIds = recs.mapTo(HashSet()) { it.id }
                                val other = rawItems.filterNot { it is SongItem && (it.id in topIds || it.id in recIds) }
                                emitAll(database.searchHistory(text).map { history ->
                                    SearchSuggestionViewState(
                                        query = text, history = history.take(3),
                                        suggestions = result?.queries.orEmpty().distinct().filter { q ->
                                            history.none { it.query.equals(q, true) }
                                        }.take(5),
                                        topMatches = top, recommendedSongs = recs, items = other,
                                        isFromLink = parsedUrl != null,
                                        status = if (providerFailed && rawItems.isEmpty() && extraSongs.isEmpty())
                                            SearchSuggestionStatus.Error else SearchSuggestionStatus.Success,
                                    )
                                })
                            }
                        }
                    }.catch { cause ->
                        if (cause is CancellationException && cause !is kotlinx.coroutines.TimeoutCancellationException) throw cause
                        emit(SearchSuggestionViewState(query = text, status = SearchSuggestionStatus.Error))
                    }
                }.collect {
                    _viewState.value = it
                }
        }
    }

    private suspend fun fetchParsedUrlItem(parsedUrl: MediaUrlParser.ParsedUrl): CatalogItem? {
        return try {
            when (parsedUrl) {
                is MediaUrlParser.ParsedUrl.Track -> CatalogBackend.queue(listOf(parsedUrl.id)).getOrNull()?.firstOrNull()
                is MediaUrlParser.ParsedUrl.Artist -> CatalogBackend.artist(parsedUrl.id).getOrNull()?.artist
                is MediaUrlParser.ParsedUrl.Album -> CatalogBackend.album(parsedUrl.id, withSongs = false).getOrNull()?.album
                is MediaUrlParser.ParsedUrl.Playlist -> CatalogBackend.playlist(parsedUrl.id).getOrNull()?.playlist
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }
}

data class SearchSuggestionViewState(
    val query: String = "",
    val history: List<SearchHistory> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val topMatches: List<SongItem> = emptyList(),
    val recommendedSongs: List<SongItem> = emptyList(),
    val items: List<CatalogItem> = emptyList(),
    val isFromLink: Boolean = false,
    val status: SearchSuggestionStatus = SearchSuggestionStatus.Success,
)

enum class SearchSuggestionStatus { Loading, Success, Error, Offline }

private object UserRecommendationsCache {
    val songs = MutableStateFlow<List<SongItem>>(emptyList())
}

private const val SearchTimeoutMs = 8_000L

/** how many of each kind offline search shows */
private const val OfflinePreviewSize = 8
