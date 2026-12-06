// SpotifyHomeProvider.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.constants.SpotifyClientModeKey
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.importer.toImportedTrack
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Powers Mochy's Home feed with Spotify's custom algorithm (Made For You, Smart Picks,
 * New Releases, Jump Back In, and a personalized Spotify Algorithm Mix) whenever
 * Spotify Client Mode is enabled and the Spotify pack is signed in.
 */
object SpotifyHomeProvider {

    private const val MAX_TRACKS_PER_SHELF = 10
    private const val MAX_SHELVES = 4

    suspend fun loadCategories(context: Context, hideExplicit: Boolean): List<HomeCategory> {
        val enabled = runCatching { context.dataStore.get(SpotifyClientModeKey, false) }.getOrDefault(false)
        if (!enabled || !ServiceIntegrationBackend.isSignedIn(ServiceIds.SPOTIFY)) return emptyList()

        val mod = ServiceIntegrationBackend.module(ServiceIds.SPOTIFY) ?: return emptyList()
        val matcher = TrackMatcher(ImportMatches.get(context), ImportSource.SPOTIFY)
        val gate = Semaphore(4)

        suspend fun matchTracks(tracks: List<IntegrationTrack>): List<SongItem> = coroutineScope {
            tracks.take(MAX_TRACKS_PER_SHELF).map { track ->
                async {
                    gate.withPermit {
                        runCatching { matcher.match(track.toImportedTrack()) }.getOrNull()
                    }
                }
            }.awaitAll()
                .filterNotNull()
                .distinctBy { it.id }
                .let { items -> if (hideExplicit) items.filterExplicit(true) else items }
        }

        val rows = mutableListOf<HomeCategory>()
        try {
            val (shelves, stats) = coroutineScope {
                val shelvesDef = async { runCatching { mod.personalizedShelves() }.getOrDefault(emptyList()) }
                val statsDef = async { runCatching { mod.topStats("short_term", 8) }.getOrNull() }
                shelvesDef.await() to statsDef.await()
            }

            // 1. Direct track shelves from Spotify (Jump Back In, Spotify Smart Picks, etc.)
            for (shelf in shelves) {
                if (rows.size >= MAX_SHELVES) break
                if (shelf.tracks.isNotEmpty()) {
                    val matched = matchTracks(shelf.tracks)
                    if (matched.size >= 4) {
                        rows += HomeCategory(
                            id = "spotify_shelf_${shelf.id}",
                            kind = HomeCategory.Kind.SpotifyForYou,
                            title = shelf.title,
                            items = matched,
                            thumbnailUrl = shelf.tracks.firstOrNull()?.artworkUrl,
                        )
                    }
                } else if (shelf.playlists.isNotEmpty()) {
                    // Expand the top Made For You playlist (Discover Weekly / Daily Mix / Daylist) into a playable Home row
                    val featured = shelf.playlists.first()
                    val playlistTracks = runCatching { mod.playlistTracks(featured) }.getOrDefault(emptyList())
                    val matched = matchTracks(playlistTracks)
                    if (matched.size >= 4) {
                        rows += HomeCategory(
                            id = "spotify_mix_${featured.id}",
                            kind = HomeCategory.Kind.SpotifyForYou,
                            title = featured.name,
                            items = matched,
                            thumbnailUrl = featured.artworkUrl,
                        )
                    }
                }
            }

            // 2. Spotify Custom Algorithm Mix blended from Top Artists + Top Tracks
            if (rows.size < MAX_SHELVES && stats != null && (stats.topTracks.isNotEmpty() || stats.topArtists.isNotEmpty())) {
                val seedTracks = stats.topTracks.mapNotNull { it.id }.take(2)
                val seedArtists = stats.topArtists.map { it.id }.take(3)
                val recs = runCatching {
                    mod.recommendations(seedTracks = seedTracks, seedArtists = seedArtists, limit = 16)
                }.getOrDefault(emptyList())
                val matchedRecs = matchTracks(recs)
                if (matchedRecs.size >= 4) {
                    rows += HomeCategory(
                        id = "spotify_algo_mix",
                        kind = HomeCategory.Kind.SpotifyForYou,
                        title = "Made For You",
                        items = matchedRecs,
                        thumbnailUrl = stats.topArtists.firstOrNull()?.artworkUrl ?: stats.topTracks.firstOrNull()?.artworkUrl,
                    )
                }
            }

            // 3. Top Rotation row if space remains
            if (rows.size < MAX_SHELVES && stats != null && stats.topTracks.size >= 4) {
                val matchedTop = matchTracks(stats.topTracks)
                if (matchedTop.size >= 4) {
                    rows += HomeCategory(
                        id = "spotify_top_rotation",
                        kind = HomeCategory.Kind.SpotifyForYou,
                        title = "Your Spotify Rotation",
                        items = matchedTop,
                        thumbnailUrl = stats.topTracks.firstOrNull()?.artworkUrl,
                    )
                }
            }
        } finally {
            matcher.flush()
        }
        return rows
    }
}
