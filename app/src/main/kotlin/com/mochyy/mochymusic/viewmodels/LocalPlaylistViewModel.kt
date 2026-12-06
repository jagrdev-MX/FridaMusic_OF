// LocalPlaylistViewModel.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.constants.HideVideoSongsKey
import com.mochyy.mochymusic.constants.PlaylistSongSortDescendingKey
import com.mochyy.mochymusic.constants.PlaylistSongSortType
import com.mochyy.mochymusic.constants.PlaylistSongSortTypeKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.PlaylistSong
import com.mochyy.mochymusic.db.entities.PlaylistTransition
import com.mochyy.mochymusic.extensions.reversed
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.mixit.MixItFallbackMode
import com.mochyy.mochymusic.playlistcover.PlaylistCovers
import com.mochyy.mochymusic.utils.SyncUtils
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class LocalPlaylistViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val playlistId = savedStateHandle.get<String>("playlistId")!!
    val startInMixIt: Boolean = savedStateHandle.get<Boolean>("mixIt") ?: false
    val playlist =
        database
            .playlist(playlistId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // the same two way merge as the automatic sync, so songs added here that youtube doesn't have yet stay instead of being wiped
    suspend fun syncNow(): Boolean {
        val browseId = playlist.value?.playlist?.browseId ?: return false
        return syncUtils.syncPlaylistNow(browseId, playlistId)
    }

    /** Custom Mix It transitions saved for consecutive song pairs in this playlist. */
    val transitions: StateFlow<Map<Pair<String, String>, PlaylistTransition>> =
        database
            .playlistTransitions(playlistId)
            .map { list -> list.associateBy { it.fromSongId to it.toSongId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setMixItEnabled(enabled: Boolean) {
        database.query { setPlaylistMixItEnabled(playlistId, enabled) }
    }

    fun setMixItFallback(fallback: MixItFallbackMode) {
        val stored = if (fallback == MixItFallbackMode.APP_DEFAULT) null else fallback.name
        database.query { setPlaylistMixItFallback(playlistId, stored) }
    }

    fun clearAllTransitions() {
        database.query { clearPlaylistTransitions(playlistId) }
    }

    // where an imported playlist came from, for crediting whoever made it there
    val imported =
        database
            .importedPlaylist(playlistId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val playlistSongs: StateFlow<List<PlaylistSong>> =
        combine(
            database.playlistSongs(playlistId),
            context.dataStore.data
                .map {
                    Triple(
                        it[PlaylistSongSortTypeKey].toEnum(PlaylistSongSortType.CUSTOM),
                        it[PlaylistSongSortDescendingKey] ?: true,
                        it[HideVideoSongsKey] ?: false
                    )
                }.distinctUntilChanged(),
        ) { songs, (sortType, sortDescending, hideVideoSongs) ->
            val filteredSongs = if (hideVideoSongs) {
                songs.filter { !it.song.song.isVideo }
            } else {
                songs
            }
            when (sortType) {
                PlaylistSongSortType.CUSTOM -> filteredSongs
                PlaylistSongSortType.CREATE_DATE -> filteredSongs.sortedBy { it.map.id }
                PlaylistSongSortType.NAME -> {
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    filteredSongs.sortedWith(compareBy(collator) { it.song.song.title })
                }
                PlaylistSongSortType.ARTIST -> {
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    filteredSongs
                        .sortedWith(compareBy(collator) { song -> song.song.artists.joinToString("") { it.name } })
                        .groupBy { it.song.album?.title }
                        .flatMap { (_, songsByAlbum) ->
                            songsByAlbum.sortedBy {
                                it.song.artists.joinToString(
                                    ""
                                ) { it.name }
                            }
                        }
                }

                PlaylistSongSortType.PLAY_TIME -> filteredSongs.sortedBy { it.song.song.totalPlayTime }
            }.reversed(sortDescending && sortType != PlaylistSongSortType.CUSTOM)
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {

            playlist.first { it != null }?.playlist?.browseId?.let { browseId ->
                syncUtils.syncPlaylist(browseId, playlistId)
            }
        }

        // a generated cover takes its colours from the playlist's top song and carries its title so when either changes it is drawn again, and any other cover like a picture the user chose, a remote playlist's own image or the collage of songs is left exactly as it is
        viewModelScope.launch {
            combine(playlist.filterNotNull(), database.playlistSongs(playlistId)) { entity, songs ->
                val top = songs.minWithOrNull(compareBy({ it.map.position }, { it.map.id }))?.song
                Triple(entity.playlist, top?.id, top?.song?.thumbnailUrl)
            }
                .distinctUntilChanged()
                .collect { (entity, topSongId, artworkUrl) ->
                    PlaylistCovers.refreshIfStale(context, database, entity, topSongId, artworkUrl)
                }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val sortedSongs =
                database.playlistSongs(playlistId).first().sortedWith(compareBy({ it.map.position }, { it.map.id }))
            if (sortedSongs.indices.any { sortedSongs[it].map.position != it }) {
                database.transaction {
                    sortedSongs.forEachIndexed { index, playlistSong ->
                        if (playlistSong.map.position != index) {
                            update(playlistSong.map.copy(position = index))
                        }
                    }
                }
            }
        }
    }
}
