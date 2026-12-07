// OnlineSearchSuggestionViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.module.catalog.CatalogItem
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    init {
        viewModelScope.launch {
            query
                .flatMapLatest { query ->
                    if (query.isEmpty()) {
                        database.searchHistory().map { history ->
                            SearchSuggestionViewState(
                                history = history,
                            )
                        }
                    } else {
                        val activeService = if (!com.mochyy.mochymusic.utils.OfflineMode.isOn) {
                            ServiceHomeProvider.activeModule(context)
                        } else null

                        if (activeService != null) {
                            // Active service module (Spotify, Apple Music, etc.) directly powers live search suggestions
                            delay(180)
                            val searchRes = withContext(Dispatchers.IO) {
                                runCatching { activeService.search(query, limit = 8) }.getOrNull()
                            }
                            val queries = buildList {
                                searchRes?.artists?.take(3)?.forEach { add(it.name) }
                                searchRes?.tracks?.take(4)?.forEach { add("${it.title} ${it.artist}".trim()) }
                                searchRes?.albums?.take(2)?.forEach { add(it.name) }
                            }.distinct().take(6)

                            val importSource = when (activeService.serviceId) {
                                ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
                                ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
                                else -> ImportSource.OTHER
                            }
                            val matcher = if (CatalogBackend.isAvailable.value) {
                                TrackMatcher(ImportMatches.get(context), importSource)
                            } else null
                            val matchedItems = withContext(Dispatchers.IO) {
                                try {
                                    searchRes?.tracks?.take(4)?.map { track ->
                                        ServiceHomeProvider.toPlayableSongItem(track, activeService.serviceId, matcher)
                                    }.orEmpty().distinctBy { it.id }
                                } finally {
                                    matcher?.flush()
                                }
                            }
                            database
                                .searchHistory(query)
                                .map { it.take(3) }
                                .map { history ->
                                    SearchSuggestionViewState(
                                        history = history,
                                        suggestions = queries.filter { q -> history.none { it.query.equals(q, ignoreCase = true) } },
                                        items = matchedItems,
                                        isFromLink = false,
                                    )
                                }
                        } else if (com.mochyy.mochymusic.utils.OfflineMode.isOn || !CatalogBackend.isAvailable.value) {
                            // local-only mode: search only the device library with zero network requests
                            combine(
                                database.searchHistory(query).map { it.take(3) },
                                database.searchSongs(query, OfflinePreviewSize),
                                database.searchAlbums(query, OfflinePreviewSize),
                                database.searchArtists(query, OfflinePreviewSize),
                                database.searchPlaylists(query, OfflinePreviewSize),
                            ) { history, songs, albums, artists, playlists ->
                                SearchSuggestionViewState(
                                    history = history,
                                    items = com.mochyy.mochymusic.ui.screens.library.searchLibrary(
                                        query, songs, artists, albums, playlists,
                                    ),
                                )
                            }
                        } else {
                            val parsedUrl = MediaUrlParser.parse(query)
                            val parsedItem = if (parsedUrl != null) fetchParsedUrlItem(parsedUrl) else null

                            val result = if (parsedUrl != null) null else CatalogBackend.searchSuggestions(query).getOrNull()
                            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)

                            database
                                .searchHistory(query)
                                .map { it.take(3) }
                                .map { history ->
                                    SearchSuggestionViewState(
                                        history = history,
                                        suggestions =
                                        result
                                            ?.queries
                                            ?.filter { suggestionQuery ->
                                                history.none { it.query == suggestionQuery }
                                            }
                                            // a suggestion repeated twice gave two rows the same key and closed the app
                                            ?.distinct()
                                            .orEmpty(),
                                        items = listOfNotNull(parsedItem) +
                                        result
                                            ?.recommendedItems
                                            ?.distinctBy { it.id }
                                            ?.filter { it.id != parsedItem?.id }
                                            ?.filterExplicit(hideExplicit)
                                            ?.filterVideoSongs(hideVideoSongs)
                                            .orEmpty(),
                                        isFromLink = parsedUrl != null
                                    )
                                }
                        }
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
        } catch (_: Exception) {
            null
        }
    }
}

data class SearchSuggestionViewState(
    val history: List<SearchHistory> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val items: List<CatalogItem> = emptyList(),
    val isFromLink: Boolean = false,
)

/** how many of each kind offline search shows */
private const val OfflinePreviewSize = 8
