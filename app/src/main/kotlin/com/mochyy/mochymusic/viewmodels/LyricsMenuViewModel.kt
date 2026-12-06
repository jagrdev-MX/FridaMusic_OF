// LyricsMenuViewModel.kt

package com.mochyy.mochymusic.viewmodels

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.LyricsEntity
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.lyrics.LyricsHelper
import com.mochyy.mochymusic.lyrics.LyricsProviderRegistry
import com.mochyy.mochymusic.lyrics.LyricsResult
import com.mochyy.mochymusic.lyrics.LyricsWithProvider
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.utils.NetworkConnectivityObserver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LyricsMenuViewModel
@Inject
constructor(
    private val lyricsHelper: LyricsHelper,
    val database: MusicDatabase,
    private val networkConnectivity: NetworkConnectivityObserver,
) : ViewModel() {
    private var job: Job? = null
    val results = MutableStateFlow(emptyList<LyricsResult>())
    val isLoading = MutableStateFlow(false)

    private val _isNetworkAvailable = MutableStateFlow(false)
    val isNetworkAvailable: StateFlow<Boolean> = _isNetworkAvailable.asStateFlow()

    private val _currentSong = mutableStateOf<Song?>(null)
    val currentSong: State<Song?> = _currentSong

    init {
        viewModelScope.launch {
            networkConnectivity.networkStatus.collect { isConnected ->
                _isNetworkAvailable.value = isConnected
            }
        }

        _isNetworkAvailable.value = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true
        }
    }

    fun setCurrentSong(song: Song) {
        _currentSong.value = song
    }

    fun search(
        mediaId: String,
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
    ) {
        isLoading.value = true
        results.value = emptyList()
        job?.cancel()
        job =
            viewModelScope.launch(Dispatchers.IO) {
                lyricsHelper.getAllLyrics(mediaId, title, artist, duration, album) { result ->
                    results.update {
                        it + result
                    }
                }
                isLoading.value = false
            }
    }

    fun cancelSearch() {
        job?.cancel()
        job = null
    }

    fun refetchLyrics(
        mediaMetadata: MediaMetadata,
        @Suppress("UNUSED_PARAMETER") lyricsEntity: LyricsEntity?,
    ) {
        // off the main thread, this used to block on a full provider lookup inside a database transaction and kept the old row deleted with no lyrics on screen until it finished
        viewModelScope.launch(Dispatchers.IO) {
            // force refresh or the helper's in memory cache hands back the exact result being replaced and the refetch becomes a no op
            val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata, forceRefresh = true)
            // offline, a refetch would replace the lyrics there are with "not found"
            if (lyricsWithProvider.provider == com.mochyy.mochymusic.lyrics.LyricsHelper.NoConnectionProvider) return@launch
            database.query {
                upsert(LyricsEntity.fromLookup(mediaMetadata.id, lyricsWithProvider.lyrics, lyricsWithProvider.provider))
            }
        }
    }

    /** What one lyrics source has for the current song, as shown in the source picker. */
    sealed interface SourceState {
        data object Checking : SourceState
        data object Off : SourceState
        data object Unavailable : SourceState
        data class Available(val candidate: LyricsHelper.ProviderCandidate) : SourceState
    }

    private val _sources = MutableStateFlow<Map<String, SourceState>>(emptyMap())
    val sources: StateFlow<Map<String, SourceState>> = _sources.asStateFlow()
    private var sourcesJob: Job? = null
    private var sourcesFor: String? = null

    // asks every source for this song at once and reports each as it answers so the picker can say which ones have lyrics before the user taps one, results are kept for the song so a pick applies the lyrics already fetched instead of searching again
    fun checkSources(mediaMetadata: MediaMetadata) {
        if (sourcesFor == mediaMetadata.id && _sources.value.isNotEmpty()) return
        sourcesJob?.cancel()
        sourcesFor = mediaMetadata.id
        _sources.value = LyricsProviderRegistry.providerNames.associateWith { SourceState.Checking }
        sourcesJob = viewModelScope.launch(Dispatchers.IO) {
            val providers = lyricsHelper.orderedProviders()
            val listed = providers.map { it.name }.toSet()
            // Sources missing from a saved order (added after it was saved) are still checked.
            val all = providers + LyricsProviderRegistry.providerNames
                .filter { it !in listed }
                .mapNotNull { LyricsProviderRegistry.getProviderByName(it) }
            all.forEachIndexed { order, provider ->
                launch {
                    val state = if (!lyricsHelper.isProviderEnabled(provider)) {
                        SourceState.Off
                    } else {
                        lyricsHelper.fetchCandidate(mediaMetadata, provider, order)
                            ?.let { SourceState.Available(it) }
                            ?: SourceState.Unavailable
                    }
                    _sources.update { it + (provider.name to state) }
                }
            }
        }
    }

    /** Applies a source's already-fetched lyrics to the song straight away. */
    fun useSource(mediaMetadata: MediaMetadata, candidate: LyricsHelper.ProviderCandidate) {
        val choice = LyricsWithProvider(candidate.lyrics, candidate.providerName)
        lyricsHelper.rememberChoice(mediaMetadata.id, choice)
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                upsert(LyricsEntity(mediaMetadata.id, choice.lyrics, choice.provider))
            }
        }
    }

    // stores hand edited lyrics for a song, saved unnder the user edited provider name so the edit is recognisable later and a refetch doesn't silently overwrite something the user typed
    fun saveLyrics(songId: String, lyrics: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.query {
                upsert(LyricsEntity(id = songId, lyrics = lyrics, provider = USER_EDITED))
            }
        }
    }

    companion object {
        const val USER_EDITED = "UserEdited"
    }
}
