// NewReleaseViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.constants.HideExplicitKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.reportException
import com.mochyy.mochymusic.utils.withoutAi
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NewReleaseViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    private val database: MusicDatabase,
) : ViewModel() {
    private val _newReleaseAlbums = MutableStateFlow<List<AlbumItem>?>(null)
    val newReleaseAlbums = _newReleaseAlbums.asStateFlow()
    val failed = MutableStateFlow(false)

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            failed.value = false
            _newReleaseAlbums.value = null
            CatalogBackend.newReleaseAlbums()
                .onSuccess { albums ->
                    _newReleaseAlbums.value = prioritizeReleaseAlbums(
                        albums.filterExplicit(context.dataStore.get(HideExplicitKey, false)).withoutAi(), database)
                }
                .onFailure {
                    failed.value = true
                    _newReleaseAlbums.value = emptyList()
                    reportException(it)
                }
        }
    }
}
