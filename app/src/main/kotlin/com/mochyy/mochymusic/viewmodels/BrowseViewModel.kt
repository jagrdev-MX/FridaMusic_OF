// BrowseViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrowseViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val browseId: String? = savedStateHandle.get<String>("browseId")
    private val homeSectionIndex = savedStateHandle.get<Int>("homeSectionIndex") ?: -1
    private val fromNewReleases = savedStateHandle.get<Boolean>("newReleases") == true
    private val fromFeaturedPlaylists = savedStateHandle.get<Boolean>("featuredPlaylists") == true

    val items = MutableStateFlow<List<CatalogItem>?>(null)
    val title = MutableStateFlow<String?>("")
    val failed = MutableStateFlow(false)

    init { reload() }

    fun reload() {
        viewModelScope.launch {
            failed.value = false
            val id = browseId?.takeIf { it.isNotBlank() && it != "null" }
                ?: run { failed.value = true; return@launch }
            val cache = HomeFeedCache(context)
            val sections = if (homeSectionIndex >= 0) cache.loadHomePage()?.sections.orEmpty()
                else emptyList()
            val shelf = sections.getOrNull(homeSectionIndex)?.takeIf { it.endpoint?.browseId == id }
                ?: sections.firstOrNull { it.endpoint?.browseId == id && (!fromFeaturedPlaylists || it.isFeaturedPlaylistsShelf()) }
                ?: if (fromFeaturedPlaylists) CatalogBackend.home().getOrNull()?.sections
                    ?.firstOrNull { it.endpoint?.browseId == id && it.isFeaturedPlaylistsShelf() } else null
            val fallback = shelf?.items.orEmpty()
            val isNewReleases = fromNewReleases || shelf?.isNewReleasesShelf() == true
            if (fromFeaturedPlaylists) {
                title.value = shelf?.title
                items.value = fallback.filterIsInstance<PlaylistItem>().distinctBy { it.id }
                // This catalog endpoint may be a moods page, not the playlists Home displayed.
                // Its verified Home shelf is the destination for this editorial arrow.
                if (id == "FEmusic_moods_and_genres") {
                    failed.value = items.value.isNullOrEmpty()
                    return@launch
                }
            }
            CatalogBackend.browse(id, null).onSuccess { result ->
                val remote = result.items.flatMap { it.items }
                if (fromFeaturedPlaylists) {
                    val playlists = remote.filterIsInstance<PlaylistItem>()
                    if (playlists.isNotEmpty() && playlists.size == remote.size) {
                        title.value = shelf?.title ?: result.title
                        items.value = playlists.distinctBy { it.id }
                    } else {
                        failed.value = fallback.isEmpty()
                    }
                    return@onSuccess
                }
                if (remote.isNotEmpty() && (!isNewReleases || remote.any { it is AlbumItem })) {
                    title.value = result.title ?: shelf?.title
                    items.value = if (isNewReleases) remote.filterIsInstance<AlbumItem>() else remote
                } else {
                    val albums: List<CatalogItem> = if (isNewReleases) releaseAlbumsFromCatalog(id, null, cache, browseAlreadyTried = true)
                        .filterExplicit(context.dataStore.get(HideExplicitKey, false)) else emptyList()
                    title.value = shelf?.title ?: result.title
                    items.value = if (isNewReleases) albums else fallback
                    if (isNewReleases && albums.isEmpty()) failed.value = true
                }
            }.onFailure {
                if (isNewReleases) {
                    val albums = releaseAlbumsFromCatalog(id, null, cache, browseAlreadyTried = true)
                        .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                    title.value = shelf?.title
                    items.value = albums
                    failed.value = albums.isEmpty()
                    reportException(it)
                } else if (fallback.isNotEmpty()) {
                    title.value = shelf?.title
                    items.value = fallback
                } else {
                    failed.value = true
                    reportException(it)
                }
            }
        }
    }
}
