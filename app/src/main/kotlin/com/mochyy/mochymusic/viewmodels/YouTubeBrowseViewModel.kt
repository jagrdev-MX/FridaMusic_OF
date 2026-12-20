// YouTubeBrowseViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.BrowseResult
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.HideYoutubeShortsKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeBrowseViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val browseId = savedStateHandle.get<String>("browseId")?.takeIf { it.isNotBlank() && it != "null" }
    private val params = savedStateHandle.get<String>("params")
    private val homeSectionIndex = savedStateHandle.get<Int>("homeSectionIndex") ?: -1
    private val fromNewReleases = savedStateHandle.get<Boolean>("newReleases") == true

    val result = MutableStateFlow<BrowseResult?>(null)
    val failed = MutableStateFlow(false)

    init { reload() }

    fun reload() {
        viewModelScope.launch {
            failed.value = false
            val id = browseId ?: run { failed.value = true; return@launch }
            val cache = HomeFeedCache(context)
            val sections = if (homeSectionIndex >= 0) cache.loadHomePage()?.sections.orEmpty() else emptyList()
            val matchesEndpoint: (com.mochyy.mochymusic.module.catalog.HomePage.Section) -> Boolean = {
                it.endpoint?.browseId == id && it.endpoint?.params.orEmpty() == params.orEmpty()
            }
            val shelf = sections.getOrNull(homeSectionIndex)?.takeIf(matchesEndpoint)
                ?: sections.firstOrNull(matchesEndpoint)
            val isNewReleases = fromNewReleases || shelf?.isNewReleasesShelf() == true
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
            val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, true)
            suspend fun recoveredItems(): List<CatalogItem> {
                if (!isNewReleases) return shelf?.items.orEmpty()
                val albums = releaseAlbumsFromCatalog(id, params, cache, browseAlreadyTried = true)
                if (albums.isEmpty()) failed.value = true
                return albums
            }
            CatalogBackend
                .browse(id, params)
                .onSuccess { remote ->
                    val filtered = remote.filterExplicit(hideExplicit)
                        .filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)
                    val hasExpectedItems = filtered.items.any { group ->
                        group.items.any { !isNewReleases || it is AlbumItem }
                    }
                    val page = if (hasExpectedItems) {
                        if (isNewReleases) filtered.copy(items = filtered.items.map { group ->
                            group.copy(items = group.items.filterIsInstance<AlbumItem>())
                        }) else filtered
                    } else {
                        val recovered = recoveredItems()
                        if (recovered.isEmpty()) filtered.copy(items = emptyList()) else remote.copy(
                            title = remote.title ?: shelf?.title,
                            items = listOf(BrowseResult.Item(items = recovered)),
                        ).filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs)
                            .filterYoutubeShorts(hideYoutubeShorts)
                    }
                    result.value = page
                }.onFailure {
                    reportException(it)
                    val recovered = recoveredItems()
                    if (recovered.isNotEmpty()) {
                        result.value = BrowseResult(
                            title = shelf?.title,
                            items = listOf(BrowseResult.Item(items = recovered)),
                        ).filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs)
                            .filterYoutubeShorts(hideYoutubeShorts)
                    } else {
                        failed.value = true
                    }
                }
        }
    }
}
