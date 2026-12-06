// OnlineSearchViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HideYoutubeShortsKey
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.importer.toImportedTrack
import com.mochyy.mochymusic.models.ItemsPage
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.catalog.SearchSummaryPage
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.module.catalog.filterVideoSongs
import com.mochyy.mochymusic.module.catalog.filterYoutubeShorts
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class OnlineSearchSource(val serviceId: String?, val label: String) {
    YOUTUBE(null, "YouTube"),
    SPOTIFY(ServiceIds.SPOTIFY, "Spotify"),
    APPLE_MUSIC(ServiceIds.APPLE_MUSIC, "Apple Music"),
}

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    // navigation already decoded it, decoding again turned a typed + into a space
    val query = savedStateHandle.get<String>("query").orEmpty()
    val filter = MutableStateFlow<com.mochyy.mochymusic.module.catalog.SearchFilter?>(null)
    var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()

    val availableSources: List<OnlineSearchSource> = buildList {
        add(OnlineSearchSource.YOUTUBE)
        if (ServiceIntegrationBackend.isSignedIn(ServiceIds.SPOTIFY)) add(OnlineSearchSource.SPOTIFY)
        if (ServiceIntegrationBackend.isSignedIn(ServiceIds.APPLE_MUSIC)) add(OnlineSearchSource.APPLE_MUSIC)
    }

    val searchSource = MutableStateFlow(OnlineSearchSource.YOUTUBE)
    val serviceResults = mutableStateMapOf<OnlineSearchSource, IntegrationSearchResult?>()
    var serviceSearching by mutableStateOf(false)
    var serviceBusyTrackKey by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch {
            val spotifyClientMode = runCatching { context.dataStore.get(SpotifyClientModeKey, false) }.getOrDefault(false)
            if (spotifyClientMode && OnlineSearchSource.SPOTIFY in availableSources) {
                selectSource(OnlineSearchSource.SPOTIFY)
            }
        }
        viewModelScope.launch {
            filter.collect { filter ->
                if (filter == null) {
                    if (summaryPage == null) {
                        CatalogBackend
                            .searchSummary(query)
                            .onSuccess {
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                                summaryPage =
                                    it.filterExplicit(
                                        hideExplicit,
                                    ).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts).withoutRepeats()
                            }.onFailure {
                                reportException(it)
                            }
                    }
                } else {
                    if (viewStateMap[filter.value] == null) {
                        CatalogBackend
                            .search(query, filter)
                            .onSuccess { result ->
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                                viewStateMap[filter.value] =
                                    ItemsPage(
                                        result.items
                                            .distinctBy { it.id }
                                            .filterExplicit(
                                                hideExplicit,
                                            )
                                            .filterVideoSongs(hideVideoSongs)
                                            .filterYoutubeShorts(hideYoutubeShorts),
                                        result.continuation,
                                    )
                            }.onFailure {
                                reportException(it)
                            }
                    }
                }
            }
        }
    }

    // youtube sometimes lists the same song twice in one section, and two rows with one key closed the app
    private fun SearchSummaryPage.withoutRepeats() =
        copy(summaries = summaries.map { section -> section.copy(items = section.items.distinctBy { it.id }) })

    fun loadMore() {
        val filter = filter.value?.value
        viewModelScope.launch {
            if (filter == null) return@launch
            val viewState = viewStateMap[filter] ?: return@launch
            val continuation = viewState.continuation
            if (continuation != null) {
                val searchResult =
                    CatalogBackend.searchContinuation(continuation).getOrNull() ?: return@launch
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
                val newItems = searchResult.items
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                viewStateMap[filter] = ItemsPage(
                    (viewState.items + newItems).distinctBy { it.id },
                    searchResult.continuation
                )
            }
        }
    }

    fun selectSource(source: OnlineSearchSource) {
        searchSource.value = source
        val serviceId = source.serviceId ?: return
        if (serviceResults[source] != null || query.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceSearching = true }
            val result = runCatching {
                ServiceIntegrationBackend.search(serviceId, query, limit = 20)
            }.getOrElse { IntegrationSearchResult() }
            withContext(Dispatchers.Main) {
                serviceResults[source] = result
                serviceSearching = false
            }
        }
    }

    fun playServiceTrack(
        track: IntegrationTrack,
        source: OnlineSearchSource,
        playerConnection: PlayerConnection,
    ) {
        val importSource = if (source == OnlineSearchSource.SPOTIFY) ImportSource.SPOTIFY else ImportSource.APPLE_MUSIC
        val key = "${track.id ?: track.title}|${track.artist}"
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val matcher = TrackMatcher(ImportMatches.get(context), importSource)
                val matched = matcher.match(track.toImportedTrack())
                matcher.flush()
                if (matched != null) {
                    withContext(Dispatchers.Main) {
                        playerConnection.playQueue(YouTubeQueue.radio(matched.toMediaMetadata()))
                    }
                } else {
                    TopToaster.show("Could not match \"${track.title}\" for playback", thumbnail = track.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }

    fun startServiceRadio(
        seed: IntegrationTrack,
        source: OnlineSearchSource,
        playerConnection: PlayerConnection,
    ) {
        val serviceId = source.serviceId ?: return
        val importSource = if (source == OnlineSearchSource.SPOTIFY) ImportSource.SPOTIFY else ImportSource.APPLE_MUSIC
        val key = "${seed.id ?: seed.title}|${seed.artist}"
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { serviceBusyTrackKey = key }
            try {
                val recs = ServiceIntegrationBackend.recommendations(
                    serviceId = serviceId,
                    seedTracks = listOfNotNull(seed.id),
                    limit = 16,
                )
                val candidates = (listOf(seed) + recs).distinctBy { it.id ?: "${it.title}|${it.artist}" }
                val matcher = TrackMatcher(ImportMatches.get(context), importSource)
                val gate = Semaphore(4)
                val items = coroutineScope {
                    candidates.take(15).map { t ->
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
                    TopToaster.show("Started ${source.label} Radio (${items.size} tracks)", thumbnail = seed.artworkUrl)
                } else {
                    TopToaster.show("Could not build radio for \"${seed.title}\"", thumbnail = seed.artworkUrl)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (serviceBusyTrackKey == key) serviceBusyTrackKey = null
                }
            }
        }
    }
}
