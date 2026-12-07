// ServiceHomeProvider.kt

package com.mochyy.mochymusic.viewmodels

import android.content.Context
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.backend.ServiceIntegrationBackend
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.ArtistEntity
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.importer.ImportMatches
import com.mochyy.mochymusic.importer.ImportSource
import com.mochyy.mochymusic.importer.TrackMatcher
import com.mochyy.mochymusic.importer.toImportedTrack
import com.mochyy.mochymusic.models.ArtistGroup
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.catalog.CatalogAlbumRef
import com.mochyy.mochymusic.module.catalog.CatalogArtistRef
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.filterExplicit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

data class ServiceHomeFeed(
    val serviceId: String,
    val serviceName: String,
    val dailyDiscover: List<DailyDiscoverItem>,
    val categories: List<HomeCategory>,
    val homePage: HomePage,
    val allTimeHits: List<SongItem>,
    val artistGroups: List<ArtistGroup>,
)

/**
 * Fully module-driven Home & Algorithm provider.
 * When any installed ServiceIntegrationModule (Spotify, Apple Music, etc.) is selected as the active
 * Home & Search provider, this replaces Mochy's entire Home feed, Hero carousel, recommendation shelves,
 * artist sections, and top hits with that module's live shelves & algorithm.
 */
object ServiceHomeProvider {

    private const val MAX_TRACKS_PER_ROW = 12

    /** returns the active signed-in ServiceIntegrationModule overriding Home & Search, or null for default catalog */
    suspend fun activeModule(context: Context): ServiceIntegrationModule? {
        val providerId = ServiceLinkResolver.activeProviderId(context) ?: return null
        if (!ServiceIntegrationBackend.isSignedIn(providerId)) return null
        return ServiceIntegrationBackend.module(providerId)
    }

    suspend fun isActive(context: Context): Boolean = activeModule(context) != null

