// GenreViewModel.kt

package com.mochyy.mochymusic.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.BrowseResult
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GenreViewModel
@Inject
constructor(
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val browseId = savedStateHandle.get<String>("browseId")!!
    private val params = savedStateHandle.get<String>("params")?.takeIf { it != "null" }

    val result = MutableStateFlow<BrowseResult?>(null)

    val communityPlaylists = MutableStateFlow<List<CommunityPlaylistItem>?>(null)

    init {
        viewModelScope.launch {
            CatalogBackend.browse(browseId, params)
                .onSuccess { page ->
                    result.value = page
                    loadCommunity(page)
                }
                .onFailure {
                    reportException(it)
                    result.value = BrowseResult(title = null, items = emptyList())
                }
        }
    }

    private suspend fun loadCommunity(page: BrowseResult) {
        val candidates = page.items
            .asSequence()
            .flatMap { it.items.asSequence() }
            .filterIsInstance<PlaylistItem>()
            .distinctBy { it.id }
            .take(3)
            .toList()

        if (candidates.isEmpty()) {
            communityPlaylists.value = emptyList()
            return
        }

        val resolved = java.util.Collections.synchronizedList(mutableListOf<CommunityPlaylistItem>())
        coroutineScope {
            candidates.map { playlist ->
                launch(Dispatchers.IO) {
                    CatalogBackend.playlist(playlist.id).onSuccess { detail ->
                        val songs = detail.songs.take(6)
                        if (songs.isNotEmpty()) {
                            resolved.add(
                                CommunityPlaylistItem(
                                    playlist.copy(
                                        songCountText = detail.playlist.songCountText
                                            ?: playlist.songCountText
                                    ),
                                    songs,
                                )
                            )
                        }
                    }
                }
            }.forEach { it.join() }
        }
        communityPlaylists.value = resolved.toList()
    }
}
