// YouTubeQueue.kt

package com.mochyy.mochymusic.playback.queues

import androidx.media3.common.MediaItem
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.module.catalog.NextResult
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.utils.AiMusicFilter
import com.mochyy.mochymusic.utils.NotRecommended
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class YouTubeQueue(
    private var endpoint: WatchEndpoint,
    override val preloadItem: MediaMetadata? = null,
) : Queue {
    private var continuation: String? = null
    private var failedPageLoads = 0

    override val isSongRadio: Boolean get() = isSongRadioEndpoint(endpoint)

    override suspend fun getInitialStatus(): Queue.Status {
        return withContext(IO) {
            val seedId = preloadItem?.id ?: endpoint.videoId
            if (seedId != null && seedId.startsWith("LOCAL_")) {
                val localItem = preloadItem?.toMediaItem()
                return@withContext Queue.Status(
                    title = preloadItem?.title,
                    items = listOfNotNull(localItem),
                    mediaItemIndex = 0,
                )
            }

            var lastException: Throwable? = null

            for (attempt in 0..MAX_RETRIES) {
                try {
                    var nextResult = CatalogBackend.next(endpoint, continuation).getOrThrow()

                    // a bare video id endpoint or a signed out session often returns just the song itself, even with a continuation that yields nothing similar, so with one item or less always upgrade to the song's radio station
                    if (nextResult.items.size <= 1) {
                        radioEndpoint()?.let { radio ->
                            CatalogBackend.next(radio).getOrNull()
                                ?.takeIf { it.items.size > nextResult.items.size }
                                ?.let { nextResult = it }
                        }
                    }

                    // the other way round, if the radio itself came back with one song or less try the bare video id which can resolve via the automix preview before falling back to related and artist songs
                    if (nextResult.items.size <= 1 && isSongRadioEndpoint(endpoint) && seedId != null) {
                        CatalogBackend.next(WatchEndpoint(videoId = seedId)).getOrNull()
                            ?.takeIf { it.items.size > nextResult.items.size }
                            ?.let { nextResult = it }
                    }

                    val mix = isMix()
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    var items = nextResult.items.map { it.toMediaItem() }
                    var index = nextResult.currentIndexFor(seedId)

                    // if youtube's radio or up next still gave one track or less, fill in similar songs from the related tab and as a last resort the artist's tracks so radio never stalls
                    if (mix && items.size <= 1 && seedId != null) {
                        val extra = fallbackSimilarItems(seedId, nextResult.relatedEndpoint)
                        if (extra.isNotEmpty()) {
                            val seed = items.firstOrNull() ?: preloadItem?.toMediaItem()
                            val combined = buildList {
                                if (seed != null) add(seed)
                                extra.forEach { candidate ->
                                    if (candidate.mediaId != seedId) add(candidate)
                                }
                            }.distinctBy { it.mediaId }
                            if (combined.size > items.size) {
                                items = combined
                                index = 0
                            }
                        }
                    }

                    if (!mix) {
                        return@withContext Queue.Status(title = nextResult.title, items = items, mediaItemIndex = index)
                    }
                    // the song you started from still plays even if you hid it or it's ai, only what youtube adds around it goes
                    val dropped = droppedFromMix()
                    return@withContext Queue.Status(
                        title = nextResult.title,
                        items = items.filterIndexed { i, item -> i == index || !dropped(item) },
                        mediaItemIndex = index - items.take(index).count(dropped),
                    )
                } catch (e: Exception) {
                    lastException = e
                    // If RDAMVM failed, retry with bare videoId; if bare videoId failed, retry with RDAMVM.
                    if (isSongRadioEndpoint(endpoint) && seedId != null) {
                        endpoint = WatchEndpoint(videoId = seedId)
                    } else {
                        radioEndpoint()?.let { endpoint = it }
                    }
                    if (attempt < MAX_RETRIES) delay(RETRY_DELAY_MS * (attempt + 1))
                }
            }

            // final fallback, even if the backend failed on all retries try related or artist tracks so start radio still queues similar songs around the selected track
            if (seedId != null && isMix()) {
                val extra = fallbackSimilarItems(seedId, relatedEndpoint = null)
                val seed = preloadItem?.toMediaItem()
                if (extra.isNotEmpty() || seed != null) {
                    val dropped = droppedFromMix()
                    val combined = buildList {
                        if (seed != null) add(seed)
                        extra.forEach { candidate ->
                            if (candidate.mediaId != seedId && !dropped(candidate)) add(candidate)
                        }
                    }.distinctBy { it.mediaId }
                    if (combined.isNotEmpty()) {
                        return@withContext Queue.Status(title = preloadItem?.title, items = combined, mediaItemIndex = 0)
                    }
                }
            }

            throw lastException ?: Exception("Failed to get initial status")
        }
    }

    private suspend fun fallbackSimilarItems(
        seedId: String,
        relatedEndpoint: com.mochyy.mochymusic.module.catalog.BrowseEndpoint?,
    ): List<MediaItem> {
        val resolvedRelated = relatedEndpoint
            ?: runCatching { CatalogBackend.next(WatchEndpoint(videoId = seedId)).getOrNull()?.relatedEndpoint }.getOrNull()
        val relatedSongs = resolvedRelated?.let { ep ->
            runCatching { CatalogBackend.related(ep).getOrNull()?.songs.orEmpty().map { it.toMediaItem() } }
                .getOrDefault(emptyList())
        }.orEmpty()
        if (relatedSongs.isNotEmpty()) return relatedSongs

        val artistId = preloadItem?.artists?.firstNotNullOfOrNull { it.id } ?: return emptyList()
        return runCatching {
            CatalogBackend.artist(artistId).getOrNull()?.sections.orEmpty()
                .flatMap { it.items }
                .filterIsInstance<SongItem>()
                .map { it.toMediaItem() }
                .distinctBy { it.mediaId }
        }.getOrDefault(emptyList())
    }

    override fun hasNextPage(): Boolean = continuation != null

    override suspend fun nextPage(): List<MediaItem> {
        return withContext(IO) {
            val currentContinuation = continuation ?: return@withContext emptyList()
            var lastException: Throwable? = null

            for (attempt in 0..MAX_RETRIES) {
                try {
                    val nextResult = CatalogBackend.next(endpoint, currentContinuation).getOrThrow()
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    failedPageLoads = 0
                    val items = nextResult.items.map { it.toMediaItem() }
                    return@withContext if (isMix()) items.filterNot(droppedFromMix()) else items
                } catch (e: Exception) {
                    lastException = e
                    if (attempt < MAX_RETRIES) delay(RETRY_DELAY_MS * (attempt + 1))
                }
            }
            // only give up on the continuation after repeated failed loads, so one network blip doesn't permanently end the queue
            if (++failedPageLoads >= MAX_FAILED_PAGE_LOADS) {
                continuation = null
            }
            throw lastException ?: Exception("Failed to get next page")
        }
    }

    // what a mix leaves out: songs you asked us not to recommend, and ai-made ones while that filter is on
    private fun droppedFromMix(): (MediaItem) -> Boolean {
        val hidden = NotRecommended.songs
        val hideAi = AiMusicFilter.isOn
        return { item -> item.mediaId in hidden || (hideAi && AiMusicFilter.looksAi(item)) }
    }

    // a song on its own or a radio is youtube picking for you, curated (RDCLAK) and normal playlists and albums play as they are
    private fun isMix(): Boolean {
        val playlistId = endpoint.playlistId ?: return true
        return playlistId.startsWith("RD") && !playlistId.startsWith("RDCLAK")
    }

    private fun radioEndpoint(): WatchEndpoint? {
        val videoId = endpoint.videoId ?: preloadItem?.id ?: return null
        if (endpoint.playlistId != null) return null
        return radioWatchEndpoint(videoId)
    }

    private fun NextResult.currentIndexFor(videoId: String?): Int =
        currentIndex
            ?: videoId?.let { id -> items.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
            ?: 0

    companion object {
        private const val MAX_RETRIES = 2
        private const val MAX_FAILED_PAGE_LOADS = 3
        private const val RETRY_DELAY_MS = 750L

        internal fun radioWatchEndpoint(videoId: String): WatchEndpoint =
            WatchEndpoint(videoId = videoId, playlistId = "RDAMVM$videoId")

        internal fun isSongRadioEndpoint(endpoint: WatchEndpoint): Boolean =
            endpoint.playlistId?.startsWith("RDAMVM") == true

        // makes a standalone song click, not from an album or playlist, start the song's youtube music radio mix insted of a bare single video endpoint
        fun forSong(endpoint: WatchEndpoint?, song: MediaMetadata): YouTubeQueue {
            val resolved = if (endpoint?.playlistId != null) endpoint else radioWatchEndpoint(song.id)
            return YouTubeQueue(resolved, song)
        }

        fun radio(videoId: String): YouTubeQueue =
            YouTubeQueue(radioWatchEndpoint(videoId))

        fun radio(song: MediaMetadata): YouTubeQueue {
            return YouTubeQueue(
                radioWatchEndpoint(song.id),
                song
            )
        }
    }
}