    /** converts an IntegrationTrack directly to a playable SongItem (matched to catalog when available, or native module-backed) */
    suspend fun toPlayableSongItem(
        track: IntegrationTrack,
        serviceId: String,
        matcher: TrackMatcher?,
    ): SongItem {
        val matched = if (matcher != null && CatalogBackend.isAvailable.value) {
            runCatching { matcher.match(track.toImportedTrack()) }.getOrNull()
        } else {
            null
        }
        if (matched != null) {
            return matched.copy(
                thumbnail = matched.thumbnail.ifBlank { track.artworkUrl.orEmpty() },
                externalShareUrl = track.shareUrl ?: matched.externalShareUrl,
            )
        }
        val syntheticId = "svc:$serviceId:${track.id ?: "${track.title}_${track.artist}".hashCode()}"
        val artistRefs = track.artist
            .split(",", "&", "feat.", "ft.")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(track.artist.ifBlank { "Unknown" }) }
            .map { CatalogArtistRef(name = it, id = null) }
        return SongItem(
            id = syntheticId,
            title = track.title,
            artists = artistRefs,
            album = track.album?.takeIf { it.isNotBlank() }?.let { CatalogAlbumRef(name = it, id = "svc:$serviceId:alb:${it.hashCode()}") },
            duration = track.durationMs?.takeIf { it > 0 }?.let { (it / 1000L).toInt() },
            thumbnail = track.artworkUrl.orEmpty(),
            explicit = false,
            externalShareUrl = track.shareUrl,
        )
    }

    suspend fun loadHomeFeed(
        context: Context,
        database: MusicDatabase,
        hideExplicit: Boolean,
    ): ServiceHomeFeed? {
        val mod = activeModule(context) ?: return null
        val serviceId = mod.serviceId
        val serviceName = mod.info.name
        val caps = mod.integrationCapabilities
        val importSource = when (serviceId) {
            ServiceIds.SPOTIFY -> ImportSource.SPOTIFY
            ServiceIds.APPLE_MUSIC -> ImportSource.APPLE_MUSIC
            else -> ImportSource.OTHER
        }
        val matcher = if (CatalogBackend.isAvailable.value) {
            TrackMatcher(ImportMatches.get(context), importSource)
        } else {
            null
        }
        val gate = Semaphore(4)
        val matchedCache = ConcurrentHashMap<String, SongItem>()

        suspend fun resolveTracks(tracks: List<IntegrationTrack>, limit: Int = MAX_TRACKS_PER_ROW): List<SongItem> =
            coroutineScope {
                tracks
                    .distinctBy { it.id ?: "${it.title.lowercase()}|${it.artist.lowercase()}" }
                    .take(limit)
                    .map { track ->
                        async {
                            val key = track.id ?: "${track.title.lowercase()}|${track.artist.lowercase()}"
                            matchedCache[key] ?: gate.withPermit {
                                toPlayableSongItem(track, serviceId, matcher).also { matchedCache[key] = it }
                            }
                        }
                    }
                    .awaitAll()
                    .distinctBy { it.id }
                    .let { list -> if (hideExplicit) list.filterExplicit(true) else list }
            }

        try {
            val (shelves, shortStats, longStats, recentHistory, userPlaylists) = coroutineScope {
                val shelvesDef = async { runCatching { mod.personalizedShelves() }.getOrDefault(emptyList()) }
                val shortDef = async {
                    if (IntegrationCapability.TopStats in caps) {
                        runCatching { mod.topStats("short_term", 12) }.getOrNull()
                    } else null
                }
                val longDef = async {
                    if (IntegrationCapability.TopStats in caps) {
                        runCatching { mod.topStats("long_term", 15) }.getOrNull()
                    } else null
                }
                val historyDef = async { runCatching { mod.listeningHistory(limit = 16) }.getOrDefault(emptyList()) }
                val playlistsDef = async { runCatching { mod.playlists(limit = 30) }.getOrDefault(emptyList()) }
                Tuple5(
                    shelvesDef.await(),
                    shortDef.await(),
                    longDef.await(),
                    historyDef.await(),
                    playlistsDef.await(),
                )
            }

            val categories = mutableListOf<HomeCategory>()
            val homeSections = mutableListOf<HomePage.Section>()

            // 1. Expand up to 2 Made For You / Listen Now personalized playlists into native Home rows
            var expandedPlaylistCount = 0
            for (shelf in shelves) {
                if (shelf.tracks.isNotEmpty()) {
                    val items = resolveTracks(shelf.tracks)
                    if (items.size >= 4) {
                        homeSections += HomePage.Section(
                            title = shelf.title,
                            label = serviceName,
                            thumbnail = shelf.tracks.firstOrNull()?.artworkUrl,
                            items = items,
                        )
                    }
                }
                if (shelf.playlists.isNotEmpty() && expandedPlaylistCount < 2) {
                    for (pl in shelf.playlists.take(2 - expandedPlaylistCount)) {
                        val plTracks = runCatching { mod.playlistTracks(pl) }.getOrDefault(emptyList())
                        val items = resolveTracks(plTracks)
                        if (items.size >= 4) {
                            categories += HomeCategory(
                                id = "svc_${serviceId}_pl_${pl.id}",
                                kind = HomeCategory.Kind.SpotifyForYou,
                                title = pl.name,
                                items = items,
                                thumbnailUrl = pl.artworkUrl ?: items.firstOrNull()?.thumbnail,
                                label = serviceName,
                            )
                            expandedPlaylistCount++
                        }
                    }
                }
                if (shelf.albums.isNotEmpty() && categories.none { it.kind == HomeCategory.Kind.NewFromArtists }) {
                    val featuredAlbumTracks = expandAlbumsSample(mod, shelf.albums.take(4))
                    val items = resolveTracks(featuredAlbumTracks)
                    if (items.size >= 4) {
                        categories += HomeCategory(
                            id = "svc_${serviceId}_alb_${shelf.id}",
                            kind = HomeCategory.Kind.NewFromArtists,
                            title = shelf.title,
                            items = items,
                            thumbnailUrl = shelf.albums.firstOrNull()?.artworkUrl,
                            label = serviceName,
                        )
                    }
                }
            }

            // 2. Service Algorithm rows: More Like <Top Artist> + Because You Like <Top Track>
            val seedTopArtists = shortStats?.topArtists.orEmpty()
            val seedTopTracks = shortStats?.topTracks.orEmpty().ifEmpty { recentHistory.map { it.track } }

            coroutineScope {
                val artistRowDefs = seedTopArtists.take(2).map { artist ->
                    async {
                        val recs = runCatching {
                            mod.recommendations(seedArtists = listOf(artist.id), limit = 14)
                        }.getOrDefault(emptyList())
                        val items = resolveTracks(recs)
                        if (items.size >= 4) {
                            HomeCategory(
                                id = "svc_${serviceId}_artist_${artist.id}",
                                kind = HomeCategory.Kind.MoreLikeArtist,
                                title = artist.name,
                                items = items,
                                thumbnailUrl = artist.artworkUrl,
                                label = "More like",
                            )
                        } else null
                    }
                }
                val trackSeed = seedTopTracks.firstOrNull { !it.id.isNullOrBlank() }
                val trackRowDef = async {
                    if (trackSeed?.id != null) {
                        val recs = runCatching {
                            mod.recommendations(seedTracks = listOf(trackSeed.id!!), limit = 14)
                        }.getOrDefault(emptyList())
                        val items = resolveTracks(recs)
                        if (items.size >= 4) {
                            HomeCategory(
                                id = "svc_${serviceId}_track_${trackSeed.id}",
                                kind = HomeCategory.Kind.BecauseYouLike,
                                title = trackSeed.title,
                                items = items,
                                thumbnailUrl = trackSeed.artworkUrl,
                                label = "Because you like",
                            )
                        } else null
                    } else null
                }
                artistRowDefs.awaitAll().filterNotNull().forEach { categories += it }
                trackRowDef.await()?.let { categories += it }
            }

            // 3. Rotation, All-Time Favorites & Library fallback sections on HomePage
            val shortRotationItems = if (shortStats != null && shortStats.topTracks.size >= 4) {
                resolveTracks(shortStats.topTracks)
            } else {
                emptyList()
            }
            if (shortRotationItems.size >= 4) {
                homeSections += HomePage.Section(
                    title = "Your $serviceName Rotation",
                    label = serviceName,
                    thumbnail = shortRotationItems.firstOrNull()?.thumbnail,
                    items = shortRotationItems,
                )
            }

            val longFavItems = if (longStats != null && longStats.topTracks.size >= 4) {
                resolveTracks(longStats.topTracks)
            } else {
                emptyList()
            }
            if (longFavItems.size >= 4) {
                homeSections += HomePage.Section(
                    title = "All-Time $serviceName Favorites",
                    label = serviceName,
                    thumbnail = longFavItems.firstOrNull()?.thumbnail,
                    items = longFavItems,
                )
            }

            // Always ensure rich content from user's own playlists/liked songs on that service if shelves were sparse
            if (homeSections.size < 2 && userPlaylists.isNotEmpty()) {
                val featured = userPlaylists.firstOrNull { it.isLiked } ?: userPlaylists.first()
                val plTracks = runCatching { mod.playlistTracks(featured) }.getOrDefault(emptyList())
                val items = resolveTracks(plTracks)
                if (items.size >= 4) {
                    homeSections += HomePage.Section(
                        title = featured.name,
                        label = serviceName,
                        thumbnail = featured.artworkUrl ?: items.firstOrNull()?.thumbnail,
                        items = items,
                    )
                }
            }

            // 4. Hero Carousel (DailyDiscover): personalized algorithm picks from this service!
            val heroSeeds = seedTopTracks.take(4)
            val heroRecs = runCatching {
                mod.recommendations(
                    seedTracks = heroSeeds.mapNotNull { it.id }.take(2),
                    seedArtists = seedTopArtists.map { it.id }.take(3),
                    limit = 12,
                )
            }.getOrDefault(emptyList())
                .ifEmpty { shelves.flatMap { it.tracks }.ifEmpty { recentHistory.map { it.track } } }
            val resolvedHeroRecs = resolveTracks(heroRecs, limit = 10)
            val localRecentSongs = runCatching { database.recentEvents(20).first().map { it.song } }.getOrDefault(emptyList())
            val dailyDiscover = buildDailyDiscover(
                recommendations = resolvedHeroRecs,
                seedTracks = heroSeeds,
                localFallbackSeeds = localRecentSongs,
                serviceId = serviceId,
            )

            // 5. All-Time Hits row & Top Artist groups
            val allTimeHits = longFavItems.ifEmpty {
                homeSections.firstOrNull { "Top" in it.title || "Chart" in it.title }
                    ?.items?.filterIsInstance<SongItem>().orEmpty()
            }.ifEmpty { shortRotationItems }

            val artistGroups = buildArtistGroups(
                topArtists = seedTopArtists,
                allResolvedSongs = (resolvedHeroRecs + shortRotationItems + longFavItems + homeSections.flatMap { it.items.filterIsInstance<SongItem>() })
                    .distinctBy { it.id },
            )

            return ServiceHomeFeed(
                serviceId = serviceId,
                serviceName = serviceName,
                dailyDiscover = dailyDiscover,
                categories = categories,
                homePage = HomePage(chips = null, sections = homeSections, continuation = null),
                allTimeHits = allTimeHits,
                artistGroups = artistGroups,
            )
        } finally {
            matcher?.flush()
        }
    }

    private suspend fun expandAlbumsSample(
        mod: ServiceIntegrationModule,
        albums: List<IntegrationAlbum>,
    ): List<IntegrationTrack> = coroutineScope {
        albums.map { album ->
            async {
                runCatching { mod.albumTracks(album).take(3) }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
    }

    private fun buildDailyDiscover(
        recommendations: List<SongItem>,
        seedTracks: List<IntegrationTrack>,
        localFallbackSeeds: List<Song>,
        serviceId: String,
    ): List<DailyDiscoverItem> {
        if (recommendations.isEmpty()) return emptyList()
        val seeds = seedTracks.mapIndexed { idx, track ->
            val syntheticId = "svc:$serviceId:seed:${track.id ?: idx}"
            Song(
                song = SongEntity(
                    id = syntheticId,
                    title = track.title,
                    duration = track.durationMs?.let { (it / 1000L).toInt() } ?: -1,
                    thumbnailUrl = track.artworkUrl,
                ),
                unorderedArtists = listOf(ArtistEntity(id = "svc:$serviceId:ar:$idx", name = track.artist)),
            )
        }.ifEmpty { localFallbackSeeds }
        if (seeds.isEmpty()) return emptyList()

        return recommendations
            .distinctBy { it.artists.firstOrNull()?.name?.lowercase() ?: it.id }
            .take(6)
            .mapIndexed { idx, rec ->
                DailyDiscoverItem(
                    seed = seeds[idx % seeds.size],
                    recommendation = rec,
                    relatedEndpoint = null,
                )
            }
    }

    private fun buildArtistGroups(
        topArtists: List<IntegrationArtist>,
        allResolvedSongs: List<SongItem>,
    ): List<ArtistGroup> {
        if (allResolvedSongs.isEmpty()) return emptyList()
        val byArtistName = allResolvedSongs.groupBy { it.artists.firstOrNull()?.name?.trim()?.lowercase().orEmpty() }
        val fromTop = topArtists.mapNotNull { artist ->
            val songs = byArtistName[artist.name.trim().lowercase()].orEmpty().take(5)
            if (songs.isEmpty()) null else ArtistGroup(
                artistName = artist.name,
                artistId = null,
                artistThumbnailUrl = artist.artworkUrl,
                items = songs,
            )
        }
        if (fromTop.isNotEmpty()) return fromTop.take(10)
        return byArtistName.entries
            .filter { (k, v) -> k.isNotBlank() && v.isNotEmpty() }
            .take(10)
            .map { (_, songs) ->
                val displayName = songs.first().artists.firstOrNull()?.name ?: "Artist"
                ArtistGroup(
                    artistName = displayName,
                    artistId = null,
                    artistThumbnailUrl = songs.first().thumbnail,
                    items = songs.take(5),
                )
            }
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
