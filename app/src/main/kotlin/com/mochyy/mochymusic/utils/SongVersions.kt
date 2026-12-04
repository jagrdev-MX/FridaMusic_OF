// SongVersions.kt

package com.mochyy.mochymusic.utils

import com.mochyy.mochymusic.ui.player.normalizeCanvasArtistName
import com.mochyy.mochymusic.ui.player.normalizeCanvasSongTitle
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.CoverBackend
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint.Companion.MUSIC_VIDEO_TYPE_ATV
import com.mochyy.mochymusic.module.catalog.CatalogItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * lists the app puts together itself (YouTube's feed rows, the charts) play songs, not videos. a
 * music video in one is swapped for the song version, which brings the album cover with it. a video
 * with no song version keeps playing its own audio but gets the album cover from iTunes and is
 * treated as a song, so the player shows that cover instead of starting the video.
 *
 * the video rows (Live Shows, Music Videos, the Videos search tab) never come through here.
 */
object SongVersions {

    // video id -> what plays in its place, for the whole session; a miss maps to the video itself
    private val resolved = ConcurrentHashMap<String, SongItem>()
    private val gate = Semaphore(4)

    // drops cached video-to-song lookups when the ui hides so session maps stay bounded
    fun trimMemory() {
        resolved.clear()
    }

    suspend fun preferSongs(items: List<CatalogItem>): List<CatalogItem> = coroutineScope {
        items.map { item ->
            async {
                if (item is SongItem && item.isVideoSong) songVersion(item) else item
            }
        }.awaitAll().distinctBy { it.id }
    }

    suspend fun songVersion(video: SongItem): SongItem {
        resolved[video.id]?.let { return it }
        val result = gate.withPermit {
            findSong(video) ?: withItunesCover(video)
        } ?: video
        resolved[video.id] = result
        return result
    }

    // the album version of a music video known only by its name and artists, for lining the video up with it; null when there isn't one
    suspend fun songVersionId(videoTitle: String, artists: String): String? = gate.withPermit { findSong(videoTitle, artists) }?.id

    // the artist's other uploads of the same song (another release, its music video), closest length first, for when youtube won't serve this one
    suspend fun otherUploads(videoId: String, title: String, artists: String, lengthSeconds: Int): List<SongItem> {
        val artist = normalizeCanvasArtistName(artists.removeSuffix(" - Topic"))
        val name = normalizeCanvasSongTitle(stripArtistPrefix(title, artist))
        if (name.length < 2 || artist.length < 2) return emptyList()

        val found = coroutineScope {
            listOf(com.mochyy.mochymusic.module.catalog.SearchFilter.FILTER_SONG, com.mochyy.mochymusic.module.catalog.SearchFilter.FILTER_VIDEO).map { filter ->
                async { CatalogBackend.search("$name $artist", filter).getOrNull()?.items.orEmpty() }
            }.awaitAll().flatten()
        }
        val wantsOtherTake = OtherTake.containsMatchIn(title)
        return found.asSequence()
            .filterIsInstance<SongItem>()
            .filter { it.id != videoId }
            // a longer intro or outro would leave the lyrics out of step
            .filter { song -> song.duration?.let { abs(it - lengthSeconds) <= STAND_IN_LENGTH_SLACK_SECONDS } == true }
            .filter { sameTitle(normalizeCanvasSongTitle(stripArtistPrefix(it.title, artist)), name) }
            // an upload from anyone but the artist is a lyric video, a cover or a karaoke track
            .filter { song -> song.artists.any { sameArtist(normalizeCanvasArtistName(it.name), artist) } }
            .filter { wantsOtherTake || !OtherTake.containsMatchIn("${it.title} ${it.album?.name.orEmpty()}") }
            .sortedBy { abs((it.duration ?: 0) - lengthSeconds) }
            .distinctBy { it.id }
            .toList()
    }

    private suspend fun findSong(video: SongItem): SongItem? = findSong(video.title, video.artists.joinToString { it.name })

    private suspend fun findSong(videoTitle: String, artists: String): SongItem? {
        val artist = normalizeCanvasArtistName(artists)
        val title = normalizeCanvasSongTitle(stripArtistPrefix(videoTitle, artist))
        if (title.length < 2 || artist.length < 2) return null

        val songs = CatalogBackend.search("$title $artist", com.mochyy.mochymusic.module.catalog.SearchFilter.FILTER_SONG).getOrNull()
            ?.items.orEmpty()
            .filterIsInstance<SongItem>()
            .filterNot { it.isVideoSong }
        return songs.firstOrNull { song ->
            sameTitle(normalizeCanvasSongTitle(song.title), title) &&
                song.artists.any { sameArtist(normalizeCanvasArtistName(it.name), artist) }
        }
    }

    private suspend fun withItunesCover(video: SongItem): SongItem? {
        if (!CoverBackend.isAvailable.value) return null
        val artist = normalizeCanvasArtistName(video.artists.joinToString { it.name })
        val title = normalizeCanvasSongTitle(stripArtistPrefix(video.title, artist))
        if (title.length < 2 || artist.length < 2) return null

        val cover = CoverBackend.searchCovers(
            TrackQuery(
                title = title,
                artists = video.artists.map { it.name }.ifEmpty { listOf(artist) },
                album = video.album?.name,
                durationMs = video.duration?.times(1000L),
            ),
        ).firstOrNull()?.url?.takeIf { it.isNotBlank() } ?: return null

        return video.copy(thumbnail = cover, musicVideoType = MUSIC_VIDEO_TYPE_ATV)
    }

    // "Artist - Title" is how most video titles read
    private fun stripArtistPrefix(title: String, artist: String): String =
        title.replace(Regex("^\\s*${Regex.escape(artist)}\\s*[-–—|:]\\s*", RegexOption.IGNORE_CASE), "")

    private fun sameTitle(a: String, b: String) =
        a.equals(b, ignoreCase = true) ||
            (a.length >= 4 && b.length >= 4 && (a.contains(b, ignoreCase = true) || b.contains(a, ignoreCase = true)))

    private fun sameArtist(a: String, b: String) =
        a.isNotEmpty() && b.isNotEmpty() && (a.contains(b, ignoreCase = true) || b.contains(a, ignoreCase = true))

    // words that mean a different recording of the song, in its title or its album's name
    private val OtherTake = Regex(
        "\\b(?:live|acoustic|karaoke|instrumental|cover|remix|sped ?up|slowed|reverb|nightcore|piano|demo|8d)\\b",
        RegexOption.IGNORE_CASE,
    )

    private const val STAND_IN_LENGTH_SLACK_SECONDS = 10
}
